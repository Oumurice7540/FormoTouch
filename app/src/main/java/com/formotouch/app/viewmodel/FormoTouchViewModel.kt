package com.formotouch.app.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.formotouch.app.guidance.*
import com.formotouch.app.model.*
import com.formotouch.app.sensor.TiltSensorMonitor
import com.formotouch.app.vision.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.tan

class FormoTouchViewModel(application: Application) : AndroidViewModel(application) {
    private val settings=application.getSharedPreferences("calibration",android.content.Context.MODE_PRIVATE)
    var phalanxMm=settings.getInt("phalanx",16).coerceIn(10,28)
        private set
    var hoverMm=settings.getInt("hover",20).coerceIn(10,35)
        private set
    fun calibrate(length:Int,hover:Int) {
        phalanxMm=length.coerceIn(10,28)
        hoverMm=hover.coerceIn(10,35)
        settings.edit().putInt("phalanx",phalanxMm).putInt("hover",hoverMm).apply()
        engine.reset()
    }
    private val hand = HandTracker(application)
    private val scanner = PanelOcrScanner()
    private val sensor = TiltSensorMonitor(application)
    private val engine = GuidanceEngine()
    private val feedback = FeedbackController(application)
    private val state = MutableStateFlow(FormoTouchUiState(modelInitError = hand.initError))
    val uiState = state.asStateFlow()
    val s25 get() = dualTrackAnalyzer.tracker.s25
    val voiceReady get() = feedback.voiceReady
    private var active = false
    private var generation = 0
    private var baseline = emptyList<String>()
    private var lastFrame = 0L
    private var absentSince: Long? = null
    private var waitingSince = 0L
    private var demoPoint = NormalizedPoint(.13f,.87f)
    private var demoAngle = 0f
    private var demoStatus = "待機"
    private var timeout: Job? = null

    val dualTrackAnalyzer:DualTrackAnalyzer = DualTrackAnalyzer(hand,{ sensor.tiltState.value }, onHand={ finger,w,h ->
        // This early result is display-only. Never evaluate a new hand on an old pose.
        val posted=SystemClock.elapsedRealtime()
        viewModelScope.launch(Dispatchers.Main.immediate) {
            val s=state.value
            if(active && !s.demo && w==s.telemetry.uprightWidth && h==s.telemetry.uprightHeight &&
                SystemClock.elapsedRealtime()-posted<120 && s.telemetry.alignment!=null) {
                state.value=s.copy(previewFinger=finger)
            }
        }
    }) { frame,tilt ->
        val at = SystemClock.elapsedRealtime()
        viewModelScope.launch(Dispatchers.Main.immediate) {
            if (active && !state.value.demo && SystemClock.elapsedRealtime() - at < 250) {
                receive(frame, tilt, at)
                record(frame,tilt)
            }
        }
    }
    init {
        viewModelScope.launch {
            while (isActive) {
                delay(50)
                val s = state.value
                if (!active || s.isScanningOcr) continue
                val now = SystemClock.elapsedRealtime()
                if (s.demo && s.practicePanel != null && s.selectedTarget != null && !s.waiting) {
                    val tip = demoPoint
                    val finger = FingerTrackingResult(true,tip,tip.copy(y=tip.y+.06f),
                        tip.copy(y=tip.y+.12f),.96f,54f)
                    receive(s.telemetry.copy(finger=finger), TiltState(tiltAngleDeg=demoAngle,
                        hasScanBaseline=true,estimatedParallaxMm=20f*tan(Math.toRadians(demoAngle.toDouble())).toFloat()), now)
                } else if (!s.demo && (s.detectedTargets.isNotEmpty() || s.telemetry.finger.landmarks.isNotEmpty()) && now - lastFrame > 600L) {
                    stopGuidance("影像中斷，請重新掃描", clear=true)
                } else if (s.waiting && now - waitingSince > 10000L) {
                    stopGuidance(Outcome.UNKNOWN.text, clear=true)
                }
            }
        }
    }

    private fun record(frame:VisionTelemetry,tilt:TiltState) {
        dualTrackAnalyzer.performance.frame(frame,tilt,state.value.guidance,state.value.lastOcrLatencyMs)
    }
    fun onResume() { active = true; sensor.start() }
    fun onPause() {
        active = false
        sensor.stop()
        invalidate()
        state.value = FormoTouchUiState(demo=state.value.demo, modelInitError=hand.initError,
            statusBannerText="已暫停，請重新掃描")
    }
    private fun invalidate() {
        generation++
        timeout?.cancel()
        dualTrackAnalyzer.cancelCapture()
        dualTrackAnalyzer.tracker.clear()
        sensor.clearBaseline()
        engine.reset()
        feedback.stopAll()
        absentSince = null
        baseline = emptyList()
    }
    fun switchMode() {
        invalidate()
        val practice = !state.value.demo
        state.value = FormoTouchUiState(demo=practice, modelInitError=hand.initError,
            isDebugOverlayEnabled=!practice)
        if (practice) scanPanel()
    }
    fun toggleDebugOverlay() { state.update { it.copy(isDebugOverlayEnabled=!it.isDebugOverlayEnabled) } }

    fun scanPanel() {
        if (state.value.isScanningOcr) return
        invalidate()
        demoAngle = 0f
        demoPoint = NormalizedPoint(.13f,.87f)
        demoStatus = "待機"
        state.update { it.copy(selectedTargetId=null,detectedTargets=emptyList(), waiting=false,
            telemetry=VisionTelemetry(),previewFinger=null, guidance=GuidanceSnapshot()) }
        capture(false)
    }

    private fun capture(verify: Boolean) {
        val token = ++generation
        val s = state.value
        val msg = if (verify) "正在核對面板狀態" else "正在離線辨識文字"
        state.value = s.copy(isScanningOcr=true, statusBannerText=msg)
        feedback.speakAnnouncement(msg)
        timeout = viewModelScope.launch {
            delay(8500)
            if (generation == token) stopGuidance(if (verify) Outcome.UNKNOWN.text else "取景逾時，請重新掃描", true)
        }
        val callback: (Bitmap, FingerTrackingResult) -> Unit = { image, capturedHand ->
            viewModelScope.launch {
                if (!active || token != generation) { image.recycle(); return@launch }
                if (!s.demo && !verify) {
                    if (capturedHand.landmarks.isNotEmpty()) {
                        image.recycle()
                        stopGuidance("請先將手移開，再掃描面板",true)
                        return@launch
                    }
                    sensor.captureScanBaseline()
                }
                try {
                    val read = withContext(Dispatchers.Default) { scanner.scanPanel(image) }
                    if (token != generation) return@launch
                    timeout?.cancel()
                    val visible=if(s.demo) read.targets else read.targets.filter {
                        dualTrackAnalyzer.visible(image,it.boundingBox)
                    }
                    val words = visible.map { it.label }
                    if (verify) {
                        val aligned = s.demo || capturedHand.landmarks.isEmpty() && dualTrackAnalyzer.tracker.track(image,capturedHand)?.let { it.issue == null } == true &&
                            state.value.telemetry.alignment?.let { it.issue == null } == true && state.value.telemetry.finger.landmarks.isEmpty() &&
                            angleValid(state.value.tiltState,state.value.telemetry.alignment,SystemClock.elapsedRealtime())
                        val result = if (aligned) Verification.compare(s.selectedTarget!!.label, baseline,words) else Outcome.UNKNOWN
                        stopGuidance(result.text,true)
                        return@launch
                    }
                    baseline = words
                    val candidates = if (s.demo) PracticePanel.targets else visible.filter {
                        Verification.status(it.label) == null && it.label.length <= 12
                    }
                    val buttons=if (s.demo) candidates else withContext(Dispatchers.Default) {
                        runCatching { PanelLayout.infer(image,candidates) }.getOrDefault(candidates)
                    }
                    if(token!=generation) return@launch
                    val align = dualTrackAnalyzer.tracker.begin(image,buttons,s.demo)
                    val choices = if (align.issue==null) align.targets else emptyList()
                    val count = PracticePanel.labels.count { it in words }
                    val info = when {
                        align.issue != null -> align.issue
                        s.demo -> "練習面板已載入，請選擇按鍵"
                        else -> "找到 ${choices.size} 個候選，請選擇按鍵"
                    }
                    lastFrame=SystemClock.elapsedRealtime()
                    state.update { it.copy(isScanningOcr=false,detectedTargets=choices,
                        practicePanel=if (s.demo) image else null,
                        lastOcrLatencyMs=read.latencyMs,
                        telemetry=if (s.demo) VisionTelemetry(uprightWidth=900,uprightHeight=900,
                            rotationDegrees=0,alignment=align) else it.telemetry.copy(alignment=align),
                        statusBannerText=info, demoCount=count) }
                    feedback.speakAnnouncement(info)
                } catch (e: Exception) {
                    if (generation == token) stopGuidance(if (verify) Outcome.UNKNOWN.text else "掃描失敗，請重新取景",true)
                } finally {
                    if (!s.demo) image.recycle()
                }
            }
        }
        if (s.demo) {
            val image = PracticePanel.render(demoStatus)
            state.update { it.copy(practicePanel=image) }
            callback(image,FingerTrackingResult())
        } else dualTrackAnalyzer.captureNextUprightFrame(callback)
    }

    fun selectTarget(target: PanelButtonTarget) {
        val s = state.value
        if (s.isScanningOcr || s.waiting || s.detectedTargets.none { it.id==target.id }) return
        if (target.isHighRisk) { stopGuidance("風險按鍵，已拒絕導引"); return }
        engine.reset()
        feedback.stopAll()
        lastFrame = SystemClock.elapsedRealtime()
        state.value = s.copy(selectedTargetId=target.id,guidance=GuidanceSnapshot(),statusBannerText="目標 ${target.label}")
        feedback.speakAnnouncement("目標${target.label}，請移入食指")
    }

    fun selectTargetAtNormalizedPoint(point: NormalizedPoint) {
        val s = state.value
        if (s.telemetry.alignment?.let { it.issue == null } != true) return
        s.detectedTargets.singleOrNull { it.boundingBox.contains(point,.008f) }?.let(::selectTarget)
    }
    fun readKeys() {
        feedback.speakAnnouncement(state.value.detectedTargets.joinToString("，") {
            if (it.isHighRisk) it.label + "，風險鍵" else it.label
        })
    }
    fun stopGuidance(message: String = "已停止導引", clear: Boolean = false) {
        val discard = clear || state.value.isScanningOcr || state.value.waiting
        if (discard) invalidate() else { engine.reset(); feedback.stopAll() }
        state.update { it.copy(selectedTargetId=null,waiting=false,isScanningOcr=false,
            detectedTargets=if (discard) emptyList() else it.detectedTargets,
            telemetry=if (discard) it.telemetry.copy(finger=FingerTrackingResult(),alignment=null) else it.telemetry,
            previewFinger=null,guidance=GuidanceSnapshot(),statusBannerText=message) }
        feedback.speakAnnouncement(message)
    }
    fun movePractice(p: NormalizedPoint) { demoPoint = p }
    fun toggleAngle() { demoAngle = if (demoAngle == 0f) 27f else 0f }
    fun simulateTap() {
        val s = state.value
        if (!s.demo || !s.waiting || s.isScanningOcr) return
        demoStatus = s.selectedTarget?.label ?: return
        capture(true)
    }

    private fun angleValid(tilt:TiltState, alignment:AlignmentResult?,now:Long) =
        (tilt.hasScanBaseline && now-tilt.sampledAtMs in 0..250L && tilt.tiltAngleDeg <= GuidanceEngine.TILT_WARN_DEG) ||
            (dualTrackAnalyzer.focalRatio in .35f..3f && Parallax.usable(tilt,alignment?.plane,now))

    private fun receive(frame: VisionTelemetry, tilt: TiltState, now: Long) {
        lastFrame = now
        val s = state.value
        val aligned = frame.alignment
        val targets = if (s.detectedTargets.isNotEmpty() && aligned != null && aligned.issue == null)
            aligned.targets else s.detectedTargets
        val fresh=s.previewFinger?.takeIf { it.timestampMs>frame.finger.timestampMs }
        val next = s.copy(telemetry=frame,previewFinger=fresh,tiltState=tilt,detectedTargets=targets)
        val target = next.selectedTarget
        if (target == null || s.isScanningOcr) {
            val liveStatus = if (!s.demo && !s.isScanningOcr && aligned!=null && targets.isNotEmpty()) {
                aligned.issue ?: "已定位，請選擇按鍵"
            } else next.statusBannerText
            state.value=next.copy(statusBannerText=liveStatus,guidance=if (s.isScanningOcr) s.guidance else GuidanceSnapshot(
                gateStatus=if (aligned?.issue != null) GateStatus.RED else GateStatus.YELLOW,
                gateReason=aligned?.issue ?: "待命"))
            return
        }
        val issue = when {
            !s.demo && hand.initError != null -> "手部模型不可用"
            !s.demo && tilt.hasScanBaseline && now-tilt.sampledAtMs !in 0..250L -> "等待最新角度資料"
            !tilt.hasScanBaseline -> "缺少角度基準，請重新掃描"
            aligned == null -> "無面板定位，請重新掃描"
            frame.frameTimeMs > 200 -> "影像處理過慢"
            fresh!=null && (fresh.timestampMs-frame.finger.timestampMs>80L ||
                fresh.isDetected!=frame.finger.isDetected || (fresh.isDetected && fresh.confidence<.70f)) -> "正在更新面板位置"
            else -> aligned.issue
        }
        if (s.waiting) {
            state.value = if (s.demo) next else next.copy(statusBannerText="對準後請移開手指，等候核對",
                guidance=GuidanceSnapshot(zone=GuidanceZone.LOCKED,gateStatus=GateStatus.YELLOW,gateReason="等待核對"))
            if (issue != null || (!s.demo && !angleValid(tilt,aligned,now))) {
                absentSince=null
                state.value=next.copy(statusBannerText=issue ?: "請穩住手機並露出按鍵以核對",
                    guidance=GuidanceSnapshot(gateStatus=GateStatus.RED,gateReason="等待核對"))
            } else if (frame.finger.landmarks.isEmpty()) {
                val since = absentSince ?: now.also { absentSince=it }
                if (now - since >= 450) capture(true)
            } else absentSince=null
            return
        }
        val eval = engine.evaluate(target,frame.finger,tilt,frame.uprightWidth,frame.uprightHeight,now,issue,targets,
            aligned?.plane,dualTrackAnalyzer.focalRatio*frame.uprightHeight,
            if(s.demo) 16 else phalanxMm,hoverMm)
        feedback.execute(eval.commands)
        val g = eval.snapshot
        val locked = g.zone == GuidanceZone.LOCKED
        if (locked) { waitingSince=now; absentSince=null }
        val info = when (g.zone) {
            GuidanceZone.PAUSED_GATE -> g.gateReason
            GuidanceZone.LOCKED -> if (s.demo) "已對準，請模擬點按" else "對準後請移開手指，等候核對"
            GuidanceZone.LOCK_HOLDING -> "保持穩定  ${(100*g.lockProgress).toInt()}%"
            else -> "${g.direction.voicePhrase}  ${g.direction.arrowSymbol}   約 %.1f 公分".format(g.distanceCm)
        }
        state.value=next.copy(guidance=g,waiting=locked,statusBannerText=info)
    }

    override fun onCleared() {
        active=false
        dualTrackAnalyzer.close()
        dualTrackAnalyzer.tracker.clear()
        scanner.close()
        sensor.stop()
        feedback.release()
        super.onCleared()
    }
}
