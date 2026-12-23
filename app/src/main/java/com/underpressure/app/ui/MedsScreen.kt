@file:OptIn(ExperimentalMaterial3Api::class)

package com.underpressure.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.underpressure.app.alarm.MedScheduler
import com.underpressure.app.data.Adherence
import com.underpressure.app.data.DayMark
import com.underpressure.app.data.Dose
import com.underpressure.app.data.DoseLog
import com.underpressure.app.data.ES
import com.underpressure.app.data.MedRepo
import com.underpressure.app.data.MedStats
import com.underpressure.app.data.Medication
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle

private val Green = Color(0xFF06D6A0)
private val Amber = Color(0xFFFFB703)
private val Red = Color(0xFFEF476F)

@Composable
fun MedsScreen() {
    val ctx = LocalContext.current
    val meds by MedRepo.meds.collectAsStateWithLifecycle()
    val logs by MedRepo.logs.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Medication?>(null) }
    var editDay by remember { mutableStateOf<java.time.LocalDate?>(null) }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = LocalDateTime.now()
        }
    }
    val today = now.toLocalDate()
    val doses = remember(meds, logs, today) { Adherence.dosesFor(meds, logs, today) }
    val stats = remember(meds, logs, now) { Adherence.monthStats(meds, logs, YearMonth.from(today), now) }
    val streak = remember(meds, logs, today) { Adherence.fullDaysStreak(meds, logs, today) }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    ScreenHeader("Remedios", "Marca cada toma; te aviso a horario")
                }
                if (streak > 0) StreakChip(streak)
            }
        }
        if (meds.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("💊", fontSize = 56.sp)
                    Text(
                        "Agrega tus remedios con sus horarios y te aviso cuando toque. Desde el aviso puedes marcar “Ya la tomé”.",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            item { TodayDoses(doses, now) { editDay = now.toLocalDate() } }
            item { Text("Tus remedios", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp)) }
            items(meds, key = { it.id }) { m ->
                MedCard(
                    med = m,
                    stats = stats.firstOrNull { it.med.id == m.id },
                    logs = logs,
                    now = now,
                    modifier = Modifier.animateItem(),
                    onClick = { editing = m },
                    onToggleRemind = { MedRepo.save(ctx, m.copy(remind = !m.remind)) },
                    onDayClick = { editDay = it },
                )
            }
        }
        item {
            FunButton(
                onClick = { editing = Medication(name = "", times = listOf(LocalTime.of(8, 0))) },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Icon(Icons.Filled.Add, null)
                HSpace(8)
                Text("Agregar remedio")
            }
        }
        item {
            Text(
                "Toca un puntito de la semana o “Editar tomas” para corregir cualquier día. Los avisos usan los permisos de la pestaña Ajustes; si no confirmas la toma, te lo recuerdo de nuevo a los ${MedScheduler.FOLLOW_UP_MINUTES} minutos.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }

    editing?.let { m -> MedDialog(m) { editing = null } }
    editDay?.let { d -> DayDosesDialog(d) { editDay = null } }
}

@Composable
private fun TodayDoses(doses: List<Dose>, now: LocalDateTime, onEditDays: () -> Unit) {
    val ctx = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val done = doses.count { it.taken }
    val total = doses.size
    var confettiKey by remember { mutableIntStateOf(0) }
    var lastDone by remember { mutableIntStateOf(done) }
    LaunchedEffect(done, total) {
        if (total > 0 && done == total && lastDone < done) confettiKey++
        lastDone = done
    }
    Box {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProgressRing(done, total, 64.dp)
                    HSpace(16)
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Hoy", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            TextButton(onClick = onEditDays) {
                                Icon(Icons.Filled.Edit, null, Modifier.size(16.dp))
                                HSpace(4)
                                Text("Editar tomas")
                            }
                        }
                        val next = doses.firstOrNull { !it.taken && !it.time.isBefore(now.toLocalTime()) }
                        Text(
                            when {
                                total == 0 -> "Sin tomas programadas hoy"
                                done == total -> "¡Listo por hoy! 🎉"
                                next != null -> "Próxima: ${next.med.name} a las ${next.time}"
                                else -> "Te quedan tomas atrasadas"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (doses.isNotEmpty()) HorizontalDivider()
                doses.forEach { d ->
                    val late = !d.taken && !d.skipped && d.time.isBefore(now.toLocalTime().minusMinutes(30))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            d.time.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(end = 12.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(d.med.label, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                when {
                                    d.taken -> "Tomada (marcada a las " + Instant.ofEpochMilli(d.log!!.loggedAt).atZone(ZoneId.systemDefault()).toLocalTime().withSecond(0).withNano(0) + ")"
                                    d.skipped -> "No tomada"
                                    late -> "Atrasada"
                                    else -> "Pendiente"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = when {
                                    d.taken -> Color(0xFF2E7D32)
                                    d.skipped -> Color(0xFFC62828)
                                    late -> Color(0xFFB26A00)
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        CheckBubble(d.taken, late || d.skipped) {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            MedRepo.setTaken(ctx, d.med.id, d.date, d.time, !d.taken)
                        }
                    }
                }
            }
        }
        if (confettiKey > 0) ConfettiBurst(confettiKey, Modifier.matchParentSize())
    }
}

@Composable
private fun CheckBubble(checked: Boolean, late: Boolean, onToggle: () -> Unit) {
    val scope = rememberCoroutineScope()
    val bounce = remember { Animatable(1f) }
    val bg by animateColorAsState(if (checked) Green else Color.Transparent, tween(220), label = "checkBg")
    val border = when {
        checked -> Green
        late -> Amber
        else -> MaterialTheme.colorScheme.outline
    }
    Box(
        Modifier
            .size(46.dp)
            .graphicsLayer {
                scaleX = bounce.value
                scaleY = bounce.value
            }
            .clip(CircleShape)
            .background(bg)
            .border(2.5.dp, border, CircleShape)
            .clickable {
                scope.launch {
                    bounce.snapTo(0.75f)
                    bounce.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 500f))
                }
                onToggle()
            },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedVisibility(checked, enter = scaleIn(spring(dampingRatio = 0.4f)) + fadeIn(), exit = scaleOut() + fadeOut()) {
            Icon(Icons.Filled.Check, "Tomada", tint = Color.White, modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
fun ProgressRing(done: Int, total: Int, diameter: Dp) {
    val target = if (total == 0) 0f else done / total.toFloat()
    val p by animateFloatAsState(target, tween(700, easing = FastOutSlowInEasing), label = "ring")
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 8.dp.toPx()
            val tl = Offset(stroke / 2, stroke / 2)
            val sz = Size(size.width - stroke, size.height - stroke)
            drawArc(track, 0f, 360f, false, topLeft = tl, size = sz, style = Stroke(stroke))
            drawArc(Green, -90f, 360f * p, false, topLeft = tl, size = sz, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Text("$done/$total", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MedCard(
    med: Medication,
    stats: MedStats?,
    logs: List<DoseLog>,
    now: LocalDateTime,
    modifier: Modifier,
    onClick: () -> Unit,
    onToggleRemind: () -> Unit,
    onDayClick: (java.time.LocalDate) -> Unit,
) {
    Card(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("💊", fontSize = 26.sp)
                HSpace(12)
                Column(Modifier.weight(1f)) {
                    Text(med.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    val sub = listOf(med.dose, med.notes).filter { it.isNotBlank() }.joinToString(" · ")
                    if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onToggleRemind) {
                    Icon(
                        Icons.Filled.Notifications,
                        if (med.remind) "Avisos activados" else "Avisos desactivados",
                        tint = if (med.remind) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                med.times.sorted().forEach { t ->
                    Text(
                        t.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            WeekDots(med, logs, now, onDayClick)
            if (stats != null) {
                val p by animateFloatAsState(stats.percent / 100f, tween(800), label = "adh")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Este mes", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(end = 8.dp))
                    LinearProgressIndicator(
                        progress = { p },
                        modifier = Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)),
                        color = if (stats.percent >= 80) Green else Amber,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Text(
                        "${stats.percent} % (${stats.taken}/${stats.scheduled})",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WeekDots(med: Medication, logs: List<DoseLog>, now: LocalDateTime, onDayClick: (java.time.LocalDate) -> Unit) {
    val today = now.toLocalDate()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        for (i in 6 downTo 0) {
            val d = today.minusDays(i.toLong())
            val mark = Adherence.dayMark(med, logs, d, now)
            val color = when (mark) {
                DayMark.ALL -> Green
                DayMark.PARTIAL -> Amber
                DayMark.NONE -> Red
                DayMark.PENDING -> Color.Transparent
                DayMark.NOT_APPLICABLE -> MaterialTheme.colorScheme.surfaceVariant
            }
            Column(
                Modifier.clip(RoundedCornerShape(8.dp)).clickable { onDayClick(d) }.padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(1.5.dp, if (mark == DayMark.PENDING) MaterialTheme.colorScheme.outline else Color.Transparent, CircleShape),
                )
                Text(
                    d.dayOfWeek.getDisplayName(TextStyle.NARROW, ES).uppercase(ES),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (i == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun MedDialog(initial: Medication, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(initial.name) }
    var dose by remember { mutableStateOf(initial.dose) }
    var notes by remember { mutableStateOf(initial.notes) }
    var remind by remember { mutableStateOf(initial.remind) }
    val times = remember { mutableStateListOf<LocalTime>().apply { addAll(initial.times.sorted()) } }
    var editTime by remember { mutableStateOf<Int?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val isNew = initial.id == 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNew) "Nuevo remedio" else "Editar remedio") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    label = { Text("Nombre (ej.: Losartán)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = dose,
                    onValueChange = { dose = it.take(30) },
                    label = { Text("Dosis (ej.: 50 mg, 1 comprimido)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Horarios", style = MaterialTheme.typography.titleSmall)
                times.forEachIndexed { i, t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AssistChip(
                            onClick = { editTime = i },
                            label = { Text(t.toString(), style = MaterialTheme.typography.titleMedium) },
                            leadingIcon = { Icon(AppIcons.Alarm, null, Modifier.size(18.dp)) },
                        )
                        Spacer(Modifier.weight(1f))
                        if (times.size > 1) {
                            IconButton(onClick = { times.removeAt(i) }) { Icon(Icons.Filled.Close, "Quitar horario") }
                        }
                    }
                }
                if (times.size < 6) {
                    TextButton(onClick = { editTime = -1 }) {
                        Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                        HSpace(6)
                        Text("Agregar horario")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Avisarme a horario", style = MaterialTheme.typography.bodyLarge)
                        Text("Con botones “Ya la tomé” y “En 10 min”", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = remind, onCheckedChange = { remind = it })
                }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(60) },
                    label = { Text("Nota (ej.: con el desayuno)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && times.isNotEmpty(),
                onClick = {
                    MedRepo.save(
                        ctx,
                        initial.copy(
                            name = name.trim(),
                            dose = dose.trim(),
                            notes = notes.trim(),
                            remind = remind,
                            times = times.distinct().sorted(),
                        ),
                    )
                    onDismiss()
                },
            ) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (!isNew) {
                    TextButton(onClick = { confirmDelete = true }) { Text("Borrar", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        },
    )

    editTime?.let { idx ->
        val start = if (idx >= 0) times[idx] else LocalTime.of(20, 0)
        val state = rememberTimePickerState(initialHour = start.hour, initialMinute = start.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { editTime = null },
            title = { Text(if (idx >= 0) "Cambiar horario" else "Nuevo horario") },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    val t = LocalTime.of(state.hour, state.minute)
                    if (idx >= 0) times[idx] = t else if (t !in times) times.add(t)
                    times.sort()
                    editTime = null
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { editTime = null }) { Text("Cancelar") } },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Borrar ${initial.name}?") },
            text = { Text("Se borran también sus avisos y el historial de tomas.") },
            confirmButton = {
                TextButton(onClick = {
                    MedRepo.delete(ctx, initial)
                    confirmDelete = false
                    onDismiss()
                }) { Text("Borrar", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
}

/** Corrige a mano las tomas de un día: Tomada / No tomada / Sin marcar. */
@Composable
private fun DayDosesDialog(initial: java.time.LocalDate, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val meds by MedRepo.meds.collectAsStateWithLifecycle()
    val logs by MedRepo.logs.collectAsStateWithLifecycle()
    val today = java.time.LocalDate.now()
    var date by remember { mutableStateOf(initial) }
    var pickDate by remember { mutableStateOf(false) }
    val doses = remember(meds, logs, date) {
        meds.filter { it.active }.flatMap { m ->
            m.times.distinct().sorted().map { t ->
                Dose(m, date, t, logs.firstOrNull { it.medId == m.id && it.date == date && it.time == t })
            }
        }.sortedWith(compareBy({ it.time }, { it.med.name }))
    }

    fun set(d: Dose, status: com.underpressure.app.data.DoseStatus?) {
        // Si marcas un día anterior a cuando agregaste el remedio, el seguimiento empieza desde ese día.
        if (status != null && date.isBefore(d.med.createdOn)) MedRepo.save(ctx, d.med.copy(createdOn = date))
        MedRepo.setStatus(ctx, d.med.id, date, d.time, status)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { date = date.minusDays(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Día anterior")
                }
                Text(
                    dayTitle(date),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { pickDate = true }.padding(4.dp),
                )
                IconButton(onClick = { date = date.plusDays(1) }, enabled = date.isBefore(today)) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Día siguiente")
                }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (doses.isEmpty()) {
                    Text("No hay remedios activos para marcar.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                doses.forEach { d ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${d.time} · ${d.med.label}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            androidx.compose.material3.FilterChip(
                                selected = d.taken,
                                onClick = { set(d, com.underpressure.app.data.DoseStatus.TAKEN) },
                                label = { Text("Tomada") },
                                leadingIcon = if (d.taken) { { Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) } } else null,
                            )
                            androidx.compose.material3.FilterChip(
                                selected = d.skipped,
                                onClick = { set(d, com.underpressure.app.data.DoseStatus.SKIPPED) },
                                label = { Text("No tomada") },
                                leadingIcon = if (d.skipped) { { Icon(Icons.Filled.Close, null, Modifier.size(16.dp)) } } else null,
                            )
                            androidx.compose.material3.FilterChip(
                                selected = d.log == null,
                                onClick = { set(d, null) },
                                label = { Text("Sin marcar") },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Listo") } },
    )

    if (pickDate) {
        val todayEndUtc = today.plusDays(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
        val state = androidx.compose.material3.rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : androidx.compose.material3.SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis < todayEndUtc
            },
        )
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        date = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneOffset.UTC).toLocalDate()
                    }
                    pickDate = false
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancelar") } },
        ) { androidx.compose.material3.DatePicker(state = state) }
    }
}
