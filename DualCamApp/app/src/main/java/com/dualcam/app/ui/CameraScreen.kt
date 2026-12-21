package com.dualcam.app.ui

import android.content.Intent
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.dualcam.app.camera.CaptureMode
import com.dualcam.app.camera.DualCameraController
import com.dualcam.app.camera.DualLayout
import com.dualcam.app.camera.DualModeStatus
import kotlinx.coroutines.delay

@Composable
fun CameraScreen(controller: DualCameraController) {
    val state by controller.uiState.collectAsState()
    val context = LocalContext.current

    // Auto-hide feedback toast after 2.2 seconds
    LaunchedEffect(state.feedbackMessage) {
        if (state.feedbackMessage != null) {
            delay(2200)
            controller.clearFeedback()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Fullscreen hardware-accelerated PreviewView (SurfaceView)
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PreviewView(ctx).also { previewView ->
                    controller.attachPreviewView(previewView)
                }
            }
        )

        // Subtle shutter flash effect when capturing photo
        AnimatedVisibility(
            visible = state.isCapturingPhoto,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = 0.35f))
            )
        }

        // Top controls bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)
                    )
                )
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                StatusBadge(status = state.status)

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Quality toggle pill
                    GlassChip(
                        text = if (state.isHighQualityVideo) "1080p" else "720p",
                        enabled = !state.isRecording,
                        onClick = { controller.toggleVideoQuality() }
                    )

                    // Layout switcher (PiP vs 50/50)
                    Surface(
                        color = Color.Black.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.clickable(enabled = !state.isRecording) {
                            controller.toggleLayout()
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (state.layout == DualLayout.PIP) {
                                    Icons.Rounded.PictureInPictureAlt
                                } else {
                                    Icons.Rounded.ViewAgenda
                                },
                                contentDescription = "Cambiar diseño",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = state.layout.label,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Torch button
                    IconButton(
                        onClick = { controller.toggleTorch() },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(
                                if (state.isTorchOn) Color(0xFFFFC107).copy(alpha = 0.9f)
                                else Color.Black.copy(alpha = 0.45f)
                            )
                    ) {
                        Icon(
                            imageVector = if (state.isTorchOn) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                            contentDescription = "Linterna",
                            tint = if (state.isTorchOn) Color.Black else Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Optional Dual Back lens selector (only shown if hardware exposes 2 concurrent rear lenses)
            if (state.supportsDualBack) {
                Spacer(modifier = Modifier.height(8.dp))
                GlassChip(
                    text = state.pairMode.label,
                    enabled = !state.isRecording,
                    onClick = { controller.togglePairMode() }
                )
            }

            // Recording timer pill
            AnimatedVisibility(
                visible = state.isRecording,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 12.dp)
            ) {
                Surface(
                    color = Color(0xFFD32F2F),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                        Text(
                            text = formatDuration(state.recordingSeconds),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Floating feedback pill
        AnimatedVisibility(
            visible = state.feedbackMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 175.dp)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(
                    text = state.feedbackMessage.orEmpty(),
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // Bottom controls bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))
                    )
                )
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Mode selector (FOTO / VIDEO)
            Row(
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CaptureMode.entries.forEach { mode ->
                    val selected = state.captureMode == mode
                    Text(
                        text = mode.label,
                        color = if (selected) Color(0xFFFFD54F) else Color.White.copy(alpha = 0.65f),
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        letterSpacing = 1.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = !state.isRecording) {
                                controller.setCaptureMode(mode)
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Gallery | Shutter | Swap
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                // Quick open last captured media in Gallery
                IconButton(
                    onClick = {
                        state.lastSavedUri?.let { uri ->
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(uri, if (state.lastSavedIsVideo) "video/*" else "image/*")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching { context.startActivity(intent) }
                        }
                    },
                    enabled = state.lastSavedUri != null,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = if (state.lastSavedUri != null) 0.2f else 0.08f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = "Galería",
                        tint = Color.White.copy(alpha = if (state.lastSavedUri != null) 1f else 0.4f)
                    )
                }

                // Shutter / Record button
                ShutterButton(
                    mode = state.captureMode,
                    isRecording = state.isRecording,
                    onClick = {
                        if (state.captureMode == CaptureMode.PHOTO) {
                            controller.captureDualPhoto()
                        } else {
                            controller.toggleVideoRecording()
                        }
                    }
                )

                // Swap primary & secondary camera
                IconButton(
                    onClick = { controller.swapCameras() },
                    enabled = !state.isRecording,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.2f))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cameraswitch,
                        contentDescription = "Intercambiar cámaras",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun ShutterButton(
    mode: CaptureMode,
    isRecording: Boolean,
    onClick: () -> Unit
) {
    val innerColor by animateColorAsState(
        targetValue = when {
            mode == CaptureMode.VIDEO -> Color(0xFFE53935)
            else -> Color.White
        },
        label = "shutterColor"
    )
    val innerSize by animateDpAsState(
        targetValue = if (isRecording) 30.dp else 62.dp,
        label = "shutterSize"
    )
    val innerCorner by animateDpAsState(
        targetValue = if (isRecording) 8.dp else 31.dp,
        label = "shutterCorner"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(76.dp)
            .clip(CircleShape)
            .border(4.dp, Color.White, CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .size(innerSize)
                .clip(RoundedCornerShape(innerCorner))
                .background(innerColor)
        )
    }
}

@Composable
private fun StatusBadge(status: DualModeStatus) {
    val (dotColor, text) = when (status) {
        DualModeStatus.CONCURRENT_HARDWARE -> Color(0xFF4CAF50) to "Dual Hardware"
        DualModeStatus.SEQUENTIAL_FALLBACK -> Color(0xFFFFB300) to "Secuencial"
        DualModeStatus.INITIALIZING -> Color(0xFF90CAF9) to "Iniciando..."
        DualModeStatus.ERROR -> Color(0xFFEF5350) to "Error"
    }

    Surface(
        color = Color.Black.copy(alpha = 0.45f),
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun GlassChip(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = Color.Black.copy(alpha = 0.45f),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick)
    ) {
        Text(
            text = text,
            color = Color.White.copy(alpha = if (enabled) 1f else 0.5f),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

private fun formatDuration(totalSeconds: Long): String {
    val mins = totalSeconds / 60
    val secs = totalSeconds % 60
    return String.format("%02d:%02d", mins, secs)
}
