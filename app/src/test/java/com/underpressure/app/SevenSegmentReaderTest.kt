package com.underpressure.app

import com.underpressure.app.ocr.DisplayParser
import com.underpressure.app.ocr.GrayImage
import com.underpressure.app.ocr.ParsedReading
import com.underpressure.app.ocr.SevenSegmentReader
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import kotlin.random.Random

/** Pantallas sintéticas parecidas a la del Omron HEM-7120 para probar el lector de 7 segmentos. */
class SevenSegmentReaderTest {

    private class Canvas(val w: Int, val h: Int, bgLeft: Int, bgRight: Int) {
        val px = IntArray(w * h) { i -> bgLeft + (bgRight - bgLeft) * (i % w) / w }
        fun paint(x: Int, y: Int, v: Int) {
            if (x in 0 until w && y in 0 until h) px[y * w + x] = v
        }
    }

    private val segs = mapOf(
        '0' to "abcdef", '1' to "bc", '2' to "abdeg", '3' to "abcdg", '4' to "bcfg",
        '5' to "acdfg", '6' to "acdefg", '7' to "abc", '8' to "abcdefg", '9' to "abcdfg",
    )

    /** Dibuja un dígito con su esquina inferior izquierda en (x0, y0 + hd). */
    private fun digit(c: Canvas, ch: Char, x0: Int, y0: Int, wd: Int, hd: Int, t: Int, gap: Int, slant: Float, ink: Int) {
        val on = segs.getValue(ch)
        val half = hd / 2f
        fun inSeg(s: Char, x: Float, y: Float): Boolean = when (s) {
            'a' -> x in (t + gap).toFloat()..(wd - t - gap).toFloat() && y in 0f..t.toFloat()
            'd' -> x in (t + gap).toFloat()..(wd - t - gap).toFloat() && y in (hd - t).toFloat()..hd.toFloat()
            'g' -> x in (t + gap).toFloat()..(wd - t - gap).toFloat() && y in (half - t / 2f)..(half + t / 2f)
            'f' -> x in 0f..t.toFloat() && y in (t + gap).toFloat()..(half - gap)
            'b' -> x in (wd - t).toFloat()..wd.toFloat() && y in (t + gap).toFloat()..(half - gap)
            'e' -> x in 0f..t.toFloat() && y in (half + gap)..(hd - t - gap).toFloat()
            'c' -> x in (wd - t).toFloat()..wd.toFloat() && y in (half + gap)..(hd - t - gap).toFloat()
            else -> false
        }
        val extra = (slant * hd).toInt() + 1
        for (py in 0..hd) for (px in 0..(wd + extra)) {
            val ux = px - slant * (hd - py)
            if (on.any { inSeg(it, ux, py.toFloat()) }) c.paint(x0 + px, y0 + py, ink)
        }
    }

    private fun number(c: Canvas, value: Int, right: Int, top: Int, wd: Int, hd: Int, t: Int, gap: Int, slant: Float, ink: Int, cells: Int = 3) {
        val s = value.toString()
        val spacing = (wd * 0.3f).toInt()
        for ((i, ch) in s.reversed().withIndex()) {
            if (i >= cells) break
            val x = right - (i + 1) * wd - i * spacing
            digit(c, ch, x, top, wd, hd, t, gap, slant, ink)
        }
    }

    private fun display(
        sys: Int, dia: Int, pulse: Int,
        scale: Float = 1f, slant: Float = 0.12f, ink: Int = 70, bgLeft: Int = 150, bgRight: Int = 200,
        noise: Int = 6, seed: Int = 1, angleDeg: Float = 0f, glare: Boolean = false,
    ): GrayImage {
        fun s(v: Int) = (v * scale).toInt()
        val c = Canvas(s(300), s(380), bgLeft, bgRight)
        number(c, sys, s(280), s(20), s(55), s(100), s(11), s(2).coerceAtLeast(1), slant, ink)
        number(c, dia, s(280), s(145), s(55), s(100), s(11), s(2).coerceAtLeast(1), slant, ink)
        number(c, pulse, s(280), s(292), s(30), s(55), s(6), 1, slant, ink)
        // Ícono de corazón (mancha redonda) junto al pulso y una línea de borde del LCD.
        for (y in -s(9)..s(9)) for (x in -s(9)..s(9)) if (x * x + y * y <= s(9) * s(9)) c.paint(s(120) + x, s(318) + y, ink)
        for (x in 0 until c.w) for (y in 0 until s(3)) c.paint(x, c.h - 1 - y, ink - 20)
        if (glare) {
            // Reflejo: mancha clara difusa sobre parte de la pantalla.
            val gx = s(90); val gy = s(110); val gr = s(70)
            for (y in 0 until c.h) for (x in 0 until c.w) {
                val d2 = (x - gx) * (x - gx) + (y - gy) * (y - gy)
                if (d2 < gr * gr) {
                    val k = 1f - d2.toFloat() / (gr * gr)
                    val i = y * c.w + x
                    c.px[i] = (c.px[i] + 45 * k).toInt().coerceAtMost(255)
                }
            }
        }
        if (angleDeg != 0f) {
            val a = Math.toRadians(angleDeg.toDouble())
            val cs = Math.cos(a); val sn = Math.sin(a)
            val src = c.px.copyOf()
            val cx = c.w / 2.0; val cy = c.h / 2.0
            for (y in 0 until c.h) for (x in 0 until c.w) {
                val sx = (cs * (x - cx) + sn * (y - cy) + cx).toInt()
                val sy = (-sn * (x - cx) + cs * (y - cy) + cy).toInt()
                c.px[y * c.w + x] = if (sx in 0 until c.w && sy in 0 until c.h) src[sy * c.w + sx] else bgLeft
            }
        }
        // Desenfoque leve + ruido.
        val blurred = IntArray(c.px.size)
        for (y in 0 until c.h) for (x in 0 until c.w) {
            var sum = 0; var n = 0
            for (dy in -1..1) for (dx in -1..1) {
                val nx = x + dx; val ny = y + dy
                if (nx in 0 until c.w && ny in 0 until c.h) { sum += c.px[ny * c.w + nx]; n++ }
            }
            blurred[y * c.w + x] = sum / n
        }
        val rnd = Random(seed)
        for (i in blurred.indices) blurred[i] = (blurred[i] + rnd.nextInt(-noise, noise + 1)).coerceIn(0, 255)
        val img = GrayImage(c.w, c.h, blurred)
        System.getenv("UP_DUMP")?.let { dir ->
            File(dir).mkdirs()
            File(dir, "disp_${sys}_${dia}_${pulse}_${(scale * 10).toInt()}.pgm").outputStream().use { o ->
                o.write("P5\n${img.width} ${img.height}\n255\n".toByteArray())
                o.write(ByteArray(img.px.size) { img.px[it].toByte() })
            }
        }
        return img
    }

    private fun read(img: GrayImage): ParsedReading = SevenSegmentReader.readReading(img).let { ParsedReading(it.sys, it.dia, it.pulse, it.confident) }

    private fun check(sys: Int, dia: Int, pulse: Int, img: GrayImage) {
        SevenSegmentReader.debug = { System.err.println("   " + it) }
        val toks = SevenSegmentReader.read(img)
        System.err.println("$sys/$dia/$pulse -> " + toks.joinToString { "${it.text}@(${it.left.toInt()},${it.top.toInt()},${it.right.toInt()},${it.bottom.toInt()})" })
        val r = read(img)
        assertEquals("lectura de $sys/$dia/$pulse", ParsedReading(sys, dia, pulse, true), r)
    }

    @Test fun typical() = check(128, 82, 70, display(128, 82, 70))
    @Test fun threeDigitPulse() = check(145, 95, 101, display(145, 95, 101))
    @Test fun twoDigitSystolic() = check(99, 60, 58, display(99, 60, 58, seed = 2))
    @Test fun manyDigits() = check(117, 76, 64, display(117, 76, 64, seed = 3))
    @Test fun highValues() = check(203, 110, 88, display(203, 110, 88, seed = 4))
    @Test fun allDigitShapes() = check(139, 87, 65, display(139, 87, 65, seed = 5))
    @Test fun moreShapes() = check(124, 90, 73, display(124, 90, 73, seed = 6))
    @Test fun uprightDigits() = check(136, 88, 72, display(136, 88, 72, slant = 0f, seed = 7))
    @Test fun lowContrast() = check(121, 79, 66, display(121, 79, 66, ink = 125, bgLeft = 160, bgRight = 185, noise = 4, seed = 8))
    @Test fun biggerPhoto() = check(158, 99, 84, display(158, 99, 84, scale = 2.2f, seed = 9))
    @Test fun withGlare() = check(132, 84, 77, display(132, 84, 77, glare = true, seed = 11))
    @Test fun slightlyRotated() = check(127, 81, 69, display(127, 81, 69, angleDeg = 3f, seed = 12))

    @Test fun randomDisplays() {
        val rnd = Random(2026)
        var ok = 0
        var pressureOk = 0
        val n = 40
        val misses = mutableListOf<String>()
        repeat(n) { i ->
            val dia = rnd.nextInt(55, 105)
            val sys = dia + rnd.nextInt(25, 70)
            val pulse = rnd.nextInt(48, 115)
            val img = display(
                sys, dia, pulse,
                scale = 0.8f + rnd.nextFloat() * 1.4f,
                slant = rnd.nextFloat() * 0.2f,
                ink = rnd.nextInt(50, 115),
                bgLeft = rnd.nextInt(140, 175), bgRight = rnd.nextInt(175, 215),
                noise = rnd.nextInt(2, 10), seed = 100 + i,
                angleDeg = rnd.nextFloat() * 4f - 2f,
                glare = rnd.nextInt(4) == 0,
            )
            SevenSegmentReader.debug = null
            val r = read(img)
            if ((r.sys != sys || r.dia != dia) && System.getenv("UP_DUMP") != null) {
                SevenSegmentReader.debug = { System.err.println("   [$sys/$dia] " + it) }
                SevenSegmentReader.read(img)
                SevenSegmentReader.debug = null
                File(System.getenv("UP_DUMP"), "fail_$sys.pgm").outputStream().use { o ->
                    o.write("P5\n${img.width} ${img.height}\n255\n".toByteArray())
                    o.write(ByteArray(img.px.size) { img.px[it].toByte() })
                }
            }
            if (r.sys == sys && r.dia == dia) pressureOk++
            if (r.sys == sys && r.dia == dia && r.pulse == pulse) ok++ else misses += "$sys/$dia/$pulse -> ${r.sys}/${r.dia}/${r.pulse}"
        }
        System.err.println("aleatorias: presión $pressureOk/$n, todo $ok/$n; fallos: $misses")
        assert(pressureOk >= n * 0.85) { "precisión de presión baja: $pressureOk/$n" }
    }

    @Test fun strongerSlant() = check(110, 70, 59, display(110, 70, 59, slant = 0.2f, seed = 10))
}
