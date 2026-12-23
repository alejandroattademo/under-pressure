package com.underpressure.app.report

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.underpressure.app.data.Adherence
import com.underpressure.app.data.Avg
import com.underpressure.app.data.BpCategory
import com.underpressure.app.data.DayMark
import com.underpressure.app.data.DoseLog
import com.underpressure.app.data.ES
import com.underpressure.app.data.Medication
import com.underpressure.app.data.MonthStats
import com.underpressure.app.data.Narrative
import com.underpressure.app.data.Reading
import com.underpressure.app.data.Slot
import com.underpressure.app.data.WeekAvg
import com.underpressure.app.data.monthTitle
import com.underpressure.app.ui.ChartMath
import java.io.File
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** Informe mensual en PDF (A4): resumen escrito, gráficos, tabla de tomas y remedios. Sin fotos. */
object PdfReport {
    private const val W = 595
    private const val H = 842
    private const val M = 40f
    private const val CONTENT_W = W - 2 * M
    private const val FOOTER_Y = H - 24f
    private const val LIMIT = FOOTER_Y - 22f

    private val ink = Color.rgb(28, 28, 30)
    private val muted = Color.rgb(110, 110, 118)
    private val line = Color.rgb(222, 222, 228)
    private val brand = Color.rgb(198, 40, 40)
    private val sysColor = Color.rgb(211, 47, 47)
    private val diaColor = Color.rgb(30, 136, 229)
    private val refColor = Color.rgb(239, 108, 0)
    private val okColor = Color.rgb(6, 214, 160)
    private val partialColor = Color.rgb(255, 183, 3)
    private val missColor = Color.rgb(239, 71, 111)
    private val naColor = Color.rgb(236, 236, 240)

    private fun paint(size: Float, color: Int = ink, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            textAlign = align
            typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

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

    /** Maneja las páginas: agrega una nueva cuando no entra lo que sigue. */
    private class Pager(val doc: PdfDocument, val month: YearMonth, val generated: String) {
        var pageNo = 0
        var page: PdfDocument.Page? = null
        lateinit var c: Canvas
        var y = M

        fun newPage(continuation: Boolean) {
            finish()
            pageNo++
            val p = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
            page = p
            c = p.canvas
            y = M
            if (continuation) {
                c.drawText("Registro de presión arterial · ${monthTitle(month)}", M, y + 8f, paint(9f, muted))
                y += 22f
            }
        }

        fun ensure(height: Float) {
            if (y + height > LIMIT) newPage(true)
        }

        fun finish() {
            val p = page ?: return
            c.drawLine(M, FOOTER_Y - 12f, W - M, FOOTER_Y - 12f, Paint().apply { color = line; strokeWidth = 0.6f })
            c.drawText("Under Pressure · generado el $generated", M, FOOTER_Y, paint(8f, muted))
            c.drawText("Página $pageNo", W - M, FOOTER_Y, paint(8f, muted, align = Paint.Align.RIGHT))
            doc.finishPage(p)
            page = null
        }

        fun heading(text: String) {
            ensure(40f)
            y += 6f
            c.drawText(text, M, y + 11f, paint(11f, bold = true))
            y += 20f
        }
    }

    fun write(
        file: File,
        month: YearMonth,
        readingsDesc: List<Reading>,
        prev: List<Reading>,
        meds: List<Medication>,
        logs: List<DoseLog>,
        name: String,
        weights: List<com.underpressure.app.data.WeightEntry> = emptyList(),
        prevWeights: List<com.underpressure.app.data.WeightEntry> = emptyList(),
        heightCm: Int = 0,
    ) {
        val readings = readingsDesc.sortedBy { it.timestamp }
        val stats = MonthStats.of(readings)
        val now = LocalDateTime.now()
        val medStats = Adherence.monthStats(meds, logs, month, now)
        val doc = PdfDocument()
        val pg = Pager(doc, month, now.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")))

        // ---- Encabezado ----
        pg.newPage(false)
        val c0 = pg.c
        c0.drawText("Registro de presión arterial", M, pg.y + 18f, paint(20f, bold = true))
        c0.drawText("UNDER PRESSURE", W - M, pg.y + 10f, paint(8.5f, brand, bold = true, align = Paint.Align.RIGHT))
        val subtitle = buildString {
            append(monthTitle(month))
            if (name.isNotBlank()) append(" · ").append(name.trim())
        }
        c0.drawText(subtitle, M, pg.y + 38f, paint(12f, muted))
        pg.y += 50f
        c0.drawLine(M, pg.y, W - M, pg.y, Paint().apply { color = line; strokeWidth = 1f })
        pg.y += 8f

        // ---- Resumen escrito ----
        pg.heading("Resumen del mes")
        val body = paint(9.5f)
        val bullet = paint(9.5f, brand, bold = true)
        Narrative.summary(month, readings, prev, medStats, now.toLocalDate(), weights, prevWeights, heightCm).forEach { sentence ->
            val wrapped = wrap(sentence, body, CONTENT_W - 14f)
            pg.ensure(wrapped.size * 13f + 4f)
            pg.c.drawText("•", M + 2f, pg.y + 10f, bullet)
            wrapped.forEach { l ->
                pg.c.drawText(l, M + 14f, pg.y + 10f, body)
                pg.y += 13f
            }
            pg.y += 3f
        }

        if (readings.isNotEmpty()) {
            // ---- Datos clave ----
            pg.ensure(140f)
            pg.y += 8f
            val tileW = (CONTENT_W - 3 * 8f) / 4f
            fun tile(i: Int, top: Float, label: String, value: String, sub: String) {
                val x = M + i * (tileW + 8f)
                pg.c.drawRoundRect(RectF(x, top, x + tileW, top + 54f), 8f, 8f, fill(Color.rgb(246, 246, 249)))
                pg.c.drawText(label, x + 9f, top + 15f, paint(8f, muted))
                pg.c.drawText(value, x + 9f, top + 35f, paint(16f, bold = true))
                pg.c.drawText(sub, x + 9f, top + 47f, paint(7.5f, muted))
            }
            fun avgText(a: Avg?) = a?.toString() ?: "—"
            fun countText(a: Avg?) = if (a == null) "sin tomas" else "mmHg · ${a.count} tomas"
            val dShort = DateTimeFormatter.ofPattern("d MMM", ES)
            tile(0, pg.y, "Promedio del mes", avgText(stats.all), countText(stats.all))
            tile(1, pg.y, "Promedio mañana", avgText(stats.morning), countText(stats.morning))
            tile(2, pg.y, "Promedio noche", avgText(stats.night), countText(stats.night))
            tile(3, pg.y, "Pulso promedio", stats.pulse?.toString() ?: "—", "latidos por minuto")
            pg.y += 62f
            tile(0, pg.y, "Días con registro", "${stats.days} de ${month.lengthOfMonth()}", "${stats.count} tomas en total")
            tile(1, pg.y, "Más alta", stats.highest?.let { "${it.sys}/${it.dia}" } ?: "—", stats.highest?.let { it.dateTime.format(dShort) + " · " + it.slot.label.lowercase() } ?: "")
            tile(2, pg.y, "Más baja", stats.lowest?.let { "${it.sys}/${it.dia}" } ?: "—", stats.lowest?.let { it.dateTime.format(dShort) + " · " + it.slot.label.lowercase() } ?: "")
            tile(3, pg.y, "En rango normal", "${stats.percent(BpCategory.NORMAL)} %", "< 130/80 mmHg")
            pg.y += 66f

            // ---- Distribución ----
            pg.ensure(70f)
            pg.heading("Distribución por categoría")
            var bx = M
            BpCategory.entries.forEach { cat ->
                val n = stats.categories[cat] ?: 0
                if (n > 0) {
                    val w = CONTENT_W * n / stats.count
                    pg.c.drawRect(bx, pg.y, bx + w, pg.y + 9f, fill(cat.argb.toInt()))
                    bx += w
                }
            }
            pg.y += 20f
            legend(pg, BpCategory.entries.map { it.argb.toInt() to "${it.shortLabel} ${stats.percent(it)}%" })

            // ---- Evolución diaria ----
            pg.ensure(235f)
            pg.heading("Evolución día a día (mmHg)")
            drawChart(pg.c, RectF(M, pg.y, W - M, pg.y + 170f), readings, month)
            pg.y += 182f
            legend(pg, listOf(sysColor to "Sistólica", diaColor to "Diastólica", refColor to "Umbral en casa 135/85"))

            // ---- Por semana ----
            pg.ensure(195f)
            pg.heading("Promedio por semana (de la mínima a la máxima)")
            drawWeekly(pg.c, RectF(M, pg.y, W - M, pg.y + 150f), Narrative.weeks(month, readings))
            pg.y += 160f

            // ---- Tabla ----
            pg.ensure(80f)
            pg.heading("Detalle de tomas")
            pg.y = tableHeader(pg.c, pg.y)
            val rowH = 16f
            val cell = paint(8.5f)
            val cellR = paint(8.5f, align = Paint.Align.RIGHT)
            val cellBold = paint(8.5f, bold = true, align = Paint.Align.RIGHT)
            val fDate = DateTimeFormatter.ofPattern("EEE dd/MM", ES)
            val fTime = DateTimeFormatter.ofPattern("HH:mm")
            val shade = fill(Color.rgb(247, 247, 250))
            readings.forEachIndexed { i, r ->
                if (pg.y + rowH > LIMIT) {
                    pg.newPage(true)
                    pg.y = tableHeader(pg.c, pg.y)
                }
                val c = pg.c
                val y = pg.y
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
                c.drawCircle(cols[6].x + 9f, y + 8f, 3.5f, fill(cat.argb.toInt()))
                c.drawText(cat.label, cols[6].x + 17f, base, cell)
                c.drawText(fit(r.note, cell, cols[7].w - 10f), cols[7].x + 6f, base, cell)
                pg.y += rowH
            }
        }

        // ---- Remedios ----
        if (medStats.isNotEmpty()) {
            pg.ensure(100f)
            pg.heading("Remedios del mes")
            val days = month.lengthOfMonth()
            val box = 12f
            val gap = 2.5f
            medStats.forEach { s ->
                pg.ensure(62f)
                val c = pg.c
                c.drawText(s.med.label, M, pg.y + 10f, paint(10f, bold = true))
                c.drawText("Horarios: ${s.med.timesLabel}", M, pg.y + 23f, paint(8.5f, muted))
                val pctText = "${s.taken} de ${s.scheduled} tomas registradas · ${s.percent} %"
                c.drawText(pctText, W - M, pg.y + 10f, paint(9.5f, bold = true, align = Paint.Align.RIGHT))
                val barW = 150f
                val bx0 = W - M - barW
                c.drawRoundRect(RectF(bx0, pg.y + 16f, W - M, pg.y + 22f), 3f, 3f, fill(naColor))
                c.drawRoundRect(RectF(bx0, pg.y + 16f, bx0 + barW * s.percent / 100f, pg.y + 22f), 3f, 3f, fill(if (s.percent >= 80) okColor else partialColor))
                // Grilla de días.
                val gy = pg.y + 30f
                for (d in 1..days) {
                    val x = M + (d - 1) * (box + gap)
                    val mark = Adherence.dayMark(s.med, logs, month.atDay(d), now)
                    val color = when (mark) {
                        DayMark.ALL -> okColor
                        DayMark.PARTIAL, DayMark.PENDING -> partialColor
                        DayMark.NONE -> missColor
                        DayMark.NOT_APPLICABLE -> naColor
                    }
                    c.drawRoundRect(RectF(x, gy, x + box, gy + box), 2.5f, 2.5f, fill(color))
                    if (d == 1 || d % 5 == 0 || d == days) {
                        c.drawText("$d", x + box / 2, gy + box + 9f, paint(6.5f, muted, align = Paint.Align.CENTER))
                    }
                }
                pg.y += 60f
            }
            legend(pg, listOf(okColor to "Todas las tomas", partialColor to "Algunas", missColor to "Ninguna", naColor to "Sin datos / futuro"))
        }

        // ---- Peso ----
        val ws = com.underpressure.app.data.WeightStats.of(weights)
        if (ws != null) {
            pg.ensure(230f)
            pg.heading("Peso del mes (kg)")
            val bmi = com.underpressure.app.data.Bmi.of(ws.last.kg, heightCm)
            val info = buildString {
                append("${ws.count} registros · promedio ${com.underpressure.app.data.kgText(ws.avg)} kg · ")
                append("mínimo ${com.underpressure.app.data.kgText(ws.min.kg)} · máximo ${com.underpressure.app.data.kgText(ws.max.kg)} · ")
                append("cambio en el mes ${com.underpressure.app.data.kgDelta(ws.change)}")
                if (bmi != null) append(" · IMC ${com.underpressure.app.data.Bmi.text(bmi)} (${com.underpressure.app.data.Bmi.category(bmi)})")
            }
            wrap(info, paint(9f), CONTENT_W).forEach { l ->
                pg.c.drawText(l, M, pg.y + 10f, paint(9f))
                pg.y += 13f
            }
            pg.y += 6f
            if (weights.size >= 2) {
                drawWeight(pg.c, RectF(M, pg.y, W - M, pg.y + 150f), weights, month)
                pg.y += 160f
            }
        }

        // ---- Nota de referencia ----
        val notes = listOf(
            "Categorías del Consenso Argentino de Hipertensión Arterial 2025 (SAHA, SAC, FAC): Normal < 130/80 · Limítrofe 130–139 u 80–89 ·",
            "HTA nivel 1 140–159 o 90–99 · HTA nivel 2 ≥ 160 o ≥ 100 mmHg. En casa (MDPA) se considera elevado un promedio ≥ 135/85.",
            "“Muy alta” (≥ 180 o ≥ 110) es un aviso de la app para volver a medir. Este registro no reemplaza la evaluación de tu médico.",
        )
        pg.ensure(50f)
        pg.y += 14f
        notes.forEach {
            pg.c.drawText(it, M, pg.y, paint(7.5f, muted))
            pg.y += 11f
        }

        pg.finish()
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
    }

    private fun legend(pg: Pager, items: List<Pair<Int, String>>) {
        pg.ensure(16f)
        var x = M
        items.forEach { (color, label) ->
            pg.c.drawCircle(x + 4f, pg.y - 3f, 3.5f, fill(color))
            val p = paint(8f, muted)
            pg.c.drawText(label, x + 11f, pg.y, p)
            x += 11f + p.measureText(label) + 16f
        }
        pg.y += 14f
    }

    private fun tableHeader(c: Canvas, top: Float): Float {
        c.drawRect(M, top, W - M, top + 18f, fill(Color.rgb(38, 50, 56)))
        val hp = paint(8.5f, Color.WHITE, bold = true)
        val hpR = paint(8.5f, Color.WHITE, bold = true, align = Paint.Align.RIGHT)
        cols.forEach { col ->
            if (col.right) c.drawText(col.title, col.x + col.w - 6f, top + 12.5f, hpR)
            else c.drawText(col.title, col.x + 6f, top + 12.5f, hp)
        }
        return top + 18f
    }

    private fun wrap(text: String, p: Paint, maxW: Float): List<String> {
        val out = mutableListOf<String>()
        var current = ""
        for (word in text.split(' ')) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (p.measureText(candidate) <= maxW) current = candidate
            else {
                if (current.isNotEmpty()) out += current
                current = word
            }
        }
        if (current.isNotEmpty()) out += current
        return out
    }

    private fun fit(text: String, p: Paint, maxW: Float): String {
        if (p.measureText(text) <= maxW) return text
        var end = text.length
        while (end > 0 && p.measureText(text.substring(0, end) + "…") > maxW) end--
        return text.substring(0, end) + "…"
    }

    private fun axis(c: Canvas, left: Float, right: Float, top: Float, bottom: Float, lo: Int, hi: Int, labelX: Float): (Int) -> Float {
        fun y(v: Int) = bottom - (v - lo).toFloat() / (hi - lo) * (bottom - top)
        val gridP = Paint().apply { color = line; strokeWidth = 0.6f }
        val labelP = paint(7.5f, muted)
        for (v in lo..hi step 20) {
            c.drawLine(left, y(v), right, y(v), gridP)
            c.drawText("$v", labelX, y(v) + 3f, labelP)
        }
        val refP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = refColor
            strokeWidth = 1f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
        }
        for (ref in listOf(com.underpressure.app.data.HomeThreshold.SYS, com.underpressure.app.data.HomeThreshold.DIA)) {
            if (ref in lo..hi) c.drawPath(Path().apply { moveTo(left, y(ref)); lineTo(right, y(ref)) }, refP)
        }
        return ::y
    }

    private fun drawChart(c: Canvas, box: RectF, readings: List<Reading>, month: YearMonth) {
        val (lo, hi) = ChartMath.range(readings)
        val left = box.left + 26f
        val right = box.right - 4f
        val top = box.top + 4f
        val bottom = box.bottom - 16f
        val y = axis(c, left, right, top, bottom, lo, hi, box.left)
        fun x(r: Reading) = left + ChartMath.dayFraction(r, month) * (right - left)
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
            val dot = fill(color)
            readings.forEach { r -> c.drawCircle(x(r), y(value(r)), 2.3f, dot) }
        }
        series({ it.sys }, sysColor)
        series({ it.dia }, diaColor)
    }

    /** Peso a lo largo del mes. */
    private fun drawWeight(c: Canvas, box: RectF, entries: List<com.underpressure.app.data.WeightEntry>, month: YearMonth) {
        val sorted = entries.sortedBy { it.timestamp }
        val minKg = sorted.minOf { it.kg }
        val maxKg = sorted.maxOf { it.kg }
        val step = if (maxKg - minKg > 8) 2.0 else 1.0
        val lo = Math.floor((minKg - 0.5) / step) * step
        val hi = maxOf(Math.ceil((maxKg + 0.5) / step) * step, lo + 2 * step)
        val left = box.left + 30f
        val right = box.right - 4f
        val top = box.top + 6f
        val bottom = box.bottom - 16f
        fun y(v: Double) = (bottom - (v - lo) / (hi - lo) * (bottom - top)).toFloat()
        val days = month.lengthOfMonth()
        fun x(e: com.underpressure.app.data.WeightEntry): Float {
            val t = e.dateTime
            return left + ((t.dayOfMonth - 1) + (t.hour * 60 + t.minute) / 1440f) / days * (right - left)
        }
        val gridP = Paint().apply { color = line; strokeWidth = 0.6f }
        val labelP = paint(7.5f, muted)
        var v = lo
        while (v <= hi + 1e-6) {
            c.drawLine(left, y(v), right, y(v), gridP)
            c.drawText(com.underpressure.app.data.kgText(v).removeSuffix(",0"), box.left, y(v) + 3f, labelP)
            v += step
        }
        for (d in 1..days) {
            if (d == 1 || d % 5 == 0 || d == days) {
                val xx = left + (d - 0.5f) / days * (right - left)
                c.drawText("$d", xx, box.bottom - 3f, paint(7.5f, muted, align = Paint.Align.CENTER))
            }
        }
        val purple = Color.rgb(126, 87, 194)
        val path = Path()
        sorted.forEachIndexed { i, e -> if (i == 0) path.moveTo(x(e), y(e.kg)) else path.lineTo(x(e), y(e.kg)) }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = purple; strokeWidth = 1.6f; style = Paint.Style.STROKE })
        val dot = fill(purple)
        val valueP = paint(7f, ink, align = Paint.Align.CENTER)
        sorted.forEach { e ->
            c.drawCircle(x(e), y(e.kg), 2.4f, dot)
            if (sorted.size <= 12) c.drawText(com.underpressure.app.data.kgText(e.kg), x(e), y(e.kg) - 5f, valueP)
        }
    }

    /** Barras flotantes por semana: de la mínima promedio a la máxima promedio. */
    private fun drawWeekly(c: Canvas, box: RectF, weeks: List<WeekAvg>) {
        val data = weeks.mapNotNull { it.avg }
        val lo = Math.floorDiv(minOf(60, (data.minOfOrNull { it.dia } ?: 70) - 10), 20) * 20
        val hi = Math.floorDiv(maxOf(160, (data.maxOfOrNull { it.sys } ?: 140) + 15) + 19, 20) * 20
        val left = box.left + 26f
        val right = box.right - 4f
        val top = box.top + 12f
        val bottom = box.bottom - 18f
        val y = axis(c, left, right, top, bottom, lo, hi, box.left)
        val slot = (right - left) / weeks.size
        val label = paint(8f, muted, align = Paint.Align.CENTER)
        val value = paint(8.5f, bold = true, align = Paint.Align.CENTER)
        weeks.forEachIndexed { i, w ->
            val cx = left + slot * (i + 0.5f)
            c.drawText("Días ${w.label}", cx, box.bottom - 4f, label)
            val a = w.avg
            if (a == null) {
                c.drawText("sin datos", cx, (top + bottom) / 2, paint(7.5f, muted, align = Paint.Align.CENTER))
                return@forEachIndexed
            }
            val bw = minOf(24f, slot * 0.4f)
            val ySys = y(a.sys)
            val yDia = y(a.dia)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, ySys, 0f, yDia, sysColor, diaColor, Shader.TileMode.CLAMP)
                alpha = 220
            }
            c.drawRoundRect(RectF(cx - bw / 2, ySys, cx + bw / 2, maxOf(yDia, ySys + 1f)), bw / 2, bw / 2, p)
            c.drawText("${a.sys}", cx, ySys - 4f, value)
            c.drawText("${a.dia}", cx, yDia + 11f, value)
            c.drawText("${a.count} tomas", cx + bw / 2 + 4f + 20f, (ySys + yDia) / 2 + 3f, paint(7f, muted, align = Paint.Align.CENTER))
        }
    }
}
