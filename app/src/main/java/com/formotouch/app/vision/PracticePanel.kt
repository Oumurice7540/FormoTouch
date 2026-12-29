package com.formotouch.app.vision

import android.graphics.*
import com.formotouch.app.model.*

object PracticePanel {
    val labels = listOf("標準","快洗","柔洗","脫水","定時","取消")
    val targets = labels.mapIndexed { i, label ->
        val x = 240 + i % 2 * 420
        val y = 250 + i / 2 * 225
        PanelButtonTarget("p$i",label,NormalizedRect((x-178)/900f,(y-89)/900f,
            (x+178)/900f,(y+89)/900f), isHighRisk = label=="取消")
    }
    fun render(status: String): Bitmap {
        val b = Bitmap.createBitmap(900,900,Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.rgb(24,38,49))
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            textSize = 56f
            color = Color.rgb(146,243,216)
        }
        c.drawText("目前$status",450f,100f,p)
        targets.forEach {
            val r = it.boundingBox
            p.color = Color.rgb(238,244,247)
            c.drawRoundRect(r.left*900,r.top*900,r.right*900,r.bottom*900,32f,32f,p)
            p.color = Color.rgb(16,32,48)
            p.textSize = 76f
            c.drawText(it.label, it.center.x*900,it.center.y*900+26,p)
        }
        return b
    }
}
