package com.formotouch.app.ui.components

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.formotouch.app.model.NormalizedPoint
import com.formotouch.app.vision.CoordinateMapper
import kotlin.math.hypot

/** Draw the estimated hand on the preview only. The landmark list may be
 * available even when a clipped index finger makes pointing unreliable. */
class HandTint {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(211, 43, 255)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val palm = intArrayOf(0,1,2,5,9,13,17)
    private val thickness = floatArrayOf(.31f,.26f,.27f,.25f,.22f)

    fun draw(canvas: Canvas, mapper: CoordinateMapper, hand: List<NormalizedPoint>) {
        if (hand.size != 21 || hand.any { !it.x.isFinite() || !it.y.isFinite() }) return
        val p = hand.map(mapper::toCanvas)
        fun distance(i:Int, j:Int) = hypot(p[i].x-p[j].x,p[i].y-p[j].y)
        // The palm can turn edge-on while the index finger is extended.
        val scale = maxOf(distance(5,17), .70f*distance(0,9), 1.65f*distance(5,6))
            .coerceIn(14f, maxOf(14f,mapper.scaledImageWidth*.65f))
        val pad = scale*.22f
        val left = (p.minOf { it.x }-pad).coerceAtLeast(0f)
        val top = (p.minOf { it.y }-pad).coerceAtLeast(0f)
        val right = (p.maxOf { it.x }+pad).coerceAtMost(mapper.canvasWidth)
        val bottom = (p.maxOf { it.y }+pad).coerceAtMost(mapper.canvasHeight)
        if (right<=left || bottom<=top) return

        // Composite once, keeping overlapping fingers and joints equally translucent.
        val layer = canvas.saveLayerAlpha(left,top,right,bottom,155)
        try {
            path.rewind()
            path.moveTo(p[0].x,p[0].y)
            for (i in 1 until palm.size) path.lineTo(p[palm[i]].x,p[palm[i]].y)
            path.close()
            fill.style = Paint.Style.FILL_AND_STROKE
            fill.strokeWidth = scale*.26f
            canvas.drawPath(path,fill)
            for (f in 0..4) {
                val first = 1+4*f
                for (j in 1..3) {
                    val a=p[first+j-1]
                    val b=p[first+j]
                    fill.strokeWidth=scale*thickness[f]*(1f-.08f*(j-1))
                    canvas.drawLine(a.x,a.y,b.x,b.y,fill)
                }
            }
        } finally { canvas.restoreToCount(layer) }
    }
}
