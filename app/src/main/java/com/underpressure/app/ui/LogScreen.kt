package com.underpressure.app.ui

import com.underpressure.app.data.hhmm
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.IconButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.underpressure.app.data.Gamification
import com.underpressure.app.data.MonthStats
import com.underpressure.app.data.Prefs
import com.underpressure.app.data.Reading
import com.underpressure.app.data.Slot
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun LogScreen(
    readings: List<Reading>,
    month: YearMonth,
    onMonth: (YearMonth) -> Unit,
    onMeasure: () -> Unit,
    onManual: () -> Unit,
    onEdit: (Reading) -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val today = LocalDate.now()
    val todays = readings.filter { it.date == today }
    val monthReadings = remember(readings, month) { readings.filter { it.month == month } }
    val byDay = remember(monthReadings) { monthReadings.groupBy { it.date }.toSortedMap(compareByDescending<LocalDate> { it }) }
    val stats = remember(monthReadings) { MonthStats.of(monthReadings) }
    val streak = remember(readings) { Gamification.currentStreak(readings) }
    var info by remember { mutableStateOf<Reading?>(null) }
    val userName by com.underpressure.app.data.UserProfile.name.collectAsStateWithLifecycle()
    var editName by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (userName.isBlank()) greeting("") + "  ✏️ Toca para poner tu nombre" else greeting(userName),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                            .clickable { editName = true },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Under Pressure", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                        HSpace(8)
                        BeatingHeart(26.dp)
                    }
                }
                StreakChip(streak)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Slot.entries.forEach { s ->
                    TodayTile(s, todays.filter { it.slot == s }, prefs, Modifier.weight(1f))
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FunButton(onClick = onMeasure, modifier = Modifier.weight(1.4f).height(56.dp)) {
                    Icon(AppIcons.Camera, null, Modifier.size(20.dp))
                    HSpace(8)
                    Text("Medir con cámara")
                }
                FunOutlinedButton(onClick = onManual, modifier = Modifier.weight(1f).height(56.dp)) {
                    Icon(Icons.Filled.Edit, null, Modifier.size(18.dp))
                    HSpace(6)
                    Text("A mano")
                }
            }
        }
        item { MonthSelector(month, onMonth) }
        if (monthReadings.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BeatingHeart(56.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                    Text(
                        if (month == YearMonth.now()) "Todavía no hay tomas este mes.\nToca “Medir con cámara” cuando tengas el resultado en el tensiómetro."
                        else "No hay tomas en este mes.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        } else {
            item { SummaryCard(stats) }
            item {
                Card(Modifier.fillMaxWidth()) {
                    BpChart(monthReadings, month, Modifier.padding(12.dp))
                }
            }
            byDay.forEach { (day, list) ->
                item(key = "day-$day") {
                    Text(
                        dayTitle(day),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp).animateItem(),
                    )
                }
                items(list.sortedByDescending { it.timestamp }, key = { it.id }) { r ->
                    ReadingRow(r, Modifier.animateItem(), onInfo = { info = r }) { onEdit(r) }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    info?.let { r -> CategoryInfoDialog(r.category, r.sys, r.dia) { info = null } }
    if (editName) {
        NameDialog(userName, welcome = false) { v ->
            if (v != null) com.underpressure.app.data.UserProfile.set(ctx, v)
            editName = false
        }
    }
}

@Composable
private fun TodayTile(slot: Slot, items: List<Reading>, prefs: Prefs, modifier: Modifier) {
    val latest = items.maxByOrNull { it.timestamp }
    val alarm = prefs.alarm(slot)
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = if (latest != null) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(slot.icon, null, Modifier.size(18.dp))
                HSpace(6)
                Text(slot.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                if (latest != null) Text(Gamification.heart(latest.category))
            }
            AnimatedContent(
                targetState = latest,
                transitionSpec = { (fadeIn(tween(300)) + scaleIn(initialScale = 0.7f)) togetherWith fadeOut(tween(150)) },
                label = "tile",
            ) { r ->
                if (r != null) {
                    Column {
                        Row(verticalAlignment = Alignment.Bottom) {
                            CountUpText(r.sys, MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                            Text("/", style = MaterialTheme.typography.headlineSmall)
                            CountUpText(r.dia, MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            buildString {
                                append(hhmm(r.dateTime))
                                r.pulse?.let { append(" · ♥ $it") }
                                if (items.size > 1) append(" · ${items.size} tomas")
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                } else {
                    Column {
                        Text("Pendiente", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            if (alarm.enabled) "Alarma ${alarm.label}" else "Sin alarma",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SummaryCard(stats: MonthStats) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(vertical = 14.dp, horizontal = 8.dp)) {
            Stat("Promedio", stats.all?.toString() ?: "—", "${stats.count} tomas", Modifier.weight(1f))
            Stat("Mañana", stats.morning?.toString() ?: "—", stats.morning?.let { "${it.count} tomas" } ?: "", Modifier.weight(1f))
            Stat("Noche", stats.night?.toString() ?: "—", stats.night?.let { "${it.count} tomas" } ?: "", Modifier.weight(1f))
        }
    }
}

@Composable
fun Stat(label: String, value: String, sub: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AnimatedContent(targetState = value, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(120)) }, label = "stat") { v ->
            Text(v, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
        if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ReadingRow(r: Reading, modifier: Modifier = Modifier, onInfo: (() -> Unit)? = null, onClick: () -> Unit) {
    val cat = r.category
    Card(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(Gamification.heart(cat), style = MaterialTheme.typography.titleLarge)
            HSpace(12)
            Column(Modifier.weight(1f)) {
                Text("${r.sys}/${r.dia}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(cat.color, 8)
                    HSpace(6)
                    Text(
                        if (r.note.isBlank()) cat.label else "${cat.label} · ${r.note}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            if (onInfo != null && cat != com.underpressure.app.data.BpCategory.NORMAL) {
                IconButton(onClick = onInfo) {
                    Icon(Icons.Filled.Info, "Qué significa", tint = cat.color)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(r.slot.icon, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    HSpace(4)
                    Text(hhmm(r.dateTime), style = MaterialTheme.typography.bodyMedium)
                }
                r.pulse?.let {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Favorite, null, Modifier.size(13.dp), tint = Color(0xFFE53935))
                        HSpace(4)
                        Text("$it lpm", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
