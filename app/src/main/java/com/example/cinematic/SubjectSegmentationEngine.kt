package com.example.cinematic

import android.graphics.Bitmap
import android.graphics.Color
import android.media.Image
import android.os.SystemClock
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.Segmenter
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

data class SegmentationTelemetry(
    val subjectDetected: Boolean = false,
    val latencyMs: Long = 0L,
    val performanceNotice: String? = null
)

/**
 * On-device ML Kit Selfie Segmentation engine optimized for real-time portrait video bokeh
 * on MediaTek Dimensity 7360 Turbo. Runs asynchronously on a decoupled lower-res stream so
 * 1080p/2K/4K recording remains fluid without blocking Camera2 capture frames.
 */
class SubjectSegmentationEngine(
    private val onMaskReady: (bytes: ByteArray, width: Int, height: Int) -> Unit,
    private val onTelemetry: (SegmentationTelemetry) -> Unit
) {
    private val options = SelfieSegmenterOptions.Builder()
        .setDetectorMode(SelfieSegmenterOptions.STREAM_MODE)
        .enableRawSizeMask()
        .build()

    private val segmenter: Segmenter = Segmentation.getClient(options)
    private val isProcessing = AtomicBoolean(false)
    private val isClosed = AtomicBoolean(false)

    // Temporal EMA smoothing buffer to eliminate segmentation flicker & hair-edge chatter
    private var previousAlpha: FloatArray? = null
    private var outputBytes: ByteArray? = null
    private var avgLatencyMs: Float = 18f

    fun processCameraImage(image: Image, rotationDegrees: Int, highDemandMode: Boolean) {
        if (isClosed.get() || !isProcessing.compareAndSet(false, true)) {
            image.close()
            return
        }

        val startMs = SystemClock.elapsedRealtime()
        val width = image.width
        val height = image.height
        val nv21 = try {
            yuv420888ToNv21(image)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed YUV->NV21 conversion", t)
            null
        } finally {
            image.close()
        }

        if (nv21 == null) {
            isProcessing.set(false)
            return
        }

        val inputImage = InputImage.fromByteArray(
            nv21,
            width,
            height,
            rotationDegrees,
            InputImage.IMAGE_FORMAT_NV21
        )

        segmenter.process(inputImage)
            .addOnSuccessListener { mask ->
                if (isClosed.get()) return@addOnSuccessListener
                val maskW = mask.width
                val maskH = mask.height
                val pixelCount = maskW * maskH
                val floatBuf = mask.buffer
                floatBuf.rewind()

                var prev = previousAlpha
                if (prev == null || prev.size != pixelCount) {
                    prev = FloatArray(pixelCount)
                    previousAlpha = prev
                }
                var out = outputBytes
                if (out == null || out.size != pixelCount) {
                    out = ByteArray(pixelCount)
                    outputBytes = out
                }

                var foregroundPixels = 0
                val temporalAlpha = 0.68f
                for (i in 0 until pixelCount) {
                    val rawConf = floatBuf.float.coerceIn(0f, 1f)
                    val smoothed = prev[i] * (1f - temporalAlpha) + rawConf * temporalAlpha
                    prev[i] = smoothed
                    if (smoothed > 0.55f) foregroundPixels++
                    out[i] = (smoothed * 255f).toInt().coerceIn(0, 255).toByte()
                }

                val elapsed = SystemClock.elapsedRealtime() - startMs
                avgLatencyMs = avgLatencyMs * 0.8f + elapsed * 0.2f
                val fgRatio = foregroundPixels.toFloat() / pixelCount.coerceAtLeast(1)
                val notice = when {
                    highDemandMode && avgLatencyMs > 55f ->
                        "AI segmentation at ${avgLatencyMs.toInt()}ms — switch to 1080p 30 FPS for smoother bokeh"
                    avgLatencyMs > 85f ->
                        "Heavy thermal/GPU load (${avgLatencyMs.toInt()}ms) — consider lowering blur radius"
                    else -> null
                }

                // Pass a fresh copy to GL upload thread
                onMaskReady(out.copyOf(), maskW, maskH)
                onTelemetry(
                    SegmentationTelemetry(
                        subjectDetected = fgRatio > 0.035f,
                        latencyMs = avgLatencyMs.toLong(),
                        performanceNotice = notice
                    )
                )
            }
            .addOnFailureListener { e ->
                Log.w(TAG, "Selfie segmentation frame failed: ${e.message}")
            }
            .addOnCompleteListener {
                isProcessing.set(false)
            }
    }

    /**
     * Applies Portrait Bokeh to a captured still photo bitmap using ML Kit Selfie Segmentation.
     */
    suspend fun applyPortraitBokehToBitmap(source: Bitmap, blurAmount: Float): Bitmap {
        if (isClosed.get() || blurAmount <= 0.05f) return source
        return suspendCancellableCoroutine { cont ->
            val input = InputImage.fromBitmap(source, 0)
            segmenter.process(input)
                .addOnSuccessListener { mask ->
                    val result = runCatching {
                        compositeBlurredBackground(source, mask.buffer, mask.width, mask.height, blurAmount)
                    }.getOrDefault(source)
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(source)
                }
        }
    }

    private fun compositeBlurredBackground(
        src: Bitmap,
        maskBuffer: java.nio.ByteBuffer,
        maskW: Int,
        maskH: Int,
        blurAmount: Float
    ): Bitmap {
        val w = src.width
        val h = src.height
        val downScale = (16 * blurAmount).toInt().coerceIn(4, 24)
        val smallW = (w / downScale).coerceAtLeast(24)
        val smallH = (h / downScale).coerceAtLeast(24)
        val blurredSmall = Bitmap.createScaledBitmap(src, smallW, smallH, true)
        val blurredFull = Bitmap.createScaledBitmap(blurredSmall, w, h, true)
        blurredSmall.recycle()

        maskBuffer.rewind()
        val maskFloats = FloatArray(maskW * maskH)
        for (i in maskFloats.indices) {
            maskFloats[i] = maskBuffer.float.coerceIn(0f, 1f)
        }

        val srcPixels = IntArray(w * h)
        val bgPixels = IntArray(w * h)
        val outPixels = IntArray(w * h)
        src.getPixels(srcPixels, 0, w, 0, 0, w, h)
        blurredFull.getPixels(bgPixels, 0, w, 0, 0, w, h)
        blurredFull.recycle()

        for (y in 0 until h) {
            val my = ((y.toFloat() / h) * (maskH - 1)).toInt().coerceIn(0, maskH - 1)
            val rowOffset = y * w
            val maskRowOffset = my * maskW
            for (x in 0 until w) {
                val mx = ((x.toFloat() / w) * (maskW - 1)).toInt().coerceIn(0, maskW - 1)
                val raw = maskFloats[maskRowOffset + mx]
                val alpha = smoothStep(0.30f, 0.78f, raw)
                val sp = srcPixels[rowOffset + x]
                val bp = bgPixels[rowOffset + x]
                val r = (Color.red(sp) * alpha + Color.red(bp) * (1f - alpha)).toInt()
                val g = (Color.green(sp) * alpha + Color.green(bp) * (1f - alpha)).toInt()
                val b = (Color.blue(sp) * alpha + Color.blue(bp) * (1f - alpha)).toInt()
                outPixels[rowOffset + x] = Color.argb(255, r, g, b)
            }
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setPixels(outPixels, 0, w, 0, 0, w, h)
        }
    }

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun yuv420888ToNv21(image: Image): ByteArray {
        val width = image.width
        val height = image.height
        val ySize = width * height
        val uvSize = width * height / 4
        val nv21 = ByteArray(ySize + uvSize * 2)

        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuffer = yPlane.buffer
        val uBuffer = uPlane.buffer
        val vBuffer = vPlane.buffer

        val yRowStride = yPlane.rowStride
        var pos = 0
        if (yRowStride == width) {
            yBuffer.get(nv21, 0, ySize)
            pos = ySize
        } else {
            val row = ByteArray(yRowStride)
            for (r in 0 until height) {
                val toRead = minOf(yRowStride, yBuffer.remaining())
                yBuffer.get(row, 0, toRead)
                System.arraycopy(row, 0, nv21, pos, width)
                pos += width
            }
        }

        val uvRowStride = vPlane.rowStride
        val uvPixelStride = vPlane.pixelStride
        val uvHeight = height / 2
        val uvWidth = width / 2

        for (r in 0 until uvHeight) {
            val rowStart = r * uvRowStride
            for (c in 0 until uvWidth) {
                val idx = rowStart + c * uvPixelStride
                if (idx < vBuffer.limit() && idx < uBuffer.limit() && pos + 1 < nv21.size) {
                    nv21[pos++] = vBuffer.get(idx)
                    nv21[pos++] = uBuffer.get(idx)
                }
            }
        }
        return nv21
    }

    fun close() {
        if (isClosed.compareAndSet(false, true)) {
            runCatching { segmenter.close() }
        }
    }

    companion object {
        private const val TAG = "SubjectSegmentation"
    }
}
