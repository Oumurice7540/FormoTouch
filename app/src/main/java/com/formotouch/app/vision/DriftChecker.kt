package com.formotouch.app.vision

import com.formotouch.app.model.*

/**
 * Semantic Prior + Local ROI OCR Live Drift Check (< 50 ms budget).
 * Verifies whether expected prior buttons/title match the live page; if a promo popup
 * or menu layout change is detected, immediately triggers DRIFT_FALLBACK_OCR so the
 * app degrades gracefully to live on-device OCR re-localization.
 */
object DriftChecker {

    private val popupKeywords = listOf(
        "加購", "促銷", "優惠", "限時", "活動", "廣告", "關閉", "略過", "彈窗", "特價", "折價"
    )

    data class DriftResult(
        val state: DriftState,
        val matchRatio: Float,
        val popupDetected: Boolean,
        val reason: String
    )

    private fun normalize(text: String): String =
        text.filter { it.isLetterOrDigit() }.lowercase()

    fun evaluate(
        page: KioskPagePrior,
        observedLabels: List<String>,
        expectedMatchThreshold: Float = 0.50f
    ): DriftResult {
        val cleanedObs = observedLabels.map(::normalize).filter { it.isNotEmpty() }
        if (cleanedObs.isEmpty()) {
            return DriftResult(
                state = DriftState.DRIFT_FALLBACK_OCR,
                matchRatio = 0f,
                popupDetected = false,
                reason = "局部文字未命中，改由即時 OCR 重新定位"
            )
        }

        val popupHit = cleanedObs.firstOrNull { obs ->
            popupKeywords.any { kw -> obs.contains(kw) }
        }
        if (popupHit != null) {
            return DriftResult(
                state = DriftState.DRIFT_FALLBACK_OCR,
                matchRatio = 0f,
                popupDetected = true,
                reason = "偵測到促銷／彈窗干擾（$popupHit），已自動降級即時 OCR 重定位"
            )
        }

        val expected = page.buttons.map { normalize(it.label) }.filter { it.isNotEmpty() }
        if (expected.isEmpty()) {
            return DriftResult(DriftState.PRIOR_VERIFIED, 1f, false, "先驗頁面已載入")
        }
        val hits = expected.count { exp ->
            cleanedObs.any { obs -> obs.contains(exp) || exp.contains(obs) }
        }
        val ratio = hits.toFloat() / expected.size.toFloat()
        return if (ratio >= expectedMatchThreshold) {
            DriftResult(
                state = DriftState.PRIOR_VERIFIED,
                matchRatio = ratio,
                popupDetected = false,
                reason = "先驗版型吻合（$hits/${expected.size} 鍵）"
            )
        } else {
            DriftResult(
                state = DriftState.DRIFT_FALLBACK_OCR,
                matchRatio = ratio,
                popupDetected = false,
                reason = "版面已變動（僅吻合 $hits/${expected.size} 鍵），已自動降級即時 OCR 重定位"
            )
        }
    }
}
