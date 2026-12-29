package com.formotouch.app.vision

import com.formotouch.app.model.*
import kotlin.math.*

class PanelProjection(private val m: DoubleArray, private val w: Int, private val h: Int) {
    fun point(x: Float, y: Float): NormalizedPoint {
        val a = x*w
        val b = y*h
        val z = m[6]*a + m[7]*b + m[8]
        return NormalizedPoint(((m[0]*a + m[1]*b + m[2])/z/w).toFloat(),
            ((m[3]*a + m[4]*b + m[5])/z/h).toFloat())
    }
    /** Test the observed patch, in pixels, instead of extrapolating the plane
     * to the corners of a portrait camera image outside the appliance. */
    fun plausible(bounds: NormalizedRect = NormalizedRect(0f,0f,1f,1f)): Boolean {
        if (m.size!=9 || !m.all { it.isFinite() } || bounds.width<=0 || bounds.height<=0) return false
        val xs = listOf(bounds.left,bounds.right)
        val ys = listOf(bounds.top,bounds.bottom)
        for (x in xs) for (y in ys) {
            val z=m[6]*x*w+m[7]*y*h+m[8]
            if (z<.05) return false
            val p=point(x,y)
            if (hypot(p.x-x,p.y-y) !in 0f..0.34f) return false
            val xx=(m[0]-p.x*w*m[6])/z
            val xy=(m[1]-p.x*w*m[7])/z
            val yx=(m[3]-p.y*h*m[6])/z
            val yy=(m[4]-p.y*h*m[7])/z
            val sx=hypot(xx,yx)
            val sy=hypot(xy,yy)
            if (sx !in .35..1.85 || sy !in .35..1.85 || xx<.55*sx || yy<.55*sy ||
                xx*yy-xy*yx < .68*sx*sy) return false
        }
        return true
    }
    fun project(t: PanelButtonTarget): PanelButtonTarget {
        val r = t.boundingBox
        val corners = listOf(point(r.left,r.top),point(r.right,r.top),point(r.left,r.bottom),point(r.right,r.bottom))
        val c=point(t.center.x,t.center.y)
        val path=t.outline.map { point(it.x,it.y) }
        val loop=if(path.size>=3) path+path.first() else listOf(corners[0],corners[1],corners[3],corners[2],corners[0])
        val safe=loop.zipWithNext().minOf { (a,b) ->
            val dx=(a.x-b.x)*w
            val dy=(a.y-b.y)*h
            abs(dx*(a.y-c.y)*h-dy*(a.x-c.x)*w)/hypot(dx,dy).coerceAtLeast(.001f)/w
        }
        return t.copy(outline=path,inscribedWidthFraction=safe,boundingBox = NormalizedRect(corners.minOf { it.x },corners.minOf { it.y },
            corners.maxOf { it.x },corners.maxOf { it.y }), center = c)
    }
}
