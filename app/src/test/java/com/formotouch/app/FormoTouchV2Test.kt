package com.formotouch.app

import com.formotouch.app.guidance.Outcome
import com.formotouch.app.guidance.Parallax
import com.formotouch.app.guidance.Verification
import com.formotouch.app.model.*
import com.formotouch.app.vision.DriftChecker
import com.formotouch.app.vision.FiducialTracker
import com.formotouch.app.vision.PerformanceLog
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

    @Test
    fun ndefWellKnownPayloadDecodesUriTextAndRejectsOversized() {
        val uriBytes = byteArrayOf(0x00) + "formotouch://kiosk/clinic-checkin-v1".toByteArray(Charsets.UTF_8)
        assertEquals(
            "formotouch://kiosk/clinic-checkin-v1",
            KioskPriorRegistry.decodeWellKnownPayload(isUri = true, payload = uriBytes)
        )

        val textPayload = byteArrayOf(0x02) + "en".toByteArray(Charsets.US_ASCII) +
            "kiosk:kiosk-order-v1".toByteArray(Charsets.UTF_8)
        assertEquals(
            "kiosk:kiosk-order-v1",
            KioskPriorRegistry.decodeWellKnownPayload(isUri = false, payload = textPayload)
        )
        assertEquals("kiosk-order-v1", KioskPriorRegistry.parseNfcUri(
            KioskPriorRegistry.decodeWellKnownPayload(false, textPayload)!!
        ))

        val huge = ByteArray(KioskPriorRegistry.MAX_NDEF_BYTES + 1)
        assertNull(KioskPriorRegistry.decodeWellKnownPayload(isUri = false, payload = huge))
        assertNull(KioskPriorRegistry.decodeWellKnownPayload(isUri = true, payload = ByteArray(0)))
    }

    @Test
    fun kioskPriorJsonValidationRejectsInvertedOrOutOfBoundsOrOversized() {
        val validJson = KioskPriorRegistry.toJson(KioskPriorRegistry.clinicCheckin)
        val parsed = KioskPriorRegistry.fromJson(validJson)
        assertEquals(KioskPriorRegistry.clinicCheckin.id, parsed.id)
        assertEquals(3, parsed.pages.size)

        val inverted = """{"id":"bad","name":"bad","pages":[{"pageId":"p1","buttons":[{"id":"b1","label":"A","left":0.8,"top":0.2,"right":0.3,"bottom":0.5}]}]}"""
        try {
            KioskPriorRegistry.fromJson(inverted)
            fail("Expected inverted rect to fail")
        } catch (_: IllegalArgumentException) {
            // expected
        }

        val outOfRange = """{"id":"bad","name":"bad","pages":[{"pageId":"p1","buttons":[{"id":"b1","label":"A","left":-0.1,"top":0.2,"right":0.5,"bottom":0.5}]}]}"""
        try {
            KioskPriorRegistry.fromJson(outOfRange)
            fail("Expected out-of-range rect to fail")
        } catch (_: IllegalArgumentException) {
            // expected
        }

        val oversized = " ".repeat(KioskPriorRegistry.MAX_JSON_CHARS + 10)
        try {
            KioskPriorRegistry.fromJson(oversized)
            fail("Expected oversized JSON to fail")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun defaultAudioRoutingIsSmartAndCsvGuardsFormulaInjection() {
        val ui = FormoTouchUiState()
        assertEquals(AudioRoutingMode.AUTO_SMART, ui.audioRouting)

        val log = PerformanceLog()
        val f = FingerTrackingResult(
            isDetected = true,
            confidence = 0.9f,
            inferenceTimeMs = 12f,
            timestampMs = 1000L,
            backend = "=CMD|'/C calc'!A0"
        )
        log.hand(f)
        val csv = log.csv()
        assertTrue("Expected formula injection prefix guard", csv.contains("\"'=CMD|"))
    }

    @Test
    fun verificationCompareCoversFourOutcomes() {
        assertEquals(
            Outcome.CONFIRMED,
            Verification.compare("脫水", listOf("狀態待機", "脫水", "快洗"), listOf("狀態脫水", "脫水", "快洗"))
        )
        assertEquals(
            Outcome.MISMATCH,
            Verification.compare("脫水", listOf("狀態待機", "脫水", "快洗"), listOf("狀態快洗", "脫水", "快洗"))
        )
        assertEquals(
            Outcome.CHANGED,
            Verification.compare("脫水", listOf("狀態待機", "脫水"), listOf("狀態未知頁面", "脫水"))
        )
        assertEquals(
            Outcome.UNKNOWN,
            Verification.compare("脫水", listOf("狀態待機", "脫水"), listOf("狀態待機", "脫水"))
        )
    }
}
