package com.underpressure.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import com.underpressure.app.alarm.AlarmScheduler
import com.underpressure.app.alarm.Notifications
import com.underpressure.app.data.MedRepo
import com.underpressure.app.data.Repo
import com.underpressure.app.data.Slot
import com.underpressure.app.data.UserProfile
import com.underpressure.app.report.ReportExporter
import com.underpressure.app.ui.AppRoot
import com.underpressure.app.ui.NavRequest
import com.underpressure.app.ui.UnderPressureTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth

class MainActivity : ComponentActivity() {

    companion object {
        const val ACTION_ALARM_OPEN = "com.underpressure.app.action.ALARM_OPEN"
        const val ACTION_REPORT = "com.underpressure.app.action.REPORT"
        const val ACTION_UPLOAD = "com.underpressure.app.action.UPLOAD"
        const val ACTION_MEDS = "com.underpressure.app.action.MEDS"
        const val EXTRA_MONTH = "month"
    }

    private val nav = mutableStateOf<NavRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Repo.refresh(this)
        MedRepo.refresh(this)
        UserProfile.load(this)
        com.underpressure.app.data.HeightProfile.load(this)
        com.underpressure.app.data.WeightRepo.refresh(this)
        if (savedInstanceState == null) handle(intent)
        setContent {
            UnderPressureTheme { AppRoot(nav) }
        }
    }

    override fun onResume() {
        super.onResume()
        Repo.refresh(this)
        MedRepo.refresh(this)
        com.underpressure.app.data.WeightRepo.refresh(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun monthFrom(i: Intent): YearMonth =
        runCatching { YearMonth.parse(i.getStringExtra(EXTRA_MONTH)) }.getOrElse { YearMonth.now().minusMonths(1) }

    private fun handle(i: Intent?) {
        if (i == null) return
        // Al volver desde "Recientes" Android repite la orden original: no hay que volver a ejecutarla.
        if (i.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val action = i.action
        if (action != null && action != Intent.ACTION_MAIN) setIntent(Intent(this, MainActivity::class.java))
        when (action) {
            ACTION_ALARM_OPEN -> {
                i.getStringExtra(AlarmScheduler.EXTRA_SLOT)?.let { Notifications.cancelAlarm(this, Slot.fromKey(it)) }
                nav.value = NavRequest.Home
            }
            ACTION_REPORT -> nav.value = NavRequest.Report(monthFrom(i))
            ACTION_MEDS -> nav.value = NavRequest.Meds
            ACTION_UPLOAD -> {
                val month = monthFrom(i)
                nav.value = NavRequest.Report(month)
                lifecycleScope.launch {
                    val f = runCatching { withContext(Dispatchers.IO) { ReportExporter.buildPdf(this@MainActivity, month) } }.getOrNull()
                    if (f != null) {
                        ReportExporter.sendToDrive(this@MainActivity, f, title = ReportExporter.reportTitle(month))
                    } else {
                        Toast.makeText(this@MainActivity, "No se pudo generar el PDF", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
}
