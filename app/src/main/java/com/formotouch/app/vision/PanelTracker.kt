package com.formotouch.app.vision

import android.graphics.Bitmap
import com.formotouch.app.model.*
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.calib3d.Calib3d
import org.opencv.core.*
import org.opencv.features2d.BFMatcher
import org.opencv.features2d.ORB
import org.opencv.features2d.SIFT
import org.opencv.imgproc.Imgproc
import org.opencv.video.Video
import kotlin.math.*

/** Match each frame against the original scan. Never integrate past motion or reuse a failed transform. */
class PanelTracker(
    val s25: Boolean = android.os.Build.MODEL.startsWith("SM-S931",ignoreCase=true)
) {
    private class Oblique(val gray:Mat,val seeds:MatOfPoint2f,val pose:DoubleArray,val normal:NormalizedPoint?) {
        fun release() { gray.release(); seeds.release() }
    }
    private val views=ArrayDeque<Oblique>()
    private var normal:NormalizedPoint?=null
    private var cursor=0
    private var lockedView:Oblique?=null
    private fun difference(a:DoubleArray,b:DoubleArray,w:Int,h:Int):Double {
        val p=PanelProjection(a,w,h)
        val q=PanelProjection(b,w,h)
        var diff=0.0
        for(x in listOf(bounds.left,bounds.right)) for(y in listOf(bounds.top,bounds.bottom)) {
            val u=p.point(x,y)
            val v=q.point(x,y)
            diff+=hypot((u.x-v.x).toDouble(),(u.y-v.y).toDouble())
        }
        return diff/4
    }
    private fun cacheView(base:Features,frame:Features,pose:DoubleArray,result:AlignmentResult) {
        val plane=result.plane ?: return
        if(!plane.supported || plane.residualPx>1.8f || result.inliers<24) return
        if (views.any { difference(it.pose,pose,base.width,base.height)<.047 }) return
        val home=doubleArrayOf(1.0,0.0,0.0,0.0,1.0,0.0,0.0,0.0,1.0)
        if (difference(home,pose,base.width,base.height)<.042) return
        // For occluded views store only corners outside the dilated hand mask.
        if(!frame.handMask.empty() && result.inliers<36) return
        saveOblique(base,frame,pose)
    }
    private var hint: DoubleArray? = null
    private lateinit var bounds: NormalizedRect
    val sampleWidth = if (s25) 540 else 432
    private val available = runCatching { OpenCVLoader.initLocal() }.getOrDefault(false)
    private val orb by lazy { ORB.create(550, 1.2f, 5, 16) }
    private val matcher by lazy { BFMatcher.create(Core.NORM_HAMMING, true) }
    private val wide by lazy { SIFT.create(660,3,.025,10.0,1.6) }
    private val nearest by lazy { BFMatcher.create(Core.NORM_L2,false) }
    private val templates=mutableMapOf<Boolean,Features>()
    private var lastSearch=0L
    private var vertical=false
    @Volatile private var reference: Features? = null
    private var priorButtons: List<PanelButtonTarget> = emptyList()
    private var priorCornerIds: List<Int> = listOf(0, 1, 2, 3)
    private var lastFiducialCorners: Map<Int, NormalizedPoint> = emptyMap()
    val active get() = reference != null || priorButtons.isNotEmpty()
    @Volatile var revision=0L
        private set
    private var buttons = emptyList<PanelButtonTarget>()

    @Synchronized fun setPrior(targets: List<PanelButtonTarget>, cornerIds: List<Int> = listOf(0, 1, 2, 3)) {
        revision++
        priorButtons = targets
        priorCornerIds = if (cornerIds.size == 4) cornerIds else listOf(0, 1, 2, 3)
        lastFiducialCorners = emptyMap()
    }
    private class Features(val gray: Mat, val handMask: Mat) {
        val desc = Mat()
        var points = emptyArray<KeyPoint>()
        val width get() = gray.cols()
        val height get() = gray.rows()
        fun release() { gray.release(); handMask.release(); desc.release() }
    }
    private var seeds: MatOfPoint2f? = null
    @Synchronized fun clear() {
        revision++
        hint = null
        views.forEach { it.release() }
        views.clear()
        lockedView=null
        cursor=0
        templates.values.forEach { it.release() }
        templates.clear()
        lastSearch=0L
        vertical=false
        seeds?.release()
        seeds = null
        reference?.release()
        reference = null
        buttons = emptyList()
        priorButtons = emptyList()
        lastFiducialCorners = emptyMap()
    }
    private fun extract(image: Bitmap): Features {
        val rgba = Mat()
        val small = Mat()
        val gray = Mat()
        val mask = Mat()
        val w = sampleWidth
        val h = (image.height * w / image.width).coerceAtLeast(1)
        try {
            Utils.bitmapToMat(image, rgba)
            if(rgba.cols()==w && rgba.rows()==h) Imgproc.cvtColor(rgba,gray,Imgproc.COLOR_RGBA2GRAY)
            else {
                Imgproc.resize(rgba, small, Size(w.toDouble(), h.toDouble()))
                Imgproc.cvtColor(small, gray, Imgproc.COLOR_RGBA2GRAY)
            }
            return Features(gray,mask)
        } catch (e: Exception) {
            gray.release()
            mask.release()
            throw e
        } finally {
            rgba.release()
            small.release()
        }
    }

    private fun describe(f:Features) {
        val keys=MatOfKeyPoint()
        try {
            orb.detectAndCompute(f.gray,f.handMask,keys,f.desc)
            f.points=keys.toArray()
        } finally { keys.release() }
    }

    // A single axis-aligned rectangle swallows visible sections of the panel
    // between the thumb, index and palm. Follow the actual hand silhouette.
    private fun maskHand(mask: Mat, hand: List<NormalizedPoint>, w:Int, h:Int) {
        val p = hand.map { Point(it.x.toDouble()*w,it.y.toDouble()*h) }
        val black=Scalar(0.0)
        if (p.size<21) {
            p.forEach { Imgproc.circle(mask,it,9,black,-1) }
            return
        }
        val palm=MatOfPoint(*listOf(0,1,2,5,9,13,17).map { p[it] }.toTypedArray())
        try { Imgproc.fillConvexPoly(mask,palm,black) } finally { palm.release() }
        val diameter=(hypot(p[5].x-p[17].x,p[5].y-p[17].y)*.29).roundToInt().coerceIn(10,w/5)
        for (i in 1..20) {
            val from=if (i%4==1) 0 else i-1
            Imgproc.line(mask,p[from],p[i],black,diameter)
        }
    }

    @Synchronized fun begin(bitmap:Bitmap, targets:List<PanelButtonTarget>, demo:Boolean): AlignmentResult {
        clear()
        if (!available) return AlignmentResult(issue="定位模組未啟動，請重開應用程式")
        if (targets.isEmpty()) return AlignmentResult(issue="請靠近面板，讓文字與按鍵清楚入鏡")
        if (!setReference(bitmap,targets)) return AlignmentResult(issue="請拍入面板邊框")
        return if (demo) track(bitmap,FingerTrackingResult())!! else AlignmentResult(targets,seeds?.rows() ?: 0)
    }

    @Synchronized fun setReference(bitmap: Bitmap, targets: List<PanelButtonTarget>): Boolean {
        clear()
        if (!available || targets.isEmpty()) return false
        val base = extract(bitmap)
        val keypoints=MatOfPoint()
        try {
            val rects=targets.flatMap { listOf(it.textBox,it.boundingBox) }
            val padX=if(targets.size==1) .43f else .14f
            val padY=padX*base.width/base.height
            bounds=NormalizedRect((rects.minOf { it.left }-padX).coerceAtLeast(0f),
                (rects.minOf { it.top }-padY).coerceAtLeast(0f),
                (rects.maxOf { it.right }+padX).coerceAtMost(1f),
                (rects.maxOf { it.bottom }+padY).coerceAtMost(1f))
            base.handMask.create(base.height,base.width,CvType.CV_8UC1)
            base.handMask.setTo(Scalar(0.0))
            Imgproc.rectangle(base.handMask,
                Point(bounds.left.toDouble()*base.width,bounds.top.toDouble()*base.height),
                Point(bounds.right.toDouble()*base.width,bounds.bottom.toDouble()*base.height),Scalar(255.0),-1)
            describe(base)
            Imgproc.goodFeaturesToTrack(base.gray,keypoints,if(s25) 260 else 200,.012,7.0,base.handMask)
            if (base.points.size < 18 && keypoints.total() < 18) {
                base.release()
                return false
            }
            if (keypoints.total() >= 18) seeds = MatOfPoint2f(*keypoints.toArray())
        } catch (e:Exception) {
            base.release()
            throw e
        } finally { keypoints.release() }
        reference = base
        buttons = targets
        return true
    }

    fun track(bitmap: Bitmap, finger: FingerTrackingResult) = trackFrame(bitmap) { finger }

    @Synchronized fun trackFrame(bitmap: Bitmap, viewpoint:NormalizedPoint?=null, hand: () -> FingerTrackingResult): AlignmentResult? {
        val base = reference
        if (base == null && priorButtons.isEmpty()) return null
        normal=viewpoint
        val previous=hint
        // Discard on any failure. The previous pose only initializes a new search.
        hint=null
        fun failed() = AlignmentResult(issue = if (hand().landmarks.isNotEmpty())
            "請把手掌移低，露出更多按鍵" else "請對準原面板，讓按鍵清楚入鏡")
        return try {
            val frame = extract(bitmap)
            try {
                // Dual-mode priority: try FormoTag 4-corner micro-fiducial interpolation first (< 2 mm error)
                val activeTargets = if (priorButtons.isNotEmpty()) priorButtons else buttons
                if (available && activeTargets.isNotEmpty()) {
                    val (match, updatedCorners) = FiducialTracker.detectFromGray(
                        frame.gray,
                        priorCornerIds,
                        lastFiducialCorners
                    )
                    if (updatedCorners.isNotEmpty()) lastFiducialCorners = updatedCorners
                    if (match != null) {
                        return FiducialTracker.projectTargets(
                            activeTargets,
                            match.homography,
                            match.cornersDetected,
                            match.residualPx
                        )
                    }
                }
                if (base == null) return AlignmentResult(issue = "未偵測到四角微標記，請點「掃描面板」改用無標記保底模式")
                if (base.height != frame.height) return failed()
                fun applyMask() {
                    val points=hand().landmarks
                    if (points.isEmpty() || !frame.handMask.empty()) return
                    frame.handMask.create(frame.height,frame.width,CvType.CV_8UC1)
                    frame.handMask.setTo(Scalar(255.0))
                    maskHand(frame.handMask,points,frame.width,frame.height)
                }
                val key=lockedView
                lockedView=null
                if (key!=null && previous!=null) {
                    opticalFlow(base,frame,key.seeds,previous,::applyMask,key.gray)?.let {
                        lockedView=key
                        val pose=hint!!
                        if(views.none { v->difference(v.pose,pose,base.width,base.height)<.047 }) {
                            // Reconfirm against the scan before recording a new anchor.
                            val direct=seeds?.let { src->opticalFlow(base,frame,src,pose,::applyMask) }
                            if(direct!=null) {
                                cacheView(base,frame,hint!!,direct)
                                return direct.copy(viewCount=views.size)
                            }
                        }
                        return it.copy(method="多角度追蹤",viewCount=views.size)
                    }
                }
                val flow=seeds?.let { opticalFlow(base,frame,it,previous,::applyMask) }
                if (flow!=null) {
                    cacheView(base,frame,hint!!,flow)
                    return flow.copy(viewCount=views.size)
                }
                // A saved transform is only a search seed. Always refit on
                // current pixels, verify against original labels, and cap work.
                if(views.isNotEmpty()) {
                    val ranked=views.reversed().sortedBy {
                        if(viewpoint!=null && it.normal!=null) hypot(viewpoint.x-it.normal.x,viewpoint.y-it.normal.y)
                        else 0f
                    }
                    val index=if(previous!=null) 0 else cursor%ranked.size
                    val saved=ranked[index]
                    cursor=(index+1)%ranked.size
                    opticalFlow(base,frame,saved.seeds,saved.pose,::applyMask,saved.gray)?.let {
                        lockedView=saved
                        cursor=0
                        return it.copy(method="多角度找回",viewCount=views.size)
                    }
                }
                applyMask()
                if (!base.desc.empty()) {
                    describe(frame)
                    if (!frame.desc.empty()) {
                        val matches=MatOfDMatch()
                        try {
                            matcher.match(base.desc,frame.desc,matches)
                            val pairs=matches.toArray().filter { it.distance < 58f }
                            fit(base,frame,pairs.map { base.points[it.queryIdx].pt },
                                pairs.map { frame.points[it.trainIdx].pt },false)?.let { return it }
                        } finally { matches.release() }
                    }
                }
                val now=android.os.SystemClock.elapsedRealtime()
                if (now-lastSearch<220L || buttons.size<2) return failed()
                lastSearch=now
                val axis=if(templates.isEmpty() && viewpoint!=null && max(abs(viewpoint.x),abs(viewpoint.y))>.34f) abs(viewpoint.y)>abs(viewpoint.x) else vertical
                vertical=!axis
                wideSearch(base,frame,axis) ?: failed()
            } finally { frame.release() }
        } catch (e: Exception) { android.util.Log.w("FormoTouch","Feature alignment failed",e); failed() }
    }

    // Seed a fresh homography after a large jump. Alternate a compressed
    // horizontal/vertical reference. Only the new frame can validate a pose.
    private fun wideSearch(base:Features,frame:Features,vertical:Boolean):AlignmentResult? {
        val sx=if(vertical) 1.0 else .60
        val sy=if(vertical) .60 else 1.0
        fun describeWide(f:Features) {
            val keys=MatOfKeyPoint()
            try {
                wide.detectAndCompute(f.gray,f.handMask,keys,f.desc)
                f.points=keys.toArray()
            } finally { keys.release() }
        }
        val template=templates.getOrPut(vertical) {
            val t=Features(Mat(),Mat())
            try {
                Imgproc.resize(base.gray,t.gray,Size(),sx,sy,Imgproc.INTER_AREA)
                Imgproc.resize(base.handMask,t.handMask,t.gray.size(),0.0,0.0,Imgproc.INTER_NEAREST)
                describeWide(t)
                t
            } catch(e:Exception) { t.release(); throw e }
        }
        if (template.desc.empty()) return null
        describeWide(frame)
        if(frame.points.size<2) return null
        val groups=mutableListOf<MatOfDMatch>()
        try {
            nearest.knnMatch(template.desc,frame.desc,groups,2)
            val pairs=groups.mapNotNull {
                val k=it.toArray()
                if(k.size==2 && k[0].distance<.80f*k[1].distance) k[0] else null
            }.sortedBy { it.distance }.distinctBy { it.trainIdx }
            return fit(base,frame,pairs.map {
                val p=template.points[it.queryIdx].pt
                Point((p.x+.5)/sx-.5,(p.y+.5)/sy-.5)
            },pairs.map { frame.points[it.trainIdx].pt },false,true)
        } finally { groups.forEach { it.release() } }
    }

    // Keep one rectified view for each major perspective change. Shadows,
    // foreshortening and screen moiré differ from the front-on image. This
    // template never updates itself and is checked against original labels.
    private fun saveOblique(base:Features,frame:Features,m:DoubleArray) {
        val transform=Mat(3,3,CvType.CV_64F)
        val gray=Mat()
        val valid=Mat()
        val corners=MatOfPoint()
        try {
            transform.put(0,0,*m)
            Imgproc.warpPerspective(frame.gray,gray,transform,base.gray.size(),
                Imgproc.INTER_LINEAR or Imgproc.WARP_INVERSE_MAP)
            if (!frame.handMask.empty()) {
                Imgproc.warpPerspective(frame.handMask,valid,transform,base.gray.size(),
                    Imgproc.INTER_NEAREST or Imgproc.WARP_INVERSE_MAP)
                val pad=Imgproc.getStructuringElement(Imgproc.MORPH_RECT,Size(19.0,19.0))
                try { Imgproc.erode(valid,valid,pad) } finally { pad.release() }
                Core.bitwise_and(valid,base.handMask,valid)
            } else base.handMask.copyTo(valid)
            Imgproc.goodFeaturesToTrack(gray,corners,220,.015,7.0,valid)
            if(corners.total()>=18) {
                if(views.size>=if(s25) 6 else 4) views.removeFirst().release()
                val key=Oblique(gray.clone(),MatOfPoint2f(*corners.toArray()),m.copyOf(),normal)
                views.addLast(key)
                lockedView=key
            }
        } finally { listOf(transform,gray,valid,corners).forEach { it.release() } }
    }

    private fun opticalFlow(base:Features, frame:Features, start:MatOfPoint2f, previous:DoubleArray?, applyMask:()->Unit,source:Mat=base.gray):AlignmentResult? {
        val forward=MatOfPoint2f()
        val back=MatOfPoint2f()
        val status=MatOfByte()
        val reverse=MatOfByte()
        val err=MatOfFloat()
        val revErr=MatOfFloat()
        val warp=Mat()
        val rectified=Mat()
        try {
            // Rectify for patch matching as the phone turns. Map observations
            // back into the live image before testing hand coverage and fitting.
            val useWarp=previous!=null && (source!==base.gray || abs(previous[1])+abs(previous[3])>.045 ||
                abs(previous[6])*base.width+abs(previous[7])*base.height>.055)
            val search=if(useWarp) {
                warp.create(3,3,CvType.CV_64F)
                warp.put(0,0,*previous!!)
                Imgproc.warpPerspective(frame.gray,rectified,warp,base.gray.size(),
                    Imgproc.INTER_LINEAR or Imgproc.WARP_INVERSE_MAP)
                rectified
            } else frame.gray
            Video.calcOpticalFlowPyrLK(source,search,start,forward,status,err)
            Video.calcOpticalFlowPyrLK(search,source,forward,back,reverse,revErr)
            if(useWarp) Core.perspectiveTransform(forward,forward,warp)
            applyMask()
            val src=start.toArray()
            val dst=forward.toArray()
            val roundTrip=back.toArray()
            val valid=status.toArray()
            val returned=reverse.toArray()
            val error=err.toArray()
            val keep=src.indices.filter { i ->
                val p=dst[i]
                valid[i].toInt()==1 && returned[i].toInt()==1 && error[i]<24 &&
                    p.x in 2.0..(frame.width-3.0) && p.y in 2.0..(frame.height-3.0) &&
                    hypot(roundTrip[i].x-src[i].x,roundTrip[i].y-src[i].y)<1.3 &&
                    (frame.handMask.empty() || frame.handMask.get(p.y.toInt(),p.x.toInt())[0]>0)
            }
            if (keep.size<max(12,src.size/6)) return null
            return fit(base,frame,keep.map { src[it] },keep.map { dst[it] },true)
        } finally {
            listOf(forward,back,status,reverse,err,revErr,rectified,warp).forEach { it.release() }
        }
    }

    // Check the printed label patches against the current image. A small
    // translation margin handles optical flow rounding on low-resolution scans.
    private fun labelMatches(base:Features,frame:Features,m:DoubleArray,r:NormalizedRect):Boolean {
        val x=(r.left*base.width).toInt().coerceAtLeast(0)
        val y=(r.top*base.height).toInt().coerceAtLeast(0)
        val w=minOf((r.width*base.width).roundToInt(),base.width-x)
        val h=minOf((r.height*base.height).roundToInt(),base.height-y)
        if(w<6 || h<6) return false
        val ref=base.gray.submat(Rect(x,y,w,h))
        val patch=Mat()
        val score=Mat()
        val warp=Mat(3,3,CvType.CV_64F)
        try {
            val values=Core.minMaxLoc(ref)
            if (values.maxVal-values.minVal<20) return false
            val local=m.copyOf()
            for (i in 0..6 step 3) local[i+2]+=m[i]*(x-2)+m[i+1]*(y-2)
            warp.put(0,0,*local)
            Imgproc.warpPerspective(frame.gray,patch,warp,Size(w+4.0,h+4.0),
                Imgproc.INTER_LINEAR or Imgproc.WARP_INVERSE_MAP)
            Imgproc.matchTemplate(patch,ref,score,Imgproc.TM_CCOEFF_NORMED)
            return Core.minMaxLoc(score).maxVal>=.62
        } finally { ref.release(); warp.release(); patch.release(); score.release() }
    }

    private fun fit(base: Features, frame:Features, pts:List<Point>, live:List<Point>, flow:Boolean, wideAngle:Boolean=false): AlignmentResult? {
        if (pts.size<12) return null
        val src=MatOfPoint2f()
        val dst=MatOfPoint2f()
        val mask=Mat()
        var transform:Mat?=null
        try {
            src.fromList(pts)
            dst.fromList(live)
            // A narrow strip of labels cannot constrain eight projective parameters.
            val strip=pts.maxOf { it.y }-pts.minOf { it.y } < base.width*.13
            transform=if(strip) Calib3d.estimateAffinePartial2D(src,dst,mask,Calib3d.RANSAC,2.5)
                else Calib3d.findHomography(src,dst,Calib3d.RANSAC,if(flow) 2.0 else 3.0,mask,600,.995)
            if (transform.empty()) return null
            val flags=ByteArray(pts.size)
            mask.get(0,0,flags)
            val good=pts.filterIndexed { i,_ -> flags[i].toInt()!=0 }
            if (good.size<12 || good.size<pts.size*(if(flow) .75 else .55) ||
                good.maxOf { it.x }-good.minOf { it.x }<base.width*.16 ||
                good.maxOf { it.y }-good.minOf { it.y }<base.width*(if(strip) .018 else .085)) return null
            val matrix=DoubleArray(9)
            transform.get(0,0,matrix)
            if(strip) matrix[8]=1.0
            val map=PanelProjection(matrix,base.width,base.height)
            if (!map.plausible(bounds)) return null
            // Background texture alone must not carry a lost panel.
            if (buttons.size==1) {
                val only=buttons.single()
                val p=map.point(only.center.x,only.center.y)
                if (p.x !in 0f..1f || p.y !in 0f..1f) return null
                val covered=!frame.handMask.empty() && frame.handMask.get(
                    (p.y*(frame.height-1)).roundToInt(),(p.x*(frame.width-1)).roundToInt())[0]==0.0
                if (!covered && !labelMatches(base,frame,matrix,only.textBox)) return null
                if (covered && good.count {
                    hypot(it.x-only.center.x*base.width,it.y-only.center.y*base.height)<base.width*.32
                }<4) return null
            } else {
                val required=if (buttons.size>=3) 2 else 1
                var matches=0
                for (button in buttons) {
                    if (labelMatches(base,frame,matrix,button.textBox)) matches++
                    if (matches>=required) break
                }
                if (matches<required) return null
            }
            val projected=buttons.map { map.project(it) }
            if (projected.none { it.center.x in 0f..1f && it.center.y in 0f..1f }) return null
            val mid=bounds.center
            val center=map.point(mid.x,mid.y)
            val right=map.point(mid.x+1f/base.width,mid.y)
            val down=map.point(mid.x,mid.y+1f/base.height)
            val errors=pts.indices.filter { flags[it].toInt()!=0 }.map {
                val p=map.point((pts[it].x/base.width).toFloat(),(pts[it].y/base.height).toFloat())
                hypot(p.x*base.width-live[it].x,p.y*base.height-live[it].y)
            }.sorted()
            val plane=PanelPlane((right.x-center.x)*base.width,(down.x-center.x)*base.width,
                (right.y-center.y)*base.height,(down.y-center.y)*base.height,
                !strip && good.size>=18 && buttons.size>=2 && good.maxOf{ it.y }-good.minOf{ it.y }>=base.width*.14,
                errors[errors.size*9/10].toFloat())
            if (wideAngle && plane.supported && views.none { difference(it.pose,matrix,base.width,base.height)<.04 }) saveOblique(base,frame,matrix)
            hint=matrix
            return AlignmentResult(projected,good.size,method=when {
                flow->"光流追蹤"
                wideAngle->"斜角重定位"
                else->"特徵重定位"
            },plane=plane,viewCount=views.size)
        } finally {
            transform?.release()
            src.release()
            dst.release()
            mask.release()
        }
    }
}
