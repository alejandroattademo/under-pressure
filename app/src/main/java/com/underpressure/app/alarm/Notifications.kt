package com.underpressure.app.alarm

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.underpressure.app.MainActivity
import com.underpressure.app.R
import com.underpressure.app.data.Prefs
import com.underpressure.app.data.Repo
import com.underpressure.app.data.Slot
import com.underpressure.app.data.monthTitle
import com.underpressure.app.data.Medication
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

object Notifications {
    const val CH_ALARM = "alarmas_medicion"
    const val CH_REPORT = "informes_mensuales"
    const val CH_MEDS = "recordatorios_remedios"
    private const val MONTHLY_ID = 20

    private fun alarmId(slot: Slot) = 10 + slot.ordinal

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val alarm = NotificationChannel(CH_ALARM, "Alarmas para medir la presión", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Suenan a la hora de cada medición (mañana y noche)."
            setSound(
                sound,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 600, 400, 600, 400, 600)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
        }
        val report = NotificationChannel(CH_REPORT, "Informe mensual", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Aviso del día 1 para guardar el PDF del mes anterior."
        }
        val meds = NotificationChannel(CH_MEDS, "Recordatorios de remedios", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Te avisa a la hora de cada remedio para que marques la toma."
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 300, 200, 300)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannels(listOf(alarm, report, meds))
    }

    fun canPost(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun canFullScreen(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    /** Abre la interfaz general (pestaña Registro), sin abrir la cámara. */
    fun openAppIntent(ctx: Context, slot: Slot): Intent =
        Intent(ctx, MainActivity::class.java)
            .setAction(MainActivity.ACTION_ALARM_OPEN)
            .putExtra(AlarmScheduler.EXTRA_SLOT, slot.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun showAlarm(ctx: Context, slot: Slot) {
        if (!canPost(ctx)) return
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(ctx, 400 + slot.ordinal, openAppIntent(ctx, slot), flags)
        val fullScreen = PendingIntent.getActivity(
            ctx, 410 + slot.ordinal,
            Intent(ctx, AlarmActivity::class.java)
                .putExtra(AlarmScheduler.EXTRA_SLOT, slot.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            flags,
        )
        val snooze = PendingIntent.getBroadcast(
            ctx, 420 + slot.ordinal,
            Intent(ctx, AlarmReceiver::class.java)
                .setAction(AlarmScheduler.ACTION_SNOOZE)
                .putExtra(AlarmScheduler.EXTRA_SLOT, slot.name),
            flags,
        )
        val minutes = Prefs(ctx).snoozeMinutes
        val builder = NotificationCompat.Builder(ctx, CH_ALARM)
            .setSmallIcon(R.drawable.ic_stat_heart)
            .setContentTitle("Hora de medir tu presión")
            .setContentText("${slot.longLabel} · toca para abrir Under Pressure")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "Abrir la app", open)
            .addAction(0, "Posponer $minutes min", snooze)
        if (canFullScreen(ctx)) builder.setFullScreenIntent(fullScreen, true)
        val n = builder.build()
        n.flags = n.flags or Notification.FLAG_INSISTENT
        ctx.getSystemService(NotificationManager::class.java).notify(alarmId(slot), n)
    }

    fun cancelAlarm(ctx: Context, slot: Slot) {
        ctx.getSystemService(NotificationManager::class.java).cancel(alarmId(slot))
    }

    private fun medNotifId(medId: Long, t: LocalTime): Int = (100_000L + medId * 1_440L + t.hour * 60L + t.minute).toInt()

    fun showMed(ctx: Context, med: Medication, t: LocalTime, day: LocalDate, followUp: Boolean) {
        if (!canPost(ctx)) return
        val id = medNotifId(med.id, t)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val taken = PendingIntent.getBroadcast(ctx, id, MedScheduler.intent(ctx, MedScheduler.ACTION_TAKEN, med.id, t, day), flags)
        val snooze = PendingIntent.getBroadcast(ctx, id, MedScheduler.intent(ctx, MedScheduler.ACTION_SNOOZE, med.id, t, day), flags)
        val open = PendingIntent.getActivity(
            ctx, id,
            Intent(ctx, MainActivity::class.java)
                .setAction(MainActivity.ACTION_MEDS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            flags,
        )
        val text = buildString {
            append(med.label).append(" · ").append(t.toString())
            if (med.notes.isNotBlank()) append(" · ").append(med.notes)
        }
        val n = NotificationCompat.Builder(ctx, CH_MEDS)
            .setSmallIcon(R.drawable.ic_stat_pill)
            .setContentTitle(if (followUp) "¿Ya tomaste ${med.name}?" else "💊 Hora de ${med.name}")
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "Ya la tomé", taken)
            .addAction(0, "En ${MedScheduler.SNOOZE_MINUTES} min", snooze)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(id, n)
    }

    fun cancelMed(ctx: Context, medId: Long, t: LocalTime) {
        ctx.getSystemService(NotificationManager::class.java).cancel(medNotifId(medId, t))
    }

    fun showMonthly(ctx: Context) {
        if (!canPost(ctx)) return
        val month = YearMonth.now().minusMonths(1)
        if (Repo.forMonth(ctx, month).isEmpty()) return
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        fun intent(action: String) = Intent(ctx, MainActivity::class.java)
            .setAction(action)
            .putExtra(MainActivity.EXTRA_MONTH, month.toString())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val open = PendingIntent.getActivity(ctx, 500, intent(MainActivity.ACTION_REPORT), flags)
        val upload = PendingIntent.getActivity(ctx, 501, intent(MainActivity.ACTION_UPLOAD), flags)
        val n = NotificationCompat.Builder(ctx, CH_REPORT)
            .setSmallIcon(R.drawable.ic_stat_heart)
            .setContentTitle("Tu informe de ${monthTitle(month).lowercase()} está listo")
            .setContentText("Toca para subir el PDF a Google Drive.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "Subir a Drive", upload)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(MONTHLY_ID, n)
    }
}
