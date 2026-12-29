package com.formotouch.app.vision

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import androidx.camera.core.ImageProxy
import java.nio.ByteBuffer

/**
 * Converts CameraX RGBA_8888 ImageProxy frames into canonical upright ARGB_8888 Bitmaps
 * while safely handling:
 *  1) Non-tight hardware rowStride padding (prevents skewed/diagonal frames on Qualcomm/MTK devices)
 *  2) Camera sensor rotationDegrees (0 / 90 / 180 / 270)
 *  3) Reusable Bitmap buffers to minimize GC churn during >= 20 FPS hand tracking
 */
class UprightBitmapConverter {

    private var rawBitmap: Bitmap? = null
    private var uprightBitmap: Bitmap? = null
    private var packedBuffer: ByteBuffer? = null
    private var rowScratch: ByteArray? = null
    private val rotateMatrix = Matrix()

    /**
     * Converts [imageProxy] (configured with OUTPUT_IMAGE_FORMAT_RGBA_8888) into an upright
     * Bitmap whose dimensions match the display orientation.
     *
     * Note: The returned Bitmap is reused on the next call to [toUprightBitmap]. Callers that need
     * to retain a frame asynchronously (such as slow-track OCR) MUST make a `.copy(...)`.
     */
    fun toUprightBitmap(imageProxy: ImageProxy): Bitmap {
        val width = imageProxy.width
        val height = imageProxy.height
        val rotation = ((imageProxy.imageInfo.rotationDegrees % 360) + 360) % 360
        val plane = imageProxy.planes[0]
        val buffer = plane.buffer
        buffer.rewind()

        val raw = ensureRawBitmap(width, height)
        val pixelStride = plane.pixelStride // 4 for RGBA_8888
        val rowStride = plane.rowStride
        val tightRowBytes = width * pixelStride

        if (rowStride == tightRowBytes) {
            raw.copyPixelsFromBuffer(buffer)
        } else {
            val packed = ensurePackedBuffer(tightRowBytes * height)
            val scratch = ensureRowScratch(tightRowBytes)
            packed.clear()
            for (row in 0 until height) {
                buffer.position(row * rowStride)
                buffer.get(scratch, 0, tightRowBytes)
                packed.put(scratch, 0, tightRowBytes)
            }
            packed.rewind()
            raw.copyPixelsFromBuffer(packed)
        }

        if (rotation == 0) {
            return raw
        }

        val uprightW = if (rotation == 90 || rotation == 270) height else width
        val uprightH = if (rotation == 90 || rotation == 270) width else height
        val upright = ensureUprightBitmap(uprightW, uprightH)

        rotateMatrix.reset()
        rotateMatrix.postTranslate(-width * 0.5f, -height * 0.5f)
        rotateMatrix.postRotate(rotation.toFloat())
        rotateMatrix.postTranslate(uprightW * 0.5f, uprightH * 0.5f)

        val canvas = Canvas(upright)
        canvas.drawBitmap(raw, rotateMatrix, null)
        return upright
    }

    private fun ensureRawBitmap(width: Int, height: Int): Bitmap {
        val current = rawBitmap
        if (current != null && current.width == width && current.height == height && !current.isRecycled) {
            return current
        }
        current?.recycle()
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            rawBitmap = it
        }
    }

    private fun ensureUprightBitmap(width: Int, height: Int): Bitmap {
        val current = uprightBitmap
        if (current != null && current.width == width && current.height == height && !current.isRecycled) {
            return current
        }
        current?.recycle()
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            uprightBitmap = it
        }
    }

    private fun ensurePackedBuffer(sizeBytes: Int): ByteBuffer {
        val current = packedBuffer
        if (current != null && current.capacity() >= sizeBytes) {
            return current
        }
        return ByteBuffer.allocateDirect(sizeBytes).also { packedBuffer = it }
    }

    private fun ensureRowScratch(rowBytes: Int): ByteArray {
        val current = rowScratch
        if (current != null && current.size >= rowBytes) {
            return current
        }
        return ByteArray(rowBytes).also { rowScratch = it }
    }

    fun release() {
        rawBitmap?.recycle()
        rawBitmap = null
        uprightBitmap?.recycle()
        uprightBitmap = null
        packedBuffer = null
        rowScratch = null
    }
}
