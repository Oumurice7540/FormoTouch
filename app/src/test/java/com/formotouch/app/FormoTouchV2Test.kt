package com.formotouch.app

import com.formotouch.app.guidance.Parallax
import com.formotouch.app.model.*
import com.formotouch.app.vision.DriftChecker
import com.formotouch.app.vision.FiducialTracker
import org.junit.Assert.*
import org.junit.Test

class FormoTouchV2Test {

    @Test
    fun nfcUriParsingAndKioskPriorLookupWorkOffline() {
        assertEquals("clinic-checkin-v1", KioskPriorRegistry.parseNfcUri("formotouch://kiosk/clinic-checkin-v1"))
        assertEquals("kiosk-order-v1", KioskPriorRegistry.parseNfcUri("kiosk:kiosk-order-v1"))
        assertNull(KioskPriorRegistry.parseNfcUri("https://example.com"))

        val profile = KioskPriorRegistry.findById("clinic-checkin-v1")
        assertNotNull(profile)
        assertEquals(3, profile!!.pages.size)
        assertTrue(profile.firstPage.buttons.any { it.label == "取消" && it.isHighRisk })
    }

    @Test
    fun fourCornerHomographyInterpolatesButtonsAccurately() {
        // Scaled & shifted screen quad inside camera frame [0.1..0.9] x [0.15..0.85]
        val corners = listOf(
            NormalizedPoint(0.10f, 0.15f),
            NormalizedPoint(0.90f, 0.15f),
            NormalizedPoint(0.90f, 0.85f),
            NormalizedPoint(0.10f, 0.85f)
        )
        val h = FiducialTracker.solveUnitSquareHomography(corners)
        assertNotNull(h)

        val center = FiducialTracker.projectPoint(h!!, 0.5f, 0.5f)
        assertEquals(0.50f, center.x, 1e-4f)
        assertEquals(0.50f, center.y, 1e-4f)

        val targets = KioskPriorRegistry.clinicCheckin.firstPage.buttons.map { it.toPanelTarget() }
        val aligned = FiducialTracker.projectTargets(targets, h, cornersDetected = 4, residualPx = 0.45f)
        assertNull(aligned.issue)
        assertEquals("FormoTag 4角內插", aligned.method)
        assertEquals(targets.size, aligned.targets.size)
        assertTrue(aligned.plane!!.supported)
    }

    @Test
    fun driftCheckerVerifiesPriorAndDegradesOnPromoPopupOrMenuChange() {
        val page = KioskPriorRegistry.diningOrder.firstPage

        val ok = DriftChecker.evaluate(page, listOf("脆雞套餐", "牛肉堡", "鱈魚堡", "鮮蔬沙拉"))
        assertEquals(DriftState.PRIOR_VERIFIED, ok.state)
        assertFalse(ok.popupDetected)

        val popup = DriftChecker.evaluate(page, listOf("限時優惠加購彈窗", "加購39元薯條", "關閉彈窗"))
        assertEquals(DriftState.DRIFT_FALLBACK_OCR, popup.state)
        assertTrue(popup.popupDetected)

        val changedMenu = DriftChecker.evaluate(page, listOf("新品拉麵", "咖哩飯"))
        assertEquals(DriftState.DRIFT_FALLBACK_OCR, changedMenu.state)
        assertFalse(changedMenu.popupDetected)
    }

    @Test
    fun parallaxSupportsUpTo50mmHighHoverGuidance() {
        val tilt = TiltState(
            tiltAngleDeg = 25f,
            hasScanBaseline = true,
            panelNormal = NormalizedPoint(0.42f, 0f),
            sampledAtMs = 1000L
        )
        val est20 = Parallax.estimate(NormalizedPoint(0.5f, 0.5f), tilt, 0.05f, 720, 1280, 900f, hoverMm = 20)
        val est50 = Parallax.estimate(NormalizedPoint(0.5f, 0.5f), tilt, 0.05f, 720, 1280, 900f, hoverMm = 50)
        assertTrue("50mm hover must produce larger parallax shift than 20mm", est50.uncertaintyPx > est20.uncertaintyPx * 1.8f)
    }
}
