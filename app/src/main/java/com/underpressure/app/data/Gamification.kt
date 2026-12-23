package com.underpressure.app.data

import java.time.LocalDate

data class Achievement(
    val emoji: String,
    val title: String,
    val description: String,
    val unlocked: Boolean,
    val progress: String = "",
)

object Gamification {

    /** Días seguidos con al menos una toma, terminando hoy (o ayer, si hoy todavía no mediste). */
    fun currentStreak(readings: List<Reading>, today: LocalDate = LocalDate.now()): Int {
        val days = readings.map { it.date }.toSet()
        var d = if (today in days) today else today.minusDays(1)
        var n = 0
        while (d in days) {
            n++
            d = d.minusDays(1)
        }
        return n
    }

    fun longestStreak(readings: List<Reading>): Int = longestRun(readings.map { it.date }.toSet())

    /** Racha más larga de días con toma de mañana Y de noche. */
    fun longestFullDays(readings: List<Reading>): Int {
        val full = readings.groupBy { it.date }
            .filterValues { list -> list.any { it.slot == Slot.MORNING } && list.any { it.slot == Slot.NIGHT } }
            .keys
        return longestRun(full)
    }

    private fun longestRun(days: Set<LocalDate>): Int {
        var best = 0
        for (d in days) {
            if (d.minusDays(1) in days) continue
            var n = 0
            var x = d
            while (x in days) {
                n++
                x = x.plusDays(1)
            }
            best = maxOf(best, n)
        }
        return best
    }

    fun achievements(readings: List<Reading>): List<Achievement> {
        val count = readings.size
        val longest = longestStreak(readings)
        val fullRun = longestFullDays(readings)
        val doubleDay = longestFullDays(readings) >= 1
        val nightOwl = readings.count { it.slot == Slot.NIGHT }
        val earlyBird = readings.count { it.slot == Slot.MORNING }
        return listOf(
            Achievement("🩺", "Primera toma", "Registra tu primera medición", count >= 1, "$count/1"),
            Achievement("🌗", "Doblete", "Mide mañana y noche el mismo día", doubleDay),
            Achievement("🔥", "Racha de 3", "Mide 3 días seguidos", longest >= 3, "${minOf(longest, 3)}/3"),
            Achievement("☀️", "Madrugador", "10 tomas de mañana", earlyBird >= 10, "${minOf(earlyBird, 10)}/10"),
            Achievement("🌙", "Búho", "10 tomas de noche", nightOwl >= 10, "${minOf(nightOwl, 10)}/10"),
            Achievement("💯", "Semana perfecta", "7 días seguidos con mañana y noche", fullRun >= 7, "${minOf(fullRun, 7)}/7"),
            Achievement("⭐", "Medio centenar", "50 tomas registradas", count >= 50, "${minOf(count, 50)}/50"),
            Achievement("🏆", "Mes de hierro", "30 días seguidos midiendo", longest >= 30, "${minOf(longest, 30)}/30"),
        )
    }

    private val cheers = listOf(
        "¡Tu corazón te lo agradece!",
        "¡Un registro más, crack!",
        "Constancia nivel experto 💪",
        "¡Así se hace!",
        "Dato guardado, misión cumplida ✅",
        "¡Bien ahí! Tu yo del futuro aplaude.",
        "¡Otra más para la colección!",
    )

    fun cheer(seed: Long): String = cheers[(seed % cheers.size).toInt().let { if (it < 0) -it else it }]

    /** Emoji de corazón según la categoría (para la interfaz, no para el PDF). */
    fun heart(cat: BpCategory): String = when (cat) {
        BpCategory.NORMAL -> "💚"
        BpCategory.BORDERLINE -> "💛"
        BpCategory.STAGE1 -> "🧡"
        BpCategory.STAGE2 -> "❤️"
        BpCategory.SEVERE -> "🚨"
    }
}
