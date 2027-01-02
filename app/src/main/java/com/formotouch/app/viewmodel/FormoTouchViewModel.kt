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
import java.util.Locale
import kotlin.math.tan

class FormoTouchViewModel(application: Application) : AndroidViewModel(application) {
    private val settings=application.getSharedPreferences("calibration",android.content.Context.MODE_PRIVATE)
    var phalanxMm=settings.getInt("phalanx",16).coerceIn(10,28)
        private set
    var hoverMm=settings.getInt("hover",35).coerceIn(10,50)
        private set
    private val customProfiles = mutableListOf<KioskProfile>()
    private var activeProfile: KioskProfile? = null
    private var activePageId: String? = null
    private var demoPopupActive: Boolean = false

    fun calibrate(length:Int,hover:Int) {
        phalanxMm=length.coerceIn(10,28)
        hoverMm=hover.coerceIn(10,50)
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
    private var watchdogJob: Job? = null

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
    private fun syncWatchdog() {
        val s = state.value
        val needed = active && !s.isScanningOcr && (
            (s.demo && s.practicePanel != null && s.selectedTarget != null && !s.waiting) ||
                (!s.demo && (s.detectedTargets.isNotEmpty() || s.telemetry.finger.landmarks.isNotEmpty())) ||
                s.waiting
            )
        if (!needed) {
            watchdogJob?.cancel()
            watchdogJob = null
            return
        }
        if (watchdogJob?.isActive == true) return
        watchdogJob = viewModelScope.launch {
            while (isActive) {
                delay(50)
                val cur = state.value
                if (!active || cur.isScanningOcr) continue
                val now = SystemClock.elapsedRealtime()
                if (cur.demo && cur.practicePanel != null && cur.selectedTarget != null && !cur.waiting) {
                    val tip = demoPoint
                    val finger = FingerTrackingResult(true, tip, tip.copy(y = tip.y + .06f),
                        tip.copy(y = tip.y + .12f), .96f, 54f)
                    receive(cur.telemetry.copy(finger = finger), TiltState(
                        tiltAngleDeg = demoAngle,
                        hasScanBaseline = true,
                        estimatedParallaxMm = 20f * tan(Math.toRadians(demoAngle.toDouble())).toFloat()
                    ), now)
                } else if (!cur.demo && (cur.detectedTargets.isNotEmpty() || cur.telemetry.finger.landmarks.isNotEmpty()) && now - lastFrame > 600L) {
                    stopGuidance("影像中斷，請重新掃描", clear = true)
                    break
                } else if (cur.waiting && now - waitingSince > 10000L) {
                    stopGuidance(Outcome.UNKNOWN.text, clear = true)
                    break
                } else if (!cur.demo && cur.detectedTargets.isEmpty() && cur.telemetry.finger.landmarks.isEmpty() && !cur.waiting) {
                    break
                }
            }
            watchdogJob = null
        }
    }

    private fun record(frame:VisionTelemetry,tilt:TiltState) {
        dualTrackAnalyzer.performance.frame(frame,tilt,state.value.guidance,state.value.lastOcrLatencyMs)
    }
    fun onResume() {
        active = true
        if (!state.value.demo) sensor.start() else sensor.stop()
        refreshAudioStatus()
        syncWatchdog()
    }

    fun refreshAudioStatus() {
        val connected = feedback.isHeadsetConnected()
        state.update { it.copy(headsetConnected = connected, audioRouting = feedback.routingMode) }
    }

    fun cycleAudioRouting() {
        val next = when (feedback.routingMode) {
            AudioRoutingMode.AUTO_SMART -> AudioRoutingMode.SPEAKER_ALLOWED
            AudioRoutingMode.SPEAKER_ALLOWED -> AudioRoutingMode.HAPTIC_ONLY
            AudioRoutingMode.HAPTIC_ONLY -> AudioRoutingMode.EARPIECE_FIRST
            AudioRoutingMode.EARPIECE_FIRST -> AudioRoutingMode.AUTO_SMART
        }
        feedback.routingMode = next
        state.update { it.copy(audioRouting = next, headsetConnected = feedback.isHeadsetConnected()) }
        feedback.speakAnnouncement("音訊切換為${next.labelZh}")
    }

    fun handleNfcPayload(payload: String): Boolean {
        val id = KioskPriorRegistry.parseNfcUri(payload) ?: return false
        val profile = KioskPriorRegistry.findById(id, customProfiles) ?: return false
        loadKioskProfile(profile, fromNfc = true)
        return true
    }

    fun simulateNfcTap() {
        val scenario = state.value.practiceScenario
        val profile = when (scenario) {
            PracticeScenario.KIOSK_ORDER -> KioskPriorRegistry.diningOrder
            else -> KioskPriorRegistry.clinicCheckin
        }
        loadKioskProfile(profile, fromNfc = true)
    }

    fun loadKioskProfile(profile: KioskProfile, fromNfc: Boolean = false) {
        val token = ++generation
        timeout?.cancel()
        dualTrackAnalyzer.cancelCapture()
        dualTrackAnalyzer.tracker.clear()
        engine.reset()
        feedback.stopAll()
        absentSince = null
        baseline = emptyList()
        activeProfile = profile
        val page = profile.firstPage
        activePageId = page.pageId
        demoPopupActive = false
        val targets = page.buttons.map { it.toPanelTarget() }
        val isDemo = state.value.demo
        if (!isDemo) {
            sensor.start()
            sensor.captureScanBaseline()
            dualTrackAnalyzer.tracker.setPrior(targets, profile.cornerTagIds)
        } else {
            sensor.stop()
        }
        val session = KioskSessionState(
            profileId = profile.id,
            profileName = profile.name,
            currentPageId = page.pageId,
            stepIndex = page.stepIndex,
            totalSteps = profile.pages.size,
            driftState = DriftState.PRIOR_VERIFIED,
            driftMessage = if (fromNfc) "NFC 秒啟先驗載入完成" else "先驗版型已載入",
            popupSimulated = false
        )
        val banner = (if (fromNfc) "NFC 秒啟：${profile.name} · " else "") + page.promptZh
        state.update {
            it.copy(
                detectedTargets = targets,
                selectedTargetId = null,
                waiting = false,
                isScanningOcr = false,
                kioskSession = session,
                trackingMode = TrackingMode.FORMOTAG_4CORNER,
                telemetry = if (it.demo) VisionTelemetry(
                    uprightWidth = 900,
                    uprightHeight = 900,
                    rotationDegrees = 0,
                    alignment = AlignmentResult(targets, inliers = 64, method = "FormoTag 4角內插", viewCount = 4)
                ) else it.telemetry,
                statusBannerText = banner
            )
        }
        feedback.speakAnnouncement(banner)
        if (isDemo) {
            viewModelScope.launch {
                val bitmap = withContext(Dispatchers.Default) {
                    PracticePanel.renderKioskPage(profile, page, "待機", false)
                }
                if (token == generation && state.value.demo) {
                    state.update { it.copy(practicePanel = bitmap) }
                    syncWatchdog()
                }
            }
        } else {
            syncWatchdog()
        }
    }

    fun switchPracticeScenario(scenario: PracticeScenario) {
        state.update { it.copy(practiceScenario = scenario) }
        if (state.value.demo) scanPanel()
    }

    fun toggleDemoPopup() {
        val s = state.value
        val profile = activeProfile ?: return
        val page = activePageId?.let { profile.page(it) } ?: return
        if (!s.demo) return
        val token = generation
        demoPopupActive = !demoPopupActive
        val observed = if (demoPopupActive) listOf("限時優惠加購彈窗", "加購39元薯條", "關閉彈窗")
        else page.buttons.map { it.label }
        val drift = DriftChecker.evaluate(page, observed)
        val targets = if (drift.state == DriftState.DRIFT_FALLBACK_OCR) {
            listOf(PracticePanel.popupCloseTarget)
        } else {
            page.buttons.map { it.toPanelTarget() }
        }
        val session = s.kioskSession?.copy(
            driftState = drift.state,
            driftMessage = drift.reason,
            popupSimulated = demoPopupActive
        )
        engine.reset()
        state.update {
            it.copy(
                detectedTargets = targets,
                selectedTargetId = null,
                waiting = false,
                kioskSession = session,
                statusBannerText = drift.reason
            )
        }
        feedback.speakAnnouncement(drift.reason)
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.Default) {
                PracticePanel.renderKioskPage(profile, page, demoStatus, demoPopupActive)
            }
            if (token == generation && state.value.demo) {
                state.update { it.copy(practicePanel = bitmap) }
            }
        }
    }

    fun exportPriorJson(): String {
        val profile = activeProfile ?: KioskPriorRegistry.clinicCheckin
        return KioskPriorRegistry.toJson(profile)
    }

    fun importPriorJson(raw: String): String {
        val parsed = KioskPriorRegistry.fromJson(raw)
        customProfiles.removeAll { it.id == parsed.id }
        customProfiles.add(parsed)
        loadKioskProfile(parsed, fromNfc = false)
        return "已匯入機台先驗：${parsed.name}（共 ${parsed.pages.size} 頁）"
    }
    fun onPause() {
        active = false
        watchdogJob?.cancel()
        watchdogJob = null
        sensor.stop()
        invalidate()
        state.value = FormoTouchUiState(demo=state.value.demo, modelInitError=hand.initError,
            audioRouting = feedback.routingMode,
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
        if (practice) sensor.stop() else if (active) sensor.start()
        state.value = FormoTouchUiState(demo=practice, modelInitError=hand.initError,
            audioRouting = feedback.routingMode, headsetConnected = feedback.isHeadsetConnected(),
            isDebugOverlayEnabled=!practice)
        if (practice) scanPanel() else syncWatchdog()
    }
    fun reportCameraError(message: String) {
        stopGuidance(message, clear = true)
    }

    fun toggleDebugOverlay() { state.update { it.copy(isDebugOverlayEnabled=!it.isDebugOverlayEnabled) } }

    fun scanPanel() {
        if (state.value.isScanningOcr) return
        invalidate()
        demoAngle = 0f
        demoPoint = NormalizedPoint(.13f,.87f)
        demoStatus = "待機"
        demoPopupActive = false
        if (state.value.demo && state.value.practiceScenario != PracticeScenario.WASHING_MACHINE) {
            val profile = when (state.value.practiceScenario) {
                PracticeScenario.KIOSK_ORDER -> KioskPriorRegistry.diningOrder
                else -> KioskPriorRegistry.clinicCheckin
            }
            loadKioskProfile(profile, fromNfc = false)
            return
        }
        activeProfile = null
        activePageId = null
        state.update { it.copy(selectedTargetId=null,detectedTargets=emptyList(), waiting=false,
            kioskSession = null, trackingMode = TrackingMode.MARKERLESS_FALLBACK,
            telemetry=VisionTelemetry(),previewFinger=null, guidance=GuidanceSnapshot()) }
        capture(false)
    }

    private fun capture(verify: Boolean) {
        val token = ++generation
        val s = state.value
        val isDemoCapture = s.demo
        val selectedSnapshot = s.selectedTarget
        val msg = if (verify) "正在核對面板狀態" else "正在離線辨識文字"
        state.value = s.copy(isScanningOcr=true, statusBannerText=msg)
        syncWatchdog()
        feedback.speakAnnouncement(msg)
        timeout = viewModelScope.launch {
            delay(8500)
            if (generation == token) stopGuidance(if (verify) Outcome.UNKNOWN.text else "取景逾時，請重新掃描", true)
        }
        val callback: (Bitmap, FingerTrackingResult) -> Unit = { image, capturedHand ->
            viewModelScope.launch {
                if (!active || token != generation) {
                    if (!isDemoCapture) image.recycle()
                    return@launch
                }
                if (!isDemoCapture && !verify) {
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
                    val visible = if (isDemoCapture) read.targets else read.targets.filter {
                        dualTrackAnalyzer.visible(image,it.boundingBox)
                    }
                    val words = visible.map { it.label }
                    if (verify) {
                        val profile = activeProfile
                        val currentPage = activePageId?.let { profile?.page(it) }
                        if (!isDemoCapture && profile != null && currentPage != null && selectedSnapshot != null) {
                            val priorBtn = currentPage.buttons.firstOrNull { it.id == selectedSnapshot.id }
                            val nextPage = priorBtn?.nextPageId?.let { profile.page(it) }
                            val targetPage = nextPage ?: currentPage
                            val drift = DriftChecker.evaluate(targetPage, words)
                            if (drift.state == DriftState.PRIOR_VERIFIED && priorBtn?.nextPageId == "done") {
                                stopGuidance("核對吻合！已完成「${profile.name}」全部 ${profile.pages.size} 步驟", true)
                                return@launch
                            }
                            if (drift.state == DriftState.PRIOR_VERIFIED && nextPage != null) {
                                activePageId = nextPage.pageId
                                val nextTargets = nextPage.buttons.map { it.toPanelTarget() }
                                dualTrackAnalyzer.tracker.setPrior(nextTargets, profile.cornerTagIds)
                                engine.reset()
                                state.update {
                                    it.copy(
                                        isScanningOcr = false,
                                        detectedTargets = nextTargets,
                                        selectedTargetId = null,
                                        waiting = false,
                                        kioskSession = it.kioskSession?.copy(
                                            currentPageId = nextPage.pageId,
                                            stepIndex = nextPage.stepIndex,
                                            driftState = DriftState.PRIOR_VERIFIED,
                                            driftMessage = drift.reason
                                        ),
                                        statusBannerText = "已進入${nextPage.promptZh}"
                                    )
                                }
                                feedback.speakAnnouncement("已進入${nextPage.promptZh}")
                                syncWatchdog()
                                return@launch
                            }
                            if (drift.popupDetected) {
                                val fallbackTargets = visible.filter { Verification.status(it.label) == null && it.label.length <= 12 }
                                val align = dualTrackAnalyzer.tracker.begin(image, fallbackTargets, false)
                                engine.reset()
                                state.update {
                                    it.copy(
                                        isScanningOcr = false,
                                        detectedTargets = if (align.issue == null) align.targets else emptyList(),
                                        selectedTargetId = null,
                                        waiting = false,
                                        kioskSession = it.kioskSession?.copy(
                                            driftState = DriftState.DRIFT_FALLBACK_OCR,
                                            driftMessage = drift.reason
                                        ),
                                        statusBannerText = drift.reason
                                    )
                                }
                                feedback.speakAnnouncement(drift.reason)
                                syncWatchdog()
                                return@launch
                            }
                        }
                        val aligned = isDemoCapture || capturedHand.landmarks.isEmpty() && dualTrackAnalyzer.tracker.track(image,capturedHand)?.let { it.issue == null } == true &&
                            state.value.telemetry.alignment?.let { it.issue == null } == true && state.value.telemetry.finger.landmarks.isEmpty() &&
                            angleValid(state.value.tiltState,state.value.telemetry.alignment,SystemClock.elapsedRealtime())
                        val result = if (aligned && selectedSnapshot != null) Verification.compare(selectedSnapshot.label, baseline, words) else Outcome.UNKNOWN
                        stopGuidance(result.text,true)
                        return@launch
                    }
                    baseline = words
                    val candidates = if (isDemoCapture) PracticePanel.targets else visible.filter {
                        Verification.status(it.label) == null && it.label.length <= 12
                    }
                    val buttons = if (isDemoCapture) candidates else withContext(Dispatchers.Default) {
                        runCatching { PanelLayout.infer(image,candidates) }.getOrDefault(candidates)
                    }
                    if(token!=generation) return@launch
                    val align = dualTrackAnalyzer.tracker.begin(image,buttons,isDemoCapture)
                    val choices = if (align.issue==null) align.targets else emptyList()
                    val count = PracticePanel.labels.count { it in words }
                    val info = when {
                        align.issue != null -> align.issue
                        isDemoCapture -> "練習面板已載入，請選擇按鍵"
                        else -> "找到 ${choices.size} 個候選，請選擇按鍵"
                    }
                    lastFrame=SystemClock.elapsedRealtime()
                    state.update { it.copy(isScanningOcr=false,detectedTargets=choices,
                        practicePanel=if (isDemoCapture) image else null,
                        lastOcrLatencyMs=read.latencyMs,
                        telemetry=if (isDemoCapture) VisionTelemetry(uprightWidth=900,uprightHeight=900,
                            rotationDegrees=0,alignment=align) else it.telemetry.copy(alignment=align),
                        statusBannerText=info, demoCount=count) }
                    feedback.speakAnnouncement(info)
                    syncWatchdog()
                } catch (e: Exception) {
                    android.util.Log.w("FormoTouch.VM", "capture failed: ${e.message}")
                    if (generation == token) stopGuidance(if (verify) Outcome.UNKNOWN.text else "掃描失敗，請重新取景",true)
                } finally {
                    if (!isDemoCapture) image.recycle()
                }
            }
        }
        if (isDemoCapture) {
            viewModelScope.launch {
                val image = withContext(Dispatchers.Default) { PracticePanel.render(demoStatus) }
                if (token != generation || !active) return@launch
                state.update { it.copy(practicePanel = image) }
                callback(image, FingerTrackingResult())
            }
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
        syncWatchdog()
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
        syncWatchdog()
    }
    fun movePractice(p: NormalizedPoint) { demoPoint = p }
    fun toggleAngle() { demoAngle = if (demoAngle == 0f) 27f else 0f }
    fun simulateTap() {
        val s = state.value
        if (!s.demo || !s.waiting || s.isScanningOcr) return
        val selected = s.selectedTarget ?: return
        val profile = activeProfile
        val page = activePageId?.let { profile?.page(it) }
        if (profile != null && page != null) {
            if (demoPopupActive && selected.id == PracticePanel.popupCloseTarget.id) {
                toggleDemoPopup()
                return
            }
            val token = generation
            val priorBtn = page.buttons.firstOrNull { it.id == selected.id }
            val nextId = priorBtn?.nextPageId
            demoStatus = selected.label
            if (nextId == "done") {
                val doneMsg = "核對吻合！已完成「${profile.name}」全部 ${profile.pages.size} 步驟（已選 ${selected.label}）"
                engine.reset()
                state.update {
                    it.copy(
                        selectedTargetId = null,
                        waiting = false,
                        kioskSession = it.kioskSession?.copy(completed = true, driftMessage = "三步驟完成"),
                        statusBannerText = doneMsg
                    )
                }
                feedback.speakAnnouncement(doneMsg)
                syncWatchdog()
                viewModelScope.launch {
                    val doneBmp = withContext(Dispatchers.Default) {
                        PracticePanel.renderKioskPage(profile, page, "完成：${selected.label}", false)
                    }
                    if (token == generation && state.value.demo) {
                        state.update { it.copy(practicePanel = doneBmp) }
                    }
                }
                return
            }
            val nextPage = nextId?.let { profile.page(it) }
            if (nextPage != null) {
                activePageId = nextPage.pageId
                val nextTargets = nextPage.buttons.map { it.toPanelTarget() }
                val msg = "已確認「${selected.label}」，進入${nextPage.promptZh}"
                engine.reset()
                state.update {
                    it.copy(
                        detectedTargets = nextTargets,
                        selectedTargetId = null,
                        waiting = false,
                        kioskSession = it.kioskSession?.copy(
                            currentPageId = nextPage.pageId,
                            stepIndex = nextPage.stepIndex,
                            driftState = DriftState.PRIOR_VERIFIED,
                            driftMessage = "局部先驗核對吻合 (<50ms)"
                        ),
                        statusBannerText = msg
                    )
                }
                feedback.speakAnnouncement(msg)
                syncWatchdog()
                viewModelScope.launch {
                    val nextBmp = withContext(Dispatchers.Default) {
                        PracticePanel.renderKioskPage(profile, nextPage, demoStatus, false)
                    }
                    if (token == generation && state.value.demo) {
                        state.update { it.copy(practicePanel = nextBmp) }
                    }
                }
                return
            }
        }
        demoStatus = selected.label
        capture(true)
    }

    private fun angleValid(tilt:TiltState, alignment:AlignmentResult?,now:Long) =
        (tilt.hasScanBaseline && now-tilt.sampledAtMs in 0..250L && tilt.tiltAngleDeg <= GuidanceEngine.TILT_WARN_DEG) ||
            (dualTrackAnalyzer.focalRatio in .35f..3f && Parallax.usable(tilt,alignment?.plane,now))

    private fun receive(frame: VisionTelemetry, originalTilt: TiltState, now: Long) {
        lastFrame = now
        val s = state.value
        val aligned = frame.alignment
        // Auto-capture baseline on first live FormoTag lock if NFC/prior loaded before IMU settled
        val tilt = if (!s.demo && !originalTilt.hasScanBaseline && aligned != null &&
            aligned.issue == null && aligned.method.startsWith("FormoTag")
        ) {
            sensor.captureScanBaseline()
            sensor.tiltState.value
        } else {
            originalTilt
        }
        val targets = if (s.detectedTargets.isNotEmpty() && aligned != null && aligned.issue == null)
            aligned.targets else s.detectedTargets
        val detectedMode = if (aligned?.method?.startsWith("FormoTag") == true)
            TrackingMode.FORMOTAG_4CORNER else TrackingMode.MARKERLESS_FALLBACK
        val fresh=s.previewFinger?.takeIf { it.timestampMs>frame.finger.timestampMs }
        val next = s.copy(telemetry=frame,previewFinger=fresh,tiltState=tilt,detectedTargets=targets,trackingMode=detectedMode)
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
            !s.demo && sensor.hasHardwareSensor && tilt.hasScanBaseline && now-tilt.sampledAtMs !in 0..250L -> "等待最新角度資料"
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
            else -> String.format(Locale.US, "%s  %s   約 %.1f 公分", g.direction.voicePhrase, g.direction.arrowSymbol, g.distanceCm)
        }
        state.value=next.copy(guidance=g,waiting=locked,statusBannerText=info)
        if (!s.demo) syncWatchdog()
    }

    override fun onCleared() {
        active=false
        watchdogJob?.cancel()
        watchdogJob=null
        dualTrackAnalyzer.close()
        dualTrackAnalyzer.tracker.clear()
        scanner.close()
        sensor.stop()
        feedback.release()
        super.onCleared()
    }
}
