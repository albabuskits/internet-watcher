package com.netscope.watcher.domain.util

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Material 3 date pickers report the picked day as UTC midnight. Compare that
 * to a device in UTC+03:00 selecting January 5: the raw millis point at
 * January 4 21:00 local, which silently drops three hours from every report.
 *
 * These helpers translate between picker millis and full local-day bounds so a
 * custom range always means "from 00:00:00.000 to 23:59:59.999 in the user's
 * calendar", DST included.
 */
object LocalDayBounds {

    fun pickerMillisToLocalRange(
        startPickerMillis: Long,
        endPickerMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): Pair<Long, Long> {
        val startDate = Instant.ofEpochMilli(minOf(startPickerMillis, endPickerMillis))
            .atZone(ZoneOffset.UTC)
            .toLocalDate()
        val endDate = Instant.ofEpochMilli(maxOf(startPickerMillis, endPickerMillis))
            .atZone(ZoneOffset.UTC)
            .toLocalDate()

        val start = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = endDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
        return start to end
    }

    /** Inverse of the start side: a local instant back to the picker's UTC day. */
    fun localMillisToPickerMillis(
        localMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long = Instant.ofEpochMilli(localMillis)
        .atZone(zone)
        .toLocalDate()
        .atStartOfDay(ZoneOffset.UTC)
        .toInstant()
        .toEpochMilli()
}
