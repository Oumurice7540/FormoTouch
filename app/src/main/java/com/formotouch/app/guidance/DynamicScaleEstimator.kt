package com.formotouch.app.guidance

import com.formotouch.app.model.NormalizedPoint
import kotlin.math.hypot

/**
 * Depth-free dynamic scale estimator using the adult index distal phalanx (#7 DIP to #8 TIP).
 *
 * Assumes average distal phalanx length = 1.6 cm and converts fingertip-to-target pixel vectors
 * into relative centimeter distances for multimodal guidance.
 */
object DynamicScaleEstimator {

    const val ASSUMED_INDEX_PHALANX_CM = 1.6f
    const val MIN_VALID_PHALANX_PX = 10f
    const val MAX_VALID_PHALANX_PX = 360f

    data class DistanceEstimate(
        val dxCm: Float,
        val dyCm: Float,
        val distanceCm: Float,
        val cmPerPx: Float,
        val lockRadiusPx: Float
    )

    /**
     * Estimates relative distance in centimeters from fingertip [tipNorm] to [targetCenterNorm]
     * using [phalanxPx] measured in upright image pixels of dimensions [imageWidth] x [imageHeight].
     *
     * Returns null if [phalanxPx] is outside the physically reliable range (e.g., finger curled
     * toward camera or too far away).
     */
    fun estimate(
        tipNorm: NormalizedPoint,
        targetCenterNorm: NormalizedPoint,
        phalanxPx: Float,
        imageWidth: Int,
        imageHeight: Int,
        phalanxMm:Int=16
    ): DistanceEstimate? {
        if (!phalanxPx.isFinite() || tipNorm.x !in 0f..1f || tipNorm.y !in 0f..1f ||
            targetCenterNorm.x !in 0f..1f || targetCenterNorm.y !in 0f..1f) return null
        if (phalanxPx < MIN_VALID_PHALANX_PX || phalanxPx > MAX_VALID_PHALANX_PX) {
            return null
        }
        if (imageWidth <= 0 || imageHeight <= 0) {
            return null
        }

        val cmPerPx = phalanxMm.coerceIn(10,28) / (10f*phalanxPx)
        val dxPx = (targetCenterNorm.x - tipNorm.x) * imageWidth.toFloat()
        val dyPx = (targetCenterNorm.y - tipNorm.y) * imageHeight.toFloat()

        val dxCm = dxPx * cmPerPx
        val dyCm = dyPx * cmPerPx
        val distanceCm = hypot(dxCm.toDouble(), dyCm.toDouble()).toFloat()
        val lockRadiusPx = 1.0f / cmPerPx

        return DistanceEstimate(
            dxCm = dxCm,
            dyCm = dyCm,
            distanceCm = distanceCm,
            cmPerPx = cmPerPx,
            lockRadiusPx = lockRadiusPx
        )
    }
}
