package com.formotouch.app

import com.formotouch.app.model.NormalizedPoint
import com.formotouch.app.model.NormalizedRect
import com.formotouch.app.vision.CoordinateMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class CoordinateMapperTest {

    @Test
    fun fillCenter_cropsHorizontallyWhenCanvasIsNarrowerThanImage() {
        // Upright 720x1280 (9:16 = 0.5625) displayed inside a tall 1080x2400 (9:20 = 0.45) canvas
        val mapper = CoordinateMapper(
            imageWidth = 720,
            imageHeight = 1280,
            canvasWidth = 1080f,
            canvasHeight = 2400f,
            scaleMode = CoordinateMapper.ScaleMode.FILL_CENTER
        )

        // scale = max(1080/720=1.5, 2400/1280=1.875) = 1.875
        assertEquals(1.875f, mapper.scale, 1e-4f)
        // Center point (0.5, 0.5) must map to exact canvas center (540, 1200)
        val center = mapper.toCanvas(NormalizedPoint(0.5f, 0.5f))
        assertEquals(540f, center.x, 1e-3f)
        assertEquals(1200f, center.y, 1e-3f)

        // Inverse mapping must round-trip cleanly inside visible crop
        val roundTrip = mapper.toNormalized(center.x, center.y)
        assertNotNull(roundTrip)
        assertEquals(0.5f, roundTrip!!.x, 1e-4f)
        assertEquals(0.5f, roundTrip.y, 1e-4f)
    }

    @Test
    fun fillCenter_cropsVerticallyWhenCanvasIsWiderThanImage() {
        // Upright 720x1280 displayed inside a shorter preview box 1080x1440 (3:4 = 0.75)
        val mapper = CoordinateMapper(
            imageWidth = 720,
            imageHeight = 1280,
            canvasWidth = 1080f,
            canvasHeight = 1440f,
            scaleMode = CoordinateMapper.ScaleMode.FILL_CENTER
        )

        // scale = max(1080/720=1.5, 1440/1280=1.125) = 1.5
        assertEquals(1.5f, mapper.scale, 1e-4f)
        // scaledImageHeight = 1920 -> offsetY = (1440 - 1920)/2 = -240
        assertEquals(0f, mapper.offsetX, 1e-3f)
        assertEquals(-240f, mapper.offsetY, 1e-3f)

        val rect = mapper.toCanvas(NormalizedRect(0.25f, 0.25f, 0.75f, 0.75f))
        assertEquals(270f, rect.left, 1e-3f)
        assertEquals(240f, rect.top, 1e-3f)
        assertEquals(810f, rect.right, 1e-3f)
        assertEquals(1200f, rect.bottom, 1e-3f)
    }
}
