package com.example.photo

enum class PhotoTimerOption(val seconds: Int, val label: String) {
    OFF(0, "Off"),
    SEC_3(3, "3s"),
    SEC_5(5, "5s"),
    SEC_10(10, "10s")
}

data class PhotoCaptureConfig(
    val use200MpMode: Boolean = false,
    val hdrEnabled: Boolean = false,
    val nightModeEnabled: Boolean = false,
    val portraitBokehEnabled: Boolean = false,
    val timer: PhotoTimerOption = PhotoTimerOption.OFF,
    val burstEnabled: Boolean = false,
    val saveUltraHdrIfSupported: Boolean = true,
    val saveRawDngIfSupported: Boolean = false
)

sealed class PhotoCaptureResult {
    data class Success(
        val uriString: String,
        val displayName: String,
        val width: Int,
        val height: Int,
        val isRawSaved: Boolean = false
    ) : PhotoCaptureResult()

    data class Error(val message: String) : PhotoCaptureResult()
}
