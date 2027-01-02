package org.t1dy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import org.t1dy.app.R
import org.t1dy.core.GlucoseBand
import org.t1dy.core.GlucoseUnit
import org.t1dy.core.NoReadingCause
import org.t1dy.core.Observation
import org.t1dy.core.Screen
import org.t1dy.core.Trend
import java.time.temporal.ChronoUnit

const val VALUE_TAG = "value"
private const val LARGE_FONT_SCALE = 1.3f
private val LOW_WINDOW = 600.dp
private val DESIGN_WIDTH = 360.dp
private val SCROLLING_CHART_HEIGHT = 280.dp

private class PageAction(
    val text: Int,
    val run: () -> Unit,
)

@Composable
fun MainPage(
    screen: Screen,
    unit: GlucoseUnit,
    onSettings: () -> Unit,
    onLogIn: () -> Unit,
    onClockSettings: () -> Unit,
    onCheckAgain: () -> Unit,
) {
    val large = LocalDensity.current.fontScale > LARGE_FONT_SCALE
    val action =
        when {
            screen is Screen.NeverHadReading -> PageAction(R.string.check_again, onCheckAgain)
            screen !is Screen.NoReading -> null
            screen.cause == NoReadingCause.LOGIN_FAILED -> PageAction(R.string.log_in_again, onLogIn)
            screen.cause == NoReadingCause.CLOCK_WRONG -> PageAction(R.string.open_clock_settings, onClockSettings)
            else -> null
        }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(LocalPalette.current.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        // The chart gets the height that is left. When little is left, the page scrolls instead.
        val scrolls = large || maxHeight < LOW_WINDOW
        val scale = (maxWidth / DESIGN_WIDTH).coerceAtMost(1f)
        Column(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier.fillMaxSize()) {
            PageIcon(
                Icons.settings,
                stringResource(R.string.settings),
                onSettings,
                Modifier.align(Alignment.End).padding(end = 12.dp),
            )
            Column(Modifier.fillMaxWidth().heightIn(min = 232.dp).padding(EDGE, 4.dp, EDGE, 20.dp)) {
                Status(screen, unit, large, scale)
            }
            val chartHeight = if (scrolls) Modifier.height(SCROLLING_CHART_HEIGHT) else Modifier.weight(1f)
            Chart(
                history = screen.history,
                now = screen.asOf.truncatedTo(ChronoUnit.MINUTES),
                current = screen is Screen.Current,
                unit = unit,
                large = large,
                modifier = Modifier.fillMaxWidth().then(chartHeight),
            )
            if (action != null) {
                ActionButton(stringResource(action.text), action.run, Modifier.padding(EDGE, 24.dp, EDGE, 0.dp))
            }
            Spacer(Modifier.height(36.dp))
        }
    }
}

@Composable
private fun Status(
    screen: Screen,
    unit: GlucoseUnit,
    large: Boolean,
    scale: Float,
) {
    val format = Format(LocalContext.current, unit)
    when (screen) {
        is Screen.Current -> {
            Value(screen.reading, format, large, scale)
            Age(screen.age.toMinutes().toInt())
            if (screen.offline) Note(Icons.offline, stringResource(R.string.offline))
        }

        is Screen.Loading -> {
            Headline(stringResource(R.string.getting), stringResource(R.string.readings))
            Cause(stringResource(R.string.dexcom_share)) { Waiting() }
            Last(screen.history.lastOrNull()?.let { format.last(it, screen.asOf) })
        }

        is Screen.NoReading -> {
            Headline(stringResource(R.string.no_reading), screen.age?.let(format::span))
            val (icon, text) = screen.cause.shown()
            Cause(stringResource(text)) { CauseIcon(icon) }
            Last(screen.last?.let { format.last(it, screen.asOf) })
        }

        is Screen.NeverHadReading -> {
            Headline(stringResource(R.string.no_readings), stringResource(R.string.yet))
            Cause(stringResource(R.string.connected)) { CauseIcon(Icons.check) }
        }
    }
}

private fun NoReadingCause.shown(): Pair<ImageVector, Int> =
    when (this) {
        NoReadingCause.OFFLINE -> Icons.offline to R.string.offline
        NoReadingCause.LOGIN_FAILED -> Icons.key to R.string.login_failed
        NoReadingCause.BUSY -> Icons.clock to R.string.busy
        NoReadingCause.SOURCE_PROBLEM -> Icons.warning to R.string.share_problem
        NoReadingCause.CLOCK_WRONG -> Icons.clock to R.string.clock_wrong
        NoReadingCause.UNKNOWN -> Icons.unknown to R.string.unknown
    }

@Composable
private fun Value(
    reading: Observation,
    format: Format,
    large: Boolean,
    scale: Float,
) {
    val palette = LocalPalette.current
    val color = palette.of(GlucoseBand.of(reading.glucose))
    val spoken = format.spoken(reading)
    Column(
        Modifier.testTag(VALUE_TAG).clearAndSetSemantics {
            contentDescription = spoken
            heading()
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp * scale)) {
            Text(
                tightened(format.value(reading.glucose)),
                Modifier.offset(x = (-7).dp * scale),
                style = valueStyle(scale),
                color = color,
                softWrap = false,
                maxLines = 1,
            )
            Column(
                Modifier.height(120.dp * scale).padding(top = 14.dp * scale, bottom = 12.dp * scale),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                TrendArrow(reading.trend, color, Modifier.size(46.dp * scale))
                if (!large) Text(format.unitName, style = Type.body, color = palette.muted, softWrap = false)
            }
        }
        if (large) Text(format.unitName, style = Type.body, color = palette.muted)
    }
}

/** The value is already very large, so its size does not follow the text size of the phone. */
@Composable
private fun valueStyle(scale: Float): TextStyle =
    with(LocalDensity.current) {
        TextStyle(
            fontFamily = GeistMono,
            fontWeight = FontWeight.Medium,
            fontSize = (128.dp * scale).toSp(),
            lineHeight = (120.dp * scale).toSp(),
            letterSpacing = (-0.07).em,
        )
    }

/**
 * The font gives the decimal separator the width of a digit. This takes most of it away. Android puts half of the
 * letter spacing on each side of a character, so only the separator gets it and the digits stay apart.
 */
private fun tightened(value: String): AnnotatedString =
    buildAnnotatedString {
        value.forEach { character ->
            if (character.isDigit()) {
                append(character)
            } else {
                withStyle(SpanStyle(letterSpacing = (-0.33).em)) { append(character) }
            }
        }
    }

@Composable
private fun TrendArrow(
    trend: Trend,
    color: Color,
    modifier: Modifier,
) {
    val degrees =
        when (trend) {
            Trend.DOUBLE_UP, Trend.SINGLE_UP -> -90f
            Trend.FORTY_FIVE_UP -> -45f
            Trend.FLAT -> 0f
            Trend.FORTY_FIVE_DOWN -> 45f
            Trend.SINGLE_DOWN, Trend.DOUBLE_DOWN -> 90f
            Trend.UNKNOWN -> return Spacer(modifier)
        }
    val double = trend == Trend.DOUBLE_UP || trend == Trend.DOUBLE_DOWN
    Icon(if (double) Icons.doubleArrow else Icons.arrow, contentDescription = null, modifier.rotate(degrees), tint = color)
}

@Composable
private fun Age(minutes: Int) {
    val spoken = pluralStringResource(R.plurals.spoken_minutes_ago, minutes, minutes)
    Text(
        stringResource(R.string.minutes_ago, minutes),
        Modifier.padding(top = 8.dp).semantics { contentDescription = spoken },
        style = Type.status,
        color = LocalPalette.current.foreground,
    )
}

@Composable
private fun Headline(
    first: String,
    second: String?,
) {
    Text(
        listOfNotNull(first, second).joinToString("\n"),
        Modifier.padding(top = 12.dp, bottom = 8.dp).semantics {
            heading()
            liveRegion = LiveRegionMode.Polite
        },
        style = Type.headline,
        color = LocalPalette.current.foreground,
    )
}

@Composable
private fun Cause(
    text: String,
    icon: @Composable () -> Unit,
) {
    Row(
        Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Text(text, style = Type.status, color = LocalPalette.current.foreground)
    }
}

@Composable
private fun CauseIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, Modifier.size(24.dp), tint = LocalPalette.current.foreground)
}

@Composable
private fun Last(text: String?) {
    if (text != null) Text(text, Modifier.padding(top = 4.dp), style = Type.body, color = LocalPalette.current.muted)
}

@Composable
private fun Note(
    icon: ImageVector,
    text: String,
) {
    val muted = LocalPalette.current.muted
    Row(
        Modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = muted)
        Text(text, style = Type.body, color = muted)
    }
}
