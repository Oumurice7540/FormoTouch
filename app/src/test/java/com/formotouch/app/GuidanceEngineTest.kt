package com.formotouch.app

import com.formotouch.app.guidance.FeedbackCommand
import com.formotouch.app.guidance.GuidanceEngine
import com.formotouch.app.model.FingerTrackingResult
import com.formotouch.app.model.GateStatus
import com.formotouch.app.model.GuidanceDirection
import com.formotouch.app.model.GuidanceZone
import com.formotouch.app.model.NormalizedPoint
import com.formotouch.app.model.NormalizedRect
import com.formotouch.app.model.PanelButtonTarget
import com.formotouch.app.model.TiltState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidanceEngineTest {

    private val target = PanelButtonTarget(
        id = "btn_1",
        label = "啟動",
        boundingBox = NormalizedRect(0.45f, 0.45f, 0.55f, 0.55f),
        center = NormalizedPoint(0.50f, 0.50f)
    )

    // With imageWidth = 800, phalanxPx = 16 -> cmPerPx = 0.1 cm/px -> 10 px = 1 cm -> 0.0125 norm = 1 cm
    private fun fingerAtDistanceRightCm(distCm: Float, confidence: Float = 0.90f): FingerTrackingResult {
        // Place fingertip to the LEFT of target by distCm, so guidance direction is RIGHT ("往右")
        val tipX = (0.50f - (distCm * 10f) / 800f).coerceIn(0f, 1f)
        return FingerTrackingResult(
            isDetected = true,
            tipLandmark8 = NormalizedPoint(tipX, 0.50f),
            dipLandmark7 = NormalizedPoint(tipX, 0.52f),
            confidence = confidence,
            phalanxPx = 16f
        )
    }

    private fun levelTilt(deg: Float = 4f) = TiltState(
        tiltAngleDeg = deg,
        isTooTilted = deg > 20f
    )

    @Test
    fun pausesAndPromptsRealignWhenTiltExceeds20Degrees() {
        val engine = GuidanceEngine()
        val eval = engine.evaluate(
            target = target,
            finger = fingerAtDistanceRightCm(5f),
            tilt = levelTilt(deg = 24f),
            imageWidth = 800,
            imageHeight = 1280,
            nowMs = 3000L
        )

        assertEquals(GateStatus.RED, eval.snapshot.gateStatus)
        assertEquals(GuidanceZone.PAUSED_GATE, eval.snapshot.zone)
        assertTrue(
            eval.commands.any {
                it is FeedbackCommand.SpeakPauseRealign && it.phrase == GuidanceEngine.REALIGN_PHRASE
            }
        )
    }

    @Test
    fun farZoneSpeaksDirectionAndRespects700msThrottle() {
        val engine = GuidanceEngine()

        val first = engine.evaluate(target, fingerAtDistanceRightCm(12f), levelTilt(), 800, 1280, 1000L)
        assertEquals(GuidanceZone.FAR, first.snapshot.zone)
        assertEquals(GuidanceDirection.RIGHT, first.snapshot.direction)
        assertTrue(first.commands.any { it is FeedbackCommand.SpeakDirection && it.phrase == "往右" })

        // 400 ms later -> throttled (no voice command)
        val throttled = engine.evaluate(target, fingerAtDistanceRightCm(11f), levelTilt(), 800, 1280, 1400L)
        assertTrue(throttled.commands.none { it is FeedbackCommand.SpeakDirection })

        // 750 ms later -> allowed again
        val second = engine.evaluate(target, fingerAtDistanceRightCm(10.5f), levelTilt(), 800, 1280, 1750L)
        assertTrue(second.commands.any { it is FeedbackCommand.SpeakDirection && it.phrase == "往右" })
    }

    @Test
    fun hysteresisPreventsOscillationAtZoneBoundaries() {
        val engine = GuidanceEngine()

        // Enter MEDIUM at 7.8 cm
        val med = engine.evaluate(target, fingerAtDistanceRightCm(7.8f), levelTilt(), 800, 1280, 1000L)
        assertEquals(GuidanceZone.MEDIUM, med.snapshot.zone)

        // Bounce slightly above 8.0 cm (8.3 cm <= 8.6 cm hysteresis) -> stays MEDIUM
        val stayMed = engine.evaluate(target, fingerAtDistanceRightCm(8.3f), levelTilt(), 800, 1280, 1100L)
        assertEquals(GuidanceZone.MEDIUM, stayMed.snapshot.zone)

        // Move to 8.8 cm (> 8.6 cm) -> returns to FAR
        val backFar = engine.evaluate(target, fingerAtDistanceRightCm(8.8f), levelTilt(), 800, 1280, 1200L)
        assertEquals(GuidanceZone.FAR, backFar.snapshot.zone)
    }

    @Test
    fun nearZoneStopsSpeechAndLocksAfter400msSteadyHold() {
        val engine = GuidanceEngine()

        // Start in MEDIUM
        engine.evaluate(target, fingerAtDistanceRightCm(5.0f), levelTilt(), 800, 1280, 1000L)

        // Enter NEAR at 2.0 cm -> StopSpeech + radar pulse
        val near = engine.evaluate(target, fingerAtDistanceRightCm(2.0f), levelTilt(), 800, 1280, 2000L)
        assertEquals(GuidanceZone.NEAR, near.snapshot.zone)
        assertTrue(near.commands.contains(FeedbackCommand.StopSpeech))
        assertTrue(near.commands.any { it is FeedbackCommand.PlayRadarPulse })

        // Enter < 1.0 cm at t = 2500 ms -> LOCK_HOLDING (not locked yet)
        val holding1 = engine.evaluate(target, fingerAtDistanceRightCm(0.6f), levelTilt(), 800, 1280, 2500L)
        assertEquals(GuidanceZone.LOCK_HOLDING, holding1.snapshot.zone)
        assertTrue(holding1.commands.none { it is FeedbackCommand.PlayLockConfirmation })

        // Still holding at t = 2750 ms (250 ms < 400 ms) -> LOCK_HOLDING
        val holding2 = engine.evaluate(target, fingerAtDistanceRightCm(0.7f), levelTilt(), 800, 1280, 2750L)
        assertEquals(GuidanceZone.LOCK_HOLDING, holding2.snapshot.zone)
        assertTrue(holding2.snapshot.lockProgress in 0.5f..0.75f)

        // Held >= 400 ms at t = 2920 ms -> LOCKED + confirmation command emitted ONCE
        val locked = engine.evaluate(target, fingerAtDistanceRightCm(0.5f), levelTilt(), 800, 1280, 2920L)
        assertEquals(GuidanceZone.LOCKED, locked.snapshot.zone)
        assertTrue(
            locked.commands.any {
                it is FeedbackCommand.PlayLockConfirmation && it.voicePhrase == GuidanceEngine.LOCKED_PHRASE
            }
        )

        // Subsequent frame while still locked does NOT re-fire confirmation
        val stillLocked = engine.evaluate(target, fingerAtDistanceRightCm(0.6f), levelTilt(), 800, 1280, 3000L)
        assertEquals(GuidanceZone.LOCKED, stillLocked.snapshot.zone)
        assertTrue(stillLocked.commands.none { it is FeedbackCommand.PlayLockConfirmation })
    }
}
