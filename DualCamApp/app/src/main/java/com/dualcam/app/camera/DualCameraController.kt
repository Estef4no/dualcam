package com.dualcam.app.camera

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CompositionSettings
import androidx.camera.core.ConcurrentCamera
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.dualcam.app.data.MediaSaver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

class DualCameraController(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(DualCamUiState())
    val uiState: StateFlow<DualCamUiState> = _uiState.asStateFlow()

    private var cameraProvider: ProcessCameraProvider? = null
    private var previewView: PreviewView? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var fallbackImageCapture: ImageCapture? = null
    private var activeRecording: Recording? = null
    private var boundCameras: List<Camera> = emptyList()
    private var timerJob: Job? = null

    fun attachPreviewView(view: PreviewView) {
        previewView = view
        // PERFORMANCE mode uses SurfaceView (hardware layer, lower RAM & higher FPS)
        view.implementationMode = PreviewView.ImplementationMode.PERFORMANCE
        view.scaleType = PreviewView.ScaleType.FILL_CENTER
        scope.launch {
            initializeAndBind()
        }
    }

    private suspend fun initializeAndBind() {
        try {
            val provider = cameraProvider ?: ProcessCameraProvider.getInstance(context).await().also {
                cameraProvider = it
            }
            val dualBackAvailable = findConcurrentPair(provider, CameraPairMode.DUAL_BACK) != null
            _uiState.update { it.copy(supportsDualBack = dualBackAvailable) }
            bindCameras()
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    status = DualModeStatus.ERROR,
                    feedbackMessage = "Error al iniciar cámara: ${e.localizedMessage}"
                )
            }
        }
    }

    private fun findConcurrentPair(
        provider: ProcessCameraProvider,
        pairMode: CameraPairMode
    ): Pair<CameraSelector, CameraSelector>? {
        val concurrentSets = provider.availableConcurrentCameraInfos
        for (infos in concurrentSets) {
            when (pairMode) {
                CameraPairMode.FRONT_AND_BACK -> {
                    val back = infos.firstOrNull { it.lensFacing == CameraSelector.LENS_FACING_BACK }?.cameraSelector
                    val front = infos.firstOrNull { it.lensFacing == CameraSelector.LENS_FACING_FRONT }?.cameraSelector
                    if (back != null && front != null) return back to front
                }
                CameraPairMode.DUAL_BACK -> {
                    val backs = infos.filter { it.lensFacing == CameraSelector.LENS_FACING_BACK }
                    if (backs.size >= 2) {
                        return backs[0].cameraSelector to backs[1].cameraSelector
                    }
                }
            }
        }
        return null
    }

    fun bindCameras() {
        val provider = cameraProvider ?: return
        val view = previewView ?: return
        val state = _uiState.value

        stopRecordingIfActive()
        provider.unbindAll()
        boundCameras = emptyList()

        val pair = findConcurrentPair(provider, state.pairMode)
        if (pair != null) {
            val (first, second) = if (state.isSwapped) pair.second to pair.first else pair
            val bound = tryBindConcurrent(provider, view, first, second, state)
            if (bound) return
        }

        // Automatic fallback if hardware/HyperOS does not expose concurrent streams for this pair
        bindSequentialFallback(provider, view, state)
    }

    private fun tryBindConcurrent(
        provider: ProcessCameraProvider,
        view: PreviewView,
        primarySelector: CameraSelector,
        secondarySelector: CameraSelector,
        state: DualCamUiState
    ): Boolean {
        return try {
            val preview = Preview.Builder().build().apply {
                surfaceProvider = view.surfaceProvider
            }

            val quality = if (state.isHighQualityVideo) Quality.FHD else Quality.HD
            val recorder = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(quality))
                .build()
            val vCapture = VideoCapture.withOutput(recorder)
            videoCapture = vCapture
            fallbackImageCapture = null

            val sharedGroup = UseCaseGroup.Builder()
                .addUseCase(preview)
                .addUseCase(vCapture)
                .build()

            val (primaryComp, secondaryComp) = buildCompositionSettings(state.layout)

            val primaryConfig = ConcurrentCamera.SingleCameraConfig(
                primarySelector,
                sharedGroup,
                primaryComp,
                lifecycleOwner
            )
            val secondaryConfig = ConcurrentCamera.SingleCameraConfig(
                secondarySelector,
                sharedGroup,
                secondaryComp,
                lifecycleOwner
            )

            val concurrentCamera = provider.bindToLifecycle(listOf(primaryConfig, secondaryConfig))
            boundCameras = concurrentCamera.cameras
            applyTorchState(state.isTorchOn)

            _uiState.update {
                it.copy(
                    status = DualModeStatus.CONCURRENT_HARDWARE,
                    feedbackMessage = null
                )
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun buildCompositionSettings(layout: DualLayout): Pair<CompositionSettings, CompositionSettings> {
        return when (layout) {
            DualLayout.PIP -> {
                val primary = CompositionSettings.Builder()
                    .setAlpha(1.0f)
                    .setOffset(0.0f, 0.0f)
                    .setScale(1.0f, 1.0f)
                    .build()
                val secondary = CompositionSettings.Builder()
                    .setAlpha(1.0f)
                    .setOffset(0.54f, -0.48f)
                    .setScale(0.36f, 0.36f)
                    .build()
                primary to secondary
            }

            DualLayout.SPLIT_SCREEN -> {
                val top = CompositionSettings.Builder()
                    .setAlpha(1.0f)
                    .setOffset(0.0f, -0.5f)
                    .setScale(1.0f, 0.5f)
                    .build()
                val bottom = CompositionSettings.Builder()
                    .setAlpha(1.0f)
                    .setOffset(0.0f, 0.5f)
                    .setScale(1.0f, 0.5f)
                    .build()
                top to bottom
            }
        }
    }

    private fun bindSequentialFallback(
        provider: ProcessCameraProvider,
        view: PreviewView,
        state: DualCamUiState
    ) {
        try {
            val selector = if (state.isSwapped) {
                CameraSelector.DEFAULT_FRONT_CAMERA
            } else {
                CameraSelector.DEFAULT_BACK_CAMERA
            }

            val preview = Preview.Builder().build().apply {
                surfaceProvider = view.surfaceProvider
            }
            val imgCapture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()
            val quality = if (state.isHighQualityVideo) Quality.FHD else Quality.HD
            val recorder = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(quality))
                .build()
            val vCapture = VideoCapture.withOutput(recorder)

            fallbackImageCapture = imgCapture
            videoCapture = vCapture

            val camera = provider.bindToLifecycle(lifecycleOwner, selector, preview, imgCapture, vCapture)
            boundCameras = listOf(camera)
            applyTorchState(state.isTorchOn)

            _uiState.update {
                it.copy(
                    status = DualModeStatus.SEQUENTIAL_FALLBACK,
                    feedbackMessage = "Modo secuencial activo (foto dual automática)"
                )
            }
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    status = DualModeStatus.ERROR,
                    feedbackMessage = "No se pudo abrir la cámara: ${e.localizedMessage}"
                )
            }
        }
    }

    fun toggleLayout() {
        val next = if (_uiState.value.layout == DualLayout.PIP) {
            DualLayout.SPLIT_SCREEN
        } else {
            DualLayout.PIP
        }
        _uiState.update { it.copy(layout = next) }
        if (_uiState.value.status == DualModeStatus.CONCURRENT_HARDWARE) {
            bindCameras()
        }
    }

    fun swapCameras() {
        _uiState.update { it.copy(isSwapped = !it.isSwapped) }
        bindCameras()
    }

    fun setCaptureMode(mode: CaptureMode) {
        if (_uiState.value.isRecording) return
        _uiState.update { it.copy(captureMode = mode) }
    }

    fun togglePairMode() {
        if (!_uiState.value.supportsDualBack || _uiState.value.isRecording) return
        val next = if (_uiState.value.pairMode == CameraPairMode.FRONT_AND_BACK) {
            CameraPairMode.DUAL_BACK
        } else {
            CameraPairMode.FRONT_AND_BACK
        }
        _uiState.update { it.copy(pairMode = next, isSwapped = false) }
        bindCameras()
    }

    fun toggleVideoQuality() {
        if (_uiState.value.isRecording) return
        _uiState.update { it.copy(isHighQualityVideo = !it.isHighQualityVideo) }
        bindCameras()
    }

    fun toggleTorch() {
        val next = !_uiState.value.isTorchOn
        _uiState.update { it.copy(isTorchOn = next) }
        applyTorchState(next)
    }

    private fun applyTorchState(enabled: Boolean) {
        val flashCamera = boundCameras.firstOrNull { it.cameraInfo.hasFlashUnit() }
        flashCamera?.cameraControl?.enableTorch(enabled)
    }

    fun captureDualPhoto() {
        if (_uiState.value.isCapturingPhoto) return
        val view = previewView ?: return

        scope.launch {
            _uiState.update { it.copy(isCapturingPhoto = true) }
            try {
                val uri = if (_uiState.value.status == DualModeStatus.CONCURRENT_HARDWARE) {
                    val bmp = MediaSaver.capturePreviewBitmap(view)
                    if (bmp != null) MediaSaver.saveBitmapToGallery(context, bmp) else null
                } else {
                    captureSequentialDualPhoto()
                }
                _uiState.update {
                    it.copy(
                        isCapturingPhoto = false,
                        lastSavedUri = uri ?: it.lastSavedUri,
                        lastSavedIsVideo = false,
                        feedbackMessage = if (uri != null) "Foto dual guardada" else "Error al guardar foto"
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isCapturingPhoto = false,
                        feedbackMessage = "Error al capturar: ${e.localizedMessage}"
                    )
                }
            }
        }
    }

    private suspend fun captureSequentialDualPhoto(): android.net.Uri? {
        val provider = cameraProvider ?: return null
        val view = previewView ?: return null
        val firstCapture = fallbackImageCapture ?: return null

        val firstBmp = takeSingleBitmap(firstCapture) ?: return null

        // Briefly switch to the opposite lens to capture the second frame
        val secondSelector = if (_uiState.value.isSwapped) {
            CameraSelector.DEFAULT_BACK_CAMERA
        } else {
            CameraSelector.DEFAULT_FRONT_CAMERA
        }
        provider.unbindAll()
        val secondCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
        val preview = Preview.Builder().build().apply { surfaceProvider = view.surfaceProvider }
        provider.bindToLifecycle(lifecycleOwner, secondSelector, preview, secondCapture)
        delay(250)

        val secondBmp = takeSingleBitmap(secondCapture)
        bindCameras() // Restore original preview immediately

        if (secondBmp == null) {
            firstBmp.recycle()
            return null
        }

        val stitched = MediaSaver.stitchDualBitmaps(firstBmp, secondBmp, _uiState.value.layout)
        return MediaSaver.saveBitmapToGallery(context, stitched)
    }

    private suspend fun takeSingleBitmap(imageCapture: ImageCapture): Bitmap? =
        suspendCancellableCoroutine { cont ->
            imageCapture.takePicture(
                ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        val bmp = imageProxyToBitmap(image)
                        image.close()
                        cont.resume(bmp)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        cont.resume(null)
                    }
                }
            )
        }

    private fun imageProxyToBitmap(image: ImageProxy): Bitmap? {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rotation = image.imageInfo.rotationDegrees
        if (rotation == 0) return raw
        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        raw.recycle()
        return rotated
    }

    @SuppressLint("MissingPermission")
    fun toggleVideoRecording() {
        val currentRecording = activeRecording
        if (currentRecording != null) {
            currentRecording.stop()
            activeRecording = null
            return
        }

        val vCapture = videoCapture ?: return
        val outputOptions = MediaSaver.createVideoOutputOptions(context)
        val hasAudio = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        var pending = vCapture.output.prepareRecording(context, outputOptions)
        if (hasAudio) {
            pending = pending.withAudioEnabled()
        }

        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    startTimer()
                    _uiState.update { it.copy(isRecording = true, feedbackMessage = null) }
                }

                is VideoRecordEvent.Finalize -> {
                    stopTimer()
                    activeRecording = null
                    val savedUri = if (!event.hasError()) event.outputResults.outputUri else null
                    _uiState.update {
                        it.copy(
                            isRecording = false,
                            recordingSeconds = 0L,
                            lastSavedUri = savedUri ?: it.lastSavedUri,
                            lastSavedIsVideo = savedUri != null,
                            feedbackMessage = if (savedUri != null) {
                                "Video dual guardado"
                            } else {
                                "Error al grabar video (${event.error})"
                            }
                        )
                    }
                }
            }
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            var seconds = 0L
            while (true) {
                _uiState.update { it.copy(recordingSeconds = seconds) }
                delay(1000)
                seconds++
            }
        }
    }

    private fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
    }

    private fun stopRecordingIfActive() {
        activeRecording?.stop()
        activeRecording = null
        stopTimer()
        _uiState.update { it.copy(isRecording = false, recordingSeconds = 0L) }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    fun release() {
        stopRecordingIfActive()
        cameraProvider?.unbindAll()
        scope.cancel()
    }
}
