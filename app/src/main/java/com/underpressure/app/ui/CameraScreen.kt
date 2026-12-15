package com.underpressure.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.RectF
import android.net.Uri
import android.provider.Settings
import android.view.MotionEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.underpressure.app.data.Slot
import com.underpressure.app.ocr.ParsedReading
import com.underpressure.app.ocr.ReaderController
import kotlin.math.min

/** Marco guía para la pantalla del tensiómetro, en píxeles de la vista. */
private fun guideFrame(size: IntSize): Rect {
    val w = size.width * 0.80f
    val h = min(w * 1.15f, size.height * 0.48f)
    val left = (size.width - w) / 2f
    val top = (size.height - h) / 2f - size.height * 0.06f
    return Rect(left, top, left + w, top + h)
}

@SuppressLint("ClickableViewAccessibility")
@Composable
fun CameraScreen(slot: Slot?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current

    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var asked by remember { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        asked = true
    }
    LaunchedEffect(Unit) { if (!granted) permLauncher.launch(Manifest.permission.CAMERA) }

    val controller = remember { ReaderController(ctx.applicationContext) }
    DisposableEffect(controller) { onDispose { controller.release() } }

    val live by controller.live.collectAsStateWithLifecycle()
    val working by controller.working.collectAsStateWithLifecycle()
    val torch by controller.torchOn.collectAsStateWithLifecycle()
    val failed by controller.failed.collectAsStateWithLifecycle()
    var proposal by remember { mutableStateOf<EditRequest?>(null) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    val frame = remember(boxSize) { guideFrame(boxSize) }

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

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { boxSize = it },
    ) {
        if (granted) {
            AndroidView(
                factory = { c ->
                    PreviewView(c).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        setOnTouchListener { v, e ->
                            if (e.action == MotionEvent.ACTION_UP) {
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
                drawRoundRect(
                    color = if (live?.hasPressure == true) Color(0xFF66BB6A) else Color.White,
                    topLeft = frame.topLeft,
                    size = Size(frame.width, frame.height),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 3.dp.toPx()),
                )
            }
            val density = LocalDensity.current
            val hintTop = with(density) { (frame.top - 44.dp.toPx()).coerceAtLeast(96.dp.toPx()).toDp() }
            Text(
                "Encuadra la pantalla del tensiómetro dentro del marco",
                color = Color.White,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = hintTop)
                    .padding(horizontal = 32.dp),
            )
        } else {
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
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
                            controller.capture { p ->
                                proposal = EditRequest.FromCamera(p ?: ParsedReading.EMPTY, slot)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (working) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(36.dp))
                    } else {
                        Box(Modifier.size(60.dp).clip(CircleShape).background(Color.White))
                    }
                }
                Spacer(Modifier.weight(1f))
            }
            Text(
                "Lee solo, o toca el botón para capturar. Evita reflejos sobre la pantalla.",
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
            live == null -> Text("Buscando números…", color = Color.White)
            else -> {
                Text(
                    "${live.sys ?: "—"} / ${live.dia ?: "—"}",
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                live.pulse?.let {
                    Spacer(Modifier.width(14.dp))
                    Icon(Icons.Filled.Favorite, null, Modifier.size(16.dp), tint = Color(0xFFEF5350))
                    Spacer(Modifier.width(4.dp))
                    Text("$it", color = Color.White, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
