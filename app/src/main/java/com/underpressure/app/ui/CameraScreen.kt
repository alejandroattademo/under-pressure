package com.underpressure.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.RectF
import android.net.Uri
import android.provider.Settings
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.underpressure.app.data.Slot
import com.underpressure.app.ocr.ParsedReading
import com.underpressure.app.ocr.ReaderController
import java.util.Locale
import kotlin.math.min

/** Marco guía para la pantalla del tensiómetro, en píxeles de la vista. */
private fun guideFrame(size: IntSize): Rect {
    // Proporción de la pantalla LCD del Omron HEM-7120 (≈ 1 : 1,38) con un poco de aire.
    var w = size.width * 0.72f
    var h = w * 1.38f
    if (h > size.height * 0.56f) {
        h = size.height * 0.56f
        w = h / 1.38f
    }
    val left = (size.width - w) / 2f
    val top = (size.height - h) / 2f - size.height * 0.04f
    return Rect(left, top, left + w, top + h)
}

private val labelColors = mapOf(
    "SYS" to Color(0xFFFF5252),
    "DIA" to Color(0xFF40C4FF),
    "PULSO" to Color(0xFFFF80AB),
)

@SuppressLint("ClickableViewAccessibility")
@Composable
fun CameraScreen(slot: Slot?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by remember { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        asked = true
    }
    LaunchedEffect(Unit) { if (!granted) permLauncher.launch(Manifest.permission.CAMERA) }

    // El lector se usa con el teléfono vertical (la pantalla del Omron es vertical).
    val activity = remember { ctx.findActivity() }
    DisposableEffect(activity) {
        val previous = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        onDispose { activity?.requestedOrientation = previous }
    }
    val portrait = LocalConfiguration.current.orientation != Configuration.ORIENTATION_LANDSCAPE

    val controller = remember { ReaderController(ctx.applicationContext) }
    DisposableEffect(controller) { onDispose { controller.release() } }

    val live by controller.live.collectAsStateWithLifecycle()
    val boxes by controller.boxes.collectAsStateWithLifecycle()
    val working by controller.working.collectAsStateWithLifecycle()
    val torch by controller.torchOn.collectAsStateWithLifecycle()
    val zoom by controller.zoom.collectAsStateWithLifecycle()
    val failed by controller.failed.collectAsStateWithLifecycle()
    var proposal by remember { mutableStateOf<EditRequest?>(null) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val frame = remember(boxSize) { guideFrame(boxSize) }

    // Animaciones: línea de escaneo, "pop" del marco al fijar la lectura.
    val scanT = rememberInfiniteTransition(label = "scan")
    val scanY by scanT.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse), label = "scanY")
    val breathe by scanT.animateFloat(0.55f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "breathe")
    val locked = proposal != null && proposal is EditRequest.FromCamera
    val found = live?.hasPressure == true
    val frameColor by animateColorAsState(
        when {
            locked -> Color(0xFF00E676)
            found -> Color(0xFFB9F6CA)
            else -> Color.White
        },
        tween(250),
        label = "frameColor",
    )
    val pop = remember { Animatable(1f) }
    LaunchedEffect(locked) {
        if (locked) {
            pop.snapTo(1.08f)
            pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 400f))
        }
    }

    LaunchedEffect(controller) {
        controller.stable.collect { p ->
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            proposal = EditRequest.FromCamera(p, slot)
        }
    }
    LaunchedEffect(boxSize) {
        controller.viewWidth = boxSize.width.toFloat()
        controller.viewHeight = boxSize.height.toFloat()
        controller.frame = RectF(frame.left, frame.top, frame.right, frame.bottom)
    }

    BackHandler(enabled = proposal == null) { onClose() }

    val labelPaint = remember(density) {
        android.graphics.Paint().apply {
            isAntiAlias = true
            textSize = with(density) { 13.sp.toPx() }
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
    }
    val guidePaint = remember(density) {
        android.graphics.Paint().apply {
            isAntiAlias = true
            color = Color.White.copy(alpha = 0.55f).toArgb()
            textSize = with(density) { 12.sp.toPx() }
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { boxSize = it },
    ) {
        if (granted && portrait) {
            AndroidView(
                factory = { c ->
                    PreviewView(c).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        val pinch = ScaleGestureDetector(
                            c,
                            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                                override fun onScale(detector: ScaleGestureDetector): Boolean {
                                    controller.zoomBy(detector.scaleFactor)
                                    return true
                                }
                            },
                        )
                        setOnTouchListener { v, e ->
                            pinch.onTouchEvent(e)
                            if (e.action == MotionEvent.ACTION_UP && !pinch.isInProgress) {
                                controller.focusAt(this, e.x, e.y)
                                v.performClick()
                            }
                            true
                        }
                        post { controller.bind(owner, this) }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            Canvas(Modifier.fillMaxSize()) {
                if (frame.width <= 0f) return@Canvas
                val r = 24.dp.toPx()
                val hole = Path().apply {
                    fillType = PathFillType.EvenOdd
                    addRect(Rect(Offset.Zero, size))
                    addRoundRect(RoundRect(frame, CornerRadius(r, r)))
                }
                drawPath(hole, Color.Black.copy(alpha = 0.55f))

                // Guías: dónde va cada número.
                val nc = drawContext.canvas.nativeCanvas
                val gx = frame.left + 12.dp.toPx()
                listOf("SYS" to 0.30f, "DIA" to 0.60f, "PULSO" to 0.88f).forEach { (t, f) ->
                    nc.drawText(t, gx, frame.top + frame.height * f, guidePaint)
                }

                // Línea de escaneo.
                if (!locked) {
                    val y = frame.top + 10.dp.toPx() + scanY * (frame.height - 20.dp.toPx())
                    drawRect(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, frameColor.copy(alpha = 0.35f), Color.Transparent),
                            startY = y - 24.dp.toPx(),
                            endY = y + 24.dp.toPx(),
                        ),
                        topLeft = Offset(frame.left + 6.dp.toPx(), y - 24.dp.toPx()),
                        size = Size(frame.width - 12.dp.toPx(), 48.dp.toPx()),
                    )
                    drawLine(
                        frameColor.copy(alpha = 0.9f),
                        Offset(frame.left + 14.dp.toPx(), y),
                        Offset(frame.right - 14.dp.toPx(), y),
                        strokeWidth = 2.dp.toPx(),
                    )
                }

                // Marco (late suave mientras busca, salta al fijar la lectura).
                scale(pop.value, pivot = frame.center) {
                    drawRoundRect(
                        color = frameColor.copy(alpha = if (found || locked) 1f else breathe),
                        topLeft = frame.topLeft,
                        size = Size(frame.width, frame.height),
                        cornerRadius = CornerRadius(r, r),
                        style = Stroke(width = 3.5.dp.toPx()),
                    )
                }

                // Recuadros de lo que se está leyendo.
                boxes.forEach { b ->
                    val c = labelColors[b.label] ?: Color.White
                    val pad = 6.dp.toPx()
                    drawRoundRect(
                        color = c,
                        topLeft = Offset(b.rect.left - pad, b.rect.top - pad),
                        size = Size(b.rect.width() + 2 * pad, b.rect.height() + 2 * pad),
                        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                        style = Stroke(width = 2.5.dp.toPx()),
                    )
                    labelPaint.color = c.toArgb()
                    nc.drawText(b.label, b.rect.left - pad, b.rect.top - pad - 4.dp.toPx(), labelPaint)
                }
            }
            val hintTop = with(density) { (frame.top - 46.dp.toPx()).coerceAtLeast(96.dp.toPx()).toDp() }
            Text(
                "Encuadra solo la pantalla del tensiómetro, a unos 20 cm",
                color = Color.White,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = hintTop)
                    .padding(horizontal = 32.dp),
            )
        } else if (granted) {
            CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
        } else {
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("📷", fontSize = 48.sp)
                Text(
                    "Necesito la cámara para leer la pantalla del tensiómetro. La foto no se guarda: solo los números.",
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = {
                    if (asked) {
                        ctx.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    } else {
                        permLauncher.launch(Manifest.permission.CAMERA)
                    }
                }) { Text("Dar permiso de cámara") }
            }
        }

        // Barra superior
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver", tint = Color.White)
            }
            Text(
                slot?.let { "Lector · ${it.label}" } ?: "Lector de pantalla",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (granted) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.18f))
                        .clickable { controller.cycleZoom() }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(String.format(Locale.ROOT, "%.1f×", zoom), color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                IconButton(onClick = { controller.toggleTorch() }) {
                    Icon(AppIcons.Flash, "Linterna", tint = if (torch) Color(0xFFFFD54F) else Color.White)
                }
            }
        }

        // Panel inferior
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LiveReading(live, failed)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    controller.pause()
                    proposal = EditRequest.New(slot)
                }, modifier = Modifier.weight(1f)) {
                    Text("Escribir a mano", color = Color.White)
                }
                Box(
                    Modifier
                        .size(78.dp)
                        .clip(CircleShape)
                        .border(4.dp, Color.White, CircleShape)
                        .clickable(enabled = granted && !working) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            controller.capture { p ->
                                proposal = EditRequest.FromCamera(p ?: ParsedReading.EMPTY, slot)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (working) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(36.dp))
                    } else {
                        Box(Modifier.size((56 + 6 * breathe).dp).clip(CircleShape).background(Color.White))
                    }
                }
                Spacer(Modifier.weight(1f))
            }
            Text(
                "Lee solo: cuando los números se ponen verdes, listo. También puedes tocar el botón. Pellizca para hacer zoom.",
                color = Color.White.copy(alpha = 0.75f),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
        }
    }

    proposal?.let { req ->
        ReadingDialog(
            request = req,
            onDismiss = {
                proposal = null
                controller.resume()
            },
            onSaved = {
                proposal = null
                onClose()
            },
            onRetry = if (req is EditRequest.New) null else {
                {
                    proposal = null
                    controller.resume()
                }
            },
        )
    }
}

@Composable
private fun LiveReading(live: ParsedReading?, failed: Boolean) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            failed -> Text("No se pudo abrir la cámara", color = Color.White)
            live == null -> {
                BeatingHeart(18.dp, fast = true)
                Spacer(Modifier.width(8.dp))
                Text("Buscando números…", color = Color.White)
            }
            else -> {
                LiveValue("SYS", live.sys)
                Text(" / ", color = Color.White, style = MaterialTheme.typography.titleLarge)
                LiveValue("DIA", live.dia)
                live.pulse?.let {
                    Spacer(Modifier.width(14.dp))
                    Icon(Icons.Filled.Favorite, null, Modifier.size(16.dp), tint = Color(0xFFFF80AB))
                    Spacer(Modifier.width(4.dp))
                    LiveValue("PULSO", it)
                }
            }
        }
    }
}

@Composable
private fun LiveValue(label: String, value: Int?) {
    AnimatedContent(
        targetState = value,
        transitionSpec = { (slideInVertically { it / 2 } + fadeIn(tween(180))) togetherWith fadeOut(tween(120)) },
        label = "live$label",
    ) { v ->
        Text(
            v?.toString() ?: "—",
            color = labelColors[label] ?: Color.White,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}
