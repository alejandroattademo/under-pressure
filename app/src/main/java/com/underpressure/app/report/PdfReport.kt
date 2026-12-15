package com.underpressure.app.report

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.underpressure.app.data.BpCategory
import com.underpressure.app.data.MonthStats
import com.underpressure.app.data.Reading
import com.underpressure.app.data.Slot
import com.underpressure.app.ui.ChartMath
import com.underpressure.app.ui.ES
import com.underpressure.app.ui.monthTitle
import java.io.File
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** Informe mensual en PDF (A4), solo texto y gráfico: sin fotos. */
object PdfReport {
    private const val W = 595
    private const val H = 842
    private const val M = 40f
    private const val CONTENT_W = W - 2 * M
    private const val FOOTER_Y = H - 24f

    private val ink = Color.rgb(28, 28, 30)
    private val muted = Color.rgb(110, 110, 118)
    private val line = Color.rgb(222, 222, 228)
    private val brand = Color.rgb(198, 40, 40)
    private val sysColor = Color.rgb(211, 47, 47)
    private val diaColor = Color.rgb(30, 136, 229)
    private val refColor = Color.rgb(239, 108, 0)

    private fun paint(size: Float, color: Int = ink, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            textAlign = align
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    private class Cols(val x: Float, val w: Float, val title: String, val right: Boolean = false)

    private val cols = listOf(
        Cols(M, 92f, "Fecha"),
        Cols(M + 92f, 40f, "Hora"),
        Cols(M + 132f, 56f, "Momento"),
        Cols(M + 188f, 38f, "SYS", right = true),
        Cols(M + 226f, 38f, "DIA", right = true),
        Cols(M + 264f, 40f, "Pulso", right = true),
        Cols(M + 316f, 92f, "Categoría"),
        Cols(M + 408f, CONTENT_W - 408f, "Nota"),
    )

    fun write(file: File, month: YearMonth, readingsDesc: List<Reading>, name: String) {
        val readings = readingsDesc.sortedBy { it.timestamp }
        val stats = MonthStats.of(readings)
        val doc = PdfDocument()
        val generated = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
        var pageNo = 0
        var page: PdfDocument.Page? = null
        lateinit var c: Canvas
        var y: Float

        fun footer() {
            c.drawLine(M, FOOTER_Y - 12f, W - M, FOOTER_Y - 12f, Paint().apply { color = line; strokeWidth = 0.6f })
            c.drawText("Under Pressure · generado el $generated", M, FOOTER_Y, paint(8f, muted))
            c.drawText("Página $pageNo", W - M, FOOTER_Y, paint(8f, muted, align = Paint.Align.RIGHT))
        }

        fun newPage(): Float {
            page?.let { footer(); doc.finishPage(it) }
            pageNo++
            val p = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
            page = p
            c = p.canvas
            return M
        }

        fun tableHeader(top: Float): Float {
            c.drawRect(M, top, W - M, top + 18f, Paint().apply { color = Color.rgb(38, 50, 56) })
            val hp = paint(8.5f, Color.WHITE, bold = true)
            val hpR = paint(8.5f, Color.WHITE, bold = true, align = Paint.Align.RIGHT)
            cols.forEach { col ->
                if (col.right) c.drawText(col.title, col.x + col.w - 6f, top + 12.5f, hpR)
                else c.drawText(col.title, col.x + 6f, top + 12.5f, hp)
            }
            return top + 18f
        }

        // ---- Página 1: encabezado ----
        y = newPage()
        c.drawText("Registro de presión arterial", M, y + 18f, paint(20f, bold = true))
        c.drawText("UNDER PRESSURE", W - M, y + 10f, paint(8.5f, brand, bold = true, align = Paint.Align.RIGHT))
        val subtitle = buildString {
            append(monthTitle(month))
            if (name.isNotBlank()) append(" · ").append(name.trim())
        }
        c.drawText(subtitle, M, y + 38f, paint(12f, muted))
        y += 50f
        c.drawLine(M, y, W - M, y, Paint().apply { color = line; strokeWidth = 1f })
        y += 12f

        if (readings.isEmpty()) {
            c.drawText("No hay tomas registradas en este mes.", M, y + 20f, paint(11f, muted))
            footer()
            doc.finishPage(page!!)
            file.outputStream().use { doc.writeTo(it) }
            doc.close()
            return
        }

        // ---- Resumen ----
        val tileW = (CONTENT_W - 3 * 8f) / 4f
        fun tile(i: Int, top: Float, label: String, value: String, sub: String) {
            val x = M + i * (tileW + 8f)
            c.drawRoundRect(RectF(x, top, x + tileW, top + 54f), 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(246, 246, 249) })
            c.drawText(label, x + 9f, top + 15f, paint(8f, muted))
            c.drawText(value, x + 9f, top + 35f, paint(16f, bold = true))
            c.drawText(sub, x + 9f, top + 47f, paint(7.5f, muted))
        }
        fun avgText(a: com.underpressure.app.data.Avg?) = a?.toString() ?: "—"
        fun countText(a: com.underpressure.app.data.Avg?) = if (a == null) "sin tomas" else "mmHg · ${a.count} tomas"
        tile(0, y, "Promedio del mes", avgText(stats.all), countText(stats.all))
        tile(1, y, "Promedio mañana", avgText(stats.morning), countText(stats.morning))
        tile(2, y, "Promedio noche", avgText(stats.night), countText(stats.night))
        tile(3, y, "Pulso promedio", stats.pulse?.toString() ?: "—", "latidos por minuto")
        y += 62f
        val dShort = DateTimeFormatter.ofPattern("d MMM", ES)
        tile(0, y, "Días con registro", "${stats.days} de ${month.lengthOfMonth()}", "${stats.count} tomas en total")
        tile(1, y, "Más alta", stats.highest?.let { "${it.sys}/${it.dia}" } ?: "—", stats.highest?.let { it.dateTime.format(dShort) + " · " + it.slot.label.lowercase() } ?: "")
        tile(2, y, "Más baja", stats.lowest?.let { "${it.sys}/${it.dia}" } ?: "—", stats.lowest?.let { it.dateTime.format(dShort) + " · " + it.slot.label.lowercase() } ?: "")
        tile(3, y, "En rango normal", "${stats.percent(BpCategory.NORMAL)} %", "< 120/80 mmHg")
        y += 66f

        // ---- Distribución por categoría ----
        c.drawText("Distribución por categoría", M, y + 10f, paint(9.5f, bold = true))
        y += 16f
        var bx = M
        BpCategory.entries.forEach { cat ->
            val n = stats.categories[cat] ?: 0
            if (n > 0) {
                val w = CONTENT_W * n / stats.count
                c.drawRect(bx, y, bx + w, y + 9f, Paint().apply { color = cat.argb.toInt() })
                bx += w
            }
        }
        y += 20f
        var lx = M
        BpCategory.entries.forEach { cat ->
            val label = "${cat.shortLabel} ${stats.percent(cat)}%"
            c.drawCircle(lx + 4f, y - 3f, 3.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cat.argb.toInt() })
            val p = paint(8f, muted)
            c.drawText(label, lx + 11f, y, p)
            lx += 11f + p.measureText(label) + 16f
        }
        y += 18f

        // ---- Gráfico ----
        c.drawText("Evolución del mes (mmHg)", M, y + 10f, paint(9.5f, bold = true))
        y += 18f
        drawChart(c, RectF(M, y, W - M, y + 170f), readings, month)
        y += 182f
        var gx = M
        listOf(sysColor to "Sistólica", diaColor to "Diastólica", refColor to "Referencia 130/80").forEach { (col, label) ->
            c.drawCircle(gx + 4f, y - 3f, 3.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col })
            val p = paint(8f, muted)
            c.drawText(label, gx + 11f, y, p)
            gx += 11f + p.measureText(label) + 16f
        }
        y += 18f

        // ---- Tabla ----
        c.drawText("Detalle de tomas", M, y + 10f, paint(9.5f, bold = true))
        y += 16f
        y = tableHeader(y)
        val rowH = 16f
        val cell = paint(8.5f)
        val cellR = paint(8.5f, align = Paint.Align.RIGHT)
        val cellBold = paint(8.5f, bold = true, align = Paint.Align.RIGHT)
        val fDate = DateTimeFormatter.ofPattern("EEE dd/MM", ES)
        val fTime = DateTimeFormatter.ofPattern("HH:mm")
        val shade = Paint().apply { color = Color.rgb(247, 247, 250) }
        readings.forEachIndexed { i, r ->
            if (y + rowH > FOOTER_Y - 20f) {
                y = newPage()
                c.drawText("Registro de presión arterial · ${monthTitle(month)}", M, y + 8f, paint(9f, muted))
                y = tableHeader(y + 16f)
            }
            if (i % 2 == 1) c.drawRect(M, y, W - M, y + rowH, shade)
            val base = y + 11f
            val t = r.dateTime
            c.drawText(t.format(fDate), cols[0].x + 6f, base, cell)
            c.drawText(t.format(fTime), cols[1].x + 6f, base, cell)
            c.drawText(if (r.slot == Slot.MORNING) "Mañana" else "Noche", cols[2].x + 6f, base, cell)
            c.drawText("${r.sys}", cols[3].x + cols[3].w - 6f, base, cellBold)
            c.drawText("${r.dia}", cols[4].x + cols[4].w - 6f, base, cellBold)
            c.drawText(r.pulse?.toString() ?: "—", cols[5].x + cols[5].w - 6f, base, cellR)
            val cat = r.category
            c.drawCircle(cols[6].x + 9f, y + 8f, 3.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cat.argb.toInt() })
            c.drawText(cat.label, cols[6].x + 17f, base, cell)
            c.drawText(fit(r.note, cell, cols[7].w - 10f), cols[7].x + 6f, base, cell)
            y += rowH
        }

        // ---- Nota de referencia ----
        val notes = listOf(
            "Categorías orientativas según la AHA (2017): Normal < 120/80 · Elevada 120–129 / < 80 · HTA grado 1 130–139 u 80–89 ·",
            "HTA grado 2 ≥ 140 o ≥ 90 · Crisis > 180 o > 120 mmHg. Este registro no reemplaza la evaluación de tu médico.",
        )
        if (y + 40f > FOOTER_Y - 20f) y = newPage()
        y += 18f
        notes.forEach {
            c.drawText(it, M, y, paint(7.5f, muted))
            y += 11f
        }

        footer()
        doc.finishPage(page!!)
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
    }

    private fun fit(text: String, p: Paint, maxW: Float): String {
        if (p.measureText(text) <= maxW) return text
        var end = text.length
        while (end > 0 && p.measureText(text.substring(0, end) + "…") > maxW) end--
        return text.substring(0, end) + "…"
    }

    private fun drawChart(c: Canvas, box: RectF, readings: List<Reading>, month: YearMonth) {
        val (lo, hi) = ChartMath.range(readings)
        val left = box.left + 26f
        val right = box.right - 4f
        val top = box.top + 4f
        val bottom = box.bottom - 16f
        fun y(v: Int) = bottom - (v - lo).toFloat() / (hi - lo) * (bottom - top)
        fun x(r: Reading) = left + ChartMath.dayFraction(r, month) * (right - left)

        val gridP = Paint().apply { color = line; strokeWidth = 0.6f }
        val labelP = paint(7.5f, muted)
        for (v in lo..hi step 20) {
            c.drawLine(left, y(v), right, y(v), gridP)
            c.drawText("$v", box.left, y(v) + 3f, labelP)
        }
        val refP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = refColor
            strokeWidth = 1f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
        }
        for (ref in listOf(130, 80)) {
            if (ref in lo..hi) c.drawPath(Path().apply { moveTo(left, y(ref)); lineTo(right, y(ref)) }, refP)
        }
        val days = month.lengthOfMonth()
        for (d in 1..days) {
            if (d == 1 || d % 5 == 0 || d == days) {
                val xx = left + (d - 0.5f) / days * (right - left)
                c.drawText("$d", xx, box.bottom - 3f, paint(7.5f, muted, align = Paint.Align.CENTER))
            }
        }
        fun series(value: (Reading) -> Int, color: Int) {
            if (readings.isEmpty()) return
            val path = Path()
            readings.forEachIndexed { i, r ->
                if (i == 0) path.moveTo(x(r), y(value(r))) else path.lineTo(x(r), y(value(r)))
            }
            c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                alpha = 200
                strokeWidth = 1.4f
                style = Paint.Style.STROKE
            })
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
            readings.forEach { r -> c.drawCircle(x(r), y(value(r)), 2.3f, dot) }
        }
        series({ it.sys }, sysColor)
        series({ it.dia }, diaColor)
    }
}
