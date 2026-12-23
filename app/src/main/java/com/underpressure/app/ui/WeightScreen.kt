@file:OptIn(ExperimentalMaterial3Api::class)

package com.underpressure.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.underpressure.app.data.Bmi
import com.underpressure.app.data.HeightProfile
import com.underpressure.app.data.WeightEntry
import com.underpressure.app.data.WeightRepo
import com.underpressure.app.data.WeightStats
import com.underpressure.app.data.dayMonth
import com.underpressure.app.data.hhmm
import com.underpressure.app.data.kgDelta
import com.underpressure.app.data.kgText
import com.underpressure.app.data.parseKg
import com.underpressure.app.data.shortDate
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

private val WeightColor = Color(0xFF7E57C2)

enum class WeightRange(val label: String, val days: Long?) {
    MONTH("Mes", 31), QUARTER("3 meses", 92), YEAR("1 año", 366), ALL("Todo", null)
}

@Composable
fun WeightScreen() {
    val entries by WeightRepo.entries.collectAsStateWithLifecycle()
    val height by HeightProfile.cm.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<WeightEntry?>(null) }
    var range by rememberSaveable { mutableStateOf(WeightRange.QUARTER) }
    val sorted = remember(entries) { entries.sortedByDescending { it.timestamp } }
    val latest = sorted.firstOrNull()
    val previous = sorted.getOrNull(1)
    val now = LocalDateTime.now()
    val inRange = remember(entries, range) {
        val from = range.days?.let { now.minusDays(it) }
        entries.filter { from == null || it.dateTime.isAfter(from) }.sortedBy { it.timestamp }
    }
    val stats = remember(inRange) { WeightStats.of(inRange) }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ScreenHeader("Peso", "Registra tu peso y mira cómo evoluciona") }
        item { LatestWeightCard(latest, previous, height) }
        item {
            FunButton(
                onClick = { editing = WeightEntry(timestamp = System.currentTimeMillis(), kg = latest?.kg ?: 0.0) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Icon(Icons.Filled.Add, null)
                HSpace(8)
                Text("Registrar peso")
            }
        }
        if (entries.isNotEmpty()) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WeightRange.entries.forEach { r ->
                        FilterChip(selected = range == r, onClick = { range = r }, label = { Text(r.label) })
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        if (inRange.size >= 2) {
                            WeightChart(inRange, Modifier.fillMaxWidth())
                        } else {
                            Text(
                                "Con dos registros o más en este período vas a ver el gráfico.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }
                }
            }
            stats?.let { s ->
                item {
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(vertical = 14.dp, horizontal = 8.dp)) {
                            Stat("Promedio", kgText(s.avg), "kg", Modifier.weight(1f))
                            Stat("Mínimo", kgText(s.min.kg), dayMonth(s.min.date), Modifier.weight(1f))
                            Stat("Máximo", kgText(s.max.kg), dayMonth(s.max.date), Modifier.weight(1f))
                            Stat("Cambio", kgDelta(s.change).removeSuffix(" kg"), if (s.count > 1) "en el período" else "", Modifier.weight(1f))
                        }
                    }
                }
            }
            item { Text("Historial", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp)) }
            items(sorted.take(120), key = { it.id }) { e ->
                val idx = sorted.indexOf(e)
                val before = sorted.getOrNull(idx + 1)
                Card(onClick = { editing = e }, modifier = Modifier.fillMaxWidth().animateItem()) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("⚖️", style = MaterialTheme.typography.titleLarge)
                        HSpace(12)
                        Column(Modifier.weight(1f)) {
                            Text("${kgText(e.kg)} kg", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Text(
                                listOf(shortDate(e.date) + " · " + hhmm(e.dateTime), e.note).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        if (before != null) {
                            val d = e.kg - before.kg
                            Text(
                                kgDelta(d),
                                style = MaterialTheme.typography.bodyMedium,
                                color = when {
                                    d < -0.05 -> Color(0xFF2E7D32)
                                    d > 0.05 -> Color(0xFFB26A00)
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
            }
        } else {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("⚖️", fontSize = 56.sp)
                    Text(
                        "Todavía no registraste tu peso. Lo ideal es pesarte siempre a la misma hora, por ejemplo a la mañana.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    editing?.let { e -> WeightDialog(e) { editing = null } }
}

@Composable
private fun LatestWeightCard(latest: WeightEntry?, previous: WeightEntry?, heightCm: Int) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Último peso", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (latest == null) {
                Text("—", style = MaterialTheme.typography.displaySmall)
            } else {
                val shown by animateFloatAsState(latest.kg.toFloat(), tween(900, easing = FastOutSlowInEasing), label = "kg")
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(kgText(shown.toDouble()), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
                    Text(" kg", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 6.dp))
                }
                Text(
                    buildString {
                        append(shortDate(latest.date))
                        if (previous != null) append(" · ").append(kgDelta(latest.kg - previous.kg)).append(" desde el registro anterior")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val bmi = Bmi.of(latest.kg, heightCm)
                if (bmi != null) {
                    Text(
                        "IMC ${Bmi.text(bmi)} · ${Bmi.category(bmi)}",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(WeightColor.copy(alpha = 0.15f))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                } else {
                    Text(
                        "Carga tu altura en Ajustes para ver tu IMC.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Línea de peso en el tiempo, con eje de kg y fechas. */
@Composable
fun WeightChart(entries: List<WeightEntry>, modifier: Modifier = Modifier) {
    val grid = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val density = LocalDensity.current
    val label = remember(labelColor, density) {
        android.graphics.Paint().apply {
            isAntiAlias = true
            color = labelColor.toArgb()
            textSize = with(density) { 11.sp.toPx() }
        }
    }
    val sorted = remember(entries) { entries.sortedBy { it.timestamp } }
    val reveal = remember(sorted.size, sorted.firstOrNull()?.timestamp) { Animatable(0f) }
    LaunchedEffect(sorted.size, sorted.firstOrNull()?.timestamp) {
        reveal.snapTo(0f)
        reveal.animateTo(1f, tween(1000, easing = FastOutSlowInEasing))
    }
    if (sorted.isEmpty()) return
    val minKg = sorted.minOf { it.kg }
    val maxKg = sorted.maxOf { it.kg }
    val step = if (maxKg - minKg > 8) 2.0 else 1.0
    val lo = floor((minKg - 0.5) / step) * step
    val hi = max(ceil((maxKg + 0.5) / step) * step, lo + 2 * step)
    val t0 = sorted.first().timestamp
    val t1 = max(sorted.last().timestamp, t0 + 1)

    Canvas(modifier.height(190.dp)) {
        val left = 34.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 20.dp.toPx()
        fun y(v: Double) = (bottom - (v - lo) / (hi - lo) * (bottom - top)).toFloat()
        fun x(e: WeightEntry) = left + (e.timestamp - t0).toFloat() / (t1 - t0) * (right - left)
        val nc = drawContext.canvas.nativeCanvas
        var v = lo
        while (v <= hi + 1e-6) {
            drawLine(grid, Offset(left, y(v)), Offset(right, y(v)), strokeWidth = 1f)
            nc.drawText(kgText(v).removeSuffix(",0"), 0f, y(v) + 4.dp.toPx(), label)
            v += step
        }
        nc.drawText(dayMonth(sorted.first().date), left, size.height - 2.dp.toPx(), label)
        val endLabel = dayMonth(sorted.last().date)
        nc.drawText(endLabel, right - label.measureText(endLabel), size.height - 2.dp.toPx(), label)

        val path = Path()
        sorted.forEachIndexed { i, e -> if (i == 0) path.moveTo(x(e), y(e.kg)) else path.lineTo(x(e), y(e.kg)) }
        val area = Path().apply {
            addPath(path)
            lineTo(x(sorted.last()), bottom)
            lineTo(x(sorted.first()), bottom)
            close()
        }
        clipRect(right = left + reveal.value * (right - left) + 8.dp.toPx()) {
            drawPath(area, Brush.verticalGradient(listOf(WeightColor.copy(alpha = 0.25f), Color.Transparent), startY = top, endY = bottom))
            drawPath(path, WeightColor, style = Stroke(width = 2.5.dp.toPx()))
            sorted.forEach { e -> drawCircle(WeightColor, 3.5.dp.toPx(), Offset(x(e), y(e.kg))) }
        }
    }
}

@Composable
private fun WeightDialog(initial: WeightEntry, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val isNew = initial.id == 0L
    var kg by remember { mutableStateOf(if (initial.kg > 0) kgText(initial.kg) else "") }
    var note by remember { mutableStateOf(initial.note) }
    var dateTime by remember { mutableStateOf(initial.dateTime.withSecond(0).withNano(0)) }
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val value = parseKg(kg)
    val valid = value != null && value in 20.0..350.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Registrar peso" else "Editar peso") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = kg,
                    onValueChange = { t -> kg = t.filter { it.isDigit() || it == ',' || it == '.' }.take(6) },
                    label = { Text("Peso (kg)") },
                    placeholder = { Text("Ej.: 71,5") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    textStyle = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.fillMaxWidth(),
                    isError = kg.isNotBlank() && !valid,
                    supportingText = { if (kg.isNotBlank() && !valid) Text("Escribe un peso entre 20 y 350 kg") },
                )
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
                    onValueChange = { note = it.take(60) },
                    label = { Text("Nota (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                WeightRepo.save(
                    ctx,
                    initial.copy(
                        kg = Math.round(value!! * 10) / 10.0,
                        note = note.trim(),
                        timestamp = dateTime.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                    ),
                )
                onDismiss()
            }) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = { confirmDelete = true }) { Text("Borrar", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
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
                    state.selectedDateMillis?.let { ms -> dateTime = dateTime.with(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()) }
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
                    showTime = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("Cancelar") } },
            text = { TimePicker(state = state) },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Borrar este registro?") },
            text = { Text("${kgText(initial.kg)} kg del ${shortDate(initial.date)}.") },
            confirmButton = {
                TextButton(onClick = {
                    WeightRepo.delete(ctx, initial.id)
                    confirmDelete = false
                    onDismiss()
                }) { Text("Borrar", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
}
