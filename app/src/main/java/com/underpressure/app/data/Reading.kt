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

/** Categorías de referencia de la AHA (2017). Colores en ARGB. */
enum class BpCategory(val label: String, val shortLabel: String, val argb: Long) {
    NORMAL("Normal", "Normal", 0xFF2E7D32),
    ELEVATED("Elevada", "Elevada", 0xFFF9A825),
    STAGE1("HTA grado 1", "HTA 1", 0xFFEF6C00),
    STAGE2("HTA grado 2", "HTA 2", 0xFFD32F2F),
    CRISIS("Crisis hipertensiva", "Crisis", 0xFF7F0000);

    companion object {
        fun of(sys: Int, dia: Int): BpCategory = when {
            sys > 180 || dia > 120 -> CRISIS
            sys >= 140 || dia >= 90 -> STAGE2
            sys >= 130 || dia >= 80 -> STAGE1
            sys >= 120 -> ELEVATED
            else -> NORMAL
        }
    }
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
