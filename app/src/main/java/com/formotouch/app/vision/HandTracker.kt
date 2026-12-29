package com.formotouch.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import com.formotouch.app.model.FingerTrackingResult
import com.formotouch.app.model.NormalizedPoint
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import java.io.Closeable
import kotlin.math.hypot

/**
 * Offline MediaPipe Tasks Vision HandLandmarker wrapper (Fast Track).
 *
 * Synchronous video inference. On S25 a dedicated worker owns GPU creation,
 * detection and disposal. Retain the CPU model as a fallback.
 *
 * Tracks:
 *  - Landmark #8: INDEX_FINGER_TIP
 *  - Landmark #7: INDEX_FINGER_DIP
 *  - Landmark #6: INDEX_FINGER_PIP (for skeleton visualization)
 */
class HandTracker(
    context: Context,
    private val modelAssetPath: String = DEFAULT_MODEL_ASSET_PATH
) : Closeable {

    companion object {
        private const val TAG = "FormoTouch.HandTracker"
        const val DEFAULT_MODEL_ASSET_PATH = "hand_landmarker.task"

        private const val LANDMARK_INDEX_PIP = 6
        private const val LANDMARK_INDEX_DIP = 7
        private const val LANDMARK_INDEX_TIP = 8

        private const val LANDMARK_EMA_ALPHA = 0.55f
        private const val PHALANX_EMA_ALPHA = 0.28f
        private const val SMOOTHING_RESET_TIMEOUT_MS = 280L
    }

    private val contextApp=context.applicationContext
    private var accelerated: HandLandmarker? = null
    private var gpuFrames=0
    private var elapsedGpu=0f
    private var cpuTime=0f
    private var cpuFrames=0
    private val inputs=mutableMapOf<Int,Bitmap>()
    private val resolution=HandResolution()
    private val motion=HandMotion()
    private val filter=android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    private var handLandmarker: HandLandmarker? = null
    var initError: String? = null
        private set

    private var lastTimestampMs: Long = 0L
    private var lastDetectedTimeMs: Long = 0L

    private var smoothedTip: NormalizedPoint? = null
    private var smoothedDip: NormalizedPoint? = null
    private var smoothedPip: NormalizedPoint? = null
    private var smoothedPhalanxPx: Float = 0f

    init {
        initLandmarker(context.applicationContext)
    }

    private fun initLandmarker(appContext: Context) {
        // Verify model asset exists first so missing-asset errors are crystal clear.
        val hasAsset = try {
            appContext.assets.open(modelAssetPath).use { true }
        } catch (_: Exception) {
            false
        }

        if (!hasAsset) {
            initError = "找不到離線手部模型 assets/$modelAssetPath，請執行 scripts/download_assets.ps1 下載模型。"
            Log.e(TAG, initError!!)
            return
        }

        // CPU keeps initialization and CameraX executor transitions independent of EGL.
        handLandmarker = createLandmarker(appContext, Delegate.CPU)

        if (handLandmarker == null && initError == null) {
            initError = "MediaPipe HandLandmarker 初始化失敗，請確認 hand_landmarker.task 檔案完整。"
        }
    }

    fun prepareAcceleration() {
        if(handLandmarker!=null) accelerated=createLandmarker(contextApp,Delegate.GPU)
    }

    private fun disableAcceleration() {
        runCatching { accelerated?.close() }
        accelerated=null
    }

    private fun createLandmarker(appContext: Context, delegate: Delegate): HandLandmarker? {
        return try {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath(modelAssetPath)
                .setDelegate(delegate)
                .build()

            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.VIDEO)
                .setNumHands(1)
                // Keep detection thresholds slightly open so GuidanceEngine can visibly report YELLOW/RED gating
                .setMinHandDetectionConfidence(0.65f)
                .setMinHandPresenceConfidence(0.65f)
                .setMinTrackingConfidence(0.65f)
                .build()

            HandLandmarker.createFromOptions(appContext, options).also {
                Log.i(TAG, "HandLandmarker initialized successfully with delegate=$delegate")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to initialize HandLandmarker with delegate=$delegate: ${t.message}")
            null
        }
    }

    /**
     * Runs synchronous VIDEO-mode hand landmark detection on an already-upright [uprightBitmap].
     */
    fun detect(uprightBitmap: Bitmap, frameTimestampMs: Long): FingerTrackingResult {
        val cpu = handLandmarker ?: return FingerTrackingResult(isDetected = false)
        val gpu = accelerated?.takeIf { cpuFrames>=8 }
        var backend=if(gpu!=null) "GPU" else "CPU"

        // MediaPipe VIDEO mode requires strictly monotonically increasing timestamps.
        val safeTimestampMs = if (frameTimestampMs <= lastTimestampMs) {
            lastTimestampMs + 1L
        } else {
            frameTimestampMs
        }
        lastTimestampMs = safeTimestampMs

        val startNs = SystemClock.elapsedRealtimeNanos()
        val w=minOf(resolution.width,uprightBitmap.width)
        val result = try {
            // Same aspect ratio as the original. Normalized coordinates remain
            // valid for full-resolution OCR and phalanx size measurement.
            val h=(uprightBitmap.height*w/uprightBitmap.width).coerceAtLeast(1)
            val small=inputs[w]?.takeIf { it.width==w && it.height==h } ?:
                Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also { inputs[w]?.recycle(); inputs[w]=it }
            android.graphics.Canvas(small).drawBitmap(uprightBitmap,null,android.graphics.Rect(0,0,w,h),filter)
            val mpImage=BitmapImageBuilder(small).build()
            if(gpu==null) cpu.detectForVideo(mpImage,safeTimestampMs) else try {
                gpu.detectForVideo(mpImage,safeTimestampMs)
            } catch (e:Throwable) {
                Log.w(TAG,"Falling back to CPU",e)
                disableAcceleration()
                backend="CPU"
                cpu.detectForVideo(mpImage,safeTimestampMs)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "detectForVideo error: ${t.message}")
            return FingerTrackingResult(isDetected = false)
        }
        val inferenceMs = (SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000f

        // Ignore warmup and keep the GPU only if this device benefits.
        if (gpu==null && cpuFrames<8) {
            if(cpuFrames>=2) cpuTime+=inferenceMs
            cpuFrames++
        } else if(gpu!=null && gpuFrames<10) {
            if(gpuFrames>=4) elapsedGpu+=inferenceMs
            gpuFrames++
            if(gpuFrames==10 && elapsedGpu>=cpuTime) disableAcceleration()
        }
        val handLandmarks = result.landmarks().firstOrNull()
        if (handLandmarks == null || handLandmarks.size != 21) {
            motion.reset()
            resolution.update(inferenceMs,0f,false)
            if (safeTimestampMs - lastDetectedTimeMs > SMOOTHING_RESET_TIMEOUT_MS) {
                resetSmoothing()
            }
            return FingerTrackingResult(
                isDetected = false,
                inferenceTimeMs = inferenceMs, backend=backend,inputWidth=w
            )
        }

        if(safeTimestampMs-lastDetectedTimeMs>SMOOTHING_RESET_TIMEOUT_MS) resetSmoothing()
        val rawTip = NormalizedPoint(
            x = handLandmarks[LANDMARK_INDEX_TIP].x().coerceIn(0f, 1f),
            y = handLandmarks[LANDMARK_INDEX_TIP].y().coerceIn(0f, 1f)
        )
        val rawDip = NormalizedPoint(
            x = handLandmarks[LANDMARK_INDEX_DIP].x().coerceIn(0f, 1f),
            y = handLandmarks[LANDMARK_INDEX_DIP].y().coerceIn(0f, 1f)
        )
        val rawPip = NormalizedPoint(
            x = handLandmarks[LANDMARK_INDEX_PIP].x().coerceIn(0f, 1f),
            y = handLandmarks[LANDMARK_INDEX_PIP].y().coerceIn(0f, 1f)
        )

        // Handedness is not landmark confidence. Reject clipped joints and score
        // short-term stability relative to the distal segment instead.
        val landmarks = handLandmarks.map { NormalizedPoint(it.x(), it.y()) }
        if ((6..8).any { landmarks[it].x !in 0.01f..0.99f || landmarks[it].y !in 0.01f..0.99f }) {
            resetSmoothing()
            resolution.update(inferenceMs,0f,false)
            return FingerTrackingResult(landmarks = landmarks, inferenceTimeMs = inferenceMs, backend=backend,inputWidth=w)
        }
        val step = smoothedTip?.let {
            hypot((rawTip.x - it.x) * uprightBitmap.width, (rawTip.y - it.y) * uprightBitmap.height)
        }
        val confidence = if (step == null || smoothedPhalanxPx < 10f) 0.55f
            else (1f - 0.32f * step / smoothedPhalanxPx).coerceIn(0f, 1f)

        val alpha=if(step!=null && step>smoothedPhalanxPx*.18f) .90f else LANDMARK_EMA_ALPHA
        val tip = emaPoint(smoothedTip, rawTip, alpha).also { smoothedTip = it }
        val dip = emaPoint(smoothedDip, rawDip, alpha).also { smoothedDip = it }
        val pip = emaPoint(smoothedPip, rawPip, alpha).also { smoothedPip = it }

        val rawPhalanxPx = hypot(
            ((tip.x - dip.x) * uprightBitmap.width).toDouble(),
            ((tip.y - dip.y) * uprightBitmap.height).toDouble()
        ).toFloat()

        val phalanxPx = if (smoothedPhalanxPx <= 0f) {
            rawPhalanxPx
        } else {
            smoothedPhalanxPx + PHALANX_EMA_ALPHA * (rawPhalanxPx - smoothedPhalanxPx)
        }.also { smoothedPhalanxPx = it }

        lastDetectedTimeMs = safeTimestampMs
        if(accelerated==null || gpuFrames>=10) resolution.update(inferenceMs,phalanxPx,confidence>.70f)
        val offset=motion.offset(rawTip,safeTimestampMs,inferenceMs,phalanxPx,uprightBitmap.width,uprightBitmap.height)

        return FingerTrackingResult(
            isDetected = true,
            tipLandmark8 = tip,
            dipLandmark7 = dip,
            pipLandmark6 = pip,
            landmarks = landmarks,displayOffset=offset,
            confidence = confidence,
            phalanxPx = phalanxPx,
            inferenceTimeMs = inferenceMs, backend=backend,inputWidth=w
        )
    }

    private fun emaPoint(prev: NormalizedPoint?, curr: NormalizedPoint, alpha: Float): NormalizedPoint {
        if (prev == null) return curr
        return NormalizedPoint(
            x = prev.x + alpha * (curr.x - prev.x),
            y = prev.y + alpha * (curr.y - prev.y)
        )
    }

    private fun resetSmoothing() {
        motion.reset()
        smoothedTip = null
        smoothedDip = null
        smoothedPip = null
        smoothedPhalanxPx = 0f
    }

    override fun close() {
        disableAcceleration()
        inputs.values.forEach { it.recycle() }
        inputs.clear()
        try {
            handLandmarker?.close()
        } catch (_: Throwable) {
        } finally {
            handLandmarker = null
        }
    }
}
