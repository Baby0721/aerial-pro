package app.orchard.tv.ui.home

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.R
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.drawWithHanWeight
import app.orchard.tv.ui.theme.interTypeface
import app.orchard.tv.weather.Weather
import app.orchard.tv.weather.WeatherKind
import java.time.LocalDateTime
import java.util.Locale

/**
 * Large, unboxed flip digits with one stationary line of date, lunar date and weather.
 *
 * Always dead centre: the digits do not wander as the photo screensaver's words do ([saverDrift]).
 * This is an LCD panel, which does not burn in the way an OLED one does, and a clock that shifts
 * by a few pixels every couple of minutes reads as a wobble on a still, dark screen.
 */
@Composable
fun FlipClockSaver(now: LocalDateTime) {
    val hour = if (AerialSettings.flipClock24Hour) now.hour else (now.hour % 12).let { if (it == 0) 12 else it }
    val time = String.format(Locale.ROOT, "%02d%02d", hour, now.minute)
    val reading = Weather.now
    val weather = if (reading != null) {
        val condition = when (reading.kind) {
            WeatherKind.Clear -> R.string.weather_clear
            WeatherKind.PartlyCloudy -> R.string.weather_partly_cloudy
            WeatherKind.Cloudy -> R.string.weather_cloudy
            WeatherKind.Fog -> R.string.weather_fog
            WeatherKind.Rain -> R.string.weather_rain
            WeatherKind.Snow -> R.string.weather_snow
            WeatherKind.Thunder -> R.string.weather_thunder
        }
        listOfNotNull(Weather.place, "${reading.celsius}°", stringResource(condition)).joinToString(" · ")
    } else Weather.place.orEmpty()
    val lunar = Lunar.text(now.toLocalDate())?.let { stringResource(R.string.lunar_date_value, it) }
    val info = listOfNotNull(dateText(now), lunar, weather.takeIf { it.isNotBlank() }).joinToString("    ·    ")
    BoxWithConstraints(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).clipToBounds()) {
        AndroidView(
            factory = { FlipClockView(it) },
            update = {
                it.setContents(time, info, AerialSettings.flipClockSeconds, AerialSettings.flipClockSecondsStyle,
                    dimText = AerialSettings.flipClockDimText)
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private fun flipCardSize(w: Float, h: Float) = minOf(w * .22f, h * .42f, w * .90f / 2.14f)
private fun flipInfoSize(card: Float, h: Float) = maxOf(18f, card * .082f).coerceAtMost(h * .043f)

/** The house curve, as a View animator's interpolator. */
private val flipCurve = TimeInterpolator { Motion.EaseInOut.transform(it) }

internal class FlipClockView(
    context: Context,
    outlineLargeDigits: Boolean = Build.VERSION.SDK_INT <= 22,
    private val secondNow: () -> Int = { LocalDateTime.now().second },
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val digitTypeface = interTypeface(context, FLIP_CLOCK_DIGIT_WEIGHT, display = true)
    private val textTypeface = interTypeface(context, 400)
    private val digitBounds = RectF()
    private val topHalf = RectF()
    private val bottomHalf = RectF()
    private val metrics = Paint.FontMetrics()
    // Android 5.x HWUI can drop these large glyphs when they cannot fit in its text atlas.
    private val legacyDigits = if (outlineLargeDigits) LegacyFlipClockDigits(context, digitTypeface, true) else null
    private val digitLayout = if (legacyDigits == null) FlipClockDigitLayout(digitTypeface) else null
    private var fittedInfo = ""
    private var fittedInfoWidth = -1f
    private var fittedInfoSize = -1f
    private var infoTextSize = 0f
    private var secondText = ""
    private var current = "0000"
    private var previous = current
    private var initialized = false
    private var info = ""
    private var progress = 1f
    private var animator: ValueAnimator? = null

    private var lowBrightness = false
    private val digitColor get() = if (lowBrightness) FLIP_CLOCK_DIM_COLOR else Color.rgb(244, 244, 244)
    private var showSeconds = false
    private var secondsStyle = 0
    private var colonVisible = true
    private fun refreshSecond() {
        val second = secondNow()
        secondText = if (second < 10) "0$second" else second.toString()
        colonVisible = second % 2 == 0
    }
    private val secondTick = object : Runnable {
        override fun run() {
            if (!showSeconds || !isAttachedToWindow || windowVisibility != VISIBLE) return
            refreshSecond()
            invalidate()
            postDelayed(this, 1000 - System.currentTimeMillis() % 1000)
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); removeCallbacks(secondTick); if (showSeconds) post(secondTick) }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        removeCallbacks(secondTick)
        if (visibility == VISIBLE && showSeconds) post(secondTick)
    }
    fun setContents(time: String, newInfo: String, seconds: Boolean = false, style: Int = 0, dimText: Boolean = false) {
        val brightnessChanged = lowBrightness != dimText
        lowBrightness = dimText
        val nextStyle = style.coerceIn(0, 1)
        if (showSeconds != seconds || secondsStyle != nextStyle) {
            showSeconds = seconds
            secondsStyle = nextStyle
            refreshSecond()
            removeCallbacks(secondTick)
            if (seconds) post(secondTick)
            invalidate()
        }
        if (!initialized) {
            current = time
            previous = time
            initialized = true
        } else if (time != current) {
            animator?.cancel()
            previous = current
            current = time
            progress = 0f
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 620L
                interpolator = flipCurve
                addUpdateListener { progress = it.animatedValue as Float; invalidate() }
                start()
            }
        } else if (info == newInfo && !brightnessChanged) return
        info = newInfo
        invalidate()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        removeCallbacks(secondTick)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Match the original ClockView's 83% width and centered vertical rhythm.
        val cardSize = flipCardSize(w, h)
        val infoSize = flipInfoSize(cardSize, h)
        val infoGap = cardSize * 0.13f
        val infoHeight = infoSize * 1.30f
        val startY = (h - cardSize - infoGap - infoHeight) * 0.5f
        val clockWidth = w * if (showSeconds && secondsStyle == 0) 0.74f else 0.83f
        val smallGap = w * 0.008f
        val middleGap = w * 0.052f
        val digitWidth = (clockWidth - middleGap - 2f * smallGap) / 4f
        val digitCenterY = startY + cardSize * 0.485f
        val digitHalfHeight = cardSize * 1.17f * 0.45f
        val top = (digitCenterY - digitHalfHeight).coerceAtLeast(0f)
        val bottom = digitCenterY + digitHalfHeight
        legacyDigits?.prepare(digitWidth, bottom - top, canvas.isHardwareAccelerated)
        digitLayout?.prepare(digitWidth, bottom - top)
        var x = (w - clockWidth) * 0.5f
        for (index in 0..3) {
            digitBounds.set(x, top, x + digitWidth, bottom)
            drawDigit(canvas, digitBounds, previous[index], current[index])
            x += digitWidth + if (index == 1) middleGap else smallGap
        }

        if (showSeconds && secondsStyle == 1 && colonVisible) {
            // A one-second blink, with no per-frame animation or extra decoding work.
            paint.color = digitColor
            val radius = middleGap * 0.105f
            canvas.drawCircle(w * 0.5f, digitCenterY - (bottom - top) * 0.13f, radius, paint)
            canvas.drawCircle(w * 0.5f, digitCenterY + (bottom - top) * 0.13f, radius, paint)
        }
        if (showSeconds && secondsStyle == 0) {
            paint.typeface = digitTypeface
            paint.color = digitColor
            paint.textSize = cardSize * 0.265f
            paint.textAlign = Paint.Align.LEFT
            paint.getFontMetrics(metrics)
            val secondsStart = x + w * 0.006f
            val inset = w * 0.04f
            canvas.drawText(secondText, minOf(secondsStart, w - inset - paint.measureText("88")),
                bottom - metrics.descent, paint)
        }
        paint.typeface = textTypeface
        paint.textAlign = Paint.Align.CENTER
        paint.color = Color.rgb(158, 158, 158)
        if (fittedInfo != info || fittedInfoWidth != w || fittedInfoSize != infoSize) {
            fittedInfo = info
            fittedInfoWidth = w
            fittedInfoSize = infoSize
            paint.textSize = infoSize
            while (paint.measureText(info) > w * 0.86f && paint.textSize > 16f) paint.textSize -= 1f
            infoTextSize = paint.textSize
        }
        paint.textSize = infoTextSize
        paint.getFontMetrics(metrics)
        val infoCenterY = startY + cardSize + infoGap + infoHeight * 0.5f
        val baseline = infoCenterY - (metrics.ascent + metrics.descent) * 0.5f
        drawWithHanWeight(canvas, info, w * 0.5f, baseline, paint)
    }

    private fun drawDigit(canvas: Canvas, card: RectF, old: Char, next: Char) {
        val hingeY = card.centerY()
        if (old == next || progress >= 1f) {
            drawHalf(canvas, card, next, card)
        } else {
            drawFlip(canvas, card, old, next)
        }
        paint.color = Color.rgb(9, 9, 9)
        val seam = maxOf(3f, card.height() * 0.010f)
        canvas.drawRect(card.left, hingeY - seam * 0.5f, card.right, hingeY + seam * 0.5f, paint)
    }

    private fun drawFlip(canvas: Canvas, card: RectF, old: Char, next: Char) {
        val hingeY = card.centerY()
        val top = topHalf.apply { set(card.left, card.top, card.right, hingeY) }
        val bottom = bottomHalf.apply { set(card.left, hingeY, card.right, card.bottom) }
        if (progress < 0.5f) {
            drawHalf(canvas, card, next, top)
            drawHalf(canvas, card, old, bottom)
            drawHalf(canvas, card, old, top, (1f - progress * 2f).coerceAtLeast(0.02f))
        } else {
            drawHalf(canvas, card, next, top)
            drawHalf(canvas, card, old, bottom)
            drawHalf(canvas, card, next, bottom, ((progress - 0.5f) * 2f).coerceAtLeast(0.02f))
        }
    }

    private fun drawHalf(canvas: Canvas, card: RectF, digit: Char, clip: RectF, fold: Float = 1f) {
        canvas.save()
        canvas.clipRect(clip)
        if (fold != 1f) canvas.scale(1f, fold, card.centerX(), card.centerY())
        drawGlyph(canvas, card, digit)
        canvas.restore()
    }

    private fun drawGlyph(canvas: Canvas, card: RectF, digit: Char) {
        if (legacyDigits != null) {
            legacyDigits.draw(canvas, card, digit, lowBrightness)
        } else {
            digitLayout?.draw(canvas, card, digit, digitColor)
        }
    }
}
