package com.formotouch.app.vision

import com.formotouch.app.model.*
import kotlin.math.*

/** Bounded short-horizon velocity estimate for the view only. */
class HandMotion {
    private var last:NormalizedPoint?=null
    private var time=0L
    private var vx=0f
    private var vy=0f
    fun reset() { last=null; vx=0f; vy=0f }
    fun offset(tip:NormalizedPoint,at:Long,delayMs:Float,scale:Float,w:Int,h:Int):NormalizedPoint? {
        val old=last
        val dt=(at-time).toFloat()
        last=tip
        time=at
        if(old==null || dt !in 8f..105f || scale<10 || !delayMs.isFinite()) {
            vx=0f; vy=0f
            return null
        }
        val dx=(tip.x-old.x)*w
        val dy=(tip.y-old.y)*h
        val step=hypot(dx,dy)
        if(step !in max(1.5f,scale*.045f)..scale*1.35f) {
            vx=0f; vy=0f
            return null
        }
        val aligned=vx*dx+vy*dy > .5f*hypot(vx,vy)*step
        if(!aligned) { vx=dx/dt; vy=dy/dt; return null }
        vx=.30f*vx+.70f*dx/dt
        vy=.30f*vy+.70f*dy/dt
        val lead=minOf((delayMs+6f).coerceIn(0f,32f),dt*.92f,
            min(18f,scale*.33f)/hypot(vx,vy).coerceAtLeast(.001f))
        return NormalizedPoint(vx*lead/w,vy*lead/h)
    }
}

/** Only reduce input size during sustained slow tracking of a large hand.
 * Keep full search detail when the hand is absent, clipped or small. */
class HandResolution {
    var width=432
        private set
    private var slow=0
    private var fast=0
    fun update(ms:Float,length:Float,stable:Boolean) {
        if(!stable || length<32f || !ms.isFinite()) {
            slow=0;fast=0;width=432
            return
        }
        slow=if(ms>26f && length>=44f) slow+1 else 0
        fast=if(ms<16f) fast+1 else 0
        if(slow>=6) width=324
        if(fast>=20) width=432
    }
}
