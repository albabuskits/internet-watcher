package com.netscope.watcher.domain.util

import com.netscope.watcher.domain.model.BucketGranularity
import com.netscope.watcher.domain.model.TimeRangeFilter
import com.netscope.watcher.domain.model.TimeSeriesUsagePoint
import java.time.DayOfWeek
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** A raw traffic sample: a delta attributed to the instant it was recorded. */
data class TimestampedBytes(
    val timestamp: Long,
    val receivedBytes: Long,
    val transmittedBytes: Long
)

/**
 * Converts raw traffic samples into zero-filled chart buckets.
 *
 * Every bucket inside the requested window is emitted, even when no traffic was
 * recorded, so charts never lie by compressing silent days away. Bucketing uses
 * calendar boundaries in the device time zone (and is therefore DST-safe) while
 * [BucketGranularity.FIVE_MINUTES] keeps the UTC grid used by the live monitor.
 */
object UsageBucketing {

    private const val MINUTE_MS = 60_000L
    private const val FIVE_MINUTES_MS = 5L * MINUTE_MS
    private const val HOUR_MS = 60L * MINUTE_MS
    private const val DAY_MS = 86_400_000L

    /** Above this count a granularity is silently coarsened to stay readable. */
    private const val MAX_BARS = 600

    private val fiveMinuteFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val hourFormatter = DateTimeFormatter.ofPattern("HH", Locale.US)
    private val dayFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val dayWithYearFormatter = DateTimeFormatter.ofPattern("MMM d, yy", Locale.US)
    private val monthFormatter = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US)

    /**
     * Picks the concrete bucket width for a range. Last Hour always stays on the
     * 5-minute live-monitor grid; explicit user choices are respected.
     */
    fun resolveGranularity(
        range: TimeRangeFilter,
        requested: BucketGranularity,
        nowMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault()
    ): BucketGranularity {
        if (range is TimeRangeFilter.LastHour) return BucketGranularity.FIVE_MINUTES
        if (requested != BucketGranularity.AUTO) return requested
        val (start, end) = range.resolveRange(nowMillis, zone)
        return autoGranularity(start, end)
    }

    fun autoGranularity(startMillis: Long, endMillis: Long): BucketGranularity {
        val span = (maxOf(startMillis, endMillis) - minOf(startMillis, endMillis)).coerceAtLeast(0L)
        return when {
            span <= 2L * DAY_MS -> BucketGranularity.HOUR
            span <= 31L * DAY_MS -> BucketGranularity.DAY
            span <= 120L * DAY_MS -> BucketGranularity.WEEK
            else -> BucketGranularity.MONTH
        }
    }

    fun bucket(
        samples: List<TimestampedBytes>,
        startMillis: Long,
        endMillis: Long,
        granularity: BucketGranularity,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<TimeSeriesUsagePoint> {
        val start = minOf(startMillis, endMillis)
        val end = maxOf(startMillis, endMillis)
        if (end < start) return emptyList()

        val requested = if (granularity == BucketGranularity.AUTO) {
            autoGranularity(start, end)
        } else {
            granularity
        }
        val effective = coarsenForLimit(requested, start, end, zone)

        val sums = HashMap<Long, LongArray>()
        samples.forEach { sample ->
            if (sample.timestamp in start..end) {
                val key = bucketKey(sample.timestamp, effective, zone)
                val acc = sums.getOrPut(key) { LongArray(2) }
                acc[0] += sample.receivedBytes
                acc[1] += sample.transmittedBytes
            }
        }

        return generateBuckets(effective, start, end, zone).map { bucket ->
            val acc = sums[bucket.epochMillis]
            TimeSeriesUsagePoint(
                bucketEpochMillis = bucket.epochMillis,
                label = bucket.label,
                receivedBytes = acc?.get(0) ?: 0L,
                transmittedBytes = acc?.get(1) ?: 0L
            )
        }
    }

    private data class Bucket(val epochMillis: Long, val label: String)

    private fun coarsenForLimit(
        granularity: BucketGranularity,
        startMillis: Long,
        endMillis: Long,
        zone: ZoneId
    ): BucketGranularity {
        var current = granularity
        while (estimateCount(current, startMillis, endMillis, zone) > MAX_BARS) {
            current = when (current) {
                BucketGranularity.FIVE_MINUTES -> BucketGranularity.HOUR
                BucketGranularity.HOUR -> BucketGranularity.DAY
                BucketGranularity.DAY -> BucketGranularity.WEEK
                BucketGranularity.WEEK, BucketGranularity.MONTH -> return BucketGranularity.MONTH
                BucketGranularity.AUTO -> return autoGranularity(startMillis, endMillis)
            }
        }
        return current
    }

    private fun estimateCount(
        granularity: BucketGranularity,
        startMillis: Long,
        endMillis: Long,
        zone: ZoneId
    ): Long {
        val startDate = Instant.ofEpochMilli(startMillis).atZone(zone).toLocalDate()
        val endDate = Instant.ofEpochMilli(endMillis).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(startDate, endDate) + 1L
        return when (granularity) {
            BucketGranularity.FIVE_MINUTES -> (endMillis - startMillis) / FIVE_MINUTES_MS + 1L
            BucketGranularity.HOUR -> (endMillis - startMillis) / HOUR_MS + 2L
            BucketGranularity.DAY -> days
            BucketGranularity.WEEK -> days / 7L + 2L
            BucketGranularity.MONTH ->
                ChronoUnit.MONTHS.between(YearMonth.from(startDate), YearMonth.from(endDate)) + 1L
            BucketGranularity.AUTO -> days
        }
    }

    private fun bucketKey(timestamp: Long, granularity: BucketGranularity, zone: ZoneId): Long {
        val zoned = Instant.ofEpochMilli(timestamp).atZone(zone)
        return when (granularity) {
            BucketGranularity.FIVE_MINUTES -> (timestamp / FIVE_MINUTES_MS) * FIVE_MINUTES_MS
            BucketGranularity.HOUR ->
                zoned.withMinute(0).withSecond(0).withNano(0).toInstant().toEpochMilli()
            BucketGranularity.DAY ->
                zoned.toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
            BucketGranularity.WEEK -> zoned.toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .atStartOfDay(zone)
                .toInstant()
                .toEpochMilli()
            BucketGranularity.MONTH ->
                YearMonth.from(zoned).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
            BucketGranularity.AUTO -> timestamp
        }
    }

    private fun generateBuckets(
        granularity: BucketGranularity,
        startMillis: Long,
        endMillis: Long,
        zone: ZoneId
    ): List<Bucket> {
        val startZoned = Instant.ofEpochMilli(startMillis).atZone(zone)
        val endZoned = Instant.ofEpochMilli(endMillis).atZone(zone)
        return when (granularity) {
            BucketGranularity.FIVE_MINUTES -> {
                val first = (startMillis / FIVE_MINUTES_MS) * FIVE_MINUTES_MS
                buildList {
                    var cursor = first
                    while (cursor <= endMillis) {
                        add(Bucket(cursor, Instant.ofEpochMilli(cursor).atZone(zone).format(fiveMinuteFormatter)))
                        cursor += FIVE_MINUTES_MS
                    }
                }
            }

            BucketGranularity.HOUR -> {
                var cursor = startZoned.withMinute(0).withSecond(0).withNano(0)
                buildList {
                    while (!cursor.isAfter(endZoned)) {
                        add(Bucket(cursor.toInstant().toEpochMilli(), cursor.format(hourFormatter)))
                        cursor = cursor.plusHours(1)
                    }
                }
            }

            BucketGranularity.DAY -> {
                val formatter = if (
                    ChronoUnit.DAYS.between(startZoned.toLocalDate(), endZoned.toLocalDate()) > 365
                ) {
                    dayWithYearFormatter
                } else {
                    dayFormatter
                }
                var day = startZoned.toLocalDate()
                val lastDay = endZoned.toLocalDate()
                buildList {
                    while (!day.isAfter(lastDay)) {
                        add(Bucket(day.atStartOfDay(zone).toInstant().toEpochMilli(), day.format(formatter)))
                        day = day.plusDays(1)
                    }
                }
            }

            BucketGranularity.WEEK -> {
                val formatter = if (
                    ChronoUnit.DAYS.between(startZoned.toLocalDate(), endZoned.toLocalDate()) > 365
                ) {
                    dayWithYearFormatter
                } else {
                    dayFormatter
                }
                val lastDay = endZoned.toLocalDate()
                var week = startZoned.toLocalDate()
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                buildList {
                    while (!week.isAfter(lastDay)) {
                        add(Bucket(week.atStartOfDay(zone).toInstant().toEpochMilli(), week.format(formatter)))
                        week = week.plusWeeks(1)
                    }
                }
            }

            BucketGranularity.MONTH -> {
                var month = YearMonth.from(startZoned)
                val lastMonth = YearMonth.from(endZoned)
                buildList {
                    while (!month.isAfter(lastMonth)) {
                        add(
                            Bucket(
                                month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli(),
                                month.format(monthFormatter)
                            )
                        )
                        month = month.plusMonths(1)
                    }
                }
            }

            BucketGranularity.AUTO -> emptyList()
        }
    }
}
