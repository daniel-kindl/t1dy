package org.t1dy.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.t1dy.app.R
import org.t1dy.core.GlucoseBand
import org.t1dy.core.GlucoseUnit
import org.t1dy.core.MilligramsPerDeciliter
import org.t1dy.core.Observation
import org.t1dy.core.ScreenRules

/** Readings come every 5 minutes. A longer pause than this is a gap. */
private val GAP: Duration = Duration.ofSeconds(450)
private val TARGET_LOW = MilligramsPerDeciliter(70)
private val TARGET_HIGH = MilligramsPerDeciliter(180)

// The value scale in mg/dL: it always has the target band, and grows for higher and lower readings.
private const val SCALE_TOP = 209f
private const val SCALE_BOTTOM = 43f
private const val SCALE_MARGIN = 20f
private const val SCALE_MARGIN_BELOW = 6f

private const val FADE_END = 0.35f

fun Palette.of(band: GlucoseBand): Color =
    when (band) {
        GlucoseBand.URGENT_LOW, GlucoseBand.LOW -> low
        GlucoseBand.IN_RANGE -> inRange
        GlucoseBand.HIGH, GlucoseBand.VERY_HIGH -> high
    }

/** The periods without readings between [start] and [end]. [current] says that the last reading reaches [end]. */
fun gaps(history: List<Observation>, start: Instant, end: Instant, current: Boolean): List<Pair<Instant, Instant>> {
    val times = history.map { it.sampleTime }
    val edges = listOf(start) + times + if (current) emptyList() else listOf(end)
    return edges.zipWithNext().filterIndexed { index, (from, to) ->
        val reachesNow = !current && index == edges.size - 2
        reachesNow || Duration.between(from, to) > GAP
    }
}

/** The last 3 hours: one dot for each reading and stripes where readings are missing. */
@Composable
fun Chart(
    history: List<Observation>,
    now: Instant,
    current: Boolean,
    unit: GlucoseUnit,
    large: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = LocalPalette.current
    val format = Format(LocalContext.current, unit)
    val measurer = rememberTextMeasurer()
    val description = format.spokenChart(history)
    val nowText = stringResource(R.string.now)
    Canvas(modifier.semantics { contentDescription = description }) {
        val labels = Labels(measurer, palette, large, nowText)
        ChartDrawing(this, history, now, current, palette, labels, format).draw()
    }
}

private class Labels(
    private val measurer: TextMeasurer,
    private val palette: Palette,
    val large: Boolean,
    nowText: String,
) {
    val now = layout(nowText, Type.now, palette.foreground)

    fun tick(text: String) = layout(text, Type.axis, palette.muted)

    private fun layout(text: String, style: TextStyle, color: Color): TextLayoutResult =
        measurer.measure(text, style.copy(color = color), softWrap = false, maxLines = 1)
}

private class ChartDrawing(
    private val scope: DrawScope,
    private val history: List<Observation>,
    private val now: Instant,
    private val current: Boolean,
    private val palette: Palette,
    private val labels: Labels,
    private val format: Format,
) {
    private val edge = with(scope) { 24.dp.toPx() }
    private val start = now - ScreenRules.HISTORY
    private val nowLabel = labels.now
    private val plotHeight = scope.size.height - nowLabel.size.height - with(scope) { 12.dp.toPx() }
    private val nowX = scope.size.width - with(scope) { 68.dp.toPx() }.coerceAtLeast(nowLabel.size.width / 2f + edge)
    private val top = maxOf(SCALE_TOP, (history.maxOfOrNull { it.glucose.value } ?: 0) + SCALE_MARGIN)
    private val bottom = minOf(SCALE_BOTTOM, (history.minOfOrNull { it.glucose.value } ?: Int.MAX_VALUE) - SCALE_MARGIN_BELOW)
    private val bandTop = y(TARGET_HIGH)
    private val bandBottom = y(TARGET_LOW)

    private fun x(time: Instant): Float {
        val fraction = Duration.between(start, time).toMillis().toFloat() / ScreenRules.HISTORY.toMillis()
        return nowX * fraction.coerceIn(0f, 1f)
    }

    private fun y(glucose: MilligramsPerDeciliter) = (top - glucose.value) / (top - bottom) * plotHeight

    fun draw() =
        with(scope) {
            drawRect(
                Brush.horizontalGradient(0f to palette.band.copy(alpha = 0f), FADE_END to palette.band, endX = nowX),
                Offset(0f, bandTop),
                Size(nowX, bandBottom - bandTop),
            )
            gaps(history, start, now, current).forEach { (from, to) -> stripes(from, to) }
            drawLine(palette.muted, Offset(nowX, bandTop), Offset(nowX, bandBottom), 1.5.dp.toPx())
            dots()
            texts()
        }

    private fun stripes(from: Instant, to: Instant) =
        with(scope) {
            val space = 4.dp.toPx()
            val left = if (from == start) 0f else x(from) + space
            val right = if (to == now) nowX else x(to) - space
            if (right <= left) return@with
            clipRect(left, bandTop, right, bandBottom) {
                drawRect(palette.background)
                val height = bandBottom - bandTop
                val step = 14.dp.toPx()
                var line = left - (left % step) - height
                while (line < right) {
                    drawLine(palette.stripe, Offset(line, bandBottom), Offset(line + height, bandTop), 2.5.dp.toPx())
                    line += step
                }
            }
        }

    private fun dots() =
        with(scope) {
            history.forEachIndexed { index, reading ->
                val center = Offset(x(reading.sampleTime), y(reading.glucose))
                val color = if (current) palette.of(GlucoseBand.of(reading.glucose)) else palette.muted
                if (current && index == history.lastIndex) {
                    drawCircle(palette.background, 11.dp.toPx(), center)
                    drawCircle(color, 9.dp.toPx(), center)
                } else {
                    drawCircle(color, 3.dp.toPx(), center)
                }
            }
        }

    private fun texts() =
        with(scope) {
            val high = labels.tick(format.value(TARGET_HIGH))
            val low = labels.tick(format.value(TARGET_LOW))
            val textY = size.height - nowLabel.size.height
            if (labels.large) {
                // Large labels do not fit beside the line, so they are above and below the band.
                val space = 4.dp.toPx()
                drawText(high, topLeft = Offset(edge, bandTop - high.size.height - space))
                drawText(low, topLeft = Offset(edge, bandBottom + space))
            } else {
                val right = size.width - edge
                drawText(high, topLeft = Offset(right - high.size.width, bandTop - high.size.height / 2f))
                drawText(low, topLeft = Offset(right - low.size.width, bandBottom - low.size.height / 2f))
            }
            val nowLeft = nowX - nowLabel.size.width / 2f
            drawText(nowLabel, topLeft = Offset(nowLeft, textY))
            if (!labels.large) hours(nowLeft, textY)
        }

    private fun hours(limit: Float, textY: Float) =
        with(scope) {
            var hour = now.atZone(ZoneId.systemDefault()).truncatedTo(ChronoUnit.HOURS)
            while (hour.toInstant() > start) {
                val label = labels.tick(format.hour(hour.toInstant()))
                val left = x(hour.toInstant()) - label.size.width / 2f
                val fits = left >= edge / 2 && left + label.size.width + edge / 2 <= limit
                if (fits) drawText(label, topLeft = Offset(left, textY))
                hour = hour.minusHours(1)
            }
        }
}
