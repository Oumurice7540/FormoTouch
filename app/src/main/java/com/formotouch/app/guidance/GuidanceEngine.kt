package com.formotouch.app.guidance

import com.formotouch.app.model.FingerTrackingResult
import com.formotouch.app.model.GateStatus
import com.formotouch.app.model.GuidanceDirection
import com.formotouch.app.model.GuidanceSnapshot
import com.formotouch.app.model.GuidanceZone
import com.formotouch.app.model.PanelButtonTarget
import com.formotouch.app.model.TiltState
import com.formotouch.app.model.PanelPlane

/**
 * Commands emitted by [GuidanceEngine] and executed by [FeedbackController].
 */
sealed interface FeedbackCommand {
    data class SpeakDirection(val phrase: String) : FeedbackCommand
    data class SpeakPauseRealign(val phrase: String) : FeedbackCommand
    data object StopSpeech : FeedbackCommand
    data class PlayRadarPulse(
        val playbackRate: Float,
        val volume: Float,
        val vibrationDurationMs: Long,
        val vibrationAmplitude: Int
    ) : FeedbackCommand

    data class PlayLockConfirmation(val voicePhrase: String) : FeedbackCommand
}

data class GuidanceEvaluation(
    val snapshot: GuidanceSnapshot,
    val commands: List<FeedbackCommand>
)

/**
 * Pure Kotlin state machine implementing FormoTouch Phase 1 guidance rules:
 *  1) Validate tracked plane and estimate signed parallax when available.
 *  2) Four-zone multimodal guidance with boundary hysteresis:
 *     - FAR (> 8 cm): concise 4-way voice "往左/往右/往上/往下" (throttle >= 0.7 s), no vibration
 *     - MEDIUM (3–8 cm): low-frequency slow radar beep + gentle single-pulse vibration
 *     - NEAR (1–3 cm): stop long voice, accelerating radar beep + escalating short vibration
 *     - LOCKED (< 1 cm & steady hold >= 0.4 s): "到了，請輕點" + crisp "叮！" chime + double strong confirm vibration
 */
class GuidanceEngine {

    companion object {
        // Uncertainty & tilt gating thresholds
        const val TILT_WARN_DEG = 14f
        const val TILT_FAIL_DEG = 20f
        const val CONFIDENCE_GREEN = 0.70f
        const val CONFIDENCE_FAIL = 0.50f

        // Four-zone thresholds with hysteresis margins
        const val FAR_TO_MEDIUM_CM = 8.0f
        const val MEDIUM_TO_FAR_CM = 8.6f

        const val MEDIUM_TO_NEAR_CM = 3.0f
        const val NEAR_TO_MEDIUM_CM = 3.5f

        const val NEAR_TO_LOCK_CM = 1.0f
        const val LOCK_TO_NEAR_CM = 1.35f

        // Timing constants
        const val LOCK_HOLD_DURATION_MS = 400L
        const val FAR_VOICE_THROTTLE_MS = 700L
        const val REALIGN_VOICE_THROTTLE_MS = 2600L
        const val HAND_LOST_GRACE_MS = 550L

        const val REALIGN_PHRASE = "手機稍微回正"
        const val LOCKED_PHRASE = "到了，請垂直輕點"
    }

    private var previousTime: Long? = null
    private var previousId: String? = null
    private var activeZone: GuidanceZone = GuidanceZone.IDLE
    private var lockEnteredAtMs: Long? = null
    private var lockConfirmedForCurrentEntry: Boolean = false

    private var panelLostAt: Long? = null
    private var restoredAt: Long? = null
    private var panelAnnounced = false
    private var lastFarVoiceAtMs: Long = 0L
    private var lastRealignVoiceAtMs: Long = 0L
    private var lastRadarPulseAtMs: Long = 0L
    private var lastHandSeenAtMs: Long = 0L
    private var hadTrackedHandSinceTargetSelected: Boolean = false

    fun reset() {
        panelLostAt = null
        restoredAt = null
        panelAnnounced = false
        previousTime = null
        previousId = null
        lastRealignVoiceAtMs = 0L
        activeZone = GuidanceZone.IDLE
        lockEnteredAtMs = null
        lockConfirmedForCurrentEntry = false
        lastFarVoiceAtMs = 0L
        lastRadarPulseAtMs = 0L
        lastHandSeenAtMs = 0L
        hadTrackedHandSinceTargetSelected = false
    }

    fun evaluate(
        target: PanelButtonTarget?,
        finger: FingerTrackingResult,
        tilt: TiltState,
        imageWidth: Int,
        imageHeight: Int,
        nowMs: Long,
        issue: String? = null,
        neighbors: List<PanelButtonTarget> = emptyList(),
        plane: PanelPlane? = null,
        focalPx: Float = 0f,
        phalanxMm:Int=16, hoverMm:Int=20
    ): GuidanceEvaluation {
        val commands = mutableListOf<FeedbackCommand>()

        // No target selected yet -> evaluate passive gate indicator only
        if (target == null) {
            reset()
            val passiveGate = when {
                tilt.tiltAngleDeg > TILT_FAIL_DEG -> GateStatus.RED
                tilt.tiltAngleDeg > TILT_WARN_DEG -> GateStatus.YELLOW
                else -> GateStatus.GREEN
            }
            val reason = when (passiveGate) {
                GateStatus.RED -> "手機傾角過大 (${tilt.tiltAngleDeg.toInt()}°)"
                GateStatus.YELLOW -> "傾角接近上限 (${tilt.tiltAngleDeg.toInt()}°)"
                GateStatus.GREEN -> "請選擇目標按鍵"
            }
            return GuidanceEvaluation(
                snapshot = GuidanceSnapshot(
                    zone = GuidanceZone.IDLE,
                    gateStatus = passiveGate,
                    gateReason = reason
                ),
                commands = emptyList()
            )
        }

        if (target.id != previousId) reset()
        if (previousTime?.let { nowMs - it !in 0..300 } == true) {
            clearLockTimer()
            if (activeZone == GuidanceZone.LOCKED) activeZone = GuidanceZone.NEAR
        }
        previousTime = nowMs
        previousId = target.id
        // Stop immediately, but announce only a sustained loss. A single
        // successful frame is not enough to re-arm the same announcement.
        if (issue != null) {
            restoredAt = null
            val since = panelLostAt ?: nowMs.also { panelLostAt = it }
            val announce = !panelAnnounced && nowMs - since >= 650L
            val pause = pauseForFailSafe(issue,nowMs,announce)
            if (pause.commands.any { it is FeedbackCommand.SpeakPauseRealign }) panelAnnounced = true
            return pause
        }
        panelLostAt = null
        val since = restoredAt ?: nowMs.also { restoredAt = it }
        if (nowMs - since >= 1000L) panelAnnounced = false
        val problem = when {
            target.isHighRisk || com.formotouch.app.model.HighRiskKeywordMatcher.isHighRiskLabel(target.label) -> "風險按鍵，停止導引"
            target.label.isBlank() || target.label.length > 12 -> "文字不明，請重新掃描"
            !tilt.tiltAngleDeg.isFinite() || !finger.confidence.isFinite() -> "感測資料異常"
            target.boundingBox.let { it.left < 0f || it.right > 1f || it.top < 0f || it.bottom > 1f ||
                it.width * imageWidth < 12f || it.height * imageHeight < 12f || !it.contains(target.center) } -> "目標太小或超出畫面"
            neighbors.any { it.id != target.id && it.boundingBox.contains(target.center, .005f) } -> "按鍵重疊，請重新掃描"
            else -> null
        }
        if (problem != null) return pauseForFailSafe(problem, nowMs, true)
        val coarse=plane?.supported==false && tilt.tiltAngleDeg>TILT_WARN_DEG
        val compensated = Parallax.usable(tilt,plane,nowMs,coarse) && focalPx.isFinite() &&
            focalPx in imageHeight*.35f..imageHeight*3f
        if (!compensated && tilt.tiltAngleDeg > TILT_FAIL_DEG) {
            return pauseForFailSafe(
                reason = if (plane!=null && tilt.tiltAngleDeg<=Parallax.LIMIT) "請穩住手機，讓按鍵清楚入鏡" else "傾角過斜 ${tilt.tiltAngleDeg.toInt()}°",
                nowMs = nowMs,
                shouldSpeakRealign = true
            )
        }

        // Gate 2: Hand presence & confidence / dynamic scale validity fail-safe
        val tip = finger.tipLandmark8
        val initial = if (finger.isDetected && tip != null) {
            DynamicScaleEstimator.estimate(
                tipNorm = tip,
                targetCenterNorm = target.center,
                phalanxPx = finger.phalanxPx,
                imageWidth = imageWidth,
                imageHeight = imageHeight, phalanxMm=phalanxMm
            )
        } else {
            null
        }

        if (!finger.isDetected || tip == null) {
            val lostTooLong = hadTrackedHandSinceTargetSelected &&
                (nowMs - lastHandSeenAtMs >= HAND_LOST_GRACE_MS)
            return pauseForFailSafe(
                reason = when {
                    finger.landmarks.isNotEmpty() -> "請讓食指完整入鏡"
                    hadTrackedHandSinceTargetSelected -> "手部追蹤中斷"
                    else -> "請將食指移入畫面"
                },
                nowMs = nowMs,
                shouldSpeakRealign = lostTooLong
            )
        }

        lastHandSeenAtMs = nowMs
        hadTrackedHandSinceTargetSelected = true

        if (neighbors.any { it.id != target.id && it.boundingBox.contains(tip, if (it.isHighRisk) .015f else 0f) &&
                (it.isHighRisk || target.boundingBox.contains(tip)) }) {
            return pauseForFailSafe("鄰近風險鍵，請移開手指", nowMs, true)
        }
        if (finger.confidence < CONFIDENCE_FAIL || initial == null) {
            val reason = if (finger.confidence < CONFIDENCE_FAIL) {
                "追蹤信心不足 (${(finger.confidence * 100).toInt()}%)"
            } else {
                "指節比例異常 (${finger.phalanxPx.toInt()}px)"
            }
            return pauseForFailSafe(
                reason = reason,
                nowMs = nowMs,
                shouldSpeakRealign = true
            )
        }

        val adjustment = if (compensated) Parallax.estimate(tip,tilt,initial.cmPerPx,
            imageWidth,imageHeight,focalPx,hoverMm) else null
        val scaleEstimate = if (adjustment==null) initial else
            DynamicScaleEstimator.estimate(adjustment.tip,target.center,finger.phalanxPx,imageWidth,imageHeight,phalanxMm)
                ?: return pauseForFailSafe("請讓指尖和目標完整入鏡",nowMs,true)
        if (adjustment!=null && neighbors.any { n ->
                n.id!=target.id && n.isHighRisk && (n.boundingBox.contains(adjustment.tip,.015f) ||
                    n.boundingBox.contains(adjustment.far,.015f))
            }) return pauseForFailSafe("鄰近風險鍵，請移開手指",nowMs,true)

        // Determine GREEN vs YELLOW gate status
        val gateStatus: GateStatus
        val gateReason: String
        when {
            !compensated && tilt.tiltAngleDeg > TILT_WARN_DEG -> {
                gateStatus = GateStatus.YELLOW
                gateReason = "傾角略斜 (${tilt.tiltAngleDeg.toInt()}°)"
            }
            finger.confidence < CONFIDENCE_GREEN -> {
                gateStatus = GateStatus.YELLOW
                gateReason = "信心邊緣 (${(finger.confidence * 100).toInt()}%)"
            }
            else -> {
                gateStatus = GateStatus.GREEN
                gateReason = if(compensated) "自動補償視差" else "視角與追蹤穩定"
            }
        }

        val distanceCm = scaleEstimate.distanceCm
        val direction = Parallax.direction(scaleEstimate.dxCm,scaleEstimate.dyCm,if(compensated) plane else null)

        // Four-zone transition with hysteresis
        val previousZone = activeZone
        val originalRadius = minOf(scaleEstimate.lockRadiusPx, 0.42f * target.boundingBox.width * imageWidth,
            0.42f * target.boundingBox.height * imageHeight)
        val radius=minOf(originalRadius,(target.inscribedWidthFraction ?: 1f)*imageWidth*.84f)
        val errorPx=if(adjustment==null) 0f else adjustment.uncertaintyPx+maxOf(2f,(plane?.residualPx ?: 0f)*imageWidth/432f)
        if (coarse && compensated && distanceCm<1.5f) {
            return pauseForFailSafe("已接近目標，請多拍入一排按鍵或面板外框",nowMs,true,GateStatus.YELLOW)
        }
        val canLock = !coarse && distanceCm < (radius-errorPx) * scaleEstimate.cmPerPx
        if (gateStatus != GateStatus.GREEN) {
            return pauseForFailSafe(if (!compensated && tilt.tiltAngleDeg > TILT_WARN_DEG) "請穩住手機，露出更多按鍵" else "請放慢手指", nowMs, true, gateStatus)
        }
        if (adjustment!=null && !canLock && distanceCm<=maxOf(.10f,errorPx*scaleEstimate.cmPerPx)) {
            return pauseForFailSafe("已接近目標，請減小斜角再確認",nowMs,true,GateStatus.YELLOW)
        }
        val nextZone = if (canLock) {
            if (previousZone == GuidanceZone.LOCKED) GuidanceZone.LOCKED else GuidanceZone.LOCK_HOLDING
        } else computeNextZoneWithHysteresis(previousZone, distanceCm)

        var lockProgress = 0f

        when (nextZone) {
            GuidanceZone.FAR -> {
                clearLockTimer()
                if (direction != GuidanceDirection.NONE &&
                    (previousZone != GuidanceZone.FAR || nowMs - lastFarVoiceAtMs >= FAR_VOICE_THROTTLE_MS)
                ) {
                    commands.add(FeedbackCommand.SpeakDirection(direction.voicePhrase))
                    lastFarVoiceAtMs = nowMs
                }
            }

            GuidanceZone.MEDIUM -> {
                clearLockTimer()
                if (nowMs - lastFarVoiceAtMs >= 1500L) {
                    commands.add(FeedbackCommand.SpeakDirection(direction.voicePhrase + "一點"))
                    lastFarVoiceAtMs = nowMs
                }
                // Low-frequency slow radar beep + gentle single-pulse vibration (3–8 cm)
                val t = ((FAR_TO_MEDIUM_CM - distanceCm) / (FAR_TO_MEDIUM_CM - MEDIUM_TO_NEAR_CM))
                    .coerceIn(0f, 1f)
                val intervalMs = (680L - (240L * t)).toLong() // 680 ms -> 440 ms
                if (nowMs - lastRadarPulseAtMs >= intervalMs) {
                    commands.add(
                        FeedbackCommand.PlayRadarPulse(
                            playbackRate = 0.85f + 0.08f * t,
                            volume = 0.72f,
                            vibrationDurationMs = 35L,
                            vibrationAmplitude = 80
                        )
                    )
                    lastRadarPulseAtMs = nowMs
                }
            }

            GuidanceZone.NEAR -> {
                clearLockTimer()
                // Stop long directional speech when entering near fine-tuning zone
                if (previousZone == GuidanceZone.FAR || previousZone == GuidanceZone.MEDIUM) {
                    commands.add(FeedbackCommand.StopSpeech)
                }
                // Accelerating radar beep + escalating short vibration (1–3 cm)
                val t = ((MEDIUM_TO_NEAR_CM - distanceCm) / (MEDIUM_TO_NEAR_CM - NEAR_TO_LOCK_CM))
                    .coerceIn(0f, 1f)
                val intervalMs = (320L - (215L * t)).toLong() // 320 ms -> 105 ms
                val pitchRate = 1.05f + 0.43f * t // 1.05x -> 1.48x
                val vibAmp = (125 + (105 * t)).toInt().coerceIn(1, 255)
                val vibDur = (24L + (18L * t)).toLong()

                if (nowMs - lastRadarPulseAtMs >= intervalMs) {
                    commands.add(
                        FeedbackCommand.PlayRadarPulse(
                            playbackRate = pitchRate,
                            volume = 0.85f + 0.15f * t,
                            vibrationDurationMs = vibDur,
                            vibrationAmplitude = vibAmp
                        )
                    )
                    lastRadarPulseAtMs = nowMs
                }
            }

            GuidanceZone.LOCK_HOLDING -> {
                if (previousZone == GuidanceZone.FAR || previousZone == GuidanceZone.MEDIUM) {
                    commands.add(FeedbackCommand.StopSpeech)
                }
                val startMs = lockEnteredAtMs ?: nowMs.also { lockEnteredAtMs = it }
                val dwellMs = (nowMs - startMs).coerceAtLeast(0L)
                lockProgress = (dwellMs.toFloat() / LOCK_HOLD_DURATION_MS.toFloat()).coerceIn(0f, 1f)

                if (dwellMs >= LOCK_HOLD_DURATION_MS) {
                    activeZone = GuidanceZone.LOCKED
                    lockProgress = 1f
                    if (!lockConfirmedForCurrentEntry) {
                        lockConfirmedForCurrentEntry = true
                        commands.add(FeedbackCommand.PlayLockConfirmation(LOCKED_PHRASE))
                    }
                    return GuidanceEvaluation(
                        snapshot = GuidanceSnapshot(
                            zone = GuidanceZone.LOCKED,
                            gateStatus = gateStatus,
                            gateReason = gateReason,
                            direction = GuidanceDirection.NONE,
                            distanceCm = distanceCm,
                            dxCm = scaleEstimate.dxCm,
                            dyCm = scaleEstimate.dyCm,
                            cmPerPx = scaleEstimate.cmPerPx, radiusPx = (radius-errorPx).coerceAtLeast(0f), projectedTip=adjustment?.tip,
                            lockProgress = 1f
                        ),
                        commands = commands
                    )
                }
            }

            GuidanceZone.LOCKED -> {
                lockProgress = 1f
                // Remain stably locked without repeating chime/voice until user lifts or moves out
            }

            else -> Unit
        }

        activeZone = nextZone
        return GuidanceEvaluation(
            snapshot = GuidanceSnapshot(
                zone = nextZone,
                gateStatus = gateStatus,
                gateReason = gateReason,
                direction = if (nextZone == GuidanceZone.LOCKED) GuidanceDirection.NONE else direction,
                distanceCm = distanceCm,
                dxCm = scaleEstimate.dxCm,
                dyCm = scaleEstimate.dyCm,
                cmPerPx = scaleEstimate.cmPerPx, radiusPx = (radius-errorPx).coerceAtLeast(0f), projectedTip=adjustment?.tip,
                lockProgress = lockProgress
            ),
            commands = commands
        )
    }

    private fun computeNextZoneWithHysteresis(
        current: GuidanceZone,
        distanceCm: Float
    ): GuidanceZone {
        return when (current) {
            GuidanceZone.IDLE, GuidanceZone.PAUSED_GATE -> when {

                distanceCm <= MEDIUM_TO_NEAR_CM -> GuidanceZone.NEAR
                distanceCm <= FAR_TO_MEDIUM_CM -> GuidanceZone.MEDIUM
                else -> GuidanceZone.FAR
            }

            GuidanceZone.FAR -> when {

                distanceCm <= MEDIUM_TO_NEAR_CM -> GuidanceZone.NEAR
                distanceCm <= FAR_TO_MEDIUM_CM -> GuidanceZone.MEDIUM
                else -> GuidanceZone.FAR
            }

            GuidanceZone.MEDIUM -> when {

                distanceCm <= MEDIUM_TO_NEAR_CM -> GuidanceZone.NEAR
                distanceCm > MEDIUM_TO_FAR_CM -> GuidanceZone.FAR
                else -> GuidanceZone.MEDIUM
            }

            GuidanceZone.NEAR -> when {

                distanceCm > MEDIUM_TO_FAR_CM -> GuidanceZone.FAR
                distanceCm > NEAR_TO_MEDIUM_CM -> GuidanceZone.MEDIUM
                else -> GuidanceZone.NEAR
            }

            GuidanceZone.LOCK_HOLDING -> when {
                distanceCm > MEDIUM_TO_FAR_CM -> GuidanceZone.FAR
                distanceCm > NEAR_TO_MEDIUM_CM -> GuidanceZone.MEDIUM
                else -> GuidanceZone.NEAR
            }

            GuidanceZone.LOCKED -> when {
                distanceCm > MEDIUM_TO_FAR_CM -> GuidanceZone.FAR
                distanceCm > NEAR_TO_MEDIUM_CM -> GuidanceZone.MEDIUM
                else -> GuidanceZone.NEAR
            }
        }
    }

    private fun pauseForFailSafe(
        reason: String,
        nowMs: Long,
        shouldSpeakRealign: Boolean,
        status: GateStatus = GateStatus.RED
    ): GuidanceEvaluation {
        val commands = mutableListOf<FeedbackCommand>()
        if (activeZone != GuidanceZone.PAUSED_GATE && activeZone != GuidanceZone.IDLE) {
            commands.add(FeedbackCommand.StopSpeech)
        }
        clearLockTimer()
        activeZone = GuidanceZone.PAUSED_GATE

        if (shouldSpeakRealign && nowMs - lastRealignVoiceAtMs >= REALIGN_VOICE_THROTTLE_MS) {
            commands.add(FeedbackCommand.SpeakPauseRealign(if (reason.startsWith("傾角")) REALIGN_PHRASE else reason))
            lastRealignVoiceAtMs = nowMs
        }

        return GuidanceEvaluation(
            snapshot = GuidanceSnapshot(
                zone = GuidanceZone.PAUSED_GATE,
                gateStatus = status,
                gateReason = reason,
                direction = GuidanceDirection.NONE,
                lockProgress = 0f
            ),
            commands = commands
        )
    }

    private fun clearLockTimer() {
        lockEnteredAtMs = null
        lockConfirmedForCurrentEntry = false
    }
}
