package org.t1dy.app.ui

import android.content.Context
import android.text.format.DateFormat
import org.t1dy.app.R
import org.t1dy.core.GlucoseBand
import org.t1dy.core.GlucoseUnit
import org.t1dy.core.MilligramsPerDeciliter
import org.t1dy.core.Observation
import org.t1dy.core.Trend
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import java.util.Locale

private const val MINUTES_SHOWN_UP_TO = 120L
private const val HOURS_SHOWN_UP_TO = 48L

/** Text of values, times and durations, in the language and formats of the phone. */
class Format(
    private val context: Context,
    private val unit: GlucoseUnit,
) {
    private val locale: Locale = context.resources.configuration.locales[0]
    private val zone: ZoneId = ZoneId.systemDefault()

    val unitName: String =
        context.getString(
            when (unit) {
                GlucoseUnit.MMOL_PER_LITER -> R.string.mmol_per_liter
                GlucoseUnit.MG_PER_DECILITER -> R.string.mg_per_deciliter
            },
        )

    fun value(glucose: MilligramsPerDeciliter): String {
        val converted = unit.convert(glucose)
        return String.format(locale, "%.${converted.scale()}f", converted)
    }

    fun time(instant: Instant): String = DateFormat.getTimeFormat(context).format(Date.from(instant))

    /** A full hour on the chart: "9:00", or "9 AM" on a phone with a 12-hour clock. */
    fun hour(instant: Instant): String {
        val pattern = if (DateFormat.is24HourFormat(context)) "H:mm" else "h a"
        return DateTimeFormatter.ofPattern(pattern, locale).format(instant.atZone(zone))
    }

    fun last(
        observation: Observation,
        now: Instant,
    ): String {
        val date = LocalDate.ofInstant(observation.sampleTime, zone)
        val value = value(observation.glucose)
        val time = time(observation.sampleTime)
        if (date == LocalDate.ofInstant(now, zone)) return context.getString(R.string.last_was, value, unitName, time)
        val day = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date)
        return context.getString(R.string.last_was_on, value, unitName, day, time)
    }

    fun span(duration: Duration): String {
        val (plural, count) =
            when {
                duration.toMinutes() < MINUTES_SHOWN_UP_TO -> R.plurals.for_minutes to duration.toMinutes()
                duration.toHours() < HOURS_SHOWN_UP_TO -> R.plurals.for_hours to duration.toHours()
                else -> R.plurals.for_days to duration.toDays()
            }
        return context.resources.getQuantityString(plural, count.toInt(), count.toInt())
    }

    /** What the screen reader says for the value and its arrow: the band has no word on the screen. */
    fun spoken(observation: Observation): String =
        context.getString(
            R.string.spoken_reading,
            value(observation.glucose),
            unitName,
            context.getString(GlucoseBand.of(observation.glucose).spoken()),
            context.getString(observation.trend.spoken()),
        )

    fun spokenChart(history: List<Observation>): String {
        if (history.isEmpty()) return context.getString(R.string.spoken_chart_empty)
        val values = history.map { it.glucose.value }
        return context.resources.getQuantityString(
            R.plurals.spoken_chart,
            history.size,
            value(MilligramsPerDeciliter(values.min())),
            value(MilligramsPerDeciliter(values.max())),
            unitName,
            history.size,
            history.count { GlucoseBand.of(it.glucose) == GlucoseBand.IN_RANGE },
        )
    }

    private fun GlucoseBand.spoken() =
        when (this) {
            GlucoseBand.URGENT_LOW -> R.string.spoken_urgent_low
            GlucoseBand.LOW -> R.string.spoken_low
            GlucoseBand.IN_RANGE -> R.string.spoken_in_range
            GlucoseBand.HIGH -> R.string.spoken_high
            GlucoseBand.VERY_HIGH -> R.string.spoken_very_high
        }

    private fun Trend.spoken() =
        when (this) {
            Trend.DOUBLE_UP -> R.string.spoken_rising_quickly
            Trend.SINGLE_UP -> R.string.spoken_rising
            Trend.FORTY_FIVE_UP -> R.string.spoken_rising_slowly
            Trend.FLAT -> R.string.spoken_steady
            Trend.FORTY_FIVE_DOWN -> R.string.spoken_falling_slowly
            Trend.SINGLE_DOWN -> R.string.spoken_falling
            Trend.DOUBLE_DOWN -> R.string.spoken_falling_quickly
            Trend.UNKNOWN -> R.string.spoken_no_trend
        }
}
