package app.orchard.tv.ui.theme

import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import java.text.Bidi

/** Extra stem width for Han glyphs, in em: the stroke that makes small characters legible. */
private const val HAN_STROKE_EM = 0.025f

/** Han ideographs and the punctuation that sits between them. */
private fun isHanCodePoint(codePoint: Int): Boolean =
    codePoint == 0x3007 ||
        codePoint in 0x3400..0x4DBF ||
        codePoint in 0x4E00..0x9FFF ||
        codePoint in 0xF900..0xFAFF ||
        codePoint in 0x20000..0x2FA1F ||
        codePoint in 0x30000..0x323AF

private fun hasHan(text: String): Boolean {
    var index = 0
    while (index < text.length) {
        val codePoint = text.codePointAt(index)
        if (isHanCodePoint(codePoint)) return true
        index += Character.charCount(codePoint)
    }
    return false
}

/** Splits the line into alternating runs of Han and non-Han text, in order. */
private inline fun forEachHanRun(text: String, block: (start: Int, end: Int) -> Unit) {
    var start = -1
    var index = 0
    while (index < text.length) {
        val codePoint = text.codePointAt(index)
        if (isHanCodePoint(codePoint)) {
            if (start < 0) start = index
        } else if (start >= 0 && codePoint !in 0xFE00..0xFE0F && codePoint !in 0xE0100..0xE01EF) {
            block(start, index)
            start = -1
        }
        index += Character.charCount(codePoint)
    }
    if (start >= 0) block(start, index)
}

/** Draw a single line with stronger Han strokes and the original glyph advances. */
internal fun drawWithHanWeight(canvas: Canvas, text: String, x: Float, baseline: Float, paint: Paint) {
    if (!hasHan(text) || Bidi.requiresBidi(text.toCharArray(), 0, text.length)) {
        canvas.drawText(text, x, baseline, paint)
        return
    }

    val alignment = paint.textAlign
    val style = paint.style
    val strokeWidth = paint.strokeWidth
    val left = when (alignment) {
        Paint.Align.LEFT -> x
        Paint.Align.CENTER -> x - paint.measureText(text) / 2f
        Paint.Align.RIGHT -> x - paint.measureText(text)
        else -> x
    }

    fun drawRun(start: Int, end: Int, han: Boolean) {
        if (start == end) return
        val advance = if (start == 0) 0f else if (Build.VERSION.SDK_INT >= 23)
            paint.getRunAdvance(text, 0, text.length, 0, text.length, false, start)
        else paint.measureText(text, 0, start)
        paint.style = if (han) Paint.Style.FILL_AND_STROKE else style
        paint.strokeWidth = if (han) paint.textSize * HAN_STROKE_EM else strokeWidth
        if (Build.VERSION.SDK_INT >= 23) {
            canvas.drawTextRun(text, start, end, 0, text.length, left + advance, baseline, false, paint)
        } else {
            canvas.drawText(text, start, end, left + advance, baseline, paint)
        }
    }

    try {
        paint.textAlign = Paint.Align.LEFT
        var start = 0
        forEachHanRun(text) { hanStart, hanEnd ->
            drawRun(start, hanStart, han = false)
            drawRun(hanStart, hanEnd, han = true)
            start = hanEnd
        }
        drawRun(start, text.length, han = false)
    } finally {
        paint.textAlign = alignment
        paint.style = style
        paint.strokeWidth = strokeWidth
    }
}
