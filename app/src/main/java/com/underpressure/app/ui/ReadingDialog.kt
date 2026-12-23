@file:OptIn(ExperimentalMaterial3Api::class)

package com.underpressure.app.ui

import com.underpressure.app.data.shortDate
import com.underpressure.app.data.hhmm
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.underpressure.app.data.BpCategory
import com.underpressure.app.data.Prefs
import com.underpressure.app.data.Reading
import com.underpressure.app.data.Repo
import com.underpressure.app.data.Slot
import com.underpressure.app.ocr.ParsedReading
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

sealed interface EditRequest {
    data class New(val slot: Slot? = null) : EditRequest
    data class Edit(val reading: Reading) : EditRequest
    data class FromCamera(val parsed: ParsedReading, val slot: Slot?) : EditRequest
}

@Composable
fun ReadingDialog(
    request: EditRequest,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onRetry: (() -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val existing = (request as? EditRequest.Edit)?.reading
    val parsed = (request as? EditRequest.FromCamera)?.parsed
    val presetSlot = when (request) {
        is EditRequest.New -> request.slot
        is EditRequest.FromCamera -> request.slot
        is EditRequest.Edit -> request.reading.slot
    }

    var sys by remember { mutableStateOf(existing?.sys?.toString() ?: parsed?.sys?.toString() ?: "") }
    var dia by remember { mutableStateOf(existing?.dia?.toString() ?: parsed?.dia?.toString() ?: "") }
    var pulse by remember { mutableStateOf(existing?.pulse?.toString() ?: parsed?.pulse?.toString() ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var dateTime by remember { mutableStateOf(existing?.dateTime ?: LocalDateTime.now().withSecond(0).withNano(0)) }
    var slot by remember { mutableStateOf(presetSlot ?: prefs.guessSlot(dateTime.toLocalTime())) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    val sysV = sys.toIntOrNull()
    val diaV = dia.toIntOrNull()
    val pulseV = pulse.toIntOrNull()
    val error: String? = when {
        sysV == null || sysV !in 50..300 -> "La sistólica (SYS) va entre 50 y 300."
        diaV == null || diaV !in 30..200 -> "La diastólica (DIA) va entre 30 y 200."
        sysV <= diaV -> "La sistólica debe ser mayor que la diastólica."
        pulse.isNotBlank() && (pulseV == null || pulseV !in 30..250) -> "El pulso va entre 30 y 250."
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (request) {
                    is EditRequest.New -> "Nueva medición"
                    is EditRequest.Edit -> "Editar medición"
                    is EditRequest.FromCamera -> "¿Leí bien?"
                },
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (parsed != null) {
                    if (parsed.confident && parsed.hasPressure) {
                        Text(
                            "Números tomados de la pantalla del tensiómetro. Corrige si hace falta.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            Text(
                                if (parsed.hasPressure) "Revisa los números: el lector no está seguro."
                                else "No pude leer la pantalla. Escribe los valores o reintenta.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("SYS", sys, { sys = it }, Modifier.weight(1f))
                    NumberField("DIA", dia, { dia = it }, Modifier.weight(1f))
                    NumberField("Pulso", pulse, { pulse = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Slot.entries.forEach { s ->
                        FilterChip(
                            selected = slot == s,
                            onClick = { slot = s },
                            label = { Text(s.label) },
                            leadingIcon = { Icon(s.icon, null, Modifier.size(18.dp)) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { showDate = true },
                        label = { Text(shortDate(dateTime.toLocalDate())) },
                        leadingIcon = { Icon(Icons.Filled.DateRange, null, Modifier.size(18.dp)) },
                    )
                    AssistChip(
                        onClick = { showTime = true },
                        label = { Text(hhmm(dateTime)) },
                        leadingIcon = { Icon(AppIcons.Alarm, null, Modifier.size(18.dp)) },
                    )
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(120) },
                    label = { Text("Nota (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error == null && sysV != null && diaV != null) {
                    CategoryBadge(BpCategory.of(sysV, diaV))
                    Text(
                        com.underpressure.app.data.BpExplain.full(sysV, diaV),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (error != null && sys.isNotEmpty() && dia.isNotEmpty()) {
                    Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = error == null,
                onClick = {
                    val r = Reading(
                        id = existing?.id ?: 0,
                        timestamp = dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                        sys = sysV!!,
                        dia = diaV!!,
                        pulse = if (pulse.isBlank()) null else pulseV,
                        slot = slot,
                        note = note.trim(),
                        source = existing?.source ?: if (parsed != null) "camara" else "manual",
                    )
                    if (existing != null) Repo.update(ctx, r) else Repo.add(ctx, r)
                    onSaved()
                },
            ) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (existing != null) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text("Borrar", color = MaterialTheme.colorScheme.error)
                    }
                }
                if (onRetry != null) {
                    TextButton(onClick = onRetry) { Text("Reintentar") }
                } else {
                    TextButton(onClick = onDismiss) { Text("Cancelar") }
                }
            }
        },
    )

    if (showDate) {
        val todayEndUtc = LocalDate.now().plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = dateTime.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis < todayEndUtc
            },
        )
        DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val d = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        dateTime = dateTime.with(d)
                    }
                    showDate = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { showDate = false }) { Text("Cancelar") } },
        ) { DatePicker(state = state) }
    }

    if (showTime) {
        val state = rememberTimePickerState(initialHour = dateTime.hour, initialMinute = dateTime.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTime = false },
            confirmButton = {
                TextButton(onClick = {
                    dateTime = dateTime.withHour(state.hour).withMinute(state.minute)
                    if (presetSlot == null && existing == null) slot = prefs.guessSlot(dateTime.toLocalTime())
                    showTime = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Cancelar") } },
            text = { TimePicker(state = state) },
        )
    }

    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Borrar esta medición?") },
            text = { Text("${existing.sys}/${existing.dia} del ${shortDate(existing.date)} a las ${hhmm(existing.dateTime)}.") },
            confirmButton = {
                TextButton(onClick = {
                    Repo.delete(ctx, existing.id)
                    confirmDelete = false
                    onSaved()
                }) { Text("Borrar", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter { c -> c in '0'..'9' }.take(3)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        textStyle = MaterialTheme.typography.titleLarge,
        modifier = modifier,
    )
}
