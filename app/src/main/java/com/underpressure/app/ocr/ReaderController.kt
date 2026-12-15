package com.underpressure.app.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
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
import kotlin.math.roundToInt

/**
 * Maneja la cámara y lee los números de la pantalla del tensiómetro.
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
    val stable = MutableSharedFlow<ParsedReading>(extraBufferCapacity = 1)
    val torchOn = MutableStateFlow(false)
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
                camera?.cameraInfo?.torchState?.observe(owner) { torchOn.value = it == TorchState.ON }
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

    fun pause() {
        paused = true
    }

    fun resume() {
        recent.clear()
        live.value = null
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
        val frameInImage = frameIn(upW.toFloat(), upH.toFloat(), 0.10f)
        recognizer.process(InputImage.fromMediaImage(media, rotation))
            .addOnSuccessListener { text ->
                val tokens = text.tokens()
                val inside = tokens.filter { frameInImage.contains(it.cx, it.cy) }
                var parsed = DisplayParser.parse(inside)
                if (!parsed.hasPressure) parsed = DisplayParser.parse(tokens).copy(confident = false)
                onLive(parsed)
            }
            .addOnCompleteListener { proxy.close() }
    }

    private fun onLive(p: ParsedReading) {
        if (paused) return
        live.value = if (p.sys != null || p.dia != null) p else null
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
        val f = frameIn(upright.width.toFloat(), upright.height.toFloat(), 0.08f)
        val l = f.left.roundToInt().coerceIn(0, upright.width - 1)
        val t = f.top.roundToInt().coerceIn(0, upright.height - 1)
        val r = f.right.roundToInt().coerceIn(l + 1, upright.width)
        val b = f.bottom.roundToInt().coerceIn(t + 1, upright.height)
        val framed = downscale(Bitmap.createBitmap(upright, l, t, r - l, b - t), 1600)
        val gray = stretchGray(framed)
        val variants = listOf(framed, gray, soften(gray))
        val results = variants.mapNotNull { recognize(it) }.toMutableList()
        var best = DisplayParser.pickBest(results)
        if (best?.hasPressure != true) {
            recognize(downscale(upright, 1600))?.let {
                results += it.copy(confident = false)
                best = DisplayParser.pickBest(results)
            }
        }
        return best
    }

    private fun recognize(bmp: Bitmap): ParsedReading? = try {
        val text = Tasks.await(recognizer.process(InputImage.fromBitmap(bmp, 0)), 5, TimeUnit.SECONDS)
        DisplayParser.parse(text.tokens())
    } catch (e: Exception) {
        null
    }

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

    /** Escala de grises con contraste estirado (percentiles 2–98). */
    private fun stretchGray(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val hist = IntArray(256)
        val lum = IntArray(px.size)
        for (i in px.indices) {
            val c = px[i]
            val y = ((c shr 16 and 0xFF) * 299 + (c shr 8 and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
            lum[i] = y
            hist[y]++
        }
        val total = px.size
        var acc = 0
        var lo = 0
        while (lo < 255 && acc + hist[lo] < total * 0.02) { acc += hist[lo]; lo++ }
        acc = 0
        var hi = 255
        while (hi > 0 && acc + hist[hi] < total * 0.02) { acc += hist[hi]; hi-- }
        if (hi <= lo) { lo = 0; hi = 255 }
        val range = (hi - lo).toFloat()
        for (i in px.indices) {
            val v = (((lum[i] - lo) / range) * 255f).roundToInt().coerceIn(0, 255)
            px[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /** Desenfoque suave que une los segmentos separados de los dígitos LCD. */
    private fun soften(src: Bitmap): Bitmap {
        val small = Bitmap.createScaledBitmap(src, max(1, src.width / 3), max(1, src.height / 3), true)
        val back = Bitmap.createScaledBitmap(small, src.width, src.height, true)
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val contrast = 1.4f
        val shift = (-0.5f * contrast + 0.5f) * 255f
        val cm = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, shift,
                0f, contrast, 0f, 0f, shift,
                0f, 0f, contrast, 0f, shift,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        Canvas(out).drawBitmap(back, 0f, 0f, Paint().apply { colorFilter = ColorMatrixColorFilter(cm) })
        return out
    }
}
