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

data class ParsedReading(
    val sys: Int?,
    val dia: Int?,
    val pulse: Int?,
    /** true cuando los números pasan todas las comprobaciones sin correcciones. */
    val confident: Boolean,
) {
    val hasPressure: Boolean get() = sys != null && dia != null

    companion object {
        val EMPTY = ParsedReading(null, null, null, false)
    }
}

/**
 * Interpreta lo que ve la cámara en la pantalla de un tensiómetro Omron (HEM-7120 y similares):
 * sistólica arriba (dígitos grandes), diastólica en el medio (dígitos grandes) y pulso abajo (más chico).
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
            val value = p.digits.toIntOrNull() ?: return@mapNotNull null
            if (p.realDigits >= 1 && p.digits.length in 2..3 && value in 20..300) Cand(value, p.digits.length, p.box) else null
        }
        if (cands.isEmpty()) return ParsedReading.EMPTY

        val maxH = cands.maxOf { it.box.height }
        val big = cands.filter { it.box.height >= 0.7f * maxH }

        var sysC: Cand? = null
        var diaC: Cand? = null
        if (big.size >= 2) {
            var best = Float.NEGATIVE_INFINITY
            for (a in big) for (b in big) {
                if (a === b || b.box.cy <= a.box.cy) continue
                val h = max(a.box.height, b.box.height)
                val heightSim = min(a.box.height, b.box.height) / h
                val overlap = (min(a.box.right, b.box.right) - max(a.box.left, b.box.left)) /
                    min(a.box.width, b.box.width).coerceAtLeast(1f)
                if (overlap < 0.2f) continue
                val gap = (b.box.top - a.box.bottom) / h
                val score = heightSim + overlap.coerceAtMost(1f) - abs(gap - 0.3f) * 0.3f
                if (score > best) {
                    best = score; sysC = a; diaC = b
                }
            }
            if (sysC == null) {
                val two = big.sortedByDescending { it.box.height }.take(2).sortedBy { it.box.cy }
                sysC = two[0]; diaC = two[1]
            }
        } else {
            val s = big.first()
            sysC = s
            diaC = cands.filter { it !== s && it.box.cy > s.box.cy && it.box.height >= 0.5f * maxH }
                .minByOrNull { it.box.cy - s.box.cy }
        }

        val pulseC = diaC?.let { d ->
            cands.filter { it !== sysC && it !== d && it.box.cy > d.box.cy && it.value in 30..220 }
                .minByOrNull { it.box.cy }
        }

        var sys = sysC?.value
        val dia = diaC?.value
        val pulse = pulseC?.value
        var confident = true

        // El "1" inicial de los displays de 7 segmentos a veces no se lee (128 → 28).
        if (sys != null && dia != null && sys <= dia && sysC!!.digits == 2 && sys + 100 > dia && sys + 100 <= 300) {
            sys += 100
            confident = false
        }

        val valid = sys != null && dia != null && sys in 60..300 && dia in 30..200 && sys > dia
        if (!valid) confident = false
        return ParsedReading(sys, dia, pulse, confident)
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
    }
}
