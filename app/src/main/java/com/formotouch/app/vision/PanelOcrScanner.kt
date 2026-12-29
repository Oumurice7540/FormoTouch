package com.formotouch.app.vision

import android.graphics.Bitmap
import android.os.SystemClock
import com.formotouch.app.model.HighRiskKeywordMatcher
import com.formotouch.app.model.NormalizedRect
import com.formotouch.app.model.PanelButtonTarget
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.Closeable
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Slow-track event-triggered offline Traditional Chinese OCR scanner.
 *
 * Uses Google ML Kit Text Recognition v2 Chinese (bundled dependency
 * `com.google.mlkit:text-recognition-chinese`), which ships the model inside the APK so
 * first-run offline scanning works immediately in Airplane Mode.
 */
class PanelOcrScanner : Closeable {

    data class OcrScanResult(
        val targets: List<PanelButtonTarget>,
        val latencyMs: Long
    )

    private val recognizer: TextRecognizer =
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())

    /**
     * Runs a single offline OCR pass on an already-upright [uprightBitmap] (rotationDegrees = 0).
     * Returns touchable button candidates sorted in natural top-to-bottom, left-to-right order.
     */
    suspend fun scanPanel(uprightBitmap: Bitmap): OcrScanResult {
        val startMs = SystemClock.elapsedRealtime()
        val width = uprightBitmap.width.coerceAtLeast(1).toFloat()
        val height = uprightBitmap.height.coerceAtLeast(1).toFloat()
        val inputImage = InputImage.fromBitmap(uprightBitmap, 0)

        val visionText = suspendCancellableCoroutine { cont ->
            recognizer.process(inputImage)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { error ->
                    if (cont.isActive) cont.resumeWithException(error)
                }
        }

        val rawTargets = mutableListOf<PanelButtonTarget>()
        var counter = 0

        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val label = line.text.trim().replace(" ", "")
                val box = line.boundingBox ?: continue
                if (label.isEmpty() || isNoiseOnly(label)) continue

                val normRect = NormalizedRect(
                    left = (box.left / width).coerceIn(0f, 1f),
                    top = (box.top / height).coerceIn(0f, 1f),
                    right = (box.right / width).coerceIn(0f, 1f),
                    bottom = (box.bottom / height).coerceIn(0f, 1f)
                )
                // Skip degenerate boxes
                if (normRect.width < 0.01f || normRect.height < 0.01f) continue

                counter++
                rawTargets.add(
                    PanelButtonTarget(
                        id = "btn_$counter",
                        label = label,
                        boundingBox = normRect,
                        isHighRisk = HighRiskKeywordMatcher.isHighRiskLabel(label)
                    )
                )
            }
        }

        // Natural reading order: group into approximate horizontal bands (8% height) then sort left-to-right.
        val sortedTargets = rawTargets
            .sortedWith(compareBy<PanelButtonTarget> { (it.center.y / 0.08f).toInt() }.thenBy { it.center.x })
            .mapIndexed { index, target -> target.copy(id = "btn_${index + 1}") }

        val latencyMs = (SystemClock.elapsedRealtime() - startMs).coerceAtLeast(1L)
        return OcrScanResult(targets = sortedTargets, latencyMs = latencyMs)
    }

    private fun isNoiseOnly(text: String): Boolean {
        return text.all { ch -> ch.isWhitespace() || ch in setOf('.', ',', '-', '_', '|', '/', '\\', ':', ';') }
    }

    override fun close() {
        try {
            recognizer.close()
        } catch (_: Throwable) {
        }
    }
}
