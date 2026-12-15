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
import com.underpressure.app.ui.monthTitle
import java.time.YearMonth

object Notifications {
    const val CH_ALARM = "alarmas_medicion"
    const val CH_REPORT = "informes_mensuales"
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
        nm.createNotificationChannels(listOf(alarm, report))
    }

    fun canPost(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun canFullScreen(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    fun measureIntent(ctx: Context, slot: Slot): Intent =
        Intent(ctx, MainActivity::class.java)
            .setAction(MainActivity.ACTION_MEASURE)
            .putExtra(AlarmScheduler.EXTRA_SLOT, slot.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun showAlarm(ctx: Context, slot: Slot) {
        if (!canPost(ctx)) return
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val open = PendingIntent.getActivity(ctx, 400 + slot.ordinal, measureIntent(ctx, slot), flags)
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
            .setContentText("${slot.longLabel} · toca para abrir el lector")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "Medir ahora", open)
            .addAction(0, "Posponer $minutes min", snooze)
        if (canFullScreen(ctx)) builder.setFullScreenIntent(fullScreen, true)
        val n = builder.build()
        n.flags = n.flags or Notification.FLAG_INSISTENT
        ctx.getSystemService(NotificationManager::class.java).notify(alarmId(slot), n)
    }

    fun cancelAlarm(ctx: Context, slot: Slot) {
        ctx.getSystemService(NotificationManager::class.java).cancel(alarmId(slot))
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
