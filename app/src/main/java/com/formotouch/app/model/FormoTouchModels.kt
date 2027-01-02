package com.formotouch.app.model

import kotlin.math.abs

/**
 * Canonical upright normalized coordinate in [0f, 1f], already rotated by CameraX rotationDegrees.
 * (0, 0) is top-left of the upright camera frame; (1, 1) is bottom-right.
 */
data class NormalizedPoint(
    val x: Float,
    val y: Float
)

/**
 * Axis-aligned bounding box in canonical upright normalized [0f, 1f] coordinates.
 */
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val center: NormalizedPoint
        get() = NormalizedPoint(
            x = (left + right) * 0.5f,
            y = (top + bottom) * 0.5f
        )

    fun contains(point: NormalizedPoint, padding: Float = 0f): Boolean {
        return point.x in (left - padding)..(right + padding) &&
            point.y in (top - padding)..(bottom + padding)
    }
}

/**
 * A touchable panel button detected by offline ML Kit Traditional Chinese OCR.
 */
data class PanelButtonTarget(
    val id: String,
    val label: String,
    val boundingBox: NormalizedRect,
    val center: NormalizedPoint = boundingBox.center,
    val isHighRisk: Boolean = false,
    val inscribedWidthFraction:Float? = null,
    val textBox:NormalizedRect = boundingBox,
    val outline:List<NormalizedPoint> = emptyList()
)

/**
 * Real-time output from MediaPipe HandLandmarker (Fast Track).
 */
data class FingerTrackingResult(
    val isDetected: Boolean = false,
    val tipLandmark8: NormalizedPoint? = null,
    val dipLandmark7: NormalizedPoint? = null,
    val pipLandmark6: NormalizedPoint? = null,
    val confidence: Float = 0f,
    val phalanxPx: Float = 0f,
    val landmarks: List<NormalizedPoint> = emptyList(),
    val inferenceTimeMs: Float = 0f,
    val backend:String = "CPU",
    val timestampMs:Long = 0L,
    val inputWidth:Int = 0,
    val displayOffset:NormalizedPoint? = null
)

/**
 * IMU tilt monitoring state for parallax fail-safe gating.
 */
data class TiltState(
    val tiltAngleDeg: Float = 0f,
    val rollDeg: Float = 0f,
    val pitchDeg: Float = 0f,
    val hasScanBaseline: Boolean = false,
    val isTooTilted: Boolean = false,
    val estimatedParallaxMm: Float = 0f,
    val panelNormal: NormalizedPoint? = null,
    val sampledAtMs: Long = 0L
)

/**
 * Uncertainty gating traffic light for judges/debug overlay and fail-safe pause.
 */
enum class GateStatus(val labelZh: String) {
    GREEN("條件符合"),
    YELLOW("邊緣警示"),
    RED("暫停導引")
}

/**
 * Four-zone guidance state machine plus idle / paused / lock-holding states.
 */
enum class GuidanceZone(val labelZh: String) {
    IDLE("待命"),
    PAUSED_GATE("閘控暫停"),
    FAR("遠距導引"),
    MEDIUM("中距接近"),
    NEAR("近距微調"),
    LOCK_HOLDING("穩定對準中"),
    LOCKED("已鎖定")
}

enum class GuidanceDirection(val voicePhrase: String, val arrowSymbol: String) {
    LEFT("往左", "←"),
    RIGHT("往右", "→"),
    UP("往上", "↑"),
    DOWN("往下", "↓"),
    NONE("", "•")
}

/**
 * Snapshot produced by GuidanceEngine for every tracked frame.
 */
data class GuidanceSnapshot(
    val zone: GuidanceZone = GuidanceZone.IDLE,
    val gateStatus: GateStatus = GateStatus.GREEN,
    val gateReason: String = "就緒",
    val direction: GuidanceDirection = GuidanceDirection.NONE,
    val distanceCm: Float? = null,
    val dxCm: Float? = null,
    val dyCm: Float? = null,
    val cmPerPx: Float? = null,
    val radiusPx: Float = 0f,
    val lockProgress: Float = 0f,
    val projectedTip: NormalizedPoint? = null
)

/**
 * Frame-level telemetry from DualTrackAnalyzer.
 */
data class VisionTelemetry(
    val alignment: AlignmentResult? = null,
    val fps: Float = 0f,
    val frameTimeMs: Float = 0f,
    val uprightWidth: Int = 720,
    val uprightHeight: Int = 1280,
    val rotationDegrees: Int = 90,
    val finger: FingerTrackingResult = FingerTrackingResult(),
    val panelMs:Float=0f,
    val convertMs:Float=0f,
    val panelFps:Float=0f
)

enum class TrackingMode(val labelZh: String) {
    FORMOTAG_4CORNER("FormoTag 四角 6DoF"),
    MARKERLESS_FALLBACK("無標記保底")
}

enum class DriftState(val labelZh: String) {
    NONE("未啟用先驗"),
    PRIOR_VERIFIED("先驗核對吻合"),
    DRIFT_FALLBACK_OCR("偵測變動・即時 OCR 降級")
}

enum class AudioRoutingMode(val labelZh: String) {
    AUTO_SMART("智慧分流（耳機優先／無耳機外放）"),
    EARPIECE_FIRST("僅耳機（未接耳機靜音＋遠距震動）"),
    SPEAKER_ALLOWED("允許外放語音"),
    HAPTIC_ONLY("純震動靜音")
}

enum class PracticeScenario(val labelZh: String) {
    KIOSK_CHECKIN("3步驟醫院報到機"),
    KIOSK_ORDER("3步驟餐飲點餐機"),
    WASHING_MACHINE("單頁洗衣機")
}

data class KioskSessionState(
    val profileId: String,
    val profileName: String,
    val currentPageId: String,
    val stepIndex: Int,
    val totalSteps: Int,
    val driftState: DriftState = DriftState.PRIOR_VERIFIED,
    val driftMessage: String = "",
    val popupSimulated: Boolean = false,
    val completed: Boolean = false
)

/**
 * Immutable UI state rendered by Jetpack Compose.
 */
data class FormoTouchUiState(
    val practicePanel: android.graphics.Bitmap? = null,
    val demoCount: Int = 0,
    val demo: Boolean = false,
    val waiting: Boolean = false,
    val detectedTargets: List<PanelButtonTarget> = emptyList(),
    val selectedTargetId: String? = null,
    val isScanningOcr: Boolean = false,
    val lastOcrLatencyMs: Long? = null,
    val isDebugOverlayEnabled: Boolean = true,
    val telemetry: VisionTelemetry = VisionTelemetry(),
    val previewFinger: FingerTrackingResult? = null,
    val tiltState: TiltState = TiltState(),
    val guidance: GuidanceSnapshot = GuidanceSnapshot(),
    val statusBannerText: String = "請對準觸控面板並點擊「掃描面板」",
    val modelInitError: String? = null,
    val trackingMode: TrackingMode = TrackingMode.MARKERLESS_FALLBACK,
    val audioRouting: AudioRoutingMode = AudioRoutingMode.AUTO_SMART,
    val headsetConnected: Boolean = false,
    val practiceScenario: PracticeScenario = PracticeScenario.KIOSK_CHECKIN,
    val kioskSession: KioskSessionState? = null
) {
    val selectedTarget: PanelButtonTarget?
        get() = detectedTargets.firstOrNull { it.id == selectedTargetId }
}

/**
 * High-risk keyword heuristic aligned with FormoTouch safety-tier spec.
 */
object HighRiskKeywordMatcher {
    private val keywords = listOf(
        "取消", "停止", "電源", "關機", "付款", "結帳",
        "加熱", "支付", "交易", "轉帳", "提款", "購買", "確認", "高火", "強火", "大火", "刪除", "清除", "重設", "重置"
    )

    fun isHighRiskLabel(label: String): Boolean {
        val cleaned = label.filter { it.isLetterOrDigit() }
        return keywords.any { cleaned.contains(it, ignoreCase = true) }
    }
}

/**
 * Helper to determine dominant 4-way direction in canonical upright screen coordinates.
 * +x = right, +y = down.
 */
fun dominantDirection(dx: Float, dy: Float, deadband: Float = 0.05f): GuidanceDirection {
    if (abs(dx) < deadband && abs(dy) < deadband) return GuidanceDirection.NONE
    return if (abs(dx) >= abs(dy)) {
        if (dx > 0f) GuidanceDirection.RIGHT else GuidanceDirection.LEFT
    } else {
        if (dy > 0f) GuidanceDirection.DOWN else GuidanceDirection.UP
    }
}


data class AlignmentResult(
    val targets: List<PanelButtonTarget> = emptyList(),
    val inliers: Int = 0,
    val issue: String? = null,
    val method: String = "掃描",
    val plane: PanelPlane? = null,
    val viewCount:Int=0
)

// Local projected panel axes in upright image pixels per reference pixel.
data class PanelPlane(val xx:Float,val xy:Float,val yx:Float,val yy:Float,
    val supported:Boolean, val residualPx:Float)
