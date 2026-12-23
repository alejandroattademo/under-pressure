package com.underpressure.app.report

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.underpressure.app.data.Prefs
import com.underpressure.app.data.ReadingDb
import com.underpressure.app.data.Repo
import com.underpressure.app.data.Slot
import com.underpressure.app.data.monthTitle
import java.io.File
import java.time.YearMonth
import java.time.format.DateTimeFormatter

object ReportExporter {
    private const val DRIVE_PACKAGE = "com.google.android.apps.docs"
    const val PDF = "application/pdf"
    const val CSV = "text/csv"

    fun pdfName(month: YearMonth, name: String = ""): String {
        val who = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.joinToString("_")
            .filter { it.isLetterOrDigit() || it == '_' || it == '-' }
        return if (who.isBlank()) "UnderPressure_$month.pdf" else "UnderPressure_${who}_$month.pdf"
    }

    private fun dir(ctx: Context) = File(ctx.cacheDir, "reports").apply { mkdirs() }

    /** Genera el PDF del mes (llamar fuera del hilo principal). */
    fun buildPdf(ctx: Context, month: YearMonth): File {
        val f = File(dir(ctx), pdfName(month, Prefs(ctx).reportName))
        val db = ReadingDb.get(ctx)
        PdfReport.write(
            file = f,
            month = month,
            readingsDesc = Repo.forMonth(ctx, month),
            prev = Repo.forMonth(ctx, month.minusMonths(1)),
            meds = db.meds(),
            logs = db.doseLogs(month.atDay(1), month.atEndOfMonth()),
            name = Prefs(ctx).reportName,
            weights = db.weights().filter { it.month == month },
            prevWeights = db.weights().filter { it.month == month.minusMonths(1) },
            heightCm = Prefs(ctx).heightCm,
        )
        return f
    }

    /** Comparte el resumen escrito como texto (WhatsApp, mail, notas…). */
    fun shareText(activity: Activity, text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        activity.startActivity(Intent.createChooser(send, "Compartir resumen"))
    }

    /** Exporta todo el historial a CSV. */
    fun buildCsv(ctx: Context): File {
        val f = File(dir(ctx), "UnderPressure_historial.csv")
        val fDate = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        val fTime = DateTimeFormatter.ofPattern("HH:mm")
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        f.bufferedWriter(Charsets.UTF_8).use { w ->
            w.write(0xFEFF)
            w.write("fecha,hora,momento,sistolica,diastolica,pulso,categoria,nota,origen\n")
            ReadingDb.get(ctx).all().sortedBy { it.timestamp }.forEach { r ->
                val t = r.dateTime
                w.write(
                    listOf(
                        t.format(fDate), t.format(fTime),
                        if (r.slot == Slot.MORNING) "mañana" else "noche",
                        r.sys.toString(), r.dia.toString(), r.pulse?.toString() ?: "",
                        q(r.category.label), q(r.note), r.source,
                    ).joinToString(",") + "\n",
                )
            }
        }
        return f
    }

    private fun uriFor(ctx: Context, f: File): Uri =
        FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)

    private fun sendIntent(ctx: Context, f: File, mime: String, title: String): Intent {
        val uri = uriFor(ctx, f)
        return Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, f.name)
            putExtra(Intent.EXTRA_SUBJECT, title)
            clipData = ClipData.newRawUri(f.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /** Abre directamente "Guardar en Drive"; si Drive no está, muestra el menú de compartir. */
    fun sendToDrive(activity: Activity, f: File, mime: String = PDF, title: String = f.name) {
        val send = sendIntent(activity, f, mime, title)
        try {
            activity.startActivity(Intent(send).setPackage(DRIVE_PACKAGE))
        } catch (e: ActivityNotFoundException) {
            activity.startActivity(Intent.createChooser(send, "Guardar informe"))
        }
    }

    fun share(activity: Activity, f: File, mime: String = PDF, title: String = f.name) {
        activity.startActivity(Intent.createChooser(sendIntent(activity, f, mime, title), "Compartir"))
    }

    fun copyTo(ctx: Context, f: File, target: Uri) {
        ctx.contentResolver.openOutputStream(target)?.use { out -> f.inputStream().use { it.copyTo(out) } }
    }

    fun reportTitle(month: YearMonth) = "Presión arterial · ${monthTitle(month)}"
}
