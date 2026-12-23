package com.underpressure.app

import com.underpressure.app.data.Adherence
import com.underpressure.app.data.BpCategory
import com.underpressure.app.data.BpExplain
import com.underpressure.app.data.DayMark
import com.underpressure.app.data.DoseLog
import com.underpressure.app.data.DoseStatus
import com.underpressure.app.data.Medication
import com.underpressure.app.data.Narrative
import com.underpressure.app.data.Reading
import com.underpressure.app.data.Slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

class ReportLogicTest {
    private val dec = YearMonth.of(2026, 12)
    private val nov = YearMonth.of(2026, 11)

    private fun r(day: LocalDate, hour: Int, sys: Int, dia: Int, pulse: Int? = 70) = Reading(
        timestamp = day.atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
        sys = sys, dia = dia, pulse = pulse, slot = Slot.forHour(hour),
    )

    @Test fun explanations() {
        assertTrue(BpExplain.summary(BpCategory.STAGE1).startsWith("Hipertensión nivel 1"))
        assertTrue(BpExplain.summary(BpCategory.BORDERLINE).startsWith("Presión limítrofe"))
        assertEquals("En esta toma la define la mínima (86).", BpExplain.driver(118, 86))
        assertEquals("En esta toma la define la máxima (136).", BpExplain.driver(136, 78))
        assertTrue(BpExplain.driver(150, 82)!!.contains("sistólica aislada"))
        assertEquals("En esta toma las dos cifras (134 y 84) caen en esta categoría.", BpExplain.driver(134, 84))
        assertNull(BpExplain.driver(125, 78))
    }

    @Test fun narrativeMentionsProgress() {
        val list = (1..14).flatMap { d ->
            val day = dec.atDay(d)
            val k = if (d <= 7) 0 else -8
            listOf(r(day, 8, 132 + k, 84 + k / 2), r(day, 21, 136 + k, 86 + k / 2))
        }
        val prev = listOf(r(nov.atDay(10), 8, 140, 90), r(nov.atDay(11), 21, 142, 92))
        val lines = Narrative.summary(dec, list, prev, today = LocalDate.of(2026, 12, 16))
        val text = lines.joinToString("\n")
        assertTrue(text, text.contains("Registraste 28 tomas en 14 de los 16 días transcurridos (14 de mañana y 14 de noche)"))
        assertTrue(text, text.contains("Frente a noviembre"))
        assertTrue(text, text.contains("por debajo de 135/85"))
        assertTrue(text, text.contains("la máxima bajó"))
        assertTrue(text, text.contains("Mañana") && text.contains("noche"))
        val weeks = Narrative.weeks(dec, list)
        assertEquals(5, weeks.size)
        assertEquals(134, weeks[0].avg!!.sys)
        assertNull(weeks[3].avg)
    }

    @Test fun adherenceCounts() {
        val med = Medication(id = 1, name = "Losartán", dose = "50 mg", times = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)), createdOn = LocalDate.of(2026, 12, 10))
        val logs = listOf(
            DoseLog(1, 1, LocalDate.of(2026, 12, 10), LocalTime.of(8, 0), DoseStatus.TAKEN, 0),
            DoseLog(2, 1, LocalDate.of(2026, 12, 10), LocalTime.of(20, 0), DoseStatus.TAKEN, 0),
            DoseLog(3, 1, LocalDate.of(2026, 12, 11), LocalTime.of(8, 0), DoseStatus.TAKEN, 0),
        )
        val now = LocalDateTime.of(2026, 12, 12, 12, 0)
        val s = Adherence.monthStats(listOf(med), logs, dec, now).single()
        assertEquals(5, s.scheduled) // 10 (2) + 11 (2) + 12 (solo la de las 8)
        assertEquals(3, s.taken)
        assertEquals(60, s.percent)
        assertEquals(DayMark.ALL, Adherence.dayMark(med, logs, LocalDate.of(2026, 12, 10), now))
        assertEquals(DayMark.PARTIAL, Adherence.dayMark(med, logs, LocalDate.of(2026, 12, 11), now))
        assertEquals(DayMark.NONE, Adherence.dayMark(med, logs, LocalDate.of(2026, 12, 12), now))
        assertEquals(DayMark.NOT_APPLICABLE, Adherence.dayMark(med, logs, LocalDate.of(2026, 12, 9), now))
        assertEquals(1, Adherence.fullDaysStreak(listOf(med), logs, LocalDate.of(2026, 12, 11)))
        val today = Adherence.dosesFor(listOf(med), logs, LocalDate.of(2026, 12, 11))
        assertEquals(listOf(true, false), today.map { it.taken })
    }
}
