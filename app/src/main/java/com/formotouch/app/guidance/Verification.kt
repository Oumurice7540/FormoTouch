package com.formotouch.app.guidance

enum class Outcome(val text: String) {
    CONFIRMED("狀態文字與目標一致"),
    CHANGED("偵測到變化，請核對面板"),
    UNKNOWN("無法確認，請勿直接重按"),
    MISMATCH("操作不符，請先停止並核對設定")
}

/** Constrain affirmative outcomes to a single, changed, explicitly named status.
 * An unchanged button or a blinking timer cannot confirm a press. */
object Verification {
    fun status(text: String): String? {
        val clean = text.filter { it.isLetterOrDigit() }
        return listOf("目前","狀態","已選").firstOrNull { clean.startsWith(it) }
            ?.let { clean.removePrefix(it).ifBlank { null } }
    }
    fun compare(target: String, before: List<String>, after: List<String>): Outcome {
        val old = before.mapNotNull(::status).singleOrNull()
        val new = after.mapNotNull(::status).singleOrNull()
        if (after.isEmpty() || before.sorted() == after.sorted()) return Outcome.UNKNOWN
        if (old != null && new != null && new != old) {
            if (new == target && target in before) return Outcome.CONFIRMED
            if (new in before && target in before) return Outcome.MISMATCH
        }
        return Outcome.CHANGED
    }
}
