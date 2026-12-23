package com.underpressure.app.ocr

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Un fragmento de texto reconocido con su caja (en píxeles de la imagen derecha). */
data class OcrToken(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val cx: Float get() = (left + right) / 2f
    val cy: Float get() = (top + bottom) / 2f
}

/** Caja de un valor detectado, para dibujarla sobre la cámara. */
data class LabeledBox(val label: String, val box: OcrToken)

data class ParsedReading(
    val sys: Int?,
    val dia: Int?,
    val pulse: Int?,
    /** true cuando los números pasan todas las comprobaciones sin correcciones. */
    val confident: Boolean,
) {
    /** Dónde se encontró cada valor (no forma parte de la igualdad). */
    var boxes: List<LabeledBox> = emptyList()

    val hasPressure: Boolean get() = sys != null && dia != null

    fun withBoxes(b: List<LabeledBox>): ParsedReading = also { it.boxes = b }

    companion object {
        val EMPTY = ParsedReading(null, null, null, false)
    }
}

/**
 * Interpreta los números de la pantalla de un tensiómetro Omron (HEM-7120 y similares).
 * Regla de posición: el número de ARRIBA es la sistólica, el del MEDIO la diastólica y el de ABAJO el pulso.
 * Los displays de 7 segmentos suelen leerse con letras parecidas (O→0, I→1, S→5, B→8…), así que se corrigen.
 */
object DisplayParser {

    private val lookalikes: Map<Char, Char> = mapOf(
        'O' to '0', 'o' to '0', 'D' to '0', 'Q' to '0', 'U' to '0', 'u' to '0',
        'I' to '1', 'l' to '1', 'i' to '1', '|' to '1', '!' to '1', ']' to '1', '[' to '1', 'J' to '1', 'j' to '1',
        'Z' to '2', 'z' to '2',
        'S' to '5', 's' to '5', '$' to '5',
        'G' to '6', 'b' to '6',
        'T' to '7',
        'B' to '8', '&' to '8',
        'g' to '9', 'q' to '9',
    )

    private const val IGNORED = " .,'`\":;-_~°*"

    private class Piece(val digits: String, val realDigits: Int, val box: OcrToken)

    private class Cand(val value: Int, val digits: Int, val box: OcrToken)

    /** Devuelve solo dígitos, o null si el texto contiene letras que no pueden ser números. */
    fun normalize(raw: String): String? {
        val sb = StringBuilder()
        for (c in raw) {
            when {
                c in '0'..'9' -> sb.append(c)
                c in IGNORED -> Unit
                else -> sb.append(lookalikes[c] ?: return null)
            }
        }
        return sb.toString().ifEmpty { null }
    }

    fun parse(tokens: List<OcrToken>): ParsedReading {
        val pieces = tokens.mapNotNull { t ->
            normalize(t.text)?.let { d -> Piece(d, t.text.count { it in '0'..'9' }, t) }
        }
        val cands = mergeRows(pieces).mapNotNull { p ->
            // Un "1" suelto pegado al principio o al final suele ser una raya del borde: se prueba sin él.
            val digits = when {
                p.digits.length == 4 && p.digits.endsWith('1') -> p.digits.dropLast(1)
                p.digits.length == 4 && p.digits.startsWith('1') && p.digits.drop(1).toInt() <= 300 -> p.digits.drop(1)
                else -> p.digits
            }
            val value = digits.toIntOrNull() ?: return@mapNotNull null
            if (p.realDigits >= 1 && digits.length in 2..3 && value in 20..300) Cand(value, digits.length, p.box) else null
        }
        if (cands.isEmpty()) return ParsedReading.EMPTY

        val rows = rowsTopToBottom(cands)
        if (rows.size == 1) {
            val only = rows[0]
            return ParsedReading(only.value, null, null, false).withBoxes(listOf(LabeledBox("SYS", only.box)))
        }

        // Busca la combinación (arriba, medio, abajo) más coherente.
        var best: Pick? = null
        for (i in rows.indices) for (j in i + 1 until rows.size) {
            val ks: List<Int?> = listOf<Int?>(null) + (j + 1 until rows.size).toList()
            for (k in ks) {
                val p = score(rows, i, j, k)
                if (best == null || p.score > best.score) best = p
            }
        }
        val b = best!!
        val boxes = buildList {
            add(LabeledBox("SYS", rows[b.i].box))
            add(LabeledBox("DIA", rows[b.j].box))
            b.k?.let { add(LabeledBox("PULSO", rows[it].box)) }
        }
        return ParsedReading(b.sys, b.dia, b.pulse, b.confident).withBoxes(boxes)
    }

    private class Pick(
        val i: Int, val j: Int, val k: Int?,
        val sys: Int, val dia: Int, val pulse: Int?,
        val confident: Boolean, val score: Float,
    )

    private fun score(rows: List<Cand>, i: Int, j: Int, k: Int?): Pick {
        val s = rows[i]
        val d = rows[j]
        val p = k?.let { rows[it] }
        var sys = s.value
        var confident = true
        var score = 0f

        // El "1" inicial de los displays de 7 segmentos a veces no se lee (128 → 28).
        if (sys <= d.value && s.digits == 2 && sys + 100 > d.value && sys + 100 <= 280) {
            sys += 100
            confident = false
            score -= 2f
        }
        val valid = sys in 60..280 && d.value in 30..180 && sys > d.value
        score += if (valid) 10f else -10f
        if (!valid) confident = false
        if (p != null) score += if (p.value in 30..220) 3f else -3f

        // Preferir filas consecutivas y empezar lo más arriba posible.
        score -= (j - i - 1) * 2.5f
        if (k != null) score -= (k - j - 1) * 1.5f
        score -= i * 1.0f

        // SYS y DIA suelen tener el mismo tamaño y estar alineados a la derecha.
        val h = max(s.box.height, d.box.height)
        score += min(s.box.height, d.box.height) / h
        score += 1f - (abs(s.box.right - d.box.right) / h).coerceAtMost(1f)

        return Pick(i, j, k, sys, d.value, p?.value, confident, score)
    }

    /** Agrupa los candidatos por fila (de arriba hacia abajo) y se queda con el más grande de cada fila. */
    private fun rowsTopToBottom(cands: List<Cand>): List<Cand> {
        val rows = mutableListOf<MutableList<Cand>>()
        for (c in cands.sortedBy { it.box.cy }) {
            val row = rows.lastOrNull()
            val sameRow = row != null && row.any { other ->
                val overlap = min(other.box.bottom, c.box.bottom) - max(other.box.top, c.box.top)
                overlap > 0.5f * min(other.box.height, c.box.height)
            }
            if (sameRow) row!!.add(c) else rows.add(mutableListOf(c))
        }
        return rows.map { r -> r.maxWith(compareBy<Cand>({ it.box.height }, { it.digits })) }
    }

    /** Junta fragmentos de una misma fila que están pegados (p. ej. "1" + "28" → "128"). */
    private fun mergeRows(pieces: List<Piece>): List<Piece> {
        val groups = mutableListOf<MutableList<Piece>>()
        for (p in pieces.sortedBy { it.box.left }) {
            val g = groups.firstOrNull { grp -> belongsAfter(grp.last().box, p.box) }
            if (g != null) g.add(p) else groups.add(mutableListOf(p))
        }
        return groups.map { g ->
            if (g.size == 1) g[0]
            else Piece(
                digits = g.joinToString("") { it.digits },
                realDigits = g.sumOf { it.realDigits },
                box = OcrToken(
                    g.joinToString("") { it.digits },
                    g.minOf { it.box.left }, g.minOf { it.box.top },
                    g.maxOf { it.box.right }, g.maxOf { it.box.bottom },
                ),
            )
        }
    }

    private fun belongsAfter(a: OcrToken, b: OcrToken): Boolean {
        val h = max(a.height, b.height)
        if (h <= 0f) return false
        val sameRow = abs(a.cy - b.cy) < 0.45f * h && min(a.height, b.height) / h > 0.55f
        val gap = b.left - a.right
        return sameRow && b.cx > a.cx && gap < 0.8f * h
    }

    /**
     * Une el resultado del lector de 7 segmentos ([seg], preferido) con el de ML Kit ([ml]).
     * Si coinciden, la lectura se considera segura.
     */
    fun combine(seg: ParsedReading, ml: ParsedReading): ParsedReading {
        if (seg.hasPressure && ml.hasPressure) {
            if (seg.sys == ml.sys && seg.dia == ml.dia) {
                return seg.copy(pulse = seg.pulse ?: ml.pulse, confident = true).withBoxes(seg.boxes.ifEmpty { ml.boxes })
            }
            return when {
                ml.confident && !seg.confident -> ml
                else -> seg
            }
        }
        if (seg.hasPressure) return seg
        if (ml.hasPressure) return ml
        return if (seg.sys != null) seg else ml
    }

    /** Elige el resultado más votado entre varias lecturas de la misma imagen. */
    fun pickBest(results: List<ParsedReading>): ParsedReading? {
        val withPressure = results.filter { it.hasPressure }
        if (withPressure.isEmpty()) return results.firstOrNull { it.sys != null || it.dia != null }
        val groups = withPressure.groupBy { it.sys to it.dia }
        val bestGroup = groups.values.maxWith(
            compareBy<List<ParsedReading>>(
                { g -> g.count { it.confident } },
                { g -> g.size },
                { g -> g.count { it.pulse != null } },
            ),
        )
        val pulse = bestGroup.mapNotNull { it.pulse }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        return bestGroup.first().copy(pulse = pulse, confident = bestGroup.any { it.confident })
            .withBoxes(bestGroup.first().boxes)
    }
}
