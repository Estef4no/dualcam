package com.dualcam.app.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.ViewGroup
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.view.PreviewView
import com.dualcam.app.camera.DualLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

object MediaSaver {

    private fun timestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    fun createVideoOutputOptions(context: Context): MediaStoreOutputOptions {
        val contentValues = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "DualCam_${timestamp()}")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/DualCam")
        }
        return MediaStoreOutputOptions.Builder(
            context.contentResolver,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(contentValues).build()
    }

    /**
     * Captures the GPU-composited PreviewView without allocating extra camera buffers.
     * Uses PixelCopy when PreviewView uses SurfaceView (PERFORMANCE mode) for low RAM.
     */
    suspend fun capturePreviewBitmap(previewView: PreviewView): Bitmap? {
        val surfaceView = findSurfaceView(previewView)
        if (surfaceView != null && surfaceView.holder.surface.isValid && surfaceView.width > 0 && surfaceView.height > 0) {
            return suspendCancellableCoroutine { cont ->
                val bitmap = Bitmap.createBitmap(
                    surfaceView.width,
                    surfaceView.height,
                    Bitmap.Config.ARGB_8888
                )
                try {
                    PixelCopy.request(
                        surfaceView,
                        bitmap,
                        { copyResult ->
                            if (copyResult == PixelCopy.SUCCESS) {
                                cont.resume(bitmap)
                            } else {
                                bitmap.recycle()
                                cont.resume(previewView.bitmap)
                            }
                        },
                        Handler(Looper.getMainLooper())
                    )
                } catch (_: Exception) {
                    bitmap.recycle()
                    cont.resume(previewView.bitmap)
                }
            }
        }
        return previewView.bitmap
    }

    private fun findSurfaceView(viewGroup: ViewGroup): SurfaceView? {
        for (i in 0 until viewGroup.childCount) {
            val child = viewGroup.getChildAt(i)
            if (child is SurfaceView) return child
            if (child is ViewGroup) {
                val found = findSurfaceView(child)
                if (found != null) return found
            }
        }
        return null
    }

    /**
     * Stitches two bitmaps in sequential fallback mode and recycles inputs immediately
     * to keep RAM usage minimal.
     */
    suspend fun stitchDualBitmaps(
        primary: Bitmap,
        secondary: Bitmap,
        layout: DualLayout
    ): Bitmap = withContext(Dispatchers.Default) {
        val width = primary.width
        val height = primary.height
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        when (layout) {
            DualLayout.PIP -> {
                canvas.drawBitmap(primary, 0f, 0f, paint)
                val pipW = (width * 0.34f).toInt()
                val pipH = (height * 0.34f).toInt()
                val margin = (width * 0.04f).toInt()
                val left = width - pipW - margin
                val top = margin
                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.STROKE
                    strokeWidth = 6f
                }
                val dst = Rect(left, top, left + pipW, top + pipH)
                canvas.drawBitmap(secondary, null, dst, paint)
                canvas.drawRect(RectF(dst), borderPaint)
            }

            DualLayout.SPLIT_SCREEN -> {
                val halfH = height / 2
                val topDst = Rect(0, 0, width, halfH)
                val botDst = Rect(0, halfH, width, height)
                canvas.drawBitmap(primary, centerCropRect(primary, width, halfH), topDst, paint)
                canvas.drawBitmap(secondary, centerCropRect(secondary, width, height - halfH), botDst, paint)
            }
        }
        primary.recycle()
        secondary.recycle()
        output
    }

    private fun centerCropRect(src: Bitmap, targetW: Int, targetH: Int): Rect {
        val srcRatio = src.width.toFloat() / src.height
        val dstRatio = targetW.toFloat() / targetH
        return if (srcRatio > dstRatio) {
            val cropW = (src.height * dstRatio).toInt()
            val left = (src.width - cropW) / 2
            Rect(left, 0, left + cropW, src.height)
        } else {
            val cropH = (src.width / dstRatio).toInt()
            val top = (src.height - cropH) / 2
            Rect(0, top, src.width, top + cropH)
        }
    }

    suspend fun saveBitmapToGallery(context: Context, bitmap: Bitmap): Uri? =
        withContext(Dispatchers.IO) {
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "DualCam_${timestamp()}.jpg")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/DualCam")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
            try {
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    }
                }
                uri
            } catch (_: Exception) {
                if (uri != null) resolver.delete(uri, null, null)
                null
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
}
