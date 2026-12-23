package com.underpressure.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import android.content.res.Configuration
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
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
import com.underpressure.app.data.Gamification
import com.underpressure.app.data.Repo
import com.underpressure.app.data.Slot
import java.time.YearMonth

sealed interface NavRequest {
    data object Home : NavRequest
    data class Report(val month: YearMonth) : NavRequest
    data object Meds : NavRequest
}

enum class Tab(val label: String) {
    LOG("Registro"), MEDS("Remedios"), WEIGHT("Peso"), REPORT("Informe"), ALARMS("Ajustes");

    val icon: ImageVector
        get() = when (this) {
            LOG -> Icons.AutoMirrored.Filled.List
            MEDS -> AppIcons.Pill
            WEIGHT -> AppIcons.Scale
            REPORT -> AppIcons.Report
            ALARMS -> Icons.Filled.Settings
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
            NavRequest.Home -> {
                camera = null
                tab = Tab.LOG
            }
            is NavRequest.Report -> {
                camera = null
                tab = Tab.REPORT
                reportMonth = request.month
            }
            NavRequest.Meds -> {
                camera = null
                tab = Tab.MEDS
            }
            null -> Unit
        }
        if (request != null) nav.value = null
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        AlarmScheduler.scheduleAll(ctx)
    }
    val prefs = remember { com.underpressure.app.data.Prefs(ctx) }
    var welcome by remember { mutableStateOf(!prefs.onboarded) }
    LaunchedEffect(welcome) {
        if (!welcome && Build.VERSION.SDK_INT >= 33 && !Notifications.canPost(ctx)) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val celebrate by Repo.lastAdded.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize()) {
    val cam = camera
    if (cam != null) {
        CameraScreen(slot = cam.slot, onClose = { camera = null })
    } else {
        val config = LocalConfiguration.current
        val wide = config.screenWidthDp >= 600 || config.orientation == Configuration.ORIENTATION_LANDSCAPE
        Scaffold(
            bottomBar = {
                if (!wide) NavigationBar {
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
          Row(Modifier.padding(pad).fillMaxSize()) {
            if (wide) {
                NavigationRail(windowInsets = WindowInsets(0)) {
                    Spacer(Modifier.weight(1f))
                    Tab.entries.forEach { t ->
                        NavigationRailItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, null) },
                            label = { Text(t.label) },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (fadeIn(tween(260)) + slideInHorizontally(tween(260)) { it / 8 * dir }) togetherWith fadeOut(tween(140))
                },
                modifier = Modifier.weight(1f).fillMaxHeight(),
                label = "tabs",
            ) { current ->
              Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
               Box(Modifier.widthIn(max = 720.dp).fillMaxHeight()) {
                when (current) {
                    Tab.LOG -> LogScreen(
                        readings = readings,
                        month = logMonth,
                        onMonth = { logMonth = it },
                        onMeasure = { camera = CameraRequest(null) },
                        onManual = { editing = EditRequest.New() },
                        onEdit = { editing = EditRequest.Edit(it) },
                    )
                    Tab.MEDS -> MedsScreen()
                    Tab.WEIGHT -> WeightScreen()
                    Tab.REPORT -> ReportScreen(readings, reportMonth) { reportMonth = it }
                    Tab.ALARMS -> AlarmsScreen()
                }
               }
              }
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
    if (welcome) {
        NameDialog(com.underpressure.app.data.UserProfile.name.value, welcome = true) { v ->
            if (v != null) com.underpressure.app.data.UserProfile.set(ctx, v)
            prefs.onboarded = true
            welcome = false
        }
    }
    celebrate?.let { r ->
        CelebrationOverlay(r, Gamification.currentStreak(readings)) { Repo.lastAdded.value = null }
    }
    }
}
