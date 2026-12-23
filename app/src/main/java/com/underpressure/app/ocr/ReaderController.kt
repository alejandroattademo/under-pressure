package com.underpressure.app.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Recuadro de un valor detectado, en coordenadas de la pantalla. */
data class ViewBox(val label: String, val rect: RectF)

/**
 * Maneja la cámara y lee los números de la pantalla del tensiómetro con dos lectores a la vez:
 * uno propio para dígitos de 7 segmentos y el reconocedor de texto de ML Kit.
 * Las imágenes solo viven en memoria mientras se analizan: nunca se guardan.
 */
class ReaderController(private val appContext: Context) {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var imageCapture: ImageCapture? = null
    private val recent = ArrayDeque<ParsedReading>()

    @Volatile var paused = false
        private set
    @Volatile private var released = false

    /** Tamaño de la vista de la cámara y marco guía, en píxeles de pantalla. */
    @Volatile var viewWidth = 1f
    @Volatile var viewHeight = 1f
    @Volatile var frame = RectF()

    val live = MutableStateFlow<ParsedReading?>(null)
    val boxes = MutableStateFlow<List<ViewBox>>(emptyList())
    val stable = MutableSharedFlow<ParsedReading>(extraBufferCapacity = 1)
    val torchOn = MutableStateFlow(false)
    val zoom = MutableStateFlow(1f)
    val working = MutableStateFlow(false)
    val failed = MutableStateFlow(false)

    fun bind(owner: LifecycleOwner, previewView: PreviewView) {
        val future = ProcessCameraProvider.getInstance(appContext)
        future.addListener({
            if (released) return@addListener
            try {
                val p = future.get()
                provider = p
                val ratio43 = AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
                val preview = Preview.Builder()
                    .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(ratio43).build())
                    .build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(ratio43)
                            .setResolutionStrategy(
                                ResolutionStrategy(Size(1280, 960), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
                            )
                            .build(),
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor) { proxy -> analyze(proxy) }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(ratio43)
                            .setResolutionStrategy(
                                ResolutionStrategy(Size(2560, 1920), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER),
                            )
                            .build(),
                    )
                    .build()
                p.unbindAll()
                camera = try {
                    p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis, capture).also {
                        imageCapture = capture
                    }
                } catch (e: Exception) {
                    imageCapture = null
                    p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                }
                val cam = camera ?: return@addListener
                cam.cameraInfo.torchState.observe(owner) { torchOn.value = it == TorchState.ON }
                cam.cameraInfo.zoomState.observe(owner) { zoom.value = it.zoomRatio }
                // Zoom 2× por defecto: se sostiene el teléfono a ~20 cm, a buena distancia para enfocar.
                val maxZoom = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 2f
                cam.cameraControl.setZoomRatio(min(2f, maxZoom))
                previewView.post { focusAt(previewView, previewView.width / 2f, frame.centerY().takeIf { it > 0f } ?: (previewView.height / 2f)) }
            } catch (e: Exception) {
                failed.value = true
            }
        }, ContextCompat.getMainExecutor(appContext))
    }

    fun focusAt(previewView: PreviewView, x: Float, y: Float) {
        val point = previewView.meteringPointFactory.createPoint(x, y)
        camera?.cameraControl?.startFocusAndMetering(
            FocusMeteringAction.Builder(point).setAutoCancelDuration(4, TimeUnit.SECONDS).build(),
        )
    }

    fun toggleTorch() {
        camera?.cameraControl?.enableTorch(!torchOn.value)
    }

    fun zoomBy(factor: Float) {
        val state = camera?.cameraInfo?.zoomState?.value ?: return
        camera?.cameraControl?.setZoomRatio((state.zoomRatio * factor).coerceIn(state.minZoomRatio, state.maxZoomRatio))
    }

    /** Alterna entre 1×, 2× y 3×. */
    fun cycleZoom() {
        val state = camera?.cameraInfo?.zoomState?.value ?: return
        val next = when {
            state.zoomRatio < 1.5f -> 2f
            state.zoomRatio < 2.5f -> 3f
            else -> 1f
        }
        camera?.cameraControl?.setZoomRatio(next.coerceIn(state.minZoomRatio, state.maxZoomRatio))
    }

    fun pause() {
        paused = true
    }

    fun resume() {
        recent.clear()
        live.value = null
        boxes.value = emptyList()
        paused = false
    }

    fun release() {
        released = true
        paused = true
        provider?.unbindAll()
        executor.execute { recognizer.close() }
        executor.shutdown()
    }

    // ---------- Lectura en vivo ----------

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    private fun analyze(proxy: ImageProxy) {
        val media = proxy.image
        if (paused || released || media == null) {
            proxy.close()
            return
        }
        val rotation = proxy.imageInfo.rotationDegrees
        val upW = if (rotation % 180 == 0) proxy.width else proxy.height
        val upH = if (rotation % 180 == 0) proxy.height else proxy.width
        val frameInImage = frameIn(upW.toFloat(), upH.toFloat(), 0.06f)

        // 1) Lector propio de 7 segmentos, sobre el canal de brillo recortado al marco.
        val seg = try {
            val (gray, left, top, step) = grayCrop(proxy, frameInImage, upW, upH)
            val r = SevenSegmentReader.readReading(gray)
            r.withBoxes(
                r.boxes.map { b ->
                    LabeledBox(
                        b.label,
                        OcrToken(b.box.text, left + b.box.left * step, top + b.box.top * step, left + b.box.right * step, top + b.box.bottom * step),
                    )
                },
            )
        } catch (e: Exception) {
            ParsedReading.EMPTY
        }

        // 2) ML Kit sobre la imagen completa, quedándose con lo que cae dentro del marco.
        recognizer.process(InputImage.fromMediaImage(media, rotation))
            .addOnSuccessListener { text ->
                val tokens = text.tokens().filter { frameInImage.contains(it.cx, it.cy) }
                val ml = DisplayParser.parse(tokens)
                onLive(DisplayParser.combine(seg, ml), upW.toFloat(), upH.toFloat())
            }
            .addOnFailureListener { onLive(seg, upW.toFloat(), upH.toFloat()) }
            .addOnCompleteListener { proxy.close() }
    }

    private data class Crop(val gray: GrayImage, val left: Float, val top: Float, val step: Float)

    /** Recorta el marco del plano Y (brillo), lo endereza y lo reduce a ~320 px de ancho. */
    private fun grayCrop(proxy: ImageProxy, f: RectF, upW: Int, upH: Int): Crop {
        val plane = proxy.planes[0]
        val buf = plane.buffer
        val rs = plane.rowStride
        val ps = plane.pixelStride
        val bw = proxy.width
        val bh = proxy.height
        val rot = proxy.imageInfo.rotationDegrees
        val l = f.left.toInt().coerceIn(0, upW - 2)
        val t = f.top.toInt().coerceIn(0, upH - 2)
        val r = f.right.toInt().coerceIn(l + 1, upW)
        val b = f.bottom.toInt().coerceIn(t + 1, upH)
        val step = max(1, (r - l) / 480)
        val ow = (r - l) / step
        val oh = (b - t) / step
        val out = IntArray(ow * oh)
        for (oy in 0 until oh) for (ox in 0 until ow) {
            var sum = 0
            for (dy in 0 until step) for (dx in 0 until step) {
                val ux = l + ox * step + dx
                val uy = t + oy * step + dy
                val idx = when (rot) {
                    90 -> (bh - 1 - ux) * rs + uy * ps
                    180 -> (bh - 1 - uy) * rs + (bw - 1 - ux) * ps
                    270 -> ux * rs + (bw - 1 - uy) * ps
                    else -> uy * rs + ux * ps
                }
                sum += buf.get(idx).toInt() and 0xFF
            }
            out[oy * ow + ox] = sum / (step * step)
        }
        return Crop(GrayImage(ow, oh, out), l.toFloat(), t.toFloat(), step.toFloat())
    }

    private fun onLive(p: ParsedReading, imgW: Float, imgH: Float) {
        if (paused) return
        live.value = if (p.sys != null || p.dia != null) p else null
        boxes.value = p.boxes.map { ViewBox(it.label, imageToView(it.box, imgW, imgH)) }
        if (!p.confident || !p.hasPressure) return
        recent.addLast(p)
        while (recent.size > 5) recent.removeFirst()
        val last3 = recent.takeLast(3)
        if (last3.size == 3 && last3.all { it.sys == p.sys && it.dia == p.dia }) {
            val pulse = recent.filter { it.sys == p.sys && it.dia == p.dia }
                .mapNotNull { it.pulse }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            recent.clear()
            paused = true
            stable.tryEmit(p.copy(pulse = pulse ?: p.pulse))
        }
    }

    // ---------- Captura manual (mayor resolución, varias pasadas) ----------

    fun capture(onResult: (ParsedReading?) -> Unit) {
        val fallback = live.value
        val ic = imageCapture
        if (ic == null) {
            paused = true
            onResult(fallback)
            return
        }
        paused = true
        working.value = true
        ic.takePicture(executor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val result = try {
                    readStill(image)
                } catch (e: Exception) {
                    null
                } finally {
                    image.close()
                }
                main.post {
                    working.value = false
                    onResult(DisplayParser.pickBest(listOfNotNull(result, fallback)))
                }
            }

            override fun onError(exception: ImageCaptureException) {
                main.post {
                    working.value = false
                    onResult(fallback)
                }
            }
        })
    }

    private fun readStill(image: ImageProxy): ParsedReading? {
        val upright = rotate(image.toBitmap(), image.imageInfo.rotationDegrees)
        val f = frameIn(upright.width.toFloat(), upright.height.toFloat(), 0.06f)
        val l = f.left.roundToInt().coerceIn(0, upright.width - 1)
        val t = f.top.roundToInt().coerceIn(0, upright.height - 1)
        val r = f.right.roundToInt().coerceIn(l + 1, upright.width)
        val b = f.bottom.roundToInt().coerceIn(t + 1, upright.height)
        val framed = downscale(Bitmap.createBitmap(upright, l, t, r - l, b - t), 1400)
        val gray = toGray(framed)

        val seg = SevenSegmentReader.readReading(gray)
        val segSmall = SevenSegmentReader.readReading(toGray(downscale(framed, 480)))
        val mlResults = listOf(framed, grayBitmap(gray)).mapNotNull { recognize(it) }
        val ml = DisplayParser.pickBest(mlResults) ?: ParsedReading.EMPTY
        val bestSeg = DisplayParser.pickBest(listOf(seg, segSmall)) ?: ParsedReading.EMPTY
        return DisplayParser.combine(bestSeg, ml)
    }

    private fun recognize(bmp: Bitmap): ParsedReading? = try {
        val text = Tasks.await(recognizer.process(InputImage.fromBitmap(bmp, 0)), 5, TimeUnit.SECONDS)
        DisplayParser.parse(text.tokens())
    } catch (e: Exception) {
        null
    }

    // ---------- Geometría ----------

    /** Lleva el marco guía (coordenadas de pantalla) a coordenadas de la imagen, como hace FILL_CENTER. */
    private fun frameIn(imgW: Float, imgH: Float, expand: Float): RectF {
        val vw = viewWidth
        val vh = viewHeight
        val fr = frame
        if (fr.isEmpty || vw <= 1f || vh <= 1f) return RectF(0f, 0f, imgW, imgH)
        val scale = max(vw / imgW, vh / imgH)
        val offX = (imgW - vw / scale) / 2f
        val offY = (imgH - vh / scale) / 2f
        val out = RectF(offX + fr.left / scale, offY + fr.top / scale, offX + fr.right / scale, offY + fr.bottom / scale)
        out.inset(-out.width() * expand, -out.height() * expand)
        return out
    }

    /** Inversa de [frameIn]: de la imagen a la pantalla. */
    private fun imageToView(b: OcrToken, imgW: Float, imgH: Float): RectF {
        val vw = viewWidth
        val vh = viewHeight
        val scale = max(vw / imgW, vh / imgH)
        val offX = (imgW - vw / scale) / 2f
        val offY = (imgH - vh / scale) / 2f
        return RectF((b.left - offX) * scale, (b.top - offY) * scale, (b.right - offX) * scale, (b.bottom - offY) * scale)
    }

    private fun Text.tokens(): List<OcrToken> =
        textBlocks.flatMap { block ->
            block.lines.flatMap { line ->
                line.elements.mapNotNull { e ->
                    e.boundingBox?.let { bb ->
                        OcrToken(e.text, bb.left.toFloat(), bb.top.toFloat(), bb.right.toFloat(), bb.bottom.toFloat())
                    }
                }
            }
        }

    // ---------- Utilidades de imagen ----------

    private fun rotate(src: Bitmap, degrees: Int): Bitmap {
        if (degrees % 360 == 0) return src
        val m = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun downscale(src: Bitmap, maxSide: Int): Bitmap {
        val s = max(src.width, src.height)
        if (s <= maxSide) return src
        val k = maxSide.toFloat() / s
        return Bitmap.createScaledBitmap(src, (src.width * k).roundToInt(), (src.height * k).roundToInt(), true)
    }

    private fun toGray(src: Bitmap): GrayImage {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val c = px[i]
            px[i] = ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
        }
        return GrayImage(w, h, px)
    }

    /** Versión en grises con contraste estirado, para darle a ML Kit una segunda oportunidad. */
    private fun grayBitmap(g: GrayImage): Bitmap {
        val hist = IntArray(256)
        for (v in g.px) hist[v]++
        val total = g.px.size
        var acc = 0
        var lo = 0
        while (lo < 255 && acc + hist[lo] < total * 0.02) { acc += hist[lo]; lo++ }
        acc = 0
        var hi = 255
        while (hi > 0 && acc + hist[hi] < total * 0.02) { acc += hist[hi]; hi-- }
        if (hi <= lo) { lo = 0; hi = 255 }
        val range = (hi - lo).toFloat()
        val out = IntArray(total) { i ->
            val v = (((g.px[i] - lo) / range) * 255f).roundToInt().coerceIn(0, 255)
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return Bitmap.createBitmap(out, g.width, g.height, Bitmap.Config.ARGB_8888)
    }
}
