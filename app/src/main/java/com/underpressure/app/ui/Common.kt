package com.underpressure.app.ui

import com.underpressure.app.data.monthTitle
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.underpressure.app.data.BpCategory
import com.underpressure.app.data.ES
import com.underpressure.app.data.Slot
import com.underpressure.app.data.capFirst
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

fun dayTitle(d: LocalDate): String {
    val today = LocalDate.now()
    val base = d.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", ES)).capFirst()
    return when (d) {
        today -> "Hoy · $base"
        today.minusDays(1) -> "Ayer · $base"
        else -> base
    }
}

val BpCategory.color: Color get() = Color(argb)
val Slot.icon: ImageVector get() = if (this == Slot.MORNING) AppIcons.Sun else AppIcons.Moon

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

@Composable
fun UnderPressureTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(ctx)
        Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(primary = Color(0xFFFFB3AE), tertiary = Color(0xFF9ECAFF))
        else -> lightColorScheme(primary = Color(0xFFB3261E), tertiary = Color(0xFF1565C0))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun ScreenHeader(title: String, subtitle: String? = null) {
    Column(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun MonthSelector(month: YearMonth, onChange: (YearMonth) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(month.minusMonths(1)) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Mes anterior")
        }
        Text(
            monthTitle(month),
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        IconButton(onClick = { onChange(month.plusMonths(1)) }, enabled = month < YearMonth.now()) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Mes siguiente")
        }
    }
}

@Composable
fun CategoryBadge(cat: BpCategory) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(cat.color.copy(alpha = 0.15f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(cat.color))
        Text(cat.label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun Dot(color: Color, size: Int = 10) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(color))
}

@Composable
fun HSpace(w: Int) = Spacer(Modifier.width(w.dp))

object AppIcons {
    private fun icon(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach { addPath(addPathNodes(it), fill = SolidColor(Color.Black)) }
        }.build()

    val Camera: ImageVector by lazy {
        icon(
            "Camera",
            "M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4z",
            "M9 2 7.17 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2h-3.17L15 2H9zm3 15c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5z",
        )
    }
    val Sun: ImageVector by lazy {
        icon(
            "Sun",
            "M12 7.5a4.5 4.5 0 1 0 0 9a4.5 4.5 0 1 0 0-9z",
            "M11 1h2v3.5h-2z", "M11 19.5h2V23h-2z", "M1 11h3.5v2H1z", "M19.5 11H23v2h-3.5z",
            "M15.9 17.3L17.3 15.9L19.4 18L18 19.4z", "M8.1 6.7L6.7 8.1L4.6 6L6 4.6z",
            "M15.9 6.7L17.3 8.1L19.4 6L18 4.6z", "M8.1 17.3L6.7 15.9L4.6 18L6 19.4z",
        )
    }
    val Moon: ImageVector by lazy {
        icon(
            "Moon",
            "M12 3c-4.97 0-9 4.03-9 9s4.03 9 9 9 9-4.03 9-9c0-.46-.04-.92-.1-1.36-.98 1.37-2.58 2.26-4.4 2.26-2.98 0-5.4-2.42-5.4-5.4 0-1.81.89-3.42 2.26-4.4-.44-.06-.9-.1-1.36-.1z",
        )
    }
    val Report: ImageVector by lazy {
        icon(
            "Report",
            "M14 2H6c-1.1 0-1.99.9-1.99 2L4 20c0 1.1.89 2 1.99 2H18c1.1 0 2-.9 2-2V8l-6-6zm2 16H8v-2h8v2zm0-4H8v-2h8v2zm-3-5V3.5L18.5 9H13z",
        )
    }
    val CloudUpload: ImageVector by lazy {
        icon(
            "CloudUpload",
            "M19.35 10.04C18.67 6.59 15.64 4 12 4 9.11 4 6.6 5.64 5.35 8.04 2.34 8.36 0 10.91 0 14c0 3.31 2.69 6 6 6h13c2.76 0 5-2.24 5-5 0-2.64-2.05-4.78-4.65-4.96zM14 13v4h-4v-4H7l5-5 5 5h-3z",
        )
    }
    val Alarm: ImageVector by lazy {
        icon(
            "Alarm",
            "M22 5.72l-4.6-3.86-1.29 1.53 4.6 3.86L22 5.72zM7.88 3.39L6.6 1.86 2 5.71l1.29 1.53 4.59-3.85zM12.5 8H11v6l4.75 2.85.75-1.23-4-2.37V8zM12 4c-4.97 0-9 4.03-9 9s4.02 9 9 9c4.97 0 9-4.03 9-9s-4.03-9-9-9zm0 16c-3.87 0-7-3.13-7-7s3.13-7 7-7 7 3.13 7 7-3.13 7-7 7z",
        )
    }
    val Flash: ImageVector by lazy { icon("Flash", "M7 2v11h3v9l7-12h-4l4-8z") }
    val Scale: ImageVector by lazy {
        icon(
            "Scale",
            "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2zM5 5v14h14V5H5z",
            "M12 6.5a5.5 5.5 0 0 0-5.5 5.5h2.2a3.3 3.3 0 0 1 6.6 0h2.2A5.5 5.5 0 0 0 12 6.5z",
            "M11.2 12.3l2.5-3.9 1 0.6-2.2 4.1z",
            "M8 15.5h8V17H8z",
        )
    }
    val Pill: ImageVector by lazy {
        icon(
            "Pill",
            "M6 3h12v2H6zM17 6H7c-1.1 0-2 .9-2 2v11c0 1.1.9 2 2 2h10c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2zm-1 9h-2.5v2.5h-3V15H8v-3h2.5V9.5h3V12H16v3z",
        )
    }
}

/** Explicación breve de una categoría de presión (y, si se pasa una toma, qué valor la define). */
@Composable
fun CategoryInfoDialog(cat: BpCategory, sys: Int? = null, dia: Int? = null, onDismiss: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "${com.underpressure.app.data.Gamification.heart(cat)} ${cat.label}" +
                    if (sys != null && dia != null) " · $sys/$dia" else "",
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (sys != null && dia != null) com.underpressure.app.data.BpExplain.full(sys, dia)
                    else com.underpressure.app.data.BpExplain.summary(cat),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Referencia: Consenso Argentino de Hipertensión Arterial 2025 (SAHA, SAC, FAC). Es orientativo y no reemplaza la consulta con tu médico.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Entendido") } },
    )
}
