package com.formotouch.app.guidance

import com.formotouch.app.model.*
import kotlin.math.*

/**
 * The initial scan is assumed front-on. The IMU gives a signed normal, not
 * depth. Project a segment from zero to a configured upper hover bound onto the image. Use its
 * midpoint for guidance, but require the whole segment for a tap.
 */
object Parallax {
    const val LIMIT=48f
    data class Estimate(val tip:NormalizedPoint, val far:NormalizedPoint, val uncertaintyPx:Float)

    fun usable(tilt:TiltState, plane:PanelPlane?, now:Long, directionOnly:Boolean=false):Boolean {
        val n=tilt.panelNormal ?: return false
        return tilt.hasScanBaseline && tilt.tiltAngleDeg in 0f..LIMIT &&
            now-tilt.sampledAtMs in 0..200L && hypot(n.x,n.y)<=.744f &&
            plane!=null && (plane.supported || directionOnly) && plane.residualPx in 0f..2.5f &&
            plane.xx*plane.yy-plane.xy*plane.yx in .22f..2.9f
    }

    fun estimate(p:NormalizedPoint, tilt:TiltState, cmPerPx:Float, w:Int,h:Int, focalPx:Float,hoverMm:Int=20):Estimate {
        val n=requireNotNull(tilt.panelNormal)
        val z=sqrt((1f-n.x*n.x-n.y*n.y).coerceAtLeast(0f))
        val x=(p.x-.5f)*w/focalPx
        val y=(p.y-.5f)*h/focalPx
        // Project both ends of the hover interval (10..50 mm, supporting 3-5 cm safe hover XY alignment).
        // Perspective division makes their midpoint slightly different from half the 3D height.
        val cm=hoverMm.coerceIn(10,50)*.1f
        val t=cm/(cmPerPx+cm*z/focalPx)
        val dx=(n.x-z*x)*t/w
        val dy=(n.y-z*y)*t/h
        val mid=NormalizedPoint(p.x+dx*.5f,p.y+dy*.5f)
        return Estimate(mid,NormalizedPoint(p.x+dx,p.y+dy),hypot(dx*w,dy*h)*.5f)
    }

    fun direction(dx:Float,dy:Float,plane:PanelPlane?):GuidanceDirection {
        if(plane==null) return dominantDirection(dx,dy)
        // Invert local perspective so "right" follows the appliance, even under roll.
        return dominantDirection(plane.yy*dx-plane.xy*dy,plane.xx*dy-plane.yx*dx)
    }
}
