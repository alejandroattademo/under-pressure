package com.underpressure.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.underpressure.app.data.Prefs
import com.underpressure.app.data.Repo
import com.underpressure.app.data.Slot

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val slot = Slot.fromKey(intent.getStringExtra(AlarmScheduler.EXTRA_SLOT))
        when (intent.action) {
            AlarmScheduler.ACTION_ALARM -> {
                val test = intent.getBooleanExtra(AlarmScheduler.EXTRA_TEST, false)
                val skip = !test && Prefs(ctx).skipIfMeasured && Repo.measuredToday(ctx, slot)
                if (!skip) Notifications.showAlarm(ctx, slot)
                if (!test) AlarmScheduler.scheduleSlot(ctx, slot, fromLater = true)
            }
            AlarmScheduler.ACTION_SNOOZE -> {
                Notifications.cancelAlarm(ctx, slot)
                AlarmScheduler.snooze(ctx, slot)
                Toast.makeText(ctx, "Te aviso de nuevo en ${Prefs(ctx).snoozeMinutes} min", Toast.LENGTH_SHORT).show()
            }
            AlarmScheduler.ACTION_DISMISS -> Notifications.cancelAlarm(ctx, slot)
            AlarmScheduler.ACTION_MONTHLY -> {
                Notifications.showMonthly(ctx)
                AlarmScheduler.scheduleMonthly(ctx)
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        AlarmScheduler.scheduleAll(ctx)
        MedScheduler.scheduleAll(ctx)
    }
}
