@file:OptIn(ExperimentalMaterial3Api::class)

package com.underpressure.app.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.underpressure.app.alarm.AlarmScheduler
import com.underpressure.app.alarm.Notifications
import com.underpressure.app.data.AlarmSetting
import com.underpressure.app.data.Prefs
import com.underpressure.app.data.Slot

@Composable
fun AlarmsScreen() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var morning by remember { mutableStateOf(prefs.alarm(Slot.MORNING)) }
    var night by remember { mutableStateOf(prefs.alarm(Slot.NIGHT)) }
    var snooze by remember { mutableIntStateOf(prefs.snoozeMinutes) }
    var skip by remember { mutableStateOf(prefs.skipIfMeasured) }
    var monthly by remember { mutableStateOf(prefs.monthlyReminder) }
    val savedName by com.underpressure.app.data.UserProfile.name.collectAsStateWithLifecycle()
    var name by remember(savedName) { mutableStateOf(savedName) }
    var editing by remember { mutableStateOf<Slot?>(null) }

    // Estado de permisos: se recalcula al volver de Ajustes.
    var tick by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    val notifOk = remember(tick) { Notifications.canPost(ctx) }
    val exactOk = remember(tick) { AlarmScheduler.canScheduleExact(ctx) }
    val fullOk = remember(tick) { Notifications.canFullScreen(ctx) }
    val batteryOk = remember(tick) {
        ctx.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    fun save(slot: Slot, s: AlarmSetting) {
        prefs.setAlarm(slot, s)
        if (slot == Slot.MORNING) morning = s else night = s
        AlarmScheduler.scheduleSlot(ctx, slot)
    }

    fun openSettings(action: String) {
        val i = Intent(action, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }.onFailure {
            ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ScreenHeader("Ajustes", "Tu perfil, alarmas y permisos") }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Tu perfil", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it.take(40)
                            com.underpressure.app.data.UserProfile.set(ctx, name)
                        },
                        label = { Text("Tu nombre") },
                        supportingText = { Text("Aparece en el saludo, en el PDF y en el nombre del archivo.") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val savedHeight by com.underpressure.app.data.HeightProfile.cm.collectAsStateWithLifecycle()
                    var heightText by remember(savedHeight) { mutableStateOf(if (savedHeight > 0) savedHeight.toString() else "") }
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { t ->
                            heightText = t.filter { it.isDigit() }.take(3)
                            com.underpressure.app.data.HeightProfile.set(ctx, heightText.toIntOrNull() ?: 0)
                        },
                        label = { Text("Tu altura (cm)") },
                        placeholder = { Text("Ej.: 170") },
                        supportingText = { Text("Opcional: sirve para calcular tu IMC en la pestaña Peso.") },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        item { Text("Alarmas para medir", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp)) }
        listOf(Slot.MORNING to morning, Slot.NIGHT to night).forEach { (slot, s) ->
            item(key = slot.name) {
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(slot.icon, null, Modifier.size(28.dp))
                        HSpace(14)
                        Column(Modifier.weight(1f)) {
                            Text(slot.label, style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = { editing = slot }, contentPadding = PaddingValues(0.dp)) {
                                Text(
                                    s.label,
                                    fontSize = 40.sp,
                                    fontWeight = FontWeight.Light,
                                    color = if (s.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                                )
                            }
                            Text(
                                if (s.enabled) "Todos los días" else "Desactivada",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = s.enabled, onCheckedChange = { save(slot, s.copy(enabled = it)) })
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Posponer", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15).forEach { m ->
                            FilterChip(
                                selected = snooze == m,
                                onClick = { snooze = m; prefs.snoozeMinutes = m },
                                label = { Text("$m min") },
                            )
                        }
                    }
                    HorizontalDivider()
                    SwitchRow(
                        "No sonar si ya medí",
                        "Si ya registraste la toma de ese turno hoy, la alarma no suena.",
                        skip,
                    ) { skip = it; prefs.skipIfMeasured = it }
                    HorizontalDivider()
                    SwitchRow(
                        "Recordatorio del informe",
                        "El día 1 a las 10:00 te aviso para subir el PDF del mes anterior a Drive.",
                        monthly,
                    ) { monthly = it; prefs.monthlyReminder = it; AlarmScheduler.scheduleMonthly(ctx) }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Permisos para que suene", style = MaterialTheme.typography.titleSmall)
                    PermissionRow("Notificaciones", notifOk) {
                        if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    }
                    if (Build.VERSION.SDK_INT >= 31) {
                        PermissionRow("Alarmas a la hora exacta", exactOk) {
                            openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                        }
                    }
                    if (Build.VERSION.SDK_INT >= 34) {
                        PermissionRow("Alarma en pantalla completa", fullOk) {
                            openSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                        }
                    }
                    PermissionRow("Batería sin restricciones", batteryOk) {
                        openSettings(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    }
                    if (!batteryOk) {
                        Text(
                            "Recomendado en Samsung, Xiaomi, Motorola y otras marcas que cierran apps para ahorrar batería: así los avisos llegan a horario.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            AlarmScheduler.scheduleOneShot(ctx, prefs.guessSlot(), 10_000L, test = true)
                            Toast.makeText(ctx, "Suena en 10 segundos. Puedes bloquear la pantalla.", Toast.LENGTH_LONG).show()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(AppIcons.Alarm, null, Modifier.size(18.dp))
                        HSpace(8)
                        Text("Probar alarma (en 10 segundos)")
                    }
                }
            }
        }
        item {
            Text(
                "Under Pressure 1.6 · Las fotos del lector nunca se guardan: solo quedan los números.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    editing?.let { slot ->
        val current = if (slot == Slot.MORNING) morning else night
        val state = rememberTimePickerState(initialHour = current.hour, initialMinute = current.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Alarma de la ${slot.label.lowercase()}") },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    save(slot, current.copy(enabled = true, hour = state.hour, minute = state.minute))
                    editing = null
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HSpace(12)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun PermissionRow(label: String, ok: Boolean, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning,
            null,
            Modifier.size(20.dp),
            tint = if (ok) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
        )
        HSpace(10)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (!ok) TextButton(onClick = onFix) { Text("Activar") }
    }
}
