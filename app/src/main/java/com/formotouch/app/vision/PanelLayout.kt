package com.formotouch.app.vision

import android.graphics.Bitmap
import com.formotouch.app.model.*
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.*

/** One-shot panel segmentation after OCR. Preserve each original label for
 * revalidation, even when the button is below the text. */
object PanelLayout {
    private data class Shape(val box:NormalizedRect,val path:List<NormalizedPoint>,val round:Boolean)
    private data class Match(val key:PanelButtonTarget,val shape:Shape,val below:Boolean)
    private fun contours(image:Bitmap):List<Shape> {
        val rgba=Mat()
        val gray=Mat()
        val edges=Mat()
        val hierarchy=Mat()
        val kernel=Imgproc.getStructuringElement(Imgproc.MORPH_RECT,Size(3.0,3.0))
        val lines=ArrayList<MatOfPoint>()
        val w=image.width.toFloat()
        val h=image.height.toFloat()
        try {
            Utils.bitmapToMat(image,rgba)
            Imgproc.cvtColor(rgba,gray,Imgproc.COLOR_RGBA2GRAY)
            Imgproc.GaussianBlur(gray,gray,Size(3.0,3.0),.8)
            Imgproc.Canny(gray,edges,36.0,95.0)
            Imgproc.morphologyEx(edges,edges,Imgproc.MORPH_CLOSE,kernel)
            Imgproc.findContours(edges,lines,hierarchy,Imgproc.RETR_LIST,Imgproc.CHAIN_APPROX_SIMPLE)
            val found=ArrayList<Shape>()
            for(line in lines) {
                val r=Imgproc.boundingRect(line)
                if(r.width<max(24f,w*.045f) || r.height<max(20f,h*.016f) ||
                    r.width>w*.78f || r.height>h*.5f || r.x<2 || r.y<2 ||
                    r.x+r.width>w-2 || r.y+r.height>h-2) continue
                val ratio=r.width.toFloat()/r.height
                val fill=Imgproc.contourArea(line)/(r.width*r.height)
                if(fill !in .61..1.01 || ratio !in .52f..5.5f) continue
                val src=MatOfPoint2f(*line.toArray())
                val poly=MatOfPoint2f()
                val vertices=MatOfPoint()
                try {
                    val length=Imgproc.arcLength(src,true)
                    Imgproc.approxPolyDP(src,poly,length*.012,true)
                    val pts=poly.toArray()
                    if (pts.size !in 4..20) continue
                    vertices.fromArray(*pts)
                    if(!Imgproc.isContourConvex(vertices)) continue
                    val circular=ratio in .72f..1.35f && pts.size>=7 && fill in .65.. .86 &&
                        4*PI*Imgproc.contourArea(line)/(length*length)>.70
                    if(!circular && fill<.72) continue
                    val box=NormalizedRect(r.x/w,r.y/h,(r.x+r.width)/w,(r.y+r.height)/h)
                    if(found.any { abs(it.box.center.x-box.center.x)*w<5 && abs(it.box.center.y-box.center.y)*h<5 &&
                        abs(it.box.width-box.width)*w<9 }) continue
                    found.add(Shape(box,pts.map { NormalizedPoint(it.x.toFloat()/w,it.y.toFloat()/h) },circular))
                } finally { src.release();poly.release();vertices.release() }
            }
            return found.sortedBy { it.box.width*it.box.height }
        } finally {
            lines.forEach { it.release() }
            listOf(rgba,gray,edges,hierarchy,kernel).forEach { it.release() }
        }
    }

    // On borderless panels require a repeated row AND column before
    // discarding unrelated text. A single row is deliberately ambiguous.
    private fun grid(words:List<PanelButtonTarget>):List<PanelButtonTarget> {
        if(words.size<5) return words
        fun similar(a:NormalizedRect,b:NormalizedRect)=a.height/b.height in .65f..1.55f
        val grid=words.filter { w ->
            val a=w.textBox
            val others=words.filter { it.id!=w.id && similar(a,it.textBox) }
            others.any { abs(it.center.y-a.center.y)<a.height*.72f && abs(it.center.x-a.center.x)>a.width*.65f } &&
                others.any { abs(it.center.x-a.center.x)<a.width*.65f && abs(it.center.y-a.center.y) in a.height*1.3f..a.height*6.5f }
        }
        if(grid.size<4) return words
        val edge=NormalizedRect(grid.minOf{it.textBox.left},grid.minOf{it.textBox.top},
            grid.maxOf{it.textBox.right},grid.maxOf{it.textBox.bottom})
        return words.filter { edge.contains(it.center,.035f) || it.isHighRisk }
    }

    fun infer(image:Bitmap,words:List<PanelButtonTarget>):List<PanelButtonTarget> {
        if(words.isEmpty()) return words
        val shapes=contours(image)
        val matches=words.mapNotNull { key ->
            val t=key.textBox
            val inside=shapes.firstOrNull { shape ->
                val b=shape.box
                b.contains(t.center) && b.width>=t.width*1.10f && b.height>=t.height*1.22f &&
                    b.height<=t.height*6 && b.width<=t.width*7 &&
                    abs(b.center.x-t.center.x)<b.width*.32f && abs(b.center.y-t.center.y)<b.height*.32f &&
                    words.none { it.id!=key.id && b.contains(it.textBox.center) }
            }
            if(inside!=null) return@mapNotNull Match(key,inside,false)
            val below=shapes.filter { shape ->
                val b=shape.box
                shape.round && b.top-t.bottom in 0f..t.height*1.6f &&
                    b.height in t.height*.95f..t.height*3.4f &&
                    abs(b.center.x-t.center.x)<b.width*.32f &&
                    words.none { b.contains(it.center) }
            }.minByOrNull { it.box.top }
            below?.let { Match(key,it,true) }
        }
        // Group adjacent, similarly sized controls. Adjacent labels alone
        // must never move a target onto a lone light or decorative circle.
        val pending=matches.filter { m->matches.count { it.shape===m.shape }==1 }.toMutableList()
        val clusters=mutableListOf<List<Match>>()
        fun near(x:Match,y:Match):Boolean {
            if(x.below!=y.below) return false
            val a=x.shape.box
            val b=y.shape.box
            if(a.width/b.width !in .53f..1.9f || a.height/b.height !in .55f..1.85f) return false
            val dx=abs(a.center.x-b.center.x)/max(a.width,b.width)
            val dy=abs(a.center.y-b.center.y)/max(a.height,b.height)
            return dx<.52f && dy<2.35f || dy<.52f && dx<(if(x.below) 4.6f else 2.35f)
        }
        while(pending.isNotEmpty()) {
            val group=mutableListOf(pending.removeAt(0))
            var i=0
            while(i<group.size) {
                val neighbors=pending.filter { near(group[i],it) }
                group.addAll(neighbors)
                pending.removeAll(neighbors.toSet())
                i++
            }
            clusters.add(group)
        }
        val group=clusters.maxByOrNull { it.size } ?: return grid(words)
        if(group.size<2 || (group.first().below && group.size<3)) return grid(words)
        val outlines=group.associateBy { it.key.id }
        val boxes=group.map { it.shape.box }
        val mx=boxes.map{it.width}.sorted()[boxes.size/2]*.25f
        val my=boxes.map{it.height}.sorted()[boxes.size/2]*.25f
        val area=NormalizedRect(boxes.minOf{it.left}-mx,boxes.minOf{it.top}-my,
            boxes.maxOf{it.right}+mx,boxes.maxOf{it.bottom}+my)
        return words.mapNotNull { word ->
            val match=outlines[word.id]
            if(match!=null) word.copy(boundingBox=match.shape.box,center=match.shape.box.center,
                outline=match.shape.path)
            else if(area.contains(word.center) || group.size==2 || word.isHighRisk) word
            else null
        }
    }
}
