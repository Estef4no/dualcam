package com.dualcam.app.camera

import android.net.Uri

enum class DualLayout(val label: String) {
    PIP("PiP"),
    SPLIT_SCREEN("50/50")
}

enum class CaptureMode(val label: String) {
    PHOTO("FOTO"),
    VIDEO("VIDEO")
}

enum class CameraPairMode(val label: String) {
    FRONT_AND_BACK("Frontal + Trasera"),
    DUAL_BACK("Doble Trasera")
}

enum class DualModeStatus {
    INITIALIZING,
    CONCURRENT_HARDWARE,
    SEQUENTIAL_FALLBACK,
    ERROR
}

data class DualCamUiState(
    val status: DualModeStatus = DualModeStatus.INITIALIZING,
    val layout: DualLayout = DualLayout.PIP,
    val captureMode: CaptureMode = CaptureMode.PHOTO,
    val pairMode: CameraPairMode = CameraPairMode.FRONT_AND_BACK,
    val supportsDualBack: Boolean = false,
    val isSwapped: Boolean = false,
    val isRecording: Boolean = false,
    val isCapturingPhoto: Boolean = false,
    val recordingSeconds: Long = 0L,
    val isTorchOn: Boolean = false,
    val isHighQualityVideo: Boolean = false, // false = 720p (ultra fluido), true = 1080p
    val lastSavedUri: Uri? = null,
    val lastSavedIsVideo: Boolean = false,
    val feedbackMessage: String? = null
)
