package com.underpressure.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.underpressure.app.alarm.AlarmScheduler
import com.underpressure.app.alarm.Notifications
import com.underpressure.app.data.Repo
import com.underpressure.app.data.Slot
import java.time.YearMonth

sealed interface NavRequest {
    data class Measure(val slot: Slot?) : NavRequest
    data class Report(val month: YearMonth) : NavRequest
}

enum class Tab(val label: String) {
    LOG("Registro"), REPORT("Informe"), ALARMS("Alarmas");

    val icon: ImageVector
        get() = when (this) {
            LOG -> Icons.AutoMirrored.Filled.List
            REPORT -> AppIcons.Report
            ALARMS -> AppIcons.Alarm
        }
}

private data class CameraRequest(val slot: Slot?)

@Composable
fun AppRoot(nav: MutableState<NavRequest?>) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Tab.LOG) }
    var camera by remember { mutableStateOf<CameraRequest?>(null) }
    var logMonth by remember { mutableStateOf(YearMonth.now()) }
    var reportMonth by remember { mutableStateOf(YearMonth.now()) }
    var editing by remember { mutableStateOf<EditRequest?>(null) }
    val readings by Repo.readings.collectAsStateWithLifecycle()

    val request = nav.value
    LaunchedEffect(request) {
        when (request) {
            is NavRequest.Measure -> camera = CameraRequest(request.slot)
            is NavRequest.Report -> {
                camera = null
                tab = Tab.REPORT
                reportMonth = request.month
            }
            null -> Unit
        }
        if (request != null) nav.value = null
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        AlarmScheduler.scheduleAll(ctx)
    }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !Notifications.canPost(ctx)) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val cam = camera
    if (cam != null) {
        CameraScreen(slot = cam.slot, onClose = { camera = null })
    } else {
        Scaffold(
            bottomBar = {
                NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, null) },
                            label = { Text(t.label) },
                        )
                    }
                }
            },
        ) { pad ->
            Box(Modifier.padding(pad)) {
                when (tab) {
                    Tab.LOG -> LogScreen(
                        readings = readings,
                        month = logMonth,
                        onMonth = { logMonth = it },
                        onMeasure = { camera = CameraRequest(null) },
                        onManual = { editing = EditRequest.New() },
                        onEdit = { editing = EditRequest.Edit(it) },
                    )
                    Tab.REPORT -> ReportScreen(readings, reportMonth) { reportMonth = it }
                    Tab.ALARMS -> AlarmsScreen()
                }
            }
        }
        editing?.let { req ->
            ReadingDialog(
                request = req,
                onDismiss = { editing = null },
                onSaved = { editing = null },
            )
        }
    }
}
