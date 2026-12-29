package com.formotouch.app

import com.formotouch.app.guidance.*
import com.formotouch.app.model.*
import org.junit.Assert.*
import org.junit.Test

class ParallaxTest {
    private val plane=PanelPlane(.72f,0f,0f,.93f,true,.8f)
    private val button=PanelButtonTarget("ok","柔洗",NormalizedRect(.425f,.425f,.575f,.575f))
    private val finger=FingerTrackingResult(true,NormalizedPoint(.5f,.5f),confidence=.96f,phalanxPx=32f)
    private val engine=GuidanceEngine()
    private fun tilt(t:Long,nx:Float=.65f)=TiltState(40.6f,hasScanBaseline=true,
        panelNormal=NormalizedPoint(nx,0f),sampledAtMs=t)
    private fun eval(t:Long, x:Float, target:PanelButtonTarget=button, p:PanelPlane?=plane,
                     pose:TiltState=tilt(t), neighbors:List<PanelButtonTarget> = emptyList())=
        engine.evaluate(target,finger.copy(tipLandmark8=NormalizedPoint(x,.5f)),pose,720,1280,t,
            neighbors=neighbors,plane=p,focalPx=1000f)

    @Test fun oppositeViewsHaveOppositeCorrections() {
        val a=eval(5000,.30f).snapshot.projectedTip!!
        val b=eval(5100,.70f,pose=tilt(5100,-.65f)).snapshot.projectedTip!!
        assertTrue(a.x>.30f && b.x<.70f)
        assertEquals(1f,a.x+b.x,.0001f)
        assertEquals(0.5f,b.y,.0001f)
        assertEquals(GuidanceDirection.RIGHT,eval(5300,.15f).snapshot.direction)
    }

    @Test fun reliableViewContinuesVoiceAndDwell() {
        val far=eval(5000,.13f)
        assertTrue(far.commands.any{ it is FeedbackCommand.SpeakDirection })
        val x=.5f-13f/720
        for(t in 5100L..5400L step 100) assertEquals(GuidanceZone.LOCK_HOLDING,eval(t,x).snapshot.zone)
        assertEquals(GuidanceZone.LOCKED,eval(5500,x).snapshot.zone)
    }

    @Test fun uncertaintyCannotAuthoriseSmallOrRiskyTarget() {
        val small=button.copy(boundingBox=NormalizedRect(.48f,.49f,.52f,.51f))
        val risk=PanelButtonTarget("risk","取消",NormalizedRect(.517f,.49f,.55f,.51f),isHighRisk=true)
        for(t in 5000L..5600L step 100) {
            val x=.5f-13f/720
            assertEquals(GuidanceZone.PAUSED_GATE,eval(t,x,small).snapshot.zone)
            assertEquals(GuidanceZone.PAUSED_GATE,eval(t,x,neighbors=listOf(risk)).snapshot.zone)
        }
    }

    @Test fun staleOrUncertainPoseClearsTimer() {
        eval(5000,.48f)
        eval(5200,.48f)
        assertEquals(GuidanceZone.PAUSED_GATE,eval(5400,.48f,pose=tilt(5100)).snapshot.zone)
        assertEquals(GuidanceZone.LOCK_HOLDING,eval(5500,.48f).snapshot.zone)
        assertEquals(GuidanceDirection.RIGHT,eval(5550,.18f,p=plane.copy(supported=false)).snapshot.direction)
        for(p in listOf(null,plane.copy(supported=false),plane.copy(residualPx=4f)))
            assertEquals(GuidanceZone.PAUSED_GATE,eval(5600,.48f,p=p).snapshot.zone)
        assertEquals(GuidanceZone.PAUSED_GATE,eval(5700,.48f,pose=tilt(5700).copy(tiltAngleDeg=51f)).snapshot.zone)
    }

    @Test fun rollChangesDirectionWithoutFakeCentralShift() {
        val roll=PanelPlane(.80f,-.60f,.60f,.80f,true,.3f)
        assertEquals(GuidanceDirection.RIGHT,Parallax.direction(2f,3f,roll))
        val point=NormalizedPoint(.5f,.5f)
        assertEquals(point,Parallax.estimate(point,tilt(5000,0f),.05f,720,1280,1000f).tip)
    }
}
