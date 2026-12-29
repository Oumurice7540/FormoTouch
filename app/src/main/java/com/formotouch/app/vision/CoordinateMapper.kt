package com.formotouch.app.vision

import com.formotouch.app.model.NormalizedPoint
import com.formotouch.app.model.NormalizedRect
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin coordinate mapper between canonical upright normalized image space [0f..1f]
 * and Compose Canvas / PreviewView pixel coordinates.
 *
 * Matches CameraX PreviewView ScaleType.FILL_CENTER (uniform scale + center crop)
 * and ScaleType.FIT_CENTER (uniform scale + letterbox) mathematically with zero drift.
 */
class CoordinateMapper(
    val imageWidth: Int,
    val imageHeight: Int,
    val canvasWidth: Float,
    val canvasHeight: Float,
    val scaleMode: ScaleMode = ScaleMode.FILL_CENTER
) {
    enum class ScaleMode {
        FILL_CENTER,
        FIT_CENTER
    }

    data class CanvasPoint(val x: Float, val y: Float)

    data class CanvasRect(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
    }

    val scale: Float
    val scaledImageWidth: Float
    val scaledImageHeight: Float
    val offsetX: Float
    val offsetY: Float

    init {
        val safeImgW = imageWidth.coerceAtLeast(1).toFloat()
        val safeImgH = imageHeight.coerceAtLeast(1).toFloat()
        val scaleX = canvasWidth / safeImgW
        val scaleY = canvasHeight / safeImgH

        scale = when (scaleMode) {
            ScaleMode.FILL_CENTER -> max(scaleX, scaleY)
            ScaleMode.FIT_CENTER -> min(scaleX, scaleY)
        }
        scaledImageWidth = safeImgW * scale
        scaledImageHeight = safeImgH * scale
        offsetX = (canvasWidth - scaledImageWidth) * 0.5f
        offsetY = (canvasHeight - scaledImageHeight) * 0.5f
    }

    /**
     * Maps a normalized upright image point [0..1] into Compose Canvas pixel coordinates.
     */
    fun toCanvas(point: NormalizedPoint): CanvasPoint {
        return CanvasPoint(
            x = point.x * scaledImageWidth + offsetX,
            y = point.y * scaledImageHeight + offsetY
        )
    }

    /**
     * Maps a normalized upright image rect [0..1] into Compose Canvas pixel coordinates.
     */
    fun toCanvas(rect: NormalizedRect): CanvasRect {
        val topLeft = toCanvas(NormalizedPoint(rect.left, rect.top))
        val bottomRight = toCanvas(NormalizedPoint(rect.right, rect.bottom))
        return CanvasRect(
            left = topLeft.x,
            top = topLeft.y,
            right = bottomRight.x,
            bottom = bottomRight.y
        )
    }

    /**
     * Maps a pixel length measured in the upright image into Compose Canvas pixels.
     * Useful for drawing a physically scaled 1 cm lock target ring.
     */
    fun imagePxToCanvasPx(imagePx: Float): Float = imagePx * scale

    /**
     * Inverse mapping: converts a touch tap on the Compose Canvas back to normalized image space.
     * Returns null if scaled dimensions are degenerate.
     */
    fun toNormalized(canvasX: Float, canvasY: Float): NormalizedPoint? {
        if (scaledImageWidth <= 0f || scaledImageHeight <= 0f) return null
        return NormalizedPoint(
            x = ((canvasX - offsetX) / scaledImageWidth).coerceIn(0f, 1f),
            y = ((canvasY - offsetY) / scaledImageHeight).coerceIn(0f, 1f)
        )
    }
}
