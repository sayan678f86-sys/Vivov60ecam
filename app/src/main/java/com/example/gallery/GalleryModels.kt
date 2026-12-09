package com.example.gallery

import android.net.Uri

enum class GalleryCategory(val label: String) {
    ALL("All"),
    PHOTOS("Photos"),
    VIDEOS("Videos"),
    LOG_FLAT("LOG / Flat"),
    CINEMATIC("Cinematic"),
    FILTERED("Filtered")
}

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val isVideo: Boolean,
    val mimeType: String,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long = 0L,
    val fps: Int = 0,
    val bitrateBps: Int = 0,
    val codec: String = "",
    val relativePath: String = "",
    val tags: Set<GalleryCategory> = emptySet()
) {
    val resolutionLabel: String
        get() = when {
            width >= 3840 || height >= 3840 -> "4K"
            width >= 2560 || height >= 2560 -> "2K"
            width >= 1920 || height >= 1920 -> "1080p"
            width > 0 && height > 0 -> "${width}×${height}"
            else -> "--"
        }

    val badgeText: String?
        get() = when {
            GalleryCategory.LOG_FLAT in tags -> "LOG"
            GalleryCategory.CINEMATIC in tags -> "CINE"
            displayName.contains("SLOMO", ignoreCase = true) -> "SLO-MO"
            displayName.contains("TLAPSE", ignoreCase = true) -> "TIMELAPSE"
            displayName.contains("200MP", ignoreCase = true) -> "200MP"
            GalleryCategory.FILTERED in tags -> "GRADE"
            else -> null
        }
}
