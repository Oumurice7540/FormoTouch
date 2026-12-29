package com.formotouch.app

import android.graphics.*
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.formotouch.app.model.*
import com.formotouch.app.vision.PanelTracker
import com.formotouch.app.vision.PracticePanel
import org.junit.Assert.*
import org.junit.Test
import org.junit.Assume.assumeTrue
import java.io.File
import kotlin.math.hypot

class PanelCameraTest {


    // Camera-like sampling: composite the panel into a portrait frame, then move
    // the rendered hand independently. The target is behind the index tip.
    private fun scene(board: Bitmap, width: Int, dx: Int, dy: Int, hand: List<NormalizedPoint>): Bitmap {
        val frame = Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
        val c = Canvas(frame)
        c.drawColor(Color.rgb(38,41,44))
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val x = 360-width/2+dx
        val y = 640-width/2+dy
        c.drawBitmap(board,null,Rect(x,y,x+width,y+width),p)
        p.strokeWidth=width*.074f
        p.strokeCap=Paint.Cap.ROUND
        p.color=Color.rgb(184,134,98)
        if (hand.isNotEmpty()) {
            for(i in 1..20) {
                val a = hand[if(i%4==1) 0 else i-1]
                val b = hand[i]
                c.drawLine(a.x*720,a.y*1280,b.x*720,b.y*1280,p)
            }
            val poly=Path()
            for (i in listOf(0,1,5,9,13,17)) {
                val a=hand[i]
                if (i==0) poly.moveTo(a.x*720,a.y*1280) else poly.lineTo(a.x*720,a.y*1280)
            }
            poly.close()
            c.drawPath(poly,p)
        }
        return frame
    }

    private fun soften(input:Bitmap):Bitmap {
        val low = Bitmap.createScaledBitmap(input,300,533,true)
        val frame = Bitmap.createScaledBitmap(low,720,1280,true)
        low.recycle()
        input.recycle()
        return frame
    }

    private fun landmarks(width:Int, dx:Int, dy:Int, tipX:Float, tipY:Float):List<NormalizedPoint> {
        val coords = listOf(
            .39f to 1.18f,.32f to .94f,.24f to .81f,.14f to .73f,.08f to .66f,
            .46f to .77f,.55f to .60f,.64f to .46f,.73f to .33f,
            .57f to .83f,.69f to .72f,.65f to .83f,.60f to .88f,
            .65f to .90f,.74f to .81f,.70f to .94f,.64f to .95f,
            .69f to 1.00f,.79f to .95f,.72f to 1.03f,.65f to 1.02f)
        return coords.map { (x,y) ->
            NormalizedPoint((360+dx+(x-.5f+tipX-.73f)*width)/720f,(640+dy+(y-.5f+tipY-.33f)*width)/1280f)
        }
    }

    private fun webBoard(): Bitmap {
        val board=Bitmap.createBitmap(1000,1000,Bitmap.Config.ARGB_8888)
        val c=Canvas(board)
        c.drawColor(Color.rgb(24,38,49))
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign=Paint.Align.CENTER; textSize=90f }
        for ((i,label) in PracticePanel.labels.withIndex()) {
            val x=40f+(i%2)*480f
            val y=180f+(i/2)*270f
            p.color=Color.WHITE
            c.drawRoundRect(x,y,x+440f,y+240f,18f,18f,p)
            p.color=Color.BLACK
            c.drawText(label,x+220f,y+150f,p)
        }
        return board
    }

    private fun targets(w:Int) = PracticePanel.labels.mapIndexed { i,label ->
        val x=360+(-.24f+.48f*(i%2))*w
        val y=640+(-.20f+.27f*(i/2))*w
        PanelButtonTarget("$i",label,NormalizedRect((x-.09f*w)/720,(y-.05f*w)/1280,
            (x+.09f*w)/720,(y+.05f*w)/1280),isHighRisk=label=="取消")
    }

    @Test fun browserRenderedBoard() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val ctx=instrumentation.targetContext
        val file=File(ctx.cacheDir,"Practice.html")
        assumeTrue(file.exists())
        val page=file.readText()
        val complete=java.util.concurrent.CountDownLatch(1)
        lateinit var view:android.webkit.WebView
        val w=1600
        val h=2250
        val image=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        instrumentation.runOnMainSync {
            view=android.webkit.WebView(ctx)
            view.webViewClient=object:android.webkit.WebViewClient(){
                override fun onPageFinished(v:android.webkit.WebView, url:String) { complete.countDown() }
            }
            view.measure(android.view.View.MeasureSpec.makeMeasureSpec(w,android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(h,android.view.View.MeasureSpec.EXACTLY))
            view.layout(0,0,w,h)
            view.loadDataWithBaseURL(null,page,"text/html","UTF-8",null)
        }
        assertTrue(complete.await(12,java.util.concurrent.TimeUnit.SECONDS))
        instrumentation.waitForIdleSync()
        // onPageFinished precedes the compositor on some WebView builds.
        val deadline=android.os.SystemClock.elapsedRealtime()+5000L
        do {
            instrumentation.runOnMainSync { view.draw(Canvas(image)) }
            if (image.getPixel(800,120)!=image.getPixel(190,480)) break
            android.os.SystemClock.sleep(40L)
        } while (android.os.SystemClock.elapsedRealtime()<deadline)
        instrumentation.runOnMainSync { view.destroy() }
        assertNotEquals("WebView has not painted the panel", image.getPixel(800,120),image.getPixel(190,480))
        File(ctx.cacheDir,"webproof.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
        val tracker=PanelTracker(true)
        val board=Bitmap.createBitmap(image,64,68,1472,1472)
        val base=scene(board,540,0,0,emptyList())
        val keys=com.formotouch.app.vision.PanelOcrScanner().use { scanner ->
            kotlinx.coroutines.runBlocking { scanner.scanPanel(base).targets.filter { it.label in PracticePanel.labels } }
        }
        Log.i("FTtest","WebView OCR: "+keys.map{ it.label })
        assertEquals(PracticePanel.labels.toSet(),keys.map{ it.label }.toSet())
        val controls=com.formotouch.app.vision.PanelLayout.infer(base,keys)
        assertEquals(6,controls.count { it.outline.isNotEmpty() })
        assertNull(tracker.begin(base,controls,false).issue)
        val hand=landmarks(540,14,9,.74f,.30f)
        val live=scene(board,540,14,9,hand)
        val r=tracker.track(live,FingerTrackingResult(isDetected=true,landmarks=hand))!!
        assertNull(r.issue)
        val key=r.targets.single{ it.label=="快洗" }
        assertEquals(360+14+.24f*540,key.center.x*720,10f)
        assertEquals(640+9-.20f*540,key.center.y*1280,10f)
        tracker.clear()
        listOf(base,live,board,image).forEach { it.recycle() }
    }

    @Test fun s25AndStandardWithMovingHand() {
        val board=webBoard()
        for (high in listOf(true,false)) {
            val tracker=PanelTracker(high)
            var hits=0
            var worst=0f
            for (w in listOf(300,430,600)) {
                val base=scene(board,w,0,0,emptyList())
                val scan=tracker.begin(base,targets(w),false)
                assertNull(scan.issue)
                assertEquals(6,scan.targets.size)
                assertTrue(scan.targets.last().isHighRisk)
                base.recycle()
                for (dx in listOf(0,9,-17,22,-31)) {
                    val dy=dx/2
                    val liveW=(w*1.046).toInt()
                    for (key in 0..4) {
                        val x=.26f+.48f*(key%2)
                        val y=.30f+.27f*(key/2)
                        val pts=landmarks(liveW,dx,dy,x,y)
                        val im=soften(scene(board,liveW,dx,dy,pts))
                        val r=tracker.track(im,FingerTrackingResult(isDetected=true,landmarks=pts))!!
                        assertNull("w=$w high=$high dx=$dx key=$key reason=${r.issue}",r.issue)
                        val center=r.targets[key].center
                        val error=hypot(center.x*720-360-dx-(x-.5f)*liveW,center.y*1280-640-dy-(y-.5f)*liveW)
                        assertTrue("error=$error",error<6)
                        worst=maxOf(worst,error)
                        hits++
                        im.recycle()
                    }
                }
            }
            tracker.clear()
            Log.i("FTtest","web S25=$high hits=$hits/75 worstPx=$worst")
        }
        board.recycle()
    }

    @Test fun lossRefusesStaleCoordinatesAndRecovers() {
        val tracker=PanelTracker(true)
        val board=webBoard()
        val start=scene(board,540,0,0,emptyList())
        assertNull(tracker.begin(start,targets(540),false).issue)
        val blank=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
        for (b in listOf(start,blank,blank,start)) {
            val result=tracker.track(b,FingerTrackingResult())!!
            assertEquals(b===start,result.issue==null)
            assertEquals(if (b===start) 6 else 0,result.targets.size)
        }
        assertNotNull(tracker.begin(start,emptyList(),false).issue)
        assertNull(tracker.track(start,FingerTrackingResult()))
        tracker.clear()
    }

    @Test fun panelBackpressureDoesNotStopS25HandFrames() {
        // Exercise CameraX buffer ownership and scheduling, without claiming
        // ARM64 model benchmarks from this x86 emulator.
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val tracker=PanelTracker(true)
        val image=scene(webBoard(),480,0,0,emptyList())
        val bytes=java.nio.ByteBuffer.allocateDirect(image.byteCount)
        image.copyPixelsToBuffer(bytes)
        var closed=0
        fun <T> mock(type:Class<T>, f:(String)->Any?):T {
            return type.cast(java.lang.reflect.Proxy.newProxyInstance(type.classLoader,arrayOf(type)) { _,m,_-> f(m.name) })!!
        }
        val info=mock(androidx.camera.core.ImageInfo::class.java){ 0 }
        val plane=mock(androidx.camera.core.ImageProxy.PlaneProxy::class.java) {
            when(it) { "getBuffer"->bytes; "getPixelStride"->4; else->2880 }
        }
        val camera=mock(androidx.camera.core.ImageProxy::class.java) {
            when(it) {
                "getWidth"->720
                "getHeight"->1280
                "getImageInfo"->info
                "getPlanes"->arrayOf(plane)
                "close"->{closed++;null}
                else->null
            }
        }
        val ready=java.util.concurrent.CountDownLatch(1)
        val release=java.util.concurrent.CountDownLatch(1)
        val previews=java.util.concurrent.atomic.AtomicInteger()
        val panels=java.util.concurrent.atomic.AtomicInteger()
        val hand=com.formotouch.app.vision.HandTracker(ctx,"no-native-model.task")
        val analyzer=com.formotouch.app.vision.DualTrackAnalyzer(hand,{TiltState()},tracker,
            { _,_,_-> previews.incrementAndGet() }) { frame,_->
            if(frame.alignment?.let { it.inliers>0 && it.issue==null }==true) panels.incrementAndGet()
            ready.countDown()
            release.await(4,java.util.concurrent.TimeUnit.SECONDS)
        }
        try {
            analyzer.previewAspect=563f/526f
            assertFalse(analyzer.visible(image,NormalizedRect(.1f,.08f,.2f,.1f)))
            assertTrue(analyzer.visible(image,NormalizedRect(.1f,.45f,.2f,.5f)))
            assertNull(tracker.begin(image,targets(480),false).issue)
            analyzer.analyze(camera)
            assertTrue(ready.await(4,java.util.concurrent.TimeUnit.SECONDS))
            repeat(4) { analyzer.analyze(camera) }
            assertEquals(5,previews.get())
            assertEquals(1,panels.get())
            assertEquals(5,closed)
        } finally {
            release.countDown()
            analyzer.close()
            image.recycle()
        }
    }

    @Test fun suppliedS25ScreenPair() {
        val dir=InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        fun preview(name:String):Bitmap {
            val file=File(dir,name)
            assumeTrue(file.exists())
            val full=BitmapFactory.decodeFile(file.path)
            // Only the actual CameraX viewport. The old debug overlay remains burned in.
            return Bitmap.createBitmap(full,27,192,563,526)
        }
        val base=preview("4211.jpg")
        val oblique=preview("4213.jpg")
        val centers=listOf(170 to 311,410 to 311,170 to 439,410 to 439)
        val expected=listOf(285 to 342,422 to 331,284 to 461,423 to 432)
        val labels=centers.mapIndexed { i,(x,y) ->
            PanelButtonTarget("k$i",PracticePanel.labels[i+2],
                NormalizedRect((x-42)/563f,(y-21)/526f,(x+42)/563f,(y+21)/526f))
        }
        val tracker=PanelTracker(true)
        assertNull(tracker.begin(base,labels,false).issue)
        val r=tracker.track(oblique,FingerTrackingResult())!!
        Log.i("FTtest","S25 pair method=${r.method} inliers=${r.inliers} plane=${r.plane} issue=${r.issue}")
        assertNull(r.issue)
        for((i,xy) in expected.withIndex()) {
            val p=r.targets[i].center
            val err=hypot(p.x*563-xy.first,p.y*526-xy.second)
            Log.i("FTtest","S25 pair i=$i error=$err")
            assertTrue("key $i err=$err",err<10f)
        }
        val finger=FingerTrackingResult(true,NormalizedPoint(.31f,.47f),confidence=.9f,phalanxPx=27f)
        val tilt=TiltState(40.6f,hasScanBaseline=true,panelNormal=NormalizedPoint(.65f,0f),sampledAtMs=5000L)
        val direction=com.formotouch.app.guidance.GuidanceEngine().evaluate(
            r.targets[1],finger,tilt,563,526,5010L,null,r.targets,r.plane,500f)
        assertEquals(GuidanceDirection.RIGHT,direction.snapshot.direction)
        assertNotNull(direction.snapshot.projectedTip)
        for(i in 1..3) {
            val next=tracker.track(oblique,FingerTrackingResult())!!
            assertNull("Repeated pair $i",next.issue)
            assertTrue(next.plane?.supported==true)
        }
        val blank=Bitmap.createBitmap(563,526,Bitmap.Config.ARGB_8888)
        assertTrue(tracker.track(blank,FingerTrackingResult())!!.targets.isEmpty())
        val recovered=tracker.track(oblique,FingerTrackingResult())!!
        assertEquals("多角度找回",recovered.method)
        assertTrue(recovered.viewCount>0)
        assertTrue(recovered.targets.size==4)
        tracker.clear()
    }

    @Test fun angleSweep() {
        val board=webBoard()
        val src=floatArrayOf(120f,400f,600f,400f,600f,880f,120f,880f)
        val base=scene(board,480,0,0,emptyList())
        var failures=0
        for (high in listOf(true,false)) for(covered in listOf(false,true)) {
            val tracker=PanelTracker(high)
            assertNull(tracker.begin(base,targets(480),false).issue)
            val hand=if(covered) landmarks(480,0,0,.74f,.30f) else emptyList()
            val full=scene(board,480,0,0,hand)
            var worst=0f
            var hits=0
            var retained=0
            val steps=(0..8)+(7 downTo -8)+(-7..0)
            for (step in steps) {
                val a=step.toFloat()
                val m=Matrix()
                val dst=floatArrayOf(120+2*a,400+6*a,600-2*a,400-5*a,600-2*a,880+5*a,120+2*a,880-6*a)
                assertTrue(m.setPolyToPoly(src,0,dst,0,4))
                m.postRotate(a*1.6f,360f,640f)
                val live=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
                Canvas(live).drawBitmap(full,m,Paint(Paint.FILTER_BITMAP_FLAG))
                fun project(p:NormalizedPoint):NormalizedPoint {
                    val v=floatArrayOf(720*p.x,1280*p.y)
                    m.mapPoints(v)
                    return NormalizedPoint(v[0]/720,v[1]/1280)
                }
                val r=tracker.track(live,FingerTrackingResult(isDetected=covered,landmarks=hand.map(::project)))!!
                retained=maxOf(retained,r.viewCount)
                val error=targets(480).zip(r.targets).maxOfOrNull { (t,l) ->
                    val q=project(t.center)
                    hypot((q.x-l.center.x)*720,(q.y-l.center.y)*1280)
                }
                if(error!=null) worst=maxOf(worst,error)
                if(error!=null && error<8 && r.targets.size==6) hits++ else failures++
                live.recycle()
            }
            assertTrue("retained=$retained",retained in 2..(if(high) 6 else 4))
            Log.i("FTtest","angle views=$retained S25=$high hand=$covered hits=$hits/${steps.size} worstPx=$worst")
            tracker.clear()
            full.recycle()
        }
        assertEquals(0,failures)
    }

    @Test fun previewRendersWithAndWithoutDiagnostics() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val ctx=instrumentation.targetContext
        val activity=instrumentation.startActivitySync(android.content.Intent(ctx,MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        val board=scene(webBoard(),620,0,0,emptyList())
        val hand=listOf(415 to 784,368 to 706,311 to 668,275 to 626,241 to 590,
            383 to 588,422 to 513,457 to 461,492 to 410,
            438 to 601,486 to 573,477 to 621,446 to 644,
            483 to 627,525 to 611,513 to 657,482 to 670,
            515 to 660,547 to 657,540 to 697,511 to 707)
            .map { (x,y)-> NormalizedPoint(x/720f,(y+280)/1280f) }
        val labels=targets(620)
        val finger=FingerTrackingResult(true,hand[8],hand[7],hand[6],.92f,58f,hand)
        val model=FormoTouchUiState(detectedTargets=labels,selectedTargetId="1",
            telemetry=VisionTelemetry(finger=finger,alignment=AlignmentResult(labels)),
            guidance=GuidanceSnapshot(zone=GuidanceZone.NEAR, gateStatus=GateStatus.GREEN))
        try {
            for (debug in listOf(false,true)) {
                val image=Bitmap.createBitmap(board,0,280,720,720).copy(Bitmap.Config.ARGB_8888,true)
                lateinit var view:androidx.compose.ui.platform.ComposeView
                instrumentation.runOnMainSync {
                    view=androidx.compose.ui.platform.ComposeView(activity)
                    view.setContent {
                        com.formotouch.app.ui.components.DebugOverlayCanvas(model.copy(isDebugOverlayEnabled=debug))
                    }
                    activity.setContentView(view,android.view.ViewGroup.LayoutParams(720,720))
                }
                instrumentation.waitForIdleSync()
                instrumentation.runOnMainSync {
                    val spec=android.view.View.MeasureSpec.makeMeasureSpec(720,android.view.View.MeasureSpec.EXACTLY)
                    view.measure(spec,spec)
                    view.layout(0,0,720,720)
                    view.draw(Canvas(image))
                }
                File(ctx.cacheDir,"preview-$debug.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
                val color=image.getPixel(420,679)
                assertTrue("purple palm",Color.red(color)>100 && Color.blue(color)>150 && Color.green(color)<100)
                assertTrue("tip",Color.green(image.getPixel(492,410))>220)
                image.recycle()
            }
        } finally { instrumentation.runOnMainSync { activity.finish() }; board.recycle() }
    }

    @Test fun handTintFillsPalmAndFingersOnly() {
        val tint=com.formotouch.app.ui.components.HandTint()
        val map=com.formotouch.app.vision.CoordinateMapper(720,1280,720f,720f)
        val overlay=Bitmap.createBitmap(720,720,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(overlay)
        val points=listOf(350 to 627,242 to 555,195 to 507,133 to 461,90 to 414,
            250 to 365,235 to 244,223 to 166,211 to 104,
            341 to 339,342 to 220,343 to 128,344 to 56,
            425 to 360,440 to 245,452 to 166,460 to 99,
            502 to 407,540 to 331,567 to 272,587 to 224)
        val hand=points.map { (x,y) -> NormalizedPoint(x/720f,(y+280)/1280f) }
        tint.draw(canvas,map,hand)
        fun alpha(x:Int,y:Int)=Color.alpha(overlay.getPixel(x,y))
        for ((x,y) in points+(340 to 490)) assertTrue(alpha(x,y) in 150..160)
        assertEquals(0,alpha(280,125))
        assertEquals(0,alpha(600,600))
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        File(ctx.cacheDir,"tint.png").outputStream().use { overlay.compress(Bitmap.CompressFormat.PNG,100,it) }
        overlay.eraseColor(Color.TRANSPARENT)
        tint.draw(canvas,map,emptyList())
        assertEquals(0,alpha(340,490))
        overlay.recycle()
    }

    @Test fun noLabelsNoGuidanceAndReacquireOnAngleChange() {
        val board=webBoard()
        val base=scene(board,480,0,0,emptyList())
        val changed=base.copy(Bitmap.Config.ARGB_8888,true)
        val p=Paint().apply { color=Color.WHITE }
        for (t in targets(480)) {
            val x=t.center.x*720
            val y=t.center.y*1280
            Canvas(changed).drawRect(x-54,y-35,x+54,y+35,p)
        }
        for(high in listOf(true,false)) {
            val tracker=PanelTracker(high)
            assertNull(tracker.begin(base,targets(480),false).issue)
            for(angle in listOf(-12f,12f)) {
                val missing=tracker.track(changed,FingerTrackingResult())!!
                assertTrue(missing.targets.isEmpty())
                assertNotNull(missing.issue)
                val m=Matrix().apply { setRotate(angle,360f,640f) }
                val live=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
                Canvas(live).drawBitmap(base,m,Paint(Paint.FILTER_BITMAP_FLAG))
                val r=tracker.track(live,FingerTrackingResult())!!
                assertNull("cold $angle S25=$high",r.issue)
                for ((i,t) in targets(480).withIndex()) {
                    val v=floatArrayOf(t.center.x*720,t.center.y*1280)
                    m.mapPoints(v)
                    val u=r.targets[i].center
                    assertTrue(hypot(v[0]-u.x*720,v[1]-u.y*1280)<8f)
                }
                live.recycle()
            }
            tracker.clear()
        }
    }

    @Test fun controlsExcludeBackgroundAndKeepTextForTracking() {
        val tracker=PanelTracker(true)
        val base=scene(webBoard(),480,0,0,emptyList())
        val words=targets(480)+PanelButtonTarget("extra","匯入資料",NormalizedRect(.1f,.17f,.28f,.19f))
        val borderless=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
        val grid=com.formotouch.app.vision.PanelLayout.infer(borderless,words)
        assertEquals(6,grid.size)
        assertTrue(grid.all { it.outline.isEmpty() })
        borderless.recycle()
        val found=com.formotouch.app.vision.PanelLayout.infer(base,words)
        assertEquals(6,found.size)
        assertTrue(found.all { it.outline.size>=4 && it.boundingBox.width>it.textBox.width*1.7f })
        assertTrue(found.last().isHighRisk)
        assertNull(tracker.begin(base,found,false).issue)
        val motion=scene(webBoard(),480,12,4,emptyList())
        val r=tracker.track(motion,FingerTrackingResult())!!
        assertEquals(6,r.targets.size)
        assertEquals(found[1].center.x+12f/720,r.targets[1].center.x,.006f)
        tracker.clear()
    }

    @Test fun captionsAboveRoundKeys() {
        val tracker=PanelTracker(true)
        val frame=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
        val c=Canvas(frame)
        c.drawColor(Color.BLACK)
        val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE;textAlign=Paint.Align.CENTER;textSize=30f }
        val words=listOf("洗程","水量","脫水").mapIndexed { i,t ->
            val x=180f+180*i
            c.drawText(t,x,567f,paint)
            c.drawCircle(x,634f,39f,paint)
            PanelButtonTarget("$i",t,NormalizedRect((x-31)/720,537f/1280,(x+31)/720,571f/1280))
        }
        val found=com.formotouch.app.vision.PanelLayout.infer(frame,words)
        assertEquals(3,found.size)
        for(t in found) {
            assertEquals(634f,t.center.y*1280,3f)
            assertTrue(t.outline.size>=7)
            assertTrue(t.textBox.bottom<t.boundingBox.top)
        }
        val single=com.formotouch.app.vision.PanelLayout.infer(frame,words.take(1))
        assertTrue(single.single().outline.isEmpty())
        tracker.clear()
    }

    @Test fun thinRowWithObstruction() {
        val base=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
        val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.WHITE; textSize=33f; textAlign=Paint.Align.CENTER }
        val c=Canvas(base)
        c.drawColor(Color.rgb(30,31,33))
        val buttons=listOf("洗程","水量","洗衣","漂洗","脫水").mapIndexed { i,s ->
            val x=104f+128*i
            c.drawText(s,x,653f,p)
            PanelButtonTarget("$i",s,NormalizedRect((x-36)/720,621f/1280,(x+36)/720,661f/1280))
        }
        for (high in listOf(true,false)) {
            val tracker=PanelTracker(high)
            assertNull(tracker.begin(base,buttons,false).issue)
            var hits=0
            for(step in -5..5) {
                val m=Matrix().apply { setRotate(step*1.8f,360f,640f); postTranslate(step*4f,step*3f) }
                val v=floatArrayOf(360f,641f)
                m.mapPoints(v)
                val frame=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
                val live=Canvas(frame)
                live.drawBitmap(base,m,Paint(Paint.FILTER_BITMAP_FLAG))
                live.drawLine(v[0],v[1]-20,v[0],980f,Paint().apply {color=Color.rgb(177,122,88);strokeWidth=68f})
                val r=tracker.track(frame,FingerTrackingResult())!!
                val tip=r.targets.getOrNull(2)?.center
                if(tip!=null && hypot(tip.x*720-v[0],tip.y*1280-v[1])<6f) hits++
                frame.recycle()
            }
            Log.i("FTtest","strip S25=$high hits=$hits/11")
            assertEquals(11,hits)
            tracker.clear()
        }
        base.recycle()
    }

    @Test fun originalPanelUnderHand() = original(false)
    @Test fun originalPanelWithSoftFocus() = original(true)
    private fun original(soft: Boolean) {
        val file = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"old-panel.png")
        assumeTrue(file.exists())
        val board = BitmapFactory.decodeFile(file.path).copy(Bitmap.Config.ARGB_8888,true)
        Canvas(board).drawRect(0f,12f,568f,100f,Paint().apply { color=Color.rgb(24,38,49) })
        val tracker = PanelTracker()
        var hits=0
        var total=0
        for(w in listOf(360,490,620)) {
            val base=scene(board,w,0,0,emptyList())
            fun pos(x:Float,y:Float)=NormalizedPoint((360+(x-.5f)*w)/720f,(640+(y-.5f)*w)/1280f)
            val a=pos(.645f,.285f)
            val b=pos(.815f,.375f)
            val target=PanelButtonTarget("test","快洗",NormalizedRect(a.x,a.y,b.x,b.y))
            assertTrue(tracker.setReference(base,listOf(target)))
            for(dx in listOf(0,7,18,-25,33)) {
                val dy=dx/2
                val liveW = if (soft) (w * 1.046f).toInt() else w
                val pts=landmarks(liveW,dx,dy,.73f,.33f)
                val sharp=scene(board,liveW,dx,dy,pts)
                val im=if (soft) soften(sharp) else sharp
                val r=tracker.track(im,FingerTrackingResult(isDetected=true,landmarks=pts))!!
                val center=r.targets.singleOrNull()?.center
                val error=center?.let { hypot((it.x-target.center.x)*720-dx-.23f*(liveW-w),(it.y-target.center.y)*1280-dy+.17f*(liveW-w)) }
                if (error!=null && error<8) hits++
                total++
                Log.i("FTtest","soft=$soft w=$w dx=$dx err=$error reason=${r.issue}")
                im.recycle()
            }
            base.recycle()
        }
        tracker.clear()
        Log.i("FTtest","soft=$soft hits=$hits/$total")
        assertEquals(total,hits)
    }
}
