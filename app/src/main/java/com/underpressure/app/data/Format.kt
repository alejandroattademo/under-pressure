package com.underpressure.app.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

val ES: Locale = Locale.forLanguageTag("es-AR")

fun String.capFirst(): String = replaceFirstChar { if (it.isLowerCase()) it.titlecase(ES) else it.toString() }

fun monthTitle(m: YearMonth): String = m.format(DateTimeFormatter.ofPattern("LLLL yyyy", ES)).capFirst()
fun monthName(m: YearMonth): String = m.format(DateTimeFormatter.ofPattern("LLLL", ES))
fun shortDate(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("d MMM yyyy", ES))
fun dayMonth(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("d MMM", ES))
fun hhmm(t: LocalDateTime): String = t.format(DateTimeFormatter.ofPattern("HH:mm"))
