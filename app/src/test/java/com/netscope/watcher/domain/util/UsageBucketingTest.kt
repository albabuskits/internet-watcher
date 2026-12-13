package com.netscope.watcher.domain.util

import com.netscope.watcher.domain.model.BucketGranularity
import com.netscope.watcher.domain.model.TimeRangeFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class UsageBucketingTest {

    private val utc = ZoneId.of("UTC")

    private fun millis(iso: String): Long = Instant.parse(iso).toEpochMilli()

    @Test
    fun `auto granularity widens as the range grows`() {
        assertEquals(
            BucketGranularity.HOUR,
            UsageBucketing.autoGranularity(
                millis("2026-01-01T00:00:00Z"),
                millis("2026-01-02T00:00:00Z")
            )
        )
        assertEquals(
            BucketGranularity.DAY,
            UsageBucketing.autoGranularity(
                millis("2026-01-01T00:00:00Z"),
                millis("2026-01-20T00:00:00Z")
            )
        )
        assertEquals(
            BucketGranularity.WEEK,
            UsageBucketing.autoGranularity(
                millis("2026-01-01T00:00:00Z"),
                millis("2026-02-20T00:00:00Z")
            )
        )
        assertEquals(
            BucketGranularity.MONTH,
            UsageBucketing.autoGranularity(
                millis("2026-01-01T00:00:00Z"),
                millis("2026-08-01T00:00:00Z")
            )
        )
    }

    @Test
    fun `daily buckets zero-fill silent days and sum both directions`() {
        val start = millis("2026-01-05T00:00:00Z")
        val end = millis("2026-01-07T23:59:59.999Z")
        val samples = listOf(
            TimestampedBytes(millis("2026-01-05T10:00:00Z"), 100, 10),
            TimestampedBytes(millis("2026-01-07T23:59:00Z"), 300, 30),
            TimestampedBytes(millis("2026-01-09T00:00:00Z"), 999, 99)
        )

        val points = UsageBucketing.bucket(samples, start, end, BucketGranularity.DAY, utc)

        assertEquals(3, points.size)
        assertEquals(listOf(100L, 0L, 300L), points.map { it.receivedBytes })
        assertEquals(listOf(10L, 0L, 30L), points.map { it.transmittedBytes })
        assertEquals(listOf("Jan 5", "Jan 6", "Jan 7"), points.map { it.label })
    }

    @Test
    fun `weekly buckets align to Monday and split mid-week ranges`() {
        val start = millis("2026-01-07T00:00:00Z")
        val end = millis("2026-01-13T23:59:59.999Z")
        val samples = listOf(
            TimestampedBytes(millis("2026-01-07T12:00:00Z"), 1, 0),
            TimestampedBytes(millis("2026-01-12T01:00:00Z"), 2, 0)
        )

        val points = UsageBucketing.bucket(samples, start, end, BucketGranularity.WEEK, utc)

        assertEquals(2, points.size)
        assertEquals("Jan 5", points[0].label)
        assertEquals("Jan 12", points[1].label)
        assertEquals(1L, points[0].receivedBytes)
        assertEquals(2L, points[1].receivedBytes)
        assertEquals(millis("2026-01-05T00:00:00Z"), points[0].bucketEpochMillis)
    }

    @Test
    fun `monthly buckets include empty months`() {
        val start = millis("2025-12-20T00:00:00Z")
        val end = millis("2026-02-10T23:59:59.999Z")
        val samples = listOf(
            TimestampedBytes(millis("2026-01-15T00:00:00Z"), 50, 5)
        )

        val points = UsageBucketing.bucket(samples, start, end, BucketGranularity.MONTH, utc)

        assertEquals(3, points.size)
        assertEquals(listOf("Dec 2025", "Jan 2026", "Feb 2026"), points.map { it.label })
        assertEquals(listOf(0L, 50L, 0L), points.map { it.receivedBytes })
    }

    @Test
    fun `daily buckets stay contiguous across a DST switch`() {
        val zone = ZoneId.of("Europe/Berlin")
        val start = millis("2026-03-28T00:00:00Z")
        val end = millis("2026-03-31T20:00:00Z")

        val points = UsageBucketing.bucket(emptyList(), start, end, BucketGranularity.DAY, zone)

        assertEquals(4, points.size)
        assertEquals(
            listOf("Mar 28", "Mar 29", "Mar 30", "Mar 31"),
            points.map { it.label }
        )
    }

    @Test
    fun `last hour stays on the five minute grid regardless of requested granularity`() {
        val now = millis("2026-03-01T12:00:00Z")
        val range = TimeRangeFilter.LastHour

        assertEquals(
            BucketGranularity.FIVE_MINUTES,
            UsageBucketing.resolveGranularity(range, BucketGranularity.MONTH, now, utc)
        )

        val (start, end) = range.resolveRange(now, utc)
        val points = UsageBucketing.bucket(
            emptyList(),
            start,
            end,
            BucketGranularity.FIVE_MINUTES,
            utc
        )
        assertTrue(points.size in 12..13)
    }

    @Test
    fun `explicit daily buckets over six years are coarsened to stay readable`() {
        val points = UsageBucketing.bucket(
            emptyList(),
            millis("2020-01-01T00:00:00Z"),
            millis("2026-01-01T00:00:00Z"),
            BucketGranularity.DAY,
            utc
        )

        assertTrue(points.isNotEmpty())
        assertTrue(points.size <= 600)
    }

    @Test
    fun `inverted range arguments are normalized`() {
        val points = UsageBucketing.bucket(
            emptyList(),
            millis("2026-02-10T00:00:00Z"),
            millis("2026-02-08T00:00:00Z"),
            BucketGranularity.DAY,
            utc
        )

        assertEquals(3, points.size)
        assertEquals("Feb 8", points.first().label)
        assertEquals("Feb 10", points.last().label)
    }
}
