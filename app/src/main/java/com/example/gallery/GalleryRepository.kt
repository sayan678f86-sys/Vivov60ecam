package com.example.gallery

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Queries, inspects, renames, shares, and deletes media saved by V60 Cinema Pro
 * inside Movies/V60CINEMAPRO and Pictures/V60CINEMAPRO using Scoped Storage MediaStore APIs.
 */
class GalleryRepository(private val context: Context) {

    suspend fun loadMediaItems(): List<MediaItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<MediaItem>()
        items += queryImages()
        items += queryVideos()
        items.sortedByDescending { it.dateAddedSec }
    }

    private fun queryImages(): List<MediaItem> {
        val result = mutableListOf<MediaItem>()
        val projection = mutableListOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projection += MediaStore.Images.Media.RELATIVE_PATH
        }

        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
        } else {
            "${MediaStore.Images.Media.DISPLAY_NAME} LIKE ?"
        }
        val selectionArgs = arrayOf("%V60%")

        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection.toTypedArray(),
                selection,
                selectionArgs,
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val wCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
                val hCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
                val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                } else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol).orEmpty()
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    val relPath = if (relCol >= 0) cursor.getString(relCol).orEmpty() else "Pictures/V60CINEMAPRO"
                    result += MediaItem(
                        id = id,
                        uri = uri,
                        displayName = name,
                        isVideo = false,
                        mimeType = cursor.getString(mimeCol) ?: "image/jpeg",
                        sizeBytes = cursor.getLong(sizeCol),
                        dateAddedSec = cursor.getLong(dateCol),
                        width = cursor.getInt(wCol),
                        height = cursor.getInt(hCol),
                        codec = if (name.endsWith(".dng", true)) "RAW DNG" else "JPEG",
                        relativePath = relPath,
                        tags = inferTags(name, isVideo = false)
                    )
                }
            }
        }
        return result
    }

    private fun queryVideos(): List<MediaItem> {
        val result = mutableListOf<MediaItem>()
        val projection = mutableListOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.DURATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projection += MediaStore.Video.Media.RELATIVE_PATH
        }

        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?"
        } else {
            "${MediaStore.Video.Media.DISPLAY_NAME} LIKE ?"
        }
        val selectionArgs = arrayOf("%V60%")

        runCatching {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection.toTypedArray(),
                selection,
                selectionArgs,
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
                val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
                val wCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
                val hCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                } else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol).orEmpty()
                    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    val relPath = if (relCol >= 0) cursor.getString(relCol).orEmpty() else "Movies/V60CINEMAPRO"
                    result += MediaItem(
                        id = id,
                        uri = uri,
                        displayName = name,
                        isVideo = true,
                        mimeType = cursor.getString(mimeCol) ?: "video/mp4",
                        sizeBytes = cursor.getLong(sizeCol),
                        dateAddedSec = cursor.getLong(dateCol),
                        width = cursor.getInt(wCol),
                        height = cursor.getInt(hCol),
                        durationMs = cursor.getLong(durCol),
                        relativePath = relPath,
                        tags = inferTags(name, isVideo = true)
                    )
                }
            }
        }
        return result
    }

    suspend fun enrichVideoMetadata(item: MediaItem): MediaItem = withContext(Dispatchers.IO) {
        if (!item.isVideo) return@withContext item
        var width = item.width
        var height = item.height
        var duration = item.durationMs
        var bitrate = item.bitrateBps
        var fps = item.fps
        var codecLabel = item.codec.ifBlank { "H.264" }

        runCatching {
            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, item.uri)
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: width
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: height
            duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: duration
            bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: bitrate
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val frameCount = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull()
                if (frameCount != null && duration > 0L) {
                    fps = ((frameCount * 1000.0) / duration).toInt().coerceIn(1, 240)
                }
            }
            retriever.release()
        }

        runCatching {
            val extractor = MediaExtractor()
            extractor.setDataSource(context, item.uri, null)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    codecLabel = when (mime) {
                        MediaFormat.MIMETYPE_VIDEO_HEVC -> "H.265 (HEVC)"
                        MediaFormat.MIMETYPE_VIDEO_AVC -> "H.264 (AVC)"
                        else -> mime.removePrefix("video/").uppercase()
                    }
                    if (fmt.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        fps = fmt.getInteger(MediaFormat.KEY_FRAME_RATE)
                    }
                    break
                }
            }
            extractor.release()
        }

        item.copy(
            width = width,
            height = height,
            durationMs = duration,
            bitrateBps = bitrate,
            fps = fps,
            codec = codecLabel
        )
    }

    suspend fun deleteItem(item: MediaItem): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.delete(item.uri, null, null) > 0
        }.getOrDefault(false)
    }

    suspend fun renameItem(item: MediaItem, newBaseName: String): Boolean = withContext(Dispatchers.IO) {
        val clean = newBaseName.trim().replace(Regex("[^a-zA-Z0-9_\\- ]"), "")
        if (clean.isEmpty()) return@withContext false
        val ext = if (item.isVideo) ".mp4" else if (item.displayName.endsWith(".dng", true)) ".dng" else ".jpg"
        val finalName = if (clean.endsWith(ext, true)) clean else "$clean$ext"
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, finalName)
            }
            context.contentResolver.update(item.uri, values, null, null) > 0
        }.getOrDefault(false)
    }

    fun createShareIntent(item: MediaItem): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType
            putExtra(Intent.EXTRA_STREAM, item.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Share ${item.displayName}")
    }

    private fun inferTags(name: String, isVideo: Boolean): Set<GalleryCategory> {
        val set = mutableSetOf(GalleryCategory.ALL)
        set += if (isVideo) GalleryCategory.VIDEOS else GalleryCategory.PHOTOS
        if (name.contains("LOG", ignoreCase = true) || name.contains("FLAT", ignoreCase = true)) {
            set += GalleryCategory.LOG_FLAT
        }
        if (name.contains("CINE", ignoreCase = true) || name.contains("PORTRAIT", ignoreCase = true)) {
            set += GalleryCategory.CINEMATIC
        }
        if (name.contains("FLT", ignoreCase = true) || name.contains("GRADE", ignoreCase = true)) {
            set += GalleryCategory.FILTERED
        }
        return set
    }
}
