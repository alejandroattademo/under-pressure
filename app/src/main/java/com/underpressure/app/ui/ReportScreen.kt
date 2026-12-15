package com.underpressure.app.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import com.underpressure.app.data.BpCategory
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
        item { MonthSelector(month, onMonth) }
        if (monthReadings.isEmpty()) {
            item {
                Text(
                    "No hay tomas en ${monthTitle(month).lowercase()}.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        } else {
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
            item { CategoryCard(stats) }
            item {
                Card(Modifier.fillMaxWidth()) { BpChart(monthReadings, month, Modifier.padding(12.dp)) }
            }
            item {
                Button(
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
                        onClick = { saveLauncher.launch(ReportExporter.pdfName(month)) },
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
                "Colores según las categorías de la AHA (2017). Son orientativas: tus metas las define tu médico.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun CategoryCard(stats: MonthStats) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Distribución", style = MaterialTheme.typography.titleSmall)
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dot(cat.color)
                        HSpace(8)
                        Text(cat.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text("$n · ${stats.percent(cat)}%", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
