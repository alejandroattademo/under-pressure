package com.underpressure.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.roundToInt

enum class Slot(val label: String, val longLabel: String) {
    MORNING("Mañana", "Medición de la mañana"),
    NIGHT("Noche", "Medición de la noche");

    companion object {
        fun fromKey(key: String?): Slot = entries.firstOrNull { it.name == key } ?: MORNING
        fun forHour(hour: Int): Slot = if (hour in 4..14) MORNING else NIGHT
    }
}

data class Reading(
    val id: Long = 0,
    val timestamp: Long,
    val sys: Int,
    val dia: Int,
    val pulse: Int?,
    val slot: Slot,
    val note: String = "",
    val source: String = "manual",
) {
    val dateTime: LocalDateTime
        get() = Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDateTime()
    val date: LocalDate get() = dateTime.toLocalDate()
    val month: YearMonth get() = YearMonth.from(dateTime)
    val category: BpCategory get() = BpCategory.of(sys, dia)
}

/**
 * Categorías del Consenso Argentino de Hipertensión Arterial 2025 (SAHA, SAC, FAC), en mmHg.
 * La categoría la define el valor más alto de los dos (máxima o mínima).
 * "Muy alta" (≥180 o ≥110) no es una categoría del consenso (es parte del nivel 2): es un aviso de la app.
 */
enum class BpCategory(val label: String, val shortLabel: String, val argb: Long) {
    NORMAL("Normal", "Normal", 0xFF2E7D32),
    BORDERLINE("Limítrofe", "Limítrofe", 0xFFF9A825),
    STAGE1("HTA nivel 1", "HTA 1", 0xFFEF6C00),
    STAGE2("HTA nivel 2", "HTA 2", 0xFFD32F2F),
    SEVERE("Muy alta", "Muy alta", 0xFF7F0000);

    companion object {
        fun of(sys: Int, dia: Int): BpCategory = when {
            sys >= 180 || dia >= 110 -> SEVERE
            sys >= 160 || dia >= 100 -> STAGE2
            sys >= 140 || dia >= 90 -> STAGE1
            sys >= 130 || dia >= 80 -> BORDERLINE
            else -> NORMAL
        }
    }
}

/** Umbral del consenso argentino para el promedio de las mediciones hechas en casa (MDPA). */
object HomeThreshold {
    const val SYS = 135
    const val DIA = 85
    fun isElevated(sys: Int, dia: Int) = sys >= SYS || dia >= DIA
    const val LABEL = "135/85"
}

data class Avg(val sys: Int, val dia: Int, val count: Int) {
    override fun toString() = "$sys/$dia"
}

data class MonthStats(
    val count: Int,
    val days: Int,
    val all: Avg?,
    val morning: Avg?,
    val night: Avg?,
    val pulse: Int?,
    val highest: Reading?,
    val lowest: Reading?,
    val categories: Map<BpCategory, Int>,
) {
    fun percent(cat: BpCategory): Int =
        if (count == 0) 0 else ((categories[cat] ?: 0) * 100.0 / count).roundToInt()

    companion object {
        fun of(list: List<Reading>): MonthStats {
            fun avg(items: List<Reading>): Avg? =
                if (items.isEmpty()) null
                else Avg(items.map { it.sys }.average().roundToInt(), items.map { it.dia }.average().roundToInt(), items.size)

            val pulses = list.mapNotNull { it.pulse }
            return MonthStats(
                count = list.size,
                days = list.map { it.date }.distinct().size,
                all = avg(list),
                morning = avg(list.filter { it.slot == Slot.MORNING }),
                night = avg(list.filter { it.slot == Slot.NIGHT }),
                pulse = if (pulses.isEmpty()) null else pulses.average().roundToInt(),
                highest = list.maxWithOrNull(compareBy<Reading>({ it.sys }, { it.dia })),
                lowest = list.minWithOrNull(compareBy<Reading>({ it.sys }, { it.dia })),
                categories = list.groupingBy { it.category }.eachCount(),
            )
        }
    }
}

/** Explicaciones breves de cada categoría (Consenso Argentino de Hipertensión Arterial 2025). */
object BpExplain {
    fun summary(cat: BpCategory): String = when (cat) {
        BpCategory.NORMAL ->
            "Menos de 130/80: presión normal según el consenso argentino. Sigue así."
        BpCategory.BORDERLINE ->
            "Presión limítrofe: máxima entre 130 y 139, o mínima entre 80 y 89. Todavía no es hipertensión, " +
                "pero conviene cuidar los hábitos (menos sal, más movimiento) y seguir controlándote."
        BpCategory.STAGE1 ->
            "Hipertensión nivel 1: máxima entre 140 y 159, o mínima entre 90 y 99. Una toma sola no es un diagnóstico: " +
                "en casa lo que cuenta es el promedio de varios días (se considera elevado desde 135/85). Si se repite, consúltalo con tu médico."
        BpCategory.STAGE2 ->
            "Hipertensión nivel 2: máxima de 160 o más, o mínima de 100 o más. Si se repite en varias tomas, " +
                "consulta pronto con tu médico."
        BpCategory.SEVERE ->
            "Valores muy altos: 180 o más de máxima, o 110 o más de mínima. Espera 5 minutos sentado y vuelve a medir. " +
                "Si sigue así, o si tienes dolor de pecho, falta de aire, dolor de cabeza fuerte, mareos o dificultad para hablar o ver, busca atención médica de inmediato."
    }

    /** Cuál de los dos valores define la categoría de esta toma. */
    fun driver(sys: Int, dia: Int): String? {
        val bySys = BpCategory.of(sys, 0)
        val byDia = BpCategory.of(0, dia)
        val cat = BpCategory.of(sys, dia)
        if (cat == BpCategory.NORMAL) return null
        return when {
            bySys.ordinal > byDia.ordinal && sys >= 140 && dia < 90 ->
                "En esta toma la define la máxima ($sys); solo la máxima está alta (el consenso lo llama hipertensión sistólica aislada)."
            bySys.ordinal > byDia.ordinal -> "En esta toma la define la máxima ($sys)."
            byDia.ordinal > bySys.ordinal -> "En esta toma la define la mínima ($dia)."
            else -> "En esta toma las dos cifras ($sys y $dia) caen en esta categoría."
        }
    }

    fun full(sys: Int, dia: Int): String {
        val cat = BpCategory.of(sys, dia)
        return listOfNotNull(summary(cat), driver(sys, dia)).joinToString(" ")
    }
}
