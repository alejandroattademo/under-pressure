package com.underpressure.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.underpressure.app.data.Reading
import java.time.YearMonth

/** Rango vertical y posición horizontal comunes al gráfico de la app y al del PDF. */
object ChartMath {
    fun range(readings: List<Reading>): Pair<Int, Int> {
        val lo = minOf(60, (readings.minOfOrNull { it.dia } ?: 70) - 10)
        val hi = maxOf(160, (readings.maxOfOrNull { it.sys } ?: 140) + 10)
        return Math.floorDiv(lo, 20) * 20 to (Math.floorDiv(hi + 19, 20) * 20)
    }

    /** Posición del día dentro del mes, de 0 a 1, contando la hora de la toma. */
    fun dayFraction(r: Reading, month: YearMonth): Float {
        val t = r.dateTime
        val dayPart = (t.hour * 60 + t.minute) / 1440f
        return ((t.dayOfMonth - 1) + dayPart) / month.lengthOfMonth()
    }
}

@Composable
fun BpChart(readings: List<Reading>, month: YearMonth, modifier: Modifier = Modifier) {
    val sysColor = Color(0xFFD32F2F)
    val diaColor = Color(0xFF1E88E5)
    val refColor = Color(0xFFEF6C00)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val density = LocalDensity.current
    val labelPaint = remember(labelColor, density) {
        android.graphics.Paint().apply {
            isAntiAlias = true
            color = labelColor.toArgb()
            textSize = with(density) { 11.sp.toPx() }
        }
    }
    val sorted = remember(readings) { readings.sortedBy { it.timestamp } }
    val reveal = remember(month) { Animatable(0f) }
    LaunchedEffect(month, readings.size) {
        reveal.snapTo(0f)
        reveal.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
    }

    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(190.dp)) {
            val (lo, hi) = ChartMath.range(sorted)
            val left = 30.dp.toPx()
            val right = size.width - 6.dp.toPx()
            val top = 8.dp.toPx()
            val bottom = size.height - 18.dp.toPx()
            fun y(v: Int) = bottom - (v - lo).toFloat() / (hi - lo) * (bottom - top)
            fun x(r: Reading) = left + ChartMath.dayFraction(r, month) * (right - left)

            val nc = drawContext.canvas.nativeCanvas
            for (v in lo..hi step 20) {
                drawLine(grid, Offset(left, y(v)), Offset(right, y(v)), strokeWidth = 1f)
                nc.drawText("$v", 0f, y(v) + 4.dp.toPx(), labelPaint)
            }
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            for (ref in listOf(com.underpressure.app.data.HomeThreshold.SYS, com.underpressure.app.data.HomeThreshold.DIA)) {
                if (ref in lo..hi) {
                    drawLine(refColor.copy(alpha = 0.75f), Offset(left, y(ref)), Offset(right, y(ref)), strokeWidth = 2f, pathEffect = dash)
                }
            }
            val days = month.lengthOfMonth()
            for (d in listOf(1, 8, 15, 22, days)) {
                val xx = left + (d - 0.5f) / days * (right - left)
                nc.drawText("$d", xx - 4.dp.toPx(), size.height - 2.dp.toPx(), labelPaint)
            }

            fun series(value: (Reading) -> Int, color: Color) {
                if (sorted.isEmpty()) return
                val path = Path()
                sorted.forEachIndexed { i, r ->
                    val p = Offset(x(r), y(value(r)))
                    if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                }
                drawPath(path, color.copy(alpha = 0.8f), style = Stroke(width = 2.dp.toPx()))
                sorted.forEach { r -> drawCircle(color, 3.5.dp.toPx(), Offset(x(r), y(value(r)))) }
            }
            clipRect(right = left + reveal.value * (right - left) + 8.dp.toPx()) {
                series({ it.sys }, sysColor)
                series({ it.dia }, diaColor)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LegendItem(sysColor, "Sistólica")
            LegendItem(diaColor, "Diastólica")
            LegendItem(refColor, "Umbral en casa 135/85")
        }
    }
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Dot(color, 9)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Rango semanal: barra flotante desde la mínima hasta la máxima promedio de cada semana. */
@Composable
fun WeeklyChart(weeks: List<com.underpressure.app.data.WeekAvg>, modifier: Modifier = Modifier) {
    val sysColor = Color(0xFFD32F2F)
    val diaColor = Color(0xFF1E88E5)
    val refColor = Color(0xFFEF6C00)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val density = LocalDensity.current
    val small = remember(labelColor, density) {
        android.graphics.Paint().apply {
            isAntiAlias = true
            color = labelColor.toArgb()
            textSize = with(density) { 11.sp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }
    val value = remember(ink, density) {
        android.graphics.Paint().apply {
            isAntiAlias = true
            color = ink.toArgb()
            textSize = with(density) { 11.sp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
    }
    val grow = remember(weeks) { Animatable(0f) }
    LaunchedEffect(weeks) { grow.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val withData = weeks.mapNotNull { it.avg }
    val lo = Math.floorDiv(minOf(60, (withData.minOfOrNull { it.dia } ?: 70) - 10), 20) * 20
    val hi = Math.floorDiv(maxOf(160, (withData.maxOfOrNull { it.sys } ?: 140) + 15) + 19, 20) * 20

    Canvas(modifier.fillMaxWidth().height(180.dp)) {
        val left = 30.dp.toPx()
        val right = size.width - 4.dp.toPx()
        val top = 14.dp.toPx()
        val bottom = size.height - 22.dp.toPx()
        fun y(v: Int) = bottom - (v - lo).toFloat() / (hi - lo) * (bottom - top)
        val nc = drawContext.canvas.nativeCanvas
        val leftLabels = android.graphics.Paint(small).apply { textAlign = android.graphics.Paint.Align.LEFT }
        for (v in lo..hi step 20) {
            drawLine(grid, Offset(left, y(v)), Offset(right, y(v)), strokeWidth = 1f)
            nc.drawText("$v", 0f, y(v) + 4.dp.toPx(), leftLabels)
        }
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
        for (ref in listOf(com.underpressure.app.data.HomeThreshold.SYS, com.underpressure.app.data.HomeThreshold.DIA)) if (ref in lo..hi) {
            drawLine(refColor.copy(alpha = 0.7f), Offset(left, y(ref)), Offset(right, y(ref)), strokeWidth = 2f, pathEffect = dash)
        }
        val slot = (right - left) / weeks.size
        weeks.forEachIndexed { i, w ->
            val cx = left + slot * (i + 0.5f)
            nc.drawText(w.label, cx, size.height - 4.dp.toPx(), small)
            val a = w.avg ?: return@forEachIndexed
            val mid = (a.sys + a.dia) / 2
            val ySys = y(mid) + (y(a.sys) - y(mid)) * grow.value
            val yDia = y(mid) + (y(a.dia) - y(mid)) * grow.value
            val bw = minOf(26.dp.toPx(), slot * 0.45f)
            drawRoundRect(
                brush = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(sysColor, diaColor), startY = ySys, endY = yDia),
                topLeft = Offset(cx - bw / 2, ySys),
                size = androidx.compose.ui.geometry.Size(bw, (yDia - ySys).coerceAtLeast(1f)),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw / 2, bw / 2),
                alpha = 0.85f,
            )
            if (grow.value > 0.95f) {
                nc.drawText("${a.sys}", cx, ySys - 4.dp.toPx(), value)
                nc.drawText("${a.dia}", cx, yDia + 13.dp.toPx(), value)
            }
        }
    }
}
