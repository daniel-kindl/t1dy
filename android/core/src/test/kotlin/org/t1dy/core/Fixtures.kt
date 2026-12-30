package org.t1dy.core

import java.time.Duration
import java.time.Instant

val NOW: Instant = Instant.parse("2026-01-05T09:41:00Z")
val SOURCE = SourceId("test")

fun minutes(count: Long): Duration = Duration.ofMinutes(count)

fun seconds(count: Long): Duration = Duration.ofSeconds(count)

operator fun Duration.unaryMinus(): Duration = negated()

fun mg(value: Int) = MilligramsPerDeciliter(value)

/** A sample that is [age] old at [NOW]. A negative age is ahead of the phone clock. */
fun sample(
    age: Duration,
    value: Int = 115,
    trend: Trend = Trend.FLAT,
) = SourceSample(NOW - age, mg(value), trend)

fun observation(
    age: Duration,
    value: Int = 115,
) = Observation(SOURCE, NOW - age, mg(value), Trend.FLAT)

/** The phone clocks at [wall], [sinceBoot] after a boot. */
fun clockAt(
    wall: Instant,
    sinceBoot: Duration = Duration.ofHours(5),
    bootCount: Int = 1,
) = ClockReading(wall, sinceBoot, bootCount)
