package org.t1dy.prototype.background

import kotlin.test.Test
import kotlin.test.assertEquals

class AlertSummaryTest {
    private val state = AlertState(2, false, false, true, 6)

    @Test
    fun `lists the steps of the last run of each scenario`() {
        val records = listOf(
            AlertRecords.start("urgent_low", 1_000, 60_000),
            AlertRecords.step("urgent_low", 0, 1_000, 9_000, false, state),
            AlertRecords.start("urgent_low", 100_000, 60_000),
            AlertRecords.step("urgent_low", 0, 100_000, 100_500, false, state),
            AlertRecords.step("urgent_low", 2, 700_000, 702_000, true, state),
            AlertRecords.ack("urgent_low", 760_000),
        )
        assertEquals(
            """
            |scenario urgent_low, minute 60000 ms
            |  step 0: late 500 ms, escalated false, interruption filter 2, policy access false, channel bypasses DND false, full-screen intent true, alarm volume 6
            |  step 2: late 2000 ms, escalated true, interruption filter 2, policy access false, channel bypasses DND false, full-screen intent true, alarm volume 6
            |  acknowledged after 660000 ms
            |  missing steps: [1]
            |
            """.trimMargin(),
            AlertSummary.render(records),
        )
    }

    @Test
    fun `reports failures and the steps that never came`() {
        val records = listOf(
            AlertRecords.start("stale", 1_000, 60_000),
            AlertRecords.step("stale", 0, 1_201_000, 1_201_500, false, state),
            Records.failure(1_201_600, "exact_alarm_denied"),
        )
        assertEquals(
            """
            |failures: {exact_alarm_denied=1}
            |scenario stale, minute 60000 ms
            |  step 0: late 500 ms, escalated false, interruption filter 2, policy access false, channel bypasses DND false, full-screen intent true, alarm volume 6
            |  missing steps: [1, 2]
            |
            """.trimMargin(),
            AlertSummary.render(records),
        )
    }
}
