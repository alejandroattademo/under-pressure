package com.underpressure.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class WeightEntry(
    val id: Long = 0,
    val timestamp: Long,
    val kg: Double,
    val note: String = "",
) {
    val dateTime: LocalDateTime
        get() = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDateTime()
    val date: LocalDate get() = dateTime.toLocalDate()
    val month: YearMonth get() = YearMonth.from(dateTime)
}

/** "71,5" con coma decimal, como se escribe en Argentina. */
fun kgText(kg: Double): String = String.format(ES, "%.1f", kg)

/** Diferencia con signo: "−0,8 kg", "+1,2 kg", "sin cambios". */
fun kgDelta(d: Double): String = when {
    abs(d) < 0.05 -> "sin cambios"
    d < 0 -> "−${kgText(-d)} kg"
    else -> "+${kgText(d)} kg"
}

/** Lee "71,5", "71.5" o "71" → 71.5 (null si no es un número válido). */
fun parseKg(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()

data class WeightStats(
    val count: Int,
    val avg: Double,
    val min: WeightEntry,
    val max: WeightEntry,
    val first: WeightEntry,
    val last: WeightEntry,
) {
    val change: Double get() = last.kg - first.kg

    companion object {
        fun of(list: List<WeightEntry>): WeightStats? {
            if (list.isEmpty()) return null
            val sorted = list.sortedBy { it.timestamp }
            return WeightStats(
                count = sorted.size,
                avg = sorted.map { it.kg }.average(),
                min = sorted.minBy { it.kg },
                max = sorted.maxBy { it.kg },
                first = sorted.first(),
                last = sorted.last(),
            )
        }
    }
}

/** Índice de masa corporal (OMS). */
object Bmi {
    fun of(kg: Double, heightCm: Int): Double? {
        if (heightCm !in 100..230 || kg <= 0) return null
        val m = heightCm / 100.0
        return kg / (m * m)
    }

    fun category(bmi: Double): String = when {
        bmi < 18.5 -> "bajo peso"
        bmi < 25.0 -> "peso normal"
        bmi < 30.0 -> "sobrepeso"
        else -> "obesidad"
    }

    fun text(bmi: Double): String = String.format(Locale.ROOT, "%.1f", bmi).replace('.', ',')
}

object WeightNarrative {
    /** Frases del peso para el resumen del mes. */
    fun lines(month: YearMonth, entries: List<WeightEntry>, prev: List<WeightEntry>, heightCm: Int): List<String> {
        val s = WeightStats.of(entries.filter { it.month == month }) ?: return emptyList()
        val out = mutableListOf<String>()
        if (s.count == 1) {
            out += "Peso: registraste ${kgText(s.last.kg)} kg (${dayMonth(s.last.date)})."
        } else {
            out += "Peso: ${s.count} registros, promedio ${kgText(s.avg)} kg. " +
                "Empezaste el mes en ${kgText(s.first.kg)} kg y el último fue ${kgText(s.last.kg)} kg (${kgDelta(s.change)})."
        }
        WeightStats.of(prev)?.let { p ->
            out += "Frente al promedio de ${monthName(month.minusMonths(1))} (${kgText(p.avg)} kg): ${kgDelta(s.avg - p.avg)}."
        }
        Bmi.of(s.last.kg, heightCm)?.let { b ->
            out += "IMC actual: ${Bmi.text(b)} (${Bmi.category(b)}, según la OMS)."
        }
        return out
    }
}

@Suppress("unused")
private fun roundTenth(v: Double) = (v * 10).roundToInt() / 10.0
