package com.formotouch.app

import com.formotouch.app.guidance.*
import com.formotouch.app.model.*
import com.formotouch.app.vision.PanelProjection
import org.junit.Assert.*
import org.junit.Test

class PilotTest {
    private val e = GuidanceEngine()
    private val t = PanelButtonTarget("1","柔洗",NormalizedRect(.47f,.47f,.53f,.53f))
    private val f = FingerTrackingResult(true,NormalizedPoint(.5f,.5f),confidence=.95f,phalanxPx=80f)
    private fun runAt(ms: Long, finger: FingerTrackingResult=f, tilt: Float=0f, target: PanelButtonTarget=t,
                      issue: String?=null, neighbors: List<PanelButtonTarget> = emptyList()) =
        e.evaluate(target,finger,TiltState(tilt),800,800,ms,issue,neighbors).snapshot.zone
    @Test fun briefPanelLossIsSilentAndContinuousLossIsSpokenOnce() {
        fun evaluate(time: Long, lost:Boolean) = e.evaluate(t,f,TiltState(),800,800,time,
            if(lost) "請把手掌移低，露出更多按鍵" else null)
        fun speaks(time:Long) = evaluate(time,true).let { result ->
            assertEquals(GuidanceZone.PAUSED_GATE,result.snapshot.zone)
            assertEquals(0f,result.snapshot.lockProgress)
            result.commands.any { it is FeedbackCommand.SpeakPauseRealign }
        }
        evaluate(3000,false)
        assertFalse(speaks(3050))
        assertFalse(speaks(3200))
        evaluate(3220,false)
        assertFalse(speaks(3550))
        assertTrue(speaks(4200))
        assertFalse(speaks(7700))
        evaluate(7720,false)
        assertFalse(speaks(7800))
        assertFalse(speaks(9900))
        for(time in 10000L..11200L step 100L) evaluate(time,false)
        assertFalse(speaks(11300))
        assertTrue(speaks(12000))
    }
    @Test fun noYellowLock() {
        for (time in 0L..1000L step 100) assertEquals(GuidanceZone.PAUSED_GATE,runAt(time,tilt=16f))
    }
    @Test fun noWeakLock() {
        for (time in 0L..1000L step 100) assertEquals(GuidanceZone.PAUSED_GATE,runAt(time,f.copy(confidence=.6f)))
    }
    @Test fun gapRestartsTimer() {
        runAt(0);runAt(200)
        assertEquals(GuidanceZone.LOCK_HOLDING,runAt(700))
        runAt(900)
        assertEquals(GuidanceZone.LOCKED,runAt(1100))
    }
    @Test fun leavingSmallTargetDisarms() {
        runAt(0);runAt(200)
        assertEquals(GuidanceZone.NEAR,runAt(400,f.copy(tipLandmark8=NormalizedPoint(.54f,.5f))))
        assertEquals(GuidanceZone.LOCK_HOLDING,runAt(500))
    }
    @Test fun panelLoss() {
        runAt(100);runAt(300)
        assertEquals(GuidanceZone.PAUSED_GATE,runAt(500,issue="無法對框"))
        assertEquals(GuidanceZone.LOCK_HOLDING,runAt(600))
    }
    @Test fun dangerous() {
        assertEquals(GuidanceZone.PAUSED_GATE,runAt(200,target=t.copy(label="付 款")))
        assertEquals(GuidanceZone.PAUSED_GATE,runAt(300,neighbors=listOf(t.copy(id="2",isHighRisk=true))))
    }
    @Test fun nonFinite() {
        assertEquals(GuidanceZone.PAUSED_GATE,runAt(400,f.copy(phalanxPx=Float.NaN)))
        assertEquals(GuidanceZone.PAUSED_GATE,runAt(500,tilt=Float.NaN))
    }
    @Test fun reproject() {
        val m = doubleArrayOf(1.0,0.0,36.0,0.0,1.0,-32.0,0.0,0.0,1.0)
        val p = PanelProjection(m,360,640)
        assertTrue(p.plausible())
        assertEquals(.6f,p.project(t).center.x,.0001f)
        assertEquals(.45f,p.project(t).center.y,.0001f)
        m[2]=200.0
        assertFalse(p.plausible())
        val patch=NormalizedRect(.3f,.3f,.7f,.7f)
        val mirror=PanelProjection(doubleArrayOf(-1.0,0.0,360.0,0.0,1.0,0.0,0.0,0.0,1.0),360,640)
        assertFalse(mirror.plausible(patch))
        val folded=PanelProjection(doubleArrayOf(1.0,0.0,0.0,0.0,1.0,0.0,-.005,0.0,1.0),360,640)
        assertFalse(folded.plausible(patch))
    }
    private val old = listOf("目前待機","快洗","柔洗")
    private fun outcome(vararg new: String) = Verification.compare("快洗",old,new.toList())
    @Test fun sameOrMissing() {
        assertEquals(Outcome.UNKNOWN,outcome())
        assertEquals(Outcome.UNKNOWN,outcome("快洗","柔洗","目前待機"))
    }
    @Test fun statusOnly() {
        assertEquals(Outcome.CHANGED,outcome("快洗","柔洗","5"))
        assertEquals(Outcome.CONFIRMED,outcome("目前 快洗","快洗","柔洗"))
        assertEquals(Outcome.MISMATCH,outcome("目前柔洗","快洗","柔洗"))
        assertEquals(Outcome.CHANGED,outcome("目前柔洗","目前快洗"))
    }
}
