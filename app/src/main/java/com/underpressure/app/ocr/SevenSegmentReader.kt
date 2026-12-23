package com.underpressure.app.ocr

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Imagen en escala de grises (0–255), fila por fila. */
class GrayImage(val width: Int, val height: Int, val px: IntArray)

/**
 * Lector propio de dígitos de 7 segmentos (pantallas LCD como la del Omron HEM-7120).
 * No depende de Android: trabaja sobre una imagen en grises y devuelve un token por dígito,
 * con su caja en coordenadas de la imagen de entrada.
 */
object SevenSegmentReader {
    private const val TARGET_W = 480

    /** Solo para pruebas: recibe mensajes de diagnóstico. */
    var debug: ((String) -> Unit)? = null

    /** Solo para pruebas: recibe la máscara de tinta (después de limpiar). */
    var debugMask: ((Int, Int, BooleanArray) -> Unit)? = null
    private var lastDecode = ""

    private fun seg(s: String) = s.fold(0) { acc, c -> acc or (1 shl (c - 'a')) }

    // a=arriba, b=arriba-der, c=abajo-der, d=abajo, e=abajo-izq, f=arriba-izq, g=medio
    private val patterns: List<Pair<Char, Int>> = listOf(
        '0' to seg("abcdef"), '1' to seg("bc"), '2' to seg("abdeg"), '3' to seg("abcdg"),
        '4' to seg("bcfg"), '5' to seg("acdfg"), '6' to seg("acdefg"), '6' to seg("cdefg"),
        '7' to seg("abc"), '7' to seg("abcf"), '8' to seg("abcdefg"), '9' to seg("abcdfg"), '9' to seg("abcfg"),
    )

    /** Zonas de muestreo de cada segmento en coordenadas unitarias (u0, u1, v0, v1). */
    private val regions = arrayOf(
        floatArrayOf(0.28f, 0.72f, 0.00f, 0.12f), // a
        floatArrayOf(0.80f, 1.00f, 0.17f, 0.37f), // b
        floatArrayOf(0.80f, 1.00f, 0.63f, 0.83f), // c
        floatArrayOf(0.28f, 0.72f, 0.88f, 1.00f), // d
        floatArrayOf(0.00f, 0.20f, 0.63f, 0.83f), // e
        floatArrayOf(0.00f, 0.20f, 0.17f, 0.37f), // f
        floatArrayOf(0.28f, 0.72f, 0.45f, 0.55f), // g
    )

    private val slants = floatArrayOf(0f, 0.04f, 0.08f, 0.12f, 0.16f, 0.20f, 0.24f, 0.28f)

    private class Blob(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val ink: Int) {
        val w get() = x1 - x0 + 1
        val h get() = y1 - y0 + 1
    }

    private class Digit(val ch: Char, val dist: Float, val x0: Int, val y0: Int, val x1: Int, val y1: Int)

    /**
     * Lee la presión de la imagen: primero dentro del rectángulo de la pantalla LCD (si se ve el marco
     * alrededor) y, si hace falta, en el encuadre completo. Las cajas quedan en coordenadas de [src].
     */
    fun readReading(src: GrayImage): ParsedReading {
        val panel = findPanel(src)
        var inner: ParsedReading? = null
        if (panel != null) {
            val (x0, y0, x1, y1) = panel
            val sub = crop(src, x0, y0, x1, y1)
            val tokens = read(sub).map { OcrToken(it.text, it.left + x0, it.top + y0, it.right + x0, it.bottom + y0) }
            inner = DisplayParser.parse(tokens)
            debug?.invoke("pantalla detectada ($x0,$y0,$x1,$y1) -> ${inner.sys}/${inner.dia}/${inner.pulse} ok=${inner.confident}")
            if (inner.confident && inner.pulse != null) return inner
        }
        val full = DisplayParser.parse(read(src))
        debug?.invoke("encuadre completo -> ${full.sys}/${full.dia}/${full.pulse} ok=${full.confident}")
        return DisplayParser.pickBest(listOfNotNull(inner, full)) ?: full
    }

    private fun crop(src: GrayImage, x0: Int, y0: Int, x1: Int, y1: Int): GrayImage {
        val w = x1 - x0
        val h = y1 - y0
        val out = IntArray(w * h)
        for (y in 0 until h) System.arraycopy(src.px, (y0 + y) * src.width + x0, out, y * w, w)
        return GrayImage(w, h, out)
    }

    /**
     * Busca la pantalla LCD: un rectángulo más oscuro que el plástico blanco que lo rodea.
     * Solo la devuelve si se ve marco por los cuatro lados (si no, el encuadre ya está dentro de la pantalla).
     */
    private fun findPanel(src: GrayImage): IntArray? {
        val k = max(1, src.width / 120)
        val img = if (k > 1) downscale(src, k) else src
        val w = img.width
        val h = img.height
        if (w < 30 || h < 30) return null
        val half = max(2, min(w, h) / 30)
        // Desenfoque de caja.
        val iw = w + 1
        val sum = LongArray(iw * (h + 1))
        for (y in 0 until h) {
            var row = 0L
            for (x in 0 until w) {
                row += img.px[y * w + x]
                sum[(y + 1) * iw + x + 1] = sum[y * iw + x + 1] + row
            }
        }
        val blur = IntArray(w * h)
        val hist = IntArray(256)
        for (y in 0 until h) for (x in 0 until w) {
            val x0 = max(0, x - half); val x1 = min(w - 1, x + half)
            val y0 = max(0, y - half); val y1 = min(h - 1, y + half)
            val s = sum[(y1 + 1) * iw + x1 + 1] - sum[y0 * iw + x1 + 1] - sum[(y1 + 1) * iw + x0] + sum[y0 * iw + x0]
            val v = (s / ((x1 - x0 + 1) * (y1 - y0 + 1))).toInt().coerceIn(0, 255)
            blur[y * w + x] = v
            hist[v]++
        }
        // Otsu.
        val total = w * h
        var sumAll = 0.0
        for (i in 0..255) sumAll += i * hist[i].toDouble()
        var wB = 0.0
        var sumB = 0.0
        var best = 0.0
        var thr = 128
        for (i in 0..255) {
            wB += hist[i]
            if (wB == 0.0) continue
            val wF = total - wB
            if (wF == 0.0) break
            sumB += i * hist[i].toDouble()
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val between = wB * wF * (mB - mF) * (mB - mF)
            if (between > best) {
                best = between
                thr = i
            }
        }
        // Componente oscura que contiene el centro (o la más grande).
        val dark = BooleanArray(w * h) { blur[it] <= thr }
        val label = IntArray(w * h)
        val queue = IntArray(w * h)
        var bestId = 0
        var bestSize = 0
        var id = 0
        val center = (h / 2) * w + w / 2
        var centerId = 0
        val boxes = mutableListOf<IntArray>()
        for (start in dark.indices) {
            if (!dark[start] || label[start] != 0) continue
            id++
            var head = 0; var tail = 0; var n = 0
            var bx0 = w; var by0 = h; var bx1 = -1; var by1 = -1
            queue[tail++] = start
            label[start] = id
            while (head < tail) {
                val p = queue[head++]
                n++
                val px = p % w; val py = p / w
                if (px < bx0) bx0 = px
                if (px > bx1) bx1 = px
                if (py < by0) by0 = py
                if (py > by1) by1 = py
                if (px > 0 && dark[p - 1] && label[p - 1] == 0) { label[p - 1] = id; queue[tail++] = p - 1 }
                if (px < w - 1 && dark[p + 1] && label[p + 1] == 0) { label[p + 1] = id; queue[tail++] = p + 1 }
                if (py > 0 && dark[p - w] && label[p - w] == 0) { label[p - w] = id; queue[tail++] = p - w }
                if (py < h - 1 && dark[p + w] && label[p + w] == 0) { label[p + w] = id; queue[tail++] = p + w }
            }
            boxes += intArrayOf(bx0, by0, bx1, by1, n)
            if (start <= center && label[center] == id) centerId = id
            if (n > bestSize) { bestSize = n; bestId = id }
        }
        val chosen = if (label[center] != 0) label[center] else bestId
        if (chosen == 0) return null
        val (bx0, by0, bx1, by1) = boxes[chosen - 1]
        val touches = listOf(bx0 <= 1, by0 <= 1, bx1 >= w - 2, by1 >= h - 2).count { it }
        val area = (bx1 - bx0 + 1).toFloat() * (by1 - by0 + 1) / (w * h)
        // Contraste entre la pantalla y lo que la rodea.
        var inSum = 0L; var inN = 0; var outSum = 0L; var outN = 0
        for (y in 0 until h) for (x in 0 until w) {
            val v = blur[y * w + x]
            if (x in bx0..bx1 && y in by0..by1) { inSum += v; inN++ } else { outSum += v; outN++ }
        }
        val contrast = if (inN > 0 && outN > 0) outSum.toFloat() / outN - inSum.toFloat() / inN else 0f
        debug?.invoke("panel? caja=($bx0,$by0,$bx1,$by1) bordes=$touches área=${"%.2f".format(area)} contraste=${"%.0f".format(contrast)}")
        if (touches > 0 || area < 0.15f || area > 0.95f || contrast < 30f) return null
        // Un poco hacia adentro para dejar afuera el borde de la pantalla.
        val ix = ((bx1 - bx0) * 0.035f).toInt() + 1
        val iy = ((by1 - by0) * 0.025f).toInt() + 1
        val x0 = ((bx0 + ix) * k).coerceIn(0, src.width - 2)
        val y0 = ((by0 + iy) * k).coerceIn(0, src.height - 2)
        val x1 = ((bx1 - ix + 1) * k).coerceIn(x0 + 1, src.width)
        val y1 = ((by1 - iy + 1) * k).coerceIn(y0 + 1, src.height)
        if (x1 - x0 < 40 || y1 - y0 < 40) return null
        return intArrayOf(x0, y0, x1, y1)
    }

    fun read(src: GrayImage): List<OcrToken> {
        if (src.width < 24 || src.height < 24) return emptyList()
        val k = max(1, src.width / TARGET_W)
        val img = if (k > 1) downscale(src, k) else src
        val w = img.width
        val h = img.height
        val raw = binarize(img) ?: return emptyList()
        // Apertura: borra puntitos de ruido (sombras, reflejos) sin tocar los segmentos gruesos.
        val ro = max(1, (min(w, h) / 230f).roundToInt())
        val ink = dilate(erode(raw, w, h, ro), w, h, ro)
        clean(ink, w, h)
        val t = strokeWidth(ink, w, h)
        if (t <= 0) return emptyList()
        // Segunda limpieza: fuera todo lo más chico que un pedazo de segmento (restos de sombra, polvo).
        clean(ink, w, h, (0.6f * t * t).toInt())
        debugMask?.invoke(w, h, ink)

        // Dos pasadas con distinto "pegamento" entre segmentos; gana la que decodifica mejor.
        var bestDigits: List<Digit> = emptyList()
        var bestScore = Float.NEGATIVE_INFINITY
        for (factor in floatArrayOf(0.2f, 0.35f, 0.55f)) {
            val r = max(1, ceil(t * factor).toInt())
            val digits = filterRows(
                decodeAll(ink, w, h, t, r).filterNot { d ->
                    // Un "1" pegado al borde de la imagen suele ser el canto del marco o una sombra.
                    d.ch == '1' && (d.x0 <= 1 || d.y0 <= 1 || d.x1 >= w - 2 || d.y1 >= h - 2)
                },
            )
            val score = digits.sumOf { (if (it.ch == '1') 0.6 else 1.0 - it.dist / 2.0) }.toFloat()
            debug?.invoke("w=$w h=$h k=$k t=$t r=$r score=$score -> " + digits.joinToString { "${it.ch}(${it.x0},${it.y0},${it.x1},${it.y1}) d=${"%.2f".format(it.dist)}" })
            if (score > bestScore) {
                bestScore = score
                bestDigits = digits
            }
        }
        return bestDigits.map {
            OcrToken(
                it.ch.toString(),
                (it.x0 * k).toFloat(), (it.y0 * k).toFloat(),
                ((it.x1 + 1) * k).toFloat(), ((it.y1 + 1) * k).toFloat(),
            )
        }
    }

    private fun decodeAll(ink: BooleanArray, w: Int, h: Int, t: Int, r: Int): List<Digit> {
        val grown = dilate(ink, w, h, r)
        val out = mutableListOf<Digit>()
        val minH = max(8, (0.06f * h).toInt())
        for (b in blobs(grown, ink, w, h)) {
            if (b.h < minH) continue
            if (b.h >= 1.15f * b.w) {
                val d = decode(ink, w, b, t)
                if (d != null) out += d else debug?.invoke("  rechazado (${b.x0},${b.y0},${b.x1},${b.y1}) dens=${"%.2f".format(b.ink.toFloat() / (b.w * b.h))} ${lastDecode}")
            } else if (b.w <= 4 * b.h) {
                debug?.invoke("  ancho (${b.x0},${b.y0},${b.x1},${b.y1}) partes=" + split(ink, w, b, t).joinToString { "(${it.x0},${it.y0},${it.x1},${it.y1})" })
                // Bloque ancho: probablemente dos o más dígitos pegados.
                for (part in split(ink, w, b, t)) {
                    if (part.h >= minH && part.h >= 1.15f * part.w) {
                        val d = decode(ink, w, part, t)
                        if (d != null) out += d else debug?.invoke("  parte rechazada (${part.x0},${part.y0},${part.x1},${part.y1}) dens=${"%.2f".format(part.ink.toFloat() / (part.w * part.h))} $lastDecode")
                    } else debug?.invoke("  parte con forma rara (${part.x0},${part.y0},${part.x1},${part.y1})")
                }
            }
        }
        return out
    }

    /**
     * Descarta pedazos que miden mucho menos que los dígitos de su misma fila,
     * y "unos" que son en realidad bordes o líneas (mucho más altos que sus vecinos).
     */
    private fun filterRows(digits: List<Digit>): List<Digit> {
        fun hOf(d: Digit) = d.y1 - d.y0 + 1
        fun sameRow(a: Digit, b: Digit) = min(a.y1, b.y1) - max(a.y0, b.y0) > 0.4f * min(hOf(a), hOf(b))
        return digits.filter { d ->
            val h = hOf(d)
            val others = digits.filter { it !== d && it.ch != '1' && sameRow(it, d) }
            if (d.ch == '1') {
                others.isEmpty() || (others.any { h >= 0.6f * hOf(it) } && others.all { h <= 1.5f * hOf(it) })
            } else {
                val rowMax = (others.map { hOf(it) } + h).max()
                h >= 0.6f * rowMax
            }
        }
    }

    private fun downscale(src: GrayImage, k: Int): GrayImage {
        val w = src.width / k
        val h = src.height / k
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0
            for (dy in 0 until k) {
                val row = (y * k + dy) * src.width + x * k
                for (dx in 0 until k) s += src.px[row + dx]
            }
            out[y * w + x] = s / (k * k)
        }
        return GrayImage(w, h, out)
    }

    /**
     * Umbral adaptativo de Sauvola: tinta = bastante más oscuro que el promedio local,
     * teniendo en cuenta el contraste local (funciona con sombras y reflejos).
     */
    private fun binarize(img: GrayImage): BooleanArray? {
        val w = img.width
        val h = img.height
        val hist = IntArray(256)
        for (v in img.px) hist[v.coerceIn(0, 255)]++
        val total = img.px.size
        fun pct(p: Float): Int {
            var acc = 0
            for (i in 0..255) {
                acc += hist[i]
                if (acc >= total * p) return i
            }
            return 255
        }
        if (pct(0.95f) - pct(0.05f) < 18) return null

        val iw = w + 1
        val sum = LongArray(iw * (h + 1))
        val sq = DoubleArray(iw * (h + 1))
        for (y in 0 until h) {
            var row = 0L
            var rowSq = 0.0
            for (x in 0 until w) {
                val v = img.px[y * w + x]
                row += v
                rowSq += (v * v).toDouble()
                sum[(y + 1) * iw + x + 1] = sum[y * iw + x + 1] + row
                sq[(y + 1) * iw + x + 1] = sq[y * iw + x + 1] + rowSq
            }
        }
        val half = max(6, min(w, h) / 9)
        val k = 0.15
        val r = 128.0
        val ink = BooleanArray(w * h)
        for (y in 0 until h) {
            val y0 = max(0, y - half)
            val y1 = min(h - 1, y + half)
            for (x in 0 until w) {
                val x0 = max(0, x - half)
                val x1 = min(w - 1, x + half)
                val a = (y1 + 1) * iw + x1 + 1
                val b = y0 * iw + x1 + 1
                val c = (y1 + 1) * iw + x0
                val d = y0 * iw + x0
                val n = ((x1 - x0 + 1) * (y1 - y0 + 1)).toDouble()
                val mean = (sum[a] - sum[b] - sum[c] + sum[d]) / n
                val varc = (sq[a] - sq[b] - sq[c] + sq[d]) / n - mean * mean
                val sd = kotlin.math.sqrt(if (varc > 0) varc else 0.0)
                ink[y * w + x] = img.px[y * w + x] < mean * (1 + k * (sd / r - 1))
            }
        }
        return ink
    }

    /** Quita ruido chico y bordes/sombras demasiado grandes para ser dígitos. */
    private fun clean(ink: BooleanArray, w: Int, h: Int, minAreaOverride: Int = 0) {
        val minArea = max(max(6, (w * h * 0.0004f).toInt()), minAreaOverride)
        val seen = BooleanArray(w * h)
        val queue = IntArray(w * h)
        val members = IntArray(w * h)
        for (start in ink.indices) {
            if (!ink[start] || seen[start]) continue
            var head = 0
            var tail = 0
            var n = 0
            var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
            queue[tail++] = start
            seen[start] = true
            while (head < tail) {
                val p = queue[head++]
                members[n++] = p
                val px = p % w
                val py = p / w
                if (px < x0) x0 = px
                if (px > x1) x1 = px
                if (py < y0) y0 = py
                if (py > y1) y1 = py
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = px + dx
                    val ny = py + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val q = ny * w + nx
                    if (ink[q] && !seen[q]) {
                        seen[q] = true
                        queue[tail++] = q
                    }
                }
            }
            val bw = x1 - x0 + 1
            val bh = y1 - y0 + 1
            val tooBig = bw > 0.45f * w || bh > 0.55f * h
            if (n < minArea || tooBig) for (i in 0 until n) ink[members[i]] = false
        }
    }

    /** Grosor típico del trazo: la longitud más común de los tramos horizontales de tinta. */
    private fun strokeWidth(ink: BooleanArray, w: Int, h: Int): Int {
        val maxRun = max(3, w / 6)
        val hist = IntArray(maxRun + 2)
        var count = 0
        for (y in 0 until h) {
            var run = 0
            for (x in 0..w) {
                val on = x < w && ink[y * w + x]
                if (on) run++
                else if (run > 0) {
                    if (run in 2..maxRun) {
                        hist[run]++
                        count++
                    }
                    run = 0
                }
            }
        }
        if (count < 20) return 0
        var best = 0
        var bestV = -1
        for (i in 2..maxRun) {
            val v = hist[i - 1] + 2 * hist[i] + hist[i + 1]
            if (v > bestV) {
                bestV = v
                best = i
            }
        }
        return best
    }

    private fun erode(src: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val inv = BooleanArray(src.size) { !src[it] }
        val grown = dilate(inv, w, h, r)
        return BooleanArray(src.size) { !grown[it] }
    }

    private fun dilate(src: BooleanArray, w: Int, h: Int, r: Int): BooleanArray {
        val tmp = BooleanArray(w * h)
        val pre = IntArray(max(w, h) + 1)
        for (y in 0 until h) {
            for (x in 0 until w) pre[x + 1] = pre[x] + if (src[y * w + x]) 1 else 0
            for (x in 0 until w) {
                val a = max(0, x - r)
                val b = min(w - 1, x + r)
                tmp[y * w + x] = pre[b + 1] - pre[a] > 0
            }
        }
        val out = BooleanArray(w * h)
        for (x in 0 until w) {
            for (y in 0 until h) pre[y + 1] = pre[y] + if (tmp[y * w + x]) 1 else 0
            for (y in 0 until h) {
                val a = max(0, y - r)
                val b = min(h - 1, y + r)
                out[y * w + x] = pre[b + 1] - pre[a] > 0
            }
        }
        return out
    }

    /** Manchas conectadas de la máscara engordada, con la caja ajustada a la tinta original. */
    private fun blobs(grown: BooleanArray, ink: BooleanArray, w: Int, h: Int): List<Blob> {
        val seen = BooleanArray(w * h)
        val queue = IntArray(w * h)
        val out = mutableListOf<Blob>()
        for (start in grown.indices) {
            if (!grown[start] || seen[start]) continue
            var head = 0
            var tail = 0
            var n = 0
            var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
            queue[tail++] = start
            seen[start] = true
            while (head < tail) {
                val p = queue[head++]
                val px = p % w
                val py = p / w
                if (ink[p]) {
                    n++
                    if (px < x0) x0 = px
                    if (px > x1) x1 = px
                    if (py < y0) y0 = py
                    if (py > y1) y1 = py
                }
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = px + dx
                    val ny = py + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val q = ny * w + nx
                    if (grown[q] && !seen[q]) {
                        seen[q] = true
                        queue[tail++] = q
                    }
                }
            }
            if (n > 0) out += Blob(x0, y0, x1, y1, n)
        }
        return out
    }

    /** Corta un bloque ancho por las columnas vacías (considerando la inclinación de los dígitos). */
    private fun split(ink: BooleanArray, w: Int, b: Blob, t: Int): List<Blob> {
        var bestParts: List<Blob> = emptyList()
        for (s in slants) {
            val shift = (s * b.h).roundToInt()
            val width = b.w + shift
            val proj = IntArray(width)
            for (y in b.y0..b.y1) {
                val off = (s * (b.y1 - y)).roundToInt()
                for (x in b.x0..b.x1) if (ink[y * w + x]) proj[x - b.x0 + shift - off]++
            }
            // Columnas desplazadas → rangos con tinta.
            val ranges = mutableListOf<IntRange>()
            var start = -1
            for (i in 0..width) {
                val on = i < width && proj[i] > 0
                if (on && start < 0) start = i
                if (!on && start >= 0) {
                    ranges += start until i
                    start = -1
                }
            }
            // Solo cortar en huecos anchos (entre dígitos), no en las uniones internas de un dígito.
            val minGap = max(2, min((t * 0.6f).roundToInt(), (b.h * 0.05f).roundToInt()))
            val merged = mutableListOf<IntRange>()
            for (rg in ranges) {
                val last = merged.lastOrNull()
                if (last != null && rg.first - last.last - 1 < minGap) merged[merged.size - 1] = last.first..rg.last
                else merged += rg
            }
            if (merged.size < 2) continue
            val parts = merged.mapNotNull { rg ->
                var x0 = Int.MAX_VALUE; var y0 = Int.MAX_VALUE; var x1 = -1; var y1 = -1; var n = 0
                for (y in b.y0..b.y1) {
                    val off = (s * (b.y1 - y)).roundToInt()
                    for (x in b.x0..b.x1) {
                        if (!ink[y * w + x]) continue
                        val c = x - b.x0 + shift - off
                        if (c in rg) {
                            n++
                            if (x < x0) x0 = x
                            if (x > x1) x1 = x
                            if (y < y0) y0 = y
                            if (y > y1) y1 = y
                        }
                    }
                }
                if (n > 0) Blob(x0, y0, x1, y1, n) else null
            }
            if (parts.size > bestParts.size) bestParts = parts
        }
        return bestParts
    }

    private fun decode(ink: BooleanArray, w: Int, b: Blob, t: Int): Digit? {
        val bh = b.h
        val bw = b.w
        val density = b.ink.toFloat() / (bw * bh)
        if (bw < 0.42f * bh) {
            return if (density > 0.30f && bh > 3 * t) Digit('1', 0.5f, b.x0, b.y0, b.x1, b.y1) else null
        }
        if (density > 0.72f) return null
        var bestChar: Char? = null
        var bestDist = Float.MAX_VALUE
        val f = FloatArray(7)
        val cols = IntArray(bw + bh + 2)
        for (s in slants) {
            // Endereza el dígito: bordes reales izquierdo/derecho sin la inclinación (recortando un 1,5 % de ruido).
            java.util.Arrays.fill(cols, 0)
            var total = 0
            for (y in b.y0..b.y1) {
                val off = (s * (b.y1 - y)).roundToInt()
                for (x in b.x0..b.x1) if (ink[y * w + x]) {
                    cols[x - b.x0 - off + bh]++
                    total++
                }
            }
            if (total == 0) continue
            val trim = (total * 0.015f).toInt()
            var acc = 0
            var lo = 0
            while (lo < cols.size - 1 && acc + cols[lo] <= trim) { acc += cols[lo]; lo++ }
            acc = 0
            var hi = cols.size - 1
            while (hi > 0 && acc + cols[hi] <= trim) { acc += cols[hi]; hi-- }
            val left = b.x0 + lo - bh
            val wd = (hi - lo + 1).toFloat()
            if (wd < 0.35f * bh) continue
            for (i in 0 until 7) f[i] = fraction(ink, w, b, s, left, wd, regions[i])
            for ((ch, p) in patterns) {
                var d = 0f
                for (i in 0 until 7) d += if ((p shr i) and 1 == 1) 1f - f[i] else f[i]
                if (d < bestDist) {
                    bestDist = d
                    bestChar = ch
                }
            }
        }
        lastDecode = "mejor=$bestChar d=$bestDist"
        val ch = bestChar ?: return null
        return if (bestDist <= 1.3f) Digit(ch, bestDist, b.x0, b.y0, b.x1, b.y1) else null
    }

    private fun fraction(ink: BooleanArray, w: Int, b: Blob, s: Float, left: Int, wd: Float, reg: FloatArray): Float {
        var hit = 0
        var n = 0
        val bh = b.h
        for (iy in 0 until 4) for (ix in 0 until 5) {
            val u = reg[0] + (reg[1] - reg[0]) * (ix + 0.5f) / 5f
            val v = reg[2] + (reg[3] - reg[2]) * (iy + 0.5f) / 4f
            val y = (b.y0 + v * (bh - 1)).roundToInt()
            val x = (left + u * (wd - 1) + s * (b.y1 - y)).roundToInt()
            if (x in b.x0..b.x1 && y in b.y0..b.y1) {
                n++
                if (ink[y * w + x]) hit++
            }
        }
        return if (n == 0) 0f else hit.toFloat() / n
    }
}
