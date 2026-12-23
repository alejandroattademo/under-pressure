package com.underpressure.app.data

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt

/** Promedio de una semana del mes (días 1–7, 8–14, …). */
data class WeekAvg(val label: String, val fromDay: Int, val toDay: Int, val avg: Avg?)

/** Resumen escrito del progreso del mes, para la app y el PDF. */
object Narrative {

    fun weeks(month: YearMonth, readings: List<Reading>): List<WeekAvg> {
        val last = month.lengthOfMonth()
        return (1..last step 7).map { from ->
            val to = minOf(from + 6, last)
            val inWeek = readings.filter { it.month == month && it.date.dayOfMonth in from..to }
            WeekAvg("$from–$to", from, to, average(inWeek))
        }
    }

    fun average(list: List<Reading>): Avg? =
        if (list.isEmpty()) null
        else Avg(list.map { it.sys }.average().roundToInt(), list.map { it.dia }.average().roundToInt(), list.size)

    private fun change(now: Int, before: Int): String {
        val d = now - before
        return when {
            abs(d) <= 2 -> "se mantuvo"
            d < 0 -> "bajó ${-d} mmHg"
            else -> "subió $d mmHg"
        }
    }

    /**
     * Frases del resumen. [prev] son las tomas del mes anterior (puede estar vacío),
     * [meds] el cumplimiento de los remedios del mes.
     */
    fun summary(
        month: YearMonth,
        readings: List<Reading>,
        prev: List<Reading>,
        meds: List<MedStats> = emptyList(),
        today: LocalDate = LocalDate.now(),
        weights: List<WeightEntry> = emptyList(),
        prevWeights: List<WeightEntry> = emptyList(),
        heightCm: Int = 0,
    ): List<String> {
        val list = readings.filter { it.month == month }.sortedBy { it.timestamp }
        val out = mutableListOf<String>()
        if (list.isEmpty()) {
            out += "No hay tomas de presión registradas en ${monthName(month)}."
            meds.forEach { out += medLine(it) }
            out += WeightNarrative.lines(month, weights, prevWeights, heightCm)
            return out
        }
        val stats = MonthStats.of(list)
        val elapsed = if (month == YearMonth.from(today)) today.dayOfMonth else month.lengthOfMonth()
        val nMorning = list.count { it.slot == Slot.MORNING }
        val nNight = list.size - nMorning
        val daysText = if (month == YearMonth.from(today)) "${stats.days} de los $elapsed días transcurridos" else "${stats.days} de $elapsed días"
        out += "Registraste ${list.size} ${if (list.size == 1) "toma" else "tomas"} en $daysText " +
            "($nMorning de mañana y $nNight de noche)."

        val all = stats.all!!
        out += "Promedio del mes: $all mmHg, en la categoría “${BpCategory.of(all.sys, all.dia).label}”."
        out += if (HomeThreshold.isElevated(all.sys, all.dia)) {
            "Ese promedio llega a ${HomeThreshold.LABEL} o lo supera: para mediciones en casa, el consenso argentino lo considera elevado. Conviene mostrárselo a tu médico."
        } else {
            "Está por debajo de ${HomeThreshold.LABEL}, el umbral del consenso argentino para la presión medida en casa."
        } + if (stats.days < 3) " Con menos de 3 días de tomas el promedio todavía es poco representativo." else ""

        average(prev)?.let { p ->
            val prevMonth = month.minusMonths(1)
            out += "Frente a ${monthName(prevMonth)} ($p), la máxima ${change(all.sys, p.sys)} y la mínima ${change(all.dia, p.dia)}."
        }

        val first = average(list.filter { it.date.dayOfMonth <= 15 })
        val second = average(list.filter { it.date.dayOfMonth > 15 })
        if (first != null && second != null && first.count >= 2 && second.count >= 2) {
            val trend = when {
                second.sys - first.sys <= -3 -> "Vas mejorando"
                second.sys - first.sys >= 3 -> "Ojo, viene subiendo"
                else -> "Viene estable"
            }
            out += "$trend: primera quincena $first, segunda quincena $second (la máxima ${change(second.sys, first.sys)})."
        }

        val m = stats.morning
        val n = stats.night
        if (m != null && n != null) {
            val diff = n.sys - m.sys
            val how = when {
                diff >= 5 -> "las noches fueron más altas"
                diff <= -5 -> "las mañanas fueron más altas"
                else -> "valores parecidos en los dos horarios"
            }
            out += "Mañana $m y noche $n: $how."
        }

        val hi = stats.highest!!
        val lo = stats.lowest!!
        out += "${stats.percent(BpCategory.NORMAL)} % de las tomas en rango normal. " +
            "Más alta: ${hi.sys}/${hi.dia} (${dayMonth(hi.date)}, ${hi.slot.label.lowercase()}); " +
            "más baja: ${lo.sys}/${lo.dia} (${dayMonth(lo.date)}, ${lo.slot.label.lowercase()})."

        stats.pulse?.let { out += "Pulso promedio: $it latidos por minuto." }
        meds.forEach { out += medLine(it) }
        out += WeightNarrative.lines(month, weights, prevWeights, heightCm)
        return out
    }

    private fun medLine(s: MedStats): String =
        "${s.med.label}: ${s.taken} de ${s.scheduled} tomas registradas (${s.percent} %)."

    /** Texto plano para compartir (WhatsApp, mail, etc.). */
    fun shareText(month: YearMonth, lines: List<String>, name: String): String = buildString {
        append("Presión arterial · ${monthTitle(month)}")
        if (name.isNotBlank()) append(" · ${name.trim()}")
        append("\n\n")
        lines.forEach { append("• ").append(it).append('\n') }
        append("\nGenerado con Under Pressure.")
    }
}
