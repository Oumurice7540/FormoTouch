package com.formotouch.app

import com.formotouch.app.guidance.DynamicScaleEstimator
import com.formotouch.app.model.NormalizedPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DynamicScaleEstimatorTest {

    @Test
    fun convertsPixelOffsetUsingPhalanxReferenceOf1Point6Cm() {
        // If #7-#8 phalanx spans 32 px, then cmPerPx = 1.6 / 32 = 0.05 cm/px.
        // On a 720x1280 image, moving dx = +0.10 (72 px right) = +3.6 cm.
        val estimate = DynamicScaleEstimator.estimate(
            tipNorm = NormalizedPoint(0.40f, 0.50f),
            targetCenterNorm = NormalizedPoint(0.50f, 0.50f),
            phalanxPx = 32f,
            imageWidth = 720,
            imageHeight = 1280
        )

        assertNotNull(estimate)
        assertEquals(0.05f, estimate!!.cmPerPx, 1e-4f)
        assertEquals(3.6f, estimate.dxCm, 1e-3f)
        assertEquals(0f, estimate.dyCm, 1e-3f)
        assertEquals(3.6f, estimate.distanceCm, 1e-3f)
        assertEquals(20f, estimate.lockRadiusPx, 1e-3f)
    }

    @Test
    fun rejectsUnreasonablySmallPhalanxLength() {
        val estimate = DynamicScaleEstimator.estimate(
            tipNorm = NormalizedPoint(0.5f, 0.5f),
            targetCenterNorm = NormalizedPoint(0.5f, 0.5f),
            phalanxPx = 5f,
            imageWidth = 720,
            imageHeight = 1280
        )
        assertNull(estimate)
    }
}
