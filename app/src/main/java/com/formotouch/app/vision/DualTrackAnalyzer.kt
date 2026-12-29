package com.formotouch.app.vision

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.formotouch.app.model.VisionTelemetry
import java.io.Closeable
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors
import com.formotouch.app.model.FingerTrackingResult

/**
 * Dual-track CameraX ImageAnalysis.Analyzer:
 *  - Fast Track (every latest frame): RGBA -> upright Bitmap -> MediaPipe HandTracker (#8/#7)
 *  - Slow Track (event-triggered): captures an immutable upright Bitmap copy on demand for
 *    ML Kit Traditional Chinese OCR without blocking fast-track tracking.
 */
class DualTrackAnalyzer(
    private val handTracker: HandTracker,
    private val sampleTilt: () -> com.formotouch.app.model.TiltState,
    val tracker:PanelTracker=PanelTracker(),
    private val onHand: (FingerTrackingResult,Int,Int) -> Unit,
    private val onTelemetry: (VisionTelemetry, com.formotouch.app.model.TiltState) -> Unit
) : ImageAnalysis.Analyzer, Closeable {

    val performance=PerformanceLog()
    @Volatile var previewAspect=0f
    @Volatile var focalRatio=0f
    fun visible(image:Bitmap, box:com.formotouch.app.model.NormalizedRect):Boolean {
        val aspect=previewAspect
        if(aspect<=0) return true
        val frame=image.width.toFloat()/image.height
        val halfX=.48f*minOf(1f,aspect/frame)
        val halfY=.48f*minOf(1f,frame/aspect)
        return kotlin.math.abs(box.center.x-.5f)<=halfX && kotlin.math.abs(box.center.y-.5f)<=halfY
    }
    // One in-flight panel job, no queue of old frames. A slow search for
    // the panel must not stop the next hand inference on a fast device.
    private val panels=Executors.newSingleThreadExecutor { task -> Thread(task,"FormoTouch-panel") }
    private val busy=java.util.concurrent.atomic.AtomicBoolean(false)
    private var panelBuffer:Bitmap?=null
    private val hands = Executors.newSingleThreadExecutor { task -> Thread(task, "FormoTouch-hand") }
    init { if (tracker.s25) hands.execute { handTracker.prepareAcceleration() } }
    @Volatile private var closed = false
    fun cancelCapture() = pendingScanCallback.set(null)
    private val bitmapConverter = UprightBitmapConverter()
    private val pendingScanCallback = AtomicReference<((Bitmap, FingerTrackingResult) -> Unit)?>(null)

    private var lastFrameStartNs: Long = 0L
    private var lastPanelNs=0L
    private var panelFps=0f
    private val resize=android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    private var smoothedFps: Float = 0f

    /**
     * Requests a single upright frame snapshot on the very next camera frame.
     * The delivered Bitmap is an immutable copy owned by the caller (caller should recycle when done).
     */
    fun captureNextUprightFrame(onCaptured: (Bitmap, FingerTrackingResult) -> Unit) {
        pendingScanCallback.set(onCaptured)
    }

    @Synchronized override fun analyze(imageProxy: ImageProxy) {
        val frameStartNs = SystemClock.elapsedRealtimeNanos()
        try {
            if (closed) return
            val timestampMs = SystemClock.uptimeMillis()
            val tilt=sampleTilt()
            val rotationDegrees = imageProxy.imageInfo.rotationDegrees
            val uprightBitmap = bitmapConverter.toUprightBitmap(imageProxy)

            val conversion=(SystemClock.elapsedRealtimeNanos()-frameStartNs)/1_000_000f
            val scanCallback = pendingScanCallback.getAndSet(null)
            if (lastFrameStartNs > 0L) {
                val deltaSec = (frameStartNs - lastFrameStartNs) / 1_000_000_000f
                if (deltaSec > 0.001f) {
                    val instantFps = (1f / deltaSec).coerceIn(0f, 120f)
                    smoothedFps = if (smoothedFps == 0f) {
                        instantFps
                    } else {
                        smoothedFps * 0.80f + instantFps * 0.20f
                    }
                }
            }
            lastFrameStartNs = frameStartNs

            val w=uprightBitmap.width
            val h=uprightBitmap.height
            val fps=smoothedFps
            val revision=tracker.revision
            val job=if(tracker.s25) CompletableFuture.supplyAsync({
                handTracker.detect(uprightBitmap,timestampMs).copy(timestampMs=timestampMs).also {
                    performance.hand(it)
                    if(!closed) onHand(it,w,h)
                }
            },hands) else null
            val finger=lazy { job?.join() ?: handTracker.detect(uprightBitmap,timestampMs).copy(timestampMs=timestampMs) }
            fun process(bitmap:Bitmap) {
                if (closed || revision!=tracker.revision) return
                var waitNs=0L
                val panelStart=SystemClock.elapsedRealtimeNanos()
                val tracked=tracker.trackFrame(bitmap,tilt.panelNormal) {
                    val t=SystemClock.elapsedRealtimeNanos()
                    finger.value.also { waitNs+=SystemClock.elapsedRealtimeNanos()-t }
                }
                val done=SystemClock.elapsedRealtimeNanos()
                val panelMs=if(tracked==null) 0f else (done-panelStart-waitNs)/1_000_000f
                if(tracked!=null && done>lastPanelNs && lastPanelNs!=0L) {
                    val instant=(1e9f/(done-lastPanelNs)).coerceAtMost(120f)
                    panelFps=if(panelFps==0f) instant else panelFps*.8f+instant*.2f
                }
                lastPanelNs=if(tracked==null) 0 else done
                val result=finger.value
                if (closed || revision!=tracker.revision) return
                scanCallback?.invoke(bitmap.copy(Bitmap.Config.ARGB_8888,false),result)
                val ms=(SystemClock.elapsedRealtimeNanos()-frameStartNs)/1_000_000f
                onTelemetry(VisionTelemetry(tracked,fps,ms,w,h,rotationDegrees,result,panelMs,conversion,panelFps),tilt)
            }
            try {
                if (job==null || !tracker.active || scanCallback!=null) {
                    process(uprightBitmap)
                } else if (busy.compareAndSet(false,true)) {
                    val tw=tracker.sampleWidth
                    val th=h*tw/w
                    val copy=panelBuffer?.takeIf { it.width==tw && it.height==th } ?:
                        Bitmap.createBitmap(tw,th,Bitmap.Config.ARGB_8888).also {
                            panelBuffer?.recycle()
                            panelBuffer=it
                        }
                    android.graphics.Canvas(copy).drawBitmap(uprightBitmap,null,android.graphics.Rect(0,0,tw,th),resize)
                    panels.execute {
                        try { process(copy) } finally { busy.set(false) }
                    }
                }
            } finally {
                // CameraX may reuse the original bitmap as soon as this returns.
                job?.join()
            }
        } finally {
            imageProxy.close()
        }
    }

    @Synchronized override fun close() {
        if(closed) return
        closed = true
        if (tracker.s25) hands.execute { handTracker.close() } else handTracker.close()
        hands.shutdown()
        panels.execute { panelBuffer?.recycle(); panelBuffer=null }
        panels.shutdown()
        tracker.clear()
        pendingScanCallback.set(null)
        bitmapConverter.release()
    }
}
