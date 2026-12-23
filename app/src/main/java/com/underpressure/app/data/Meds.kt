package com.underpressure.app.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import kotlin.math.roundToInt

data class Medication(
    val id: Long = 0,
    val name: String,
    val dose: String = "",
    val times: List<LocalTime>,
    val remind: Boolean = true,
    val active: Boolean = true,
    val notes: String = "",
    val createdOn: LocalDate = LocalDate.now(),
) {
    val label: String get() = if (dose.isBlank()) name else "$name $dose"
    val timesLabel: String get() = times.sorted().joinToString(" · ") { it.toString() }
}

enum class DoseStatus { TAKEN, SKIPPED }

data class DoseLog(
    val id: Long = 0,
    val medId: Long,
    val date: LocalDate,
    val time: LocalTime,
    val status: DoseStatus,
    val loggedAt: Long,
)

/** Una toma programada (de un medicamento, un día, a una hora) y lo que se registró. */
data class Dose(val med: Medication, val date: LocalDate, val time: LocalTime, val log: DoseLog?) {
    val taken: Boolean get() = log?.status == DoseStatus.TAKEN
    val skipped: Boolean get() = log?.status == DoseStatus.SKIPPED
}

data class MedStats(val med: Medication, val scheduled: Int, val taken: Int) {
    val percent: Int get() = if (scheduled == 0) 0 else (taken * 100.0 / scheduled).roundToInt()
}

enum class DayMark { ALL, PARTIAL, NONE, PENDING, NOT_APPLICABLE }

/** Cálculos de cumplimiento (sin Android, para poder probarlos). */
object Adherence {

    fun dosesFor(meds: List<Medication>, logs: List<DoseLog>, date: LocalDate): List<Dose> =
        meds.filter { it.active && !date.isBefore(it.createdOn) }
            .flatMap { m ->
                m.times.distinct().sorted().map { t ->
                    Dose(m, date, t, logs.firstOrNull { it.medId == m.id && it.date == date && it.time == t })
                }
            }
            .sortedWith(compareBy({ it.time }, { it.med.name }))

    /** Tomas que ya deberían haberse hecho (hasta [now]) dentro de un mes. */
    fun monthStats(meds: List<Medication>, logs: List<DoseLog>, month: YearMonth, now: LocalDateTime = LocalDateTime.now()): List<MedStats> =
        meds.filter { it.active }.map { m ->
            var scheduled = 0
            var taken = 0
            var d = maxOf(month.atDay(1), m.createdOn)
            val end = minOf(month.atEndOfMonth(), now.toLocalDate())
            while (!d.isAfter(end)) {
                for (t in m.times.distinct()) {
                    if (d == now.toLocalDate() && t.isAfter(now.toLocalTime())) continue
                    scheduled++
                    if (logs.any { it.medId == m.id && it.date == d && it.time == t && it.status == DoseStatus.TAKEN }) taken++
                }
                d = d.plusDays(1)
            }
            MedStats(m, scheduled, taken)
        }.filter { it.scheduled > 0 }

    /** Marca de un día para un medicamento (para la tira de puntitos y la grilla del PDF). */
    fun dayMark(med: Medication, logs: List<DoseLog>, date: LocalDate, now: LocalDateTime = LocalDateTime.now()): DayMark {
        if (date.isBefore(med.createdOn) || date.isAfter(now.toLocalDate()) || !med.active) return DayMark.NOT_APPLICABLE
        val times = med.times.distinct()
        if (times.isEmpty()) return DayMark.NOT_APPLICABLE
        val taken = times.count { t -> logs.any { it.medId == med.id && it.date == date && it.time == t && it.status == DoseStatus.TAKEN } }
        val due = if (date == now.toLocalDate()) times.count { !it.isAfter(now.toLocalTime()) } else times.size
        return when {
            taken >= times.size -> DayMark.ALL
            date == now.toLocalDate() && taken >= due -> DayMark.PENDING
            taken > 0 -> DayMark.PARTIAL
            else -> DayMark.NONE
        }
    }

    /** Días seguidos (hasta hoy o ayer) con todas las dosis tomadas de todos los remedios activos. */
    fun fullDaysStreak(meds: List<Medication>, logs: List<DoseLog>, today: LocalDate = LocalDate.now()): Int {
        val active = meds.filter { it.active && it.times.isNotEmpty() }
        if (active.isEmpty()) return 0
        fun full(d: LocalDate) = active.filter { !d.isBefore(it.createdOn) }.let { list ->
            list.isNotEmpty() && list.all { m ->
                m.times.distinct().all { t -> logs.any { it.medId == m.id && it.date == d && it.time == t && it.status == DoseStatus.TAKEN } }
            }
        }
        var d = if (full(today)) today else today.minusDays(1)
        var n = 0
        while (full(d)) {
            n++
            d = d.minusDays(1)
        }
        return n
    }
}
