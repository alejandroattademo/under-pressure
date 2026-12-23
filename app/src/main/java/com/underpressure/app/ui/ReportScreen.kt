package com.underpressure.app.ui

import com.underpressure.app.data.shortDate
import com.underpressure.app.data.monthTitle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.underpressure.app.data.Adherence
import com.underpressure.app.data.BpCategory
import com.underpressure.app.data.Gamification
import com.underpressure.app.data.MedRepo
import com.underpressure.app.data.MedStats
import com.underpressure.app.data.Narrative
import com.underpressure.app.data.Prefs
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Info
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.underpressure.app.data.MonthStats
import com.underpressure.app.data.Reading
import com.underpressure.app.report.ReportExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.YearMonth

@Composable
fun ReportScreen(readings: List<Reading>, month: YearMonth, onMonth: (YearMonth) -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx.findActivity()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val monthReadings = remember(readings, month) { readings.filter { it.month == month } }
    val stats = remember(monthReadings) { MonthStats.of(monthReadings) }
    val meds by MedRepo.meds.collectAsStateWithLifecycle()
    val logs by MedRepo.logs.collectAsStateWithLifecycle()
    val medStats = remember(meds, logs, month) { Adherence.monthStats(meds, logs, month) }
    val prev = remember(readings, month) { readings.filter { it.month == month.minusMonths(1) } }
    val weightsAll by com.underpressure.app.data.WeightRepo.entries.collectAsStateWithLifecycle()
    val heightCm by com.underpressure.app.data.HeightProfile.cm.collectAsStateWithLifecycle()
    val monthWeights = remember(weightsAll, month) { weightsAll.filter { it.month == month } }
    val prevWeights = remember(weightsAll, month) { weightsAll.filter { it.month == month.minusMonths(1) } }
    val lines = remember(monthReadings, prev, medStats, monthWeights, prevWeights, heightCm) {
        Narrative.summary(month, monthReadings, prev, medStats, weights = monthWeights, prevWeights = prevWeights, heightCm = heightCm)
    }
    val weeks = remember(monthReadings, month) { Narrative.weeks(month, monthReadings) }
    var infoCat by remember { mutableStateOf<BpCategory?>(null) }

    fun withPdf(action: (File) -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            val f = runCatching { withContext(Dispatchers.IO) { ReportExporter.buildPdf(ctx, month) } }.getOrNull()
            busy = false
            if (f != null) action(f) else Toast.makeText(ctx, "No se pudo generar el PDF", Toast.LENGTH_SHORT).show()
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ReportExporter.PDF)) { uri ->
        if (uri != null) {
            withPdf { f ->
                ReportExporter.copyTo(ctx, f, uri)
                Toast.makeText(ctx, "Informe guardado", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ScreenHeader("Informe mensual", "Un PDF por mes calendario, listo para Drive") }
        item { AchievementsCard(readings) }
        item { MonthSelector(month, onMonth) }
        if (monthReadings.isEmpty()) {
            item {
                Text(
                    "No hay tomas de presión en ${monthTitle(month).lowercase()}.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
            if (monthWeights.isNotEmpty() || medStats.isNotEmpty()) {
                item { NarrativeCard(lines) { activity?.let { ReportExporter.shareText(it, Narrative.shareText(month, lines, Prefs(ctx).reportName)) } } }
                if (medStats.isNotEmpty()) item { MedsAdherenceCard(medStats) }
                if (monthWeights.isNotEmpty()) item { WeightMonthCard(monthWeights, heightCm) }
            }
        } else {
            item { NarrativeCard(lines) { activity?.let { ReportExporter.shareText(it, Narrative.shareText(month, lines, Prefs(ctx).reportName)) } } }
            item { SummaryCard(stats) }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(vertical = 14.dp, horizontal = 8.dp)) {
                        Stat("Pulso", stats.pulse?.toString() ?: "—", "lpm promedio", Modifier.weight(1f))
                        Stat("Días", "${stats.days}/${month.lengthOfMonth()}", "con registro", Modifier.weight(1f))
                        Stat(
                            "Más alta",
                            stats.highest?.let { "${it.sys}/${it.dia}" } ?: "—",
                            stats.highest?.let { shortDate(it.date) } ?: "",
                            Modifier.weight(1f),
                        )
                    }
                }
            }
            item { CategoryCard(stats) { infoCat = it } }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Evolución día a día", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 6.dp))
                        BpChart(monthReadings, month)
                    }
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Promedio por semana (mínima → máxima)", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 6.dp))
                        WeeklyChart(weeks)
                    }
                }
            }
            if (medStats.isNotEmpty()) item { MedsAdherenceCard(medStats) }
            if (monthWeights.isNotEmpty()) item { WeightMonthCard(monthWeights, heightCm) }
            item {
                FunButton(
                    onClick = { withPdf { f -> activity?.let { ReportExporter.sendToDrive(it, f, title = ReportExporter.reportTitle(month)) } } },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(AppIcons.CloudUpload, null, Modifier.size(20.dp))
                        HSpace(8)
                        Text("Subir PDF a Google Drive")
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = { saveLauncher.launch(ReportExporter.pdfName(month, Prefs(ctx).reportName)) },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(AppIcons.Report, null, Modifier.size(18.dp))
                        HSpace(6)
                        Text("Guardar PDF")
                    }
                    OutlinedButton(
                        onClick = { withPdf { f -> activity?.let { ReportExporter.share(it, f, title = ReportExporter.reportTitle(month)) } } },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Filled.Share, null, Modifier.size(18.dp))
                        HSpace(6)
                        Text("Compartir")
                    }
                }
            }
            item {
                Text(
                    "“Subir a Drive” abre la pantalla de Google Drive para elegir la carpeta (por ejemplo, “Under Pressure”). El PDF lleva todas las tomas del mes en texto.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { HorizontalDivider(Modifier.padding(vertical = 4.dp)) }
        item {
            TextButton(onClick = {
                scope.launch {
                    val f = withContext(Dispatchers.IO) { ReportExporter.buildCsv(ctx) }
                    activity?.let { ReportExporter.sendToDrive(it, f, ReportExporter.CSV, "Historial completo") }
                }
            }) { Text("Respaldar todo el historial en Drive (CSV)") }
        }
        item {
            Text(
                "Categorías del Consenso Argentino de Hipertensión Arterial 2025: Normal < 130/80 · Limítrofe 130–139 u 80–89 · HTA nivel 1 140–159 o 90–99 · HTA nivel 2 ≥ 160 o ≥ 100. En casa se considera elevado un promedio de 135/85 o más. Es orientativo: tu médico define tus metas.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    infoCat?.let { CategoryInfoDialog(it) { infoCat = null } }
}

@Composable
private fun AchievementsCard(readings: List<Reading>) {
    val list = remember(readings) { Gamification.achievements(readings) }
    val unlocked = list.count { it.unlocked }
    var expanded by remember { mutableStateOf(false) }
    Card(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Logros", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text("$unlocked de ${list.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                list.forEachIndexed { i, a ->
                    val pop by animateFloatAsState(
                        if (a.unlocked) 1f else 0.85f,
                        spring(dampingRatio = 0.4f, stiffness = 300f),
                        label = "badge$i",
                    )
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .graphicsLayer {
                                scaleX = pop
                                scaleY = pop
                                alpha = if (a.unlocked) 1f else 0.35f
                            }
                            .clip(CircleShape)
                            .background(
                                if (a.unlocked) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                            ),
                        contentAlignment = Alignment.Center,
                    ) { Text(a.emoji, fontSize = 18.sp) }
                }
            }
            if (expanded) {
                list.forEach { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.emoji, fontSize = 18.sp, modifier = Modifier.graphicsLayer { alpha = if (a.unlocked) 1f else 0.4f })
                        HSpace(10)
                        Column(Modifier.weight(1f)) {
                            Text(a.title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (a.unlocked) FontWeight.SemiBold else FontWeight.Normal)
                            Text(a.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            if (a.unlocked) "✓" else a.progress,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (a.unlocked) Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                Text("Toca para ver cómo desbloquearlos", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun NarrativeCard(lines: List<String>, onShare: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Resumen del mes", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                TextButton(onClick = onShare) {
                    Icon(Icons.Filled.Share, null, Modifier.size(16.dp))
                    HSpace(6)
                    Text("Compartir texto")
                }
            }
            lines.forEach { line ->
                Row {
                    Text("•  ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    Text(line, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun WeightMonthCard(entries: List<com.underpressure.app.data.WeightEntry>, heightCm: Int) {
    val s = com.underpressure.app.data.WeightStats.of(entries) ?: return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Peso del mes", style = MaterialTheme.typography.titleSmall)
            Row {
                Stat("Promedio", com.underpressure.app.data.kgText(s.avg), "kg", Modifier.weight(1f))
                Stat("Último", com.underpressure.app.data.kgText(s.last.kg), "kg", Modifier.weight(1f))
                Stat("Cambio", com.underpressure.app.data.kgDelta(s.change).removeSuffix(" kg"), "en el mes", Modifier.weight(1f))
                val bmi = com.underpressure.app.data.Bmi.of(s.last.kg, heightCm)
                if (bmi != null) Stat("IMC", com.underpressure.app.data.Bmi.text(bmi), com.underpressure.app.data.Bmi.category(bmi), Modifier.weight(1f))
            }
            if (entries.size >= 2) WeightChart(entries, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun MedsAdherenceCard(stats: List<MedStats>) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Remedios del mes", style = MaterialTheme.typography.titleSmall)
            stats.forEach { s ->
                val p by animateFloatAsState(s.percent / 100f, androidx.compose.animation.core.tween(800), label = "medp")
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row {
                        Text("💊 ${s.med.label}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text("${s.taken}/${s.scheduled} · ${s.percent} %", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    }
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { p },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                        color = if (s.percent >= 80) Color(0xFF06D6A0) else Color(0xFFFFB703),
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryCard(stats: MonthStats, onInfo: (BpCategory) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Distribución (toca una categoría para ver qué significa)", style = MaterialTheme.typography.titleSmall)
            Row(
                Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)),
            ) {
                BpCategory.entries.forEach { cat ->
                    val n = stats.categories[cat] ?: 0
                    if (n > 0) Box(Modifier.weight(n.toFloat()).fillMaxHeight().background(cat.color))
                }
            }
            BpCategory.entries.forEach { cat ->
                val n = stats.categories[cat] ?: 0
                if (n > 0) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onInfo(cat) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Dot(cat.color)
                        HSpace(8)
                        Text(cat.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text("$n · ${stats.percent(cat)}%", style = MaterialTheme.typography.bodyMedium)
                        HSpace(6)
                        Icon(Icons.Filled.Info, "Qué significa", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
