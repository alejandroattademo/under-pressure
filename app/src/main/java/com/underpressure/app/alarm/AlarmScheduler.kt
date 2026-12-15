package com.underpressure.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.underpressure.app.MainActivity
import com.underpressure.app.data.Prefs
import com.underpressure.app.data.Slot
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZonedDateTime

object AlarmScheduler {
    const val ACTION_ALARM = "com.underpressure.app.action.ALARM"
    const val ACTION_SNOOZE = "com.underpressure.app.action.SNOOZE"
    const val ACTION_DISMISS = "com.underpressure.app.action.DISMISS"
    const val ACTION_MONTHLY = "com.underpressure.app.action.MONTHLY"
    const val EXTRA_SLOT = "slot"
    const val EXTRA_TEST = "test"

    private fun dailyCode(slot: Slot) = 100 + slot.ordinal
    private fun snoozeCode(slot: Slot) = 200 + slot.ordinal
    private const val MONTHLY_CODE = 300

    fun scheduleAll(ctx: Context) {
        Slot.entries.forEach { scheduleSlot(ctx, it) }
        scheduleMonthly(ctx)
    }

    private fun alarmIntent(ctx: Context, slot: Slot, code: Int, test: Boolean = false): PendingIntent {
        val i = Intent(ctx, AlarmReceiver::class.java)
            .setAction(ACTION_ALARM)
            .putExtra(EXTRA_SLOT, slot.name)
            .putExtra(EXTRA_TEST, test)
        return PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun scheduleSlot(ctx: Context, slot: Slot, fromLater: Boolean = false) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = alarmIntent(ctx, slot, dailyCode(slot))
        am.cancel(pi)
        val setting = Prefs(ctx).alarm(slot)
        if (!setting.enabled) return
        val base = if (fromLater) ZonedDateTime.now().plusMinutes(1) else ZonedDateTime.now()
        setExact(ctx, am, nextTrigger(setting.time, base), pi)
    }

    fun nextTrigger(time: LocalTime, now: ZonedDateTime = ZonedDateTime.now()): Long {
        var t = now.withHour(time.hour).withMinute(time.minute).withSecond(0).withNano(0)
        if (!t.isAfter(now)) t = t.plusDays(1)
        return t.toInstant().toEpochMilli()
    }

    fun nextTriggerFor(ctx: Context, slot: Slot): Long? {
        val s = Prefs(ctx).alarm(slot)
        return if (s.enabled) nextTrigger(s.time) else null
    }

    /** Vuelve a sonar dentro de [delayMillis] (posponer o probar). */
    fun scheduleOneShot(ctx: Context, slot: Slot, delayMillis: Long, test: Boolean = false) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        setExact(ctx, am, System.currentTimeMillis() + delayMillis, alarmIntent(ctx, slot, snoozeCode(slot), test))
    }

    fun snooze(ctx: Context, slot: Slot) {
        scheduleOneShot(ctx, slot, Prefs(ctx).snoozeMinutes * 60_000L)
    }

    fun canScheduleExact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun setExact(ctx: Context, am: AlarmManager, at: Long, pi: PendingIntent) {
        if (canScheduleExact(ctx)) {
            val show = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun scheduleMonthly(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = PendingIntent.getBroadcast(
            ctx, MONTHLY_CODE,
            Intent(ctx, AlarmReceiver::class.java).setAction(ACTION_MONTHLY),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        am.cancel(pi)
        if (!Prefs(ctx).monthlyReminder) return
        val now = ZonedDateTime.now()
        var t = YearMonth.from(now).atDay(1).atTime(10, 0).atZone(now.zone)
        if (!t.isAfter(now)) t = YearMonth.from(now).plusMonths(1).atDay(1).atTime(10, 0).atZone(now.zone)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.toInstant().toEpochMilli(), pi)
    }
}
