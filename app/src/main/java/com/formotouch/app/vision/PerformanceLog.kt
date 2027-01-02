package com.formotouch.app.vision

import com.formotouch.app.model.*
import kotlin.math.ceil

/** Numeric diagnostics only. No OCR strings, images, biometric coordinates,
 * user identifiers, location, or absolute clock time leave this buffer. */
class PerformanceLog(private val capacity:Int=5400) {
    private data class Row(
        val at:Long,val backend:String,val width:Int,val handMs:Float,val detected:Boolean,
        var drawMs:Long?=null,var predicted:Boolean=false,var fps:Float?=null,
        var convertMs:Float?=null,var panelMs:Float?=null,var panelFps:Float?=null,
        var totalMs:Float?=null,var tilt:Float?=null,var method:String="",
        var points:Int?=null,var residual:Float?=null,var views:Int?=null,var keys:Int?=null,
        var zone:String="",var issue:String="",var adjusted:Boolean=false,var ocrMs:Long?=null
    )
    private val rows=linkedMapOf<Long,Row>()
    private var first=0L
    @Synchronized fun clear() { rows.clear(); first=0 }
    @Synchronized fun hand(f:FingerTrackingResult) {
        if(f.timestampMs<=0 || rows.containsKey(f.timestampMs)) return
        if(first==0L) first=f.timestampMs
        if(rows.size>=capacity) rows.remove(rows.keys.first())
        rows[f.timestampMs]=Row(f.timestampMs-first,f.backend,f.inputWidth,f.inferenceTimeMs,f.isDetected)
    }
    @Synchronized fun draw(frame:Long,now:Long,predicted:Boolean) {
        val row=rows[frame] ?: return
        if(row.drawMs==null && now>=frame) { row.drawMs=now-frame;row.predicted=predicted }
    }
    @Synchronized fun frame(t:VisionTelemetry,tilt:TiltState,g:GuidanceSnapshot,ocr:Long?) {
        hand(t.finger)
        val row=rows[t.finger.timestampMs] ?: return
        val a=t.alignment
        row.fps=t.fps
        row.convertMs=t.convertMs
        row.totalMs=t.frameTimeMs
        row.tilt=tilt.tiltAngleDeg
        row.zone=g.zone.name
        row.adjusted=g.projectedTip!=null
        row.ocrMs=ocr
        row.issue=when {
            a?.issue!=null -> if(t.finger.landmarks.isEmpty()) "lost" else "lost_hand_visible"
            g.zone==GuidanceZone.PAUSED_GATE -> g.gateReason
            else -> ""
        }
        if(a!=null) {
            row.method=if(a.issue==null) a.method else "lost"
            row.points=a.inliers;row.views=a.viewCount;row.keys=a.targets.size
            row.residual=a.plane?.residualPx;row.panelMs=t.panelMs;row.panelFps=t.panelFps
        }
    }
    data class Report(val count:Int,val handMedian:Float?,val handP95:Float?,val drawP95:Float?,
        val tracked:Int,val attempts:Int,val recoveries:Int)
    private fun snapshot()=synchronized(this) { rows.values.map { it.copy() } }
    fun report():Report {
        val data=snapshot()
        fun List<Float>.percent(p:Double)=if(isEmpty()) null else sorted()[(ceil(size*p).toInt()-1).coerceAtLeast(0)]
        val times=data.map { it.handMs }.filter { it>0f }
        val scans=data.filter { it.points!=null }
        var recovered=0
        var lost=false
        for(r in data) {
            if(r.points==null && r.totalMs==null) continue
            if(r.points==null) lost=false
            else if(r.method=="lost") lost=true
            else if(lost) { recovered++;lost=false }
        }
        return Report(data.size,times.percent(.50),times.percent(.95),
            data.mapNotNull { it.drawMs?.toFloat() }.percent(.95),
            scans.count { it.method!="lost" },scans.size,recovered)
    }
    fun csv():String {
        val data=snapshot()
        return buildString {
            append("elapsed_ms,backend,hand_width_px,hand_ms,detected,first_draw_ms,predicted,camera_fps,convert_ms,panel_ms,panel_fps,analysis_ms,tilt_deg,method,inliers,residual_px,views,keys,zone,issue,compensated,last_ocr_ms\r\n")
            for(r in data) {
                val values=listOf(r.at,r.backend,r.width,r.handMs,r.detected,r.drawMs,r.predicted,r.fps,
                    r.convertMs,r.panelMs,r.panelFps,r.totalMs,r.tilt,r.method,r.points,r.residual,r.views,
                    r.keys,r.zone,r.issue,r.adjusted,r.ocrMs)
                append(values.joinToString(",") {
                    when (it) {
                        null -> ""
                        is String -> {
                            val guarded = if (it.isNotEmpty() && (it[0] == '=' || it[0] == '+' || it[0] == '-' || it[0] == '@' || it[0].isWhitespace())) {
                                "'$it"
                            } else it
                            "\"" + guarded.replace("\"", "\"\"") + "\""
                        }
                        else -> it.toString()
                    }
                })
                append("\r\n")
            }
        }
    }
}
