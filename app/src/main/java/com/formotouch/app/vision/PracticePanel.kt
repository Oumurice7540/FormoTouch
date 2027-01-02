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

    val popupCloseTarget = PanelButtonTarget(
        id = "popup_close",
        label = "關閉彈窗",
        boundingBox = NormalizedRect(0.28f, 0.54f, 0.72f, 0.68f),
        isHighRisk = false
    )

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

    fun renderKioskPage(
        profile: KioskProfile,
        page: KioskPagePrior,
        status: String,
        showPopup: Boolean = false
    ): Bitmap {
        val b = Bitmap.createBitmap(900, 900, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.rgb(15, 29, 44))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Draw 4 subtle corner micro-fiducial visual markers (FormoTag 4-Corner simulation)
        val corners = listOf(
            RectF(12f, 12f, 64f, 64f),
            RectF(836f, 12f, 888f, 64f),
            RectF(836f, 836f, 888f, 888f),
            RectF(12f, 836f, 64f, 888f)
        )
        corners.forEachIndexed { idx, rect ->
            p.color = Color.WHITE
            c.drawRect(rect, p)
            p.color = Color.BLACK
            c.drawRect(rect.left + 8, rect.top + 8, rect.right - 8, rect.bottom - 8, p)
            p.color = Color.rgb(77, 245, 194)
            p.textAlign = Paint.Align.CENTER
            p.textSize = 22f
            p.typeface = Typeface.DEFAULT_BOLD
            c.drawText("T$idx", rect.centerX(), rect.centerY() + 8f, p)
        }

        // Header status & step progress
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.DEFAULT_BOLD
        p.color = Color.rgb(255, 218, 51)
        p.textSize = 36f
        c.drawText("${profile.name} · 步驟 ${page.stepIndex}/${profile.pages.size}", 450f, 76f, p)
        p.color = Color.rgb(146, 243, 216)
        p.textSize = 44f
        c.drawText("目前$status", 450f, 146f, p)

        // Page buttons
        page.buttons.forEach { btn ->
            val r = btn.boundingBox
            p.color = if (btn.isHighRisk) Color.rgb(255, 226, 224) else Color.rgb(238, 244, 247)
            c.drawRoundRect(r.left * 900, r.top * 900, r.right * 900, r.bottom * 900, 28f, 28f, p)
            p.color = if (btn.isHighRisk) Color.rgb(160, 24, 24) else Color.rgb(16, 32, 48)
            p.textSize = if (btn.label.length >= 5) 52f else 64f
            c.drawText(btn.label, r.center.x * 900, r.center.y * 900 + 22f, p)
        }

        // Optional simulated promo popup overlay to trigger Drift Check
        if (showPopup) {
            p.color = Color.argb(215, 10, 16, 26)
            c.drawRect(0f, 170f, 900f, 830f, p)
            p.color = Color.rgb(255, 248, 225)
            c.drawRoundRect(110f, 250f, 790f, 670f, 32f, 32f, p)
            p.color = Color.rgb(180, 62, 0)
            p.textSize = 46f
            c.drawText("限時優惠加購彈窗", 450f, 345f, p)
            p.color = Color.rgb(30, 41, 59)
            p.textSize = 36f
            c.drawText("加購 39 元薯條？（已阻擋原按鈕）", 450f, 425f, p)
            val cr = popupCloseTarget.boundingBox
            p.color = Color.rgb(18, 130, 108)
            c.drawRoundRect(cr.left * 900, cr.top * 900, cr.right * 900, cr.bottom * 900, 24f, 24f, p)
            p.color = Color.WHITE
            p.textSize = 52f
            c.drawText(popupCloseTarget.label, cr.center.x * 900, cr.center.y * 900 + 18f, p)
        }
        return b
    }
}
