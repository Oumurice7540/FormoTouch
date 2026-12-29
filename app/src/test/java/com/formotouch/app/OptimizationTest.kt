package com.formotouch.app

import com.formotouch.app.guidance.*
import com.formotouch.app.model.*
import com.formotouch.app.vision.*
import org.junit.Assert.*
import org.junit.Test

class OptimizationTest {
    @Test fun leadOnlyOnConsistentMotion() {
        val motion=HandMotion()
        fun input(x:Float,at:Long)=motion.offset(NormalizedPoint(x,.5f),at,43f,36f,720,1280)
        assertNull(input(.10f,0))
        assertNull(input(.12f,32))
        val d=input(.14f,64)!!
        assertTrue(d.x>0 && d.x*720<=12f && d.y==0f)
        assertNull(input(.11f,96))
        assertNull(input(.11f,128))
        assertNull(input(.10f,400))
        motion.reset()
        assertNull(input(.1f,420))
    }

    @Test fun adaptiveInputRestoresSearchDetail() {
        val r=HandResolution()
        repeat(5) { r.update(42f,56f,true) }
        assertEquals(432,r.width)
        r.update(42f,56f,true)
        assertEquals(324,r.width)
        r.update(40f,17f,true)
        assertEquals(432,r.width)
        repeat(9) { r.update(35f,51f,true) }
        r.update(35f,50f,false)
        assertEquals(432,r.width)
    }

    @Test fun estimateNeverTriggersTap() {
        val engine=GuidanceEngine()
        val button=PanelButtonTarget("A","標準",NormalizedRect(.44f,.44f,.56f,.56f))
        val finger=FingerTrackingResult(true,NormalizedPoint(.45f,.5f),confidence=.96f,phalanxPx=32f,
            displayOffset=NormalizedPoint(.05f,0f))
        for(i in 0..10) {
            val r=engine.evaluate(button,finger,TiltState(),720,1280,i*100L)
            assertFalse(r.commands.any { it is FeedbackCommand.PlayLockConfirmation })
            assertEquals(GuidanceDirection.RIGHT,r.snapshot.direction)
        }
    }

    @Test fun personalScaleAndHoverAffectProjection() {
        val tip=NormalizedPoint(.5f,.5f)
        val target=NormalizedPoint(.65f,.5f)
        val short=DynamicScaleEstimator.estimate(tip,target,30f,720,1280,12)!!
        val long=DynamicScaleEstimator.estimate(tip,target,30f,720,1280,24)!!
        assertEquals(short.distanceCm*2,long.distanceCm,.001f)
        val pose=TiltState(30f,panelNormal=NormalizedPoint(.50f,0f))
        val shallow=Parallax.estimate(tip,pose,short.cmPerPx,720,1280,950f,12)
        val deep=Parallax.estimate(tip,pose,short.cmPerPx,720,1280,950f,30)
        assertTrue(deep.uncertaintyPx>shallow.uncertaintyPx*2)
        assertEquals(deep.far.x-tip.x,2*(deep.tip.x-tip.x),.0001f)
    }

    @Test fun diagnosticCountsAndPrivacy() {
        val log=PerformanceLog(5)
        val key=PanelButtonTarget("123","私人按鍵",NormalizedRect(.4f,.4f,.6f,.6f))
        fun row(at:Long,ok:Boolean?) {
            val f=FingerTrackingResult(timestampMs=at,inferenceTimeMs=(at-1000).toFloat())
            log.hand(f)
            log.draw(at,at+25,true)
            log.draw(at,at+80,false)
            if(ok!=null) log.frame(VisionTelemetry(finger=f,alignment=if(ok) AlignmentResult(listOf(key),38) else AlignmentResult(issue="lost")),
                TiltState(),GuidanceSnapshot(),80)
        }
        row(1001,true);row(1002,false);row(1003,null);row(1004,true)
        val report=log.report()
        assertEquals(1,report.recoveries)
        assertEquals(3,report.attempts)
        assertEquals(2,report.tracked)
        assertEquals(25f,report.drawP95!!)
        assertEquals(4f,report.handP95!!)
        assertEquals(2f,report.handMedian!!)
        row(1005,true);row(1006,true)
        val csv=log.csv()
        assertFalse(csv.contains("私人按鍵"))
        assertEquals(6,csv.trim().lines().size)
        assertTrue(csv.trim().lines().all { it.split(",").size==22 })
        log.clear()
        assertEquals(0,log.report().count)
    }
}
