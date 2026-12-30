package org.t1dy.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.t1dy.app.ui.MainPage
import org.t1dy.app.ui.T1DyTheme
import org.t1dy.app.ui.VALUE_TAG
import org.t1dy.core.GlucoseUnit
import org.t1dy.core.MilligramsPerDeciliter
import org.t1dy.core.NoReadingCause
import org.t1dy.core.Observation
import org.t1dy.core.Screen
import org.t1dy.core.SourceId
import org.t1dy.core.Trend
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone

private val NOW: Instant = Instant.parse("2026-01-05T09:41:00Z")

/** What the person sees and what the screen reader says (AC-030, AC-038, AC-051, AC-052). */
@RunWith(AndroidJUnit4::class)
class MainPageTest {
    @get:Rule
    val compose = createComposeRule()

    private val clicks = mutableListOf<String>()

    @Before
    fun fixTheTimeZone() {
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of("UTC")))
        Locale.setDefault(Locale.US)
    }

    private fun reading(
        minutesOld: Long,
        value: Int = 115,
        trend: Trend = Trend.FLAT,
    ) = Observation(SourceId("test"), NOW - Duration.ofMinutes(minutesOld), MilligramsPerDeciliter(value), trend)

    private fun current(
        value: Int,
        trend: Trend = Trend.FLAT,
        offline: Boolean = false,
    ) = reading(2, value, trend).let { Screen.Current(it, Duration.ofMinutes(2), offline, NOW, listOf(reading(7), it)) }

    private fun noReading(
        cause: NoReadingCause,
        last: Observation? = reading(14),
    ) = Screen.NoReading(cause, last, last?.let { Duration.ofMinutes(14) }, NOW, listOfNotNull(last))

    private fun show(
        screen: Screen,
        unit: GlucoseUnit = GlucoseUnit.MMOL_PER_LITER,
        fontScale: Float = 1f,
    ) = compose.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            T1DyTheme {
                MainPage(
                    screen,
                    unit,
                    onSettings = { clicks += "settings" },
                    onLogIn = { clicks += "log in" },
                    onClockSettings = { clicks += "clock" },
                    onCheckAgain = { clicks += "check" },
                )
            }
        }
    }

    @Test
    fun `the value, unit, trend and age are first and visible`() {
        show(current(115, Trend.FORTY_FIVE_DOWN))
        compose.onNodeWithTag(VALUE_TAG).assertIsDisplayed()
        compose.onNodeWithContentDescription("6.4 mmol/L, in range. Falling slowly.").assertIsDisplayed()
        compose.onNodeWithText("2 min ago").assertIsDisplayed()
        compose.onNodeWithContentDescription("2 minutes ago").assertIsDisplayed()
    }

    @Test
    fun `the band follows the exact value and not the rounded one`() {
        show(current(181))
        compose.onNodeWithContentDescription("10.0 mmol/L, high. Steady.").assertIsDisplayed()
    }

    @Test
    fun `a value above 250 has its own band`() {
        show(current(251))
        compose.onNodeWithContentDescription("13.9 mmol/L, very high. Steady.").assertIsDisplayed()
    }

    @Test
    fun `mg per dL shows the value as received`() {
        show(current(115), GlucoseUnit.MG_PER_DECILITER)
        compose.onNodeWithContentDescription("115 mg/dL, in range. Steady.").assertIsDisplayed()
    }

    @Test
    fun `a current reading stays when the phone is offline`() {
        show(current(115, offline = true))
        compose.onNodeWithTag(VALUE_TAG).assertIsDisplayed()
        compose.onNodeWithText("Phone is offline").assertIsDisplayed()
    }

    @Test
    fun `an old reading is never the value of the screen`() {
        show(noReading(NoReadingCause.OFFLINE))
        compose.onNodeWithTag(VALUE_TAG).assertDoesNotExist()
        compose.onNodeWithText("No reading\nfor 14 minutes").assertIsDisplayed()
        compose.onNodeWithText("Phone is offline").assertIsDisplayed()
        compose.onNodeWithText("Last was 6.4 mmol/L at 9:27", substring = true).assertIsDisplayed()
    }

    @Test
    fun `a failed login leads to the login`() {
        show(noReading(NoReadingCause.LOGIN_FAILED))
        compose.onNodeWithText("Share login failed").assertIsDisplayed()
        compose.onNodeWithText("Log in again").performClick()
        assertEquals(listOf("log in"), clicks)
    }

    @Test
    fun `a wrong clock leads to the clock settings`() {
        show(noReading(NoReadingCause.CLOCK_WRONG))
        compose.onNodeWithText("Phone clock looks wrong").assertIsDisplayed()
        compose.onNodeWithText("Open clock settings").performClick()
        assertEquals(listOf("clock"), clicks)
    }

    @Test
    fun `a busy Share is named`() {
        show(noReading(NoReadingCause.BUSY))
        compose.onNodeWithText("Share is busy").assertIsDisplayed()
    }

    @Test
    fun `a problem of Share is named`() {
        show(noReading(NoReadingCause.SOURCE_PROBLEM))
        compose.onNodeWithText("Share has a problem").assertIsDisplayed()
    }

    @Test
    fun `an unknown cause stays unknown, also without any reading`() {
        show(noReading(NoReadingCause.UNKNOWN, last = null))
        compose.onNodeWithText("No reading").assertIsDisplayed()
        compose.onNodeWithText("Reason unknown").assertIsDisplayed()
    }

    @Test
    fun `without any reading ever the person can check again`() {
        show(Screen.NeverHadReading(NOW))
        compose.onNodeWithText("No readings\nyet").assertIsDisplayed()
        compose.onNodeWithText("Check again").performClick()
        assertEquals(listOf("check"), clicks)
    }

    @Test
    fun `the first try says that readings are on the way`() {
        show(Screen.Loading(NOW, emptyList()))
        compose.onNodeWithText("Getting\nreadings").assertIsDisplayed()
        compose.onNodeWithTag(VALUE_TAG).assertDoesNotExist()
    }

    @Test
    fun `the chart has a summary in words`() {
        show(current(181))
        val summary = "Chart of the last 3 hours, from 6.4 to 10.0 mmol/L, 2 readings, 1 in range"
        compose.onNodeWithContentDescription(summary).assertIsDisplayed()
    }

    @Test
    fun `at the largest text size the value and the age are visible without scrolling`() {
        show(current(115), fontScale = 2f)
        compose.onNodeWithTag(VALUE_TAG).assertIsDisplayed()
        compose.onNodeWithText("2 min ago").assertIsDisplayed()
    }

    @Test
    fun `a change of the state is announced`() {
        show(noReading(NoReadingCause.OFFLINE))
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)).assertIsDisplayed()
        compose.onNode(hasContentDescription("Settings")).performClick()
        assertEquals(listOf("settings"), clicks)
    }
}
