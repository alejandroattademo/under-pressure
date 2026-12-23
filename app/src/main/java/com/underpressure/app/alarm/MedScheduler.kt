package com.underpressure.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.underpressure.app.data.MedRepo
import com.underpressure.app.data.Medication
import com.underpressure.app.data.ReadingDb
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** Programa los avisos de cada remedio (uno por horario, todos los días). */
object MedScheduler {
    const val ACTION_DUE = "com.underpressure.app.action.MED_DUE"
    const val ACTION_REMIND = "com.underpressure.app.action.MED_REMIND"
    const val ACTION_TAKEN = "com.underpressure.app.action.MED_TAKEN"
    const val ACTION_SNOOZE = "com.underpressure.app.action.MED_SNOOZE"
    const val EXTRA_MED = "med_id"
    const val EXTRA_TIME = "time"
    const val EXTRA_DAY = "day"

    private const val KIND_DUE = 0
    private const val KIND_REMIND = 1
    const val FOLLOW_UP_MINUTES = 30L
    const val SNOOZE_MINUTES = 10L

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("med_schedule", Context.MODE_PRIVATE)

    private fun code(medId: Long, t: LocalTime, kind: Int): Int =
        (300_000L + medId * 3_000L + kind * 1_440L + t.hour * 60L + t.minute).toInt()

    fun intent(ctx: Context, action: String, medId: Long, t: LocalTime, day: LocalDate? = null): Intent =
        Intent(ctx, MedReceiver::class.java)
            .setAction(action)
            .putExtra(EXTRA_MED, medId)
            .putExtra(EXTRA_TIME, t.toString())
            .apply { if (day != null) putExtra(EXTRA_DAY, day.toString()) }

    private fun pending(ctx: Context, action: String, medId: Long, t: LocalTime, kind: Int, day: LocalDate? = null): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, code(medId, t, kind), intent(ctx, action, medId, t, day),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun scheduleAll(ctx: Context) {
        ReadingDb.get(ctx).meds().forEach { schedule(ctx, it) }
    }

    fun schedule(ctx: Context, m: Medication) {
        if (m.id == 0L) return
        cancelAlarms(ctx, m.id)
        if (!m.active || !m.remind) return
        val times = m.times.distinct()
        times.forEach { scheduleDue(ctx, m.id, it) }
        prefs(ctx).edit().putString("med_${m.id}", times.joinToString(",")).apply()
    }

    /** Próximo aviso de ese horario (hoy si todavía no pasó, si no mañana). */
    fun scheduleDue(ctx: Context, medId: Long, t: LocalTime) {
        val at = AlarmScheduler.nextTrigger(t, ZonedDateTime.now().plusSeconds(5))
        set(ctx, at, pending(ctx, ACTION_DUE, medId, t, KIND_DUE))
    }

    fun remindLater(ctx: Context, medId: Long, t: LocalTime, day: LocalDate, minutes: Long) {
        set(ctx, System.currentTimeMillis() + minutes * 60_000L, pending(ctx, ACTION_REMIND, medId, t, KIND_REMIND, day))
    }

    fun cancelRemind(ctx: Context, medId: Long, t: LocalTime) {
        ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx, ACTION_REMIND, medId, t, KIND_REMIND))
    }

    private fun cancelAlarms(ctx: Context, medId: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        previousTimes(ctx, medId).forEach { t ->
            am.cancel(pending(ctx, ACTION_DUE, medId, t, KIND_DUE))
            am.cancel(pending(ctx, ACTION_REMIND, medId, t, KIND_REMIND))
        }
        prefs(ctx).edit().remove("med_$medId").apply()
    }

    /** Al borrar un remedio: sin alarmas ni avisos pendientes. */
    fun cancel(ctx: Context, medId: Long) {
        val times = previousTimes(ctx, medId)
        cancelAlarms(ctx, medId)
        times.forEach { Notifications.cancelMed(ctx, medId, it) }
    }

    private fun previousTimes(ctx: Context, medId: Long): List<LocalTime> =
        (prefs(ctx).getString("med_$medId", "") ?: "")
            .split(',').filter { it.isNotBlank() }
            .mapNotNull { runCatching { LocalTime.parse(it) }.getOrNull() }

    private fun set(ctx: Context, at: Long, pi: PendingIntent) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (AlarmScheduler.canScheduleExact(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }
}

class MedReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val medId = intent.getLongExtra(MedScheduler.EXTRA_MED, -1L)
        val t = intent.getStringExtra(MedScheduler.EXTRA_TIME)?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: return
        val day = intent.getStringExtra(MedScheduler.EXTRA_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: LocalDate.now()
        val med = ReadingDb.get(ctx).med(medId)
        when (intent.action) {
            MedScheduler.ACTION_DUE -> {
                if (med == null || !med.active || !med.remind || t !in med.times) return
                MedScheduler.scheduleDue(ctx, medId, t)
                if (!MedRepo.isTaken(ctx, medId, day, t)) {
                    Notifications.showMed(ctx, med, t, day, followUp = false)
                    MedScheduler.remindLater(ctx, medId, t, day, MedScheduler.FOLLOW_UP_MINUTES)
                }
            }
            MedScheduler.ACTION_REMIND -> {
                if (med != null && med.active && !MedRepo.isTaken(ctx, medId, day, t)) {
                    Notifications.showMed(ctx, med, t, day, followUp = true)
                }
            }
            MedScheduler.ACTION_TAKEN -> {
                MedRepo.setTaken(ctx, medId, day, t, true)
                MedScheduler.cancelRemind(ctx, medId, t)
                Toast.makeText(ctx, "¡Anotado! 💊", Toast.LENGTH_SHORT).show()
            }
            MedScheduler.ACTION_SNOOZE -> {
                Notifications.cancelMed(ctx, medId, t)
                MedScheduler.cancelRemind(ctx, medId, t)
                MedScheduler.remindLater(ctx, medId, t, day, MedScheduler.SNOOZE_MINUTES)
                Toast.makeText(ctx, "Te aviso de nuevo en ${MedScheduler.SNOOZE_MINUTES} min", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
