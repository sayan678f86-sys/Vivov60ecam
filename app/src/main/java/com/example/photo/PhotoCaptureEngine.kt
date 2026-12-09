package com.example.photo

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.DngCreator
import android.media.Image
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.example.cinematic.SubjectSegmentationEngine
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Handles saving high-resolution Camera2 JPEG / Ultra HDR / RAW DNG photos
 * directly to Pictures/V60CINEMAPRO via MediaStore without unnecessary recompression.
 */
class PhotoCaptureEngine(
    private val context: Context,
    private val segmentationEngine: SubjectSegmentationEngine
) {
    suspend fun saveJpegBytes(
        jpegBytes: ByteArray,
        prefix: String,
        applyPortraitBokeh: Boolean,
        bokehStrength: Float,
        mirrorFront: Boolean
    ): PhotoCaptureResult = withContext(Dispatchers.IO) {
        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
            val displayName = "${prefix}_$timestamp.jpg"

            val finalBytes: ByteArray
            var width = 0
            var height = 0

            if (applyPortraitBokeh && bokehStrength > 0.05f) {
                val decoded = decodeOrientedBitmap(jpegBytes, mirrorFront)
                if (decoded != null) {
                    val bokehBitmap = segmentationEngine.applyPortraitBokehToBitmap(decoded, bokehStrength)
                    width = bokehBitmap.width
                    height = bokehBitmap.height
                    val out = ByteArrayOutputStream()
                    bokehBitmap.compress(Bitmap.CompressFormat.JPEG, 96, out)
                    finalBytes = out.toByteArray()
                    if (bokehBitmap !== decoded) bokehBitmap.recycle()
                    decoded.recycle()
                } else {
                    finalBytes = jpegBytes
                }
            } else {
                // Preserve original sensor JPEG bitstream without unnecessary recompression!
                finalBytes = jpegBytes
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size, opts)
                width = opts.outWidth
                height = opts.outHeight
            }

            val savedUri = writeBytesToMediaStore(
                bytes = finalBytes,
                displayName = displayName,
                mimeType = "image/jpeg"
            ) ?: return@withContext PhotoCaptureResult.Error("Failed to write image to MediaStore")

            PhotoCaptureResult.Success(
                uriString = savedUri.toString(),
                displayName = displayName,
                width = width,
                height = height
            )
        } catch (t: Throwable) {
            PhotoCaptureResult.Error(t.message ?: "Photo save error")
        }
    }

    suspend fun saveRawDng(
        image: Image,
        characteristics: CameraCharacteristics,
        captureResult: CaptureResult
    ): Uri? = withContext(Dispatchers.IO) {
        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val displayName = "V60_RAW_$timestamp.dng"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/x-adobe-dng")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/V60CINEMAPRO"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext null
            context.contentResolver.openOutputStream(uri)?.use { os ->
                DngCreator(characteristics, captureResult).use { creator ->
                    creator.writeImage(os, image)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                context.contentResolver.update(uri, done, null, null)
            }
            uri
        } catch (_: Throwable) {
            null
        } finally {
            image.close()
        }
    }

    private fun decodeOrientedBitmap(bytes: ByteArray, mirrorX: Boolean): Bitmap? {
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val exif = runCatching { ExifInterface(ByteArrayInputStream(bytes)) }.getOrNull()
        val orientation = exif?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        ) ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        }
        if (mirrorX) {
            matrix.postScale(-1f, 1f)
        }
        if (matrix.isIdentity) return raw
        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (rotated !== raw) raw.recycle()
        return rotated
    }

    private fun writeBytesToMediaStore(
        bytes: ByteArray,
        displayName: String,
        mimeType: String
    ): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/V60CINEMAPRO"
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return null
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            val finalize = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            context.contentResolver.update(uri, finalize, null, null)
            uri
        } else {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                "V60CINEMAPRO"
            ).apply { mkdirs() }
            val file = File(dir, displayName)
            file.writeBytes(bytes)
            Uri.fromFile(file)
        }
    }
}
