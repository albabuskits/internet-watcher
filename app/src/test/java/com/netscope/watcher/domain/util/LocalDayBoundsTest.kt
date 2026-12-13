package com.netscope.watcher.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class LocalDayBoundsTest {

    @Test
    fun `picked UTC days expand to full local days in a positive offset zone`() {
        val zone = ZoneId.of("Europe/Athens")
        val pickerStart = Instant.parse("2026-01-05T00:00:00Z").toEpochMilli()
        val pickerEnd = Instant.parse("2026-01-07T00:00:00Z").toEpochMilli()

        val (start, end) = LocalDayBounds.pickerMillisToLocalRange(pickerStart, pickerEnd, zone)

        val startLocal = Instant.ofEpochMilli(start).atZone(zone)
        val endLocal = Instant.ofEpochMilli(end).atZone(zone)
        assertEquals(
            LocalDateTime.of(2026, 1, 5, 0, 0, 0),
            startLocal.toLocalDateTime()
        )
        assertEquals(
            LocalDateTime.of(2026, 1, 7, 23, 59, 59, 999_000_000),
            endLocal.toLocalDateTime()
        )
    }

    @Test
    fun `local day starts round-trip through the picker grid`() {
        val zone = ZoneId.of("Asia/Tokyo")
        // June 2 2026 00:00 JST is June 1 15:00 UTC.
        val localStart = Instant.parse("2026-06-01T15:00:00Z").toEpochMilli()

        val picker = LocalDayBounds.localMillisToPickerMillis(localStart, zone)

        assertEquals(Instant.parse("2026-06-02T00:00:00Z").toEpochMilli(), picker)
    }

    @Test
    fun `reversed picker input yields ordered local bounds`() {
        val a = Instant.parse("2026-05-10T00:00:00Z").toEpochMilli()
        val b = Instant.parse("2026-05-01T00:00:00Z").toEpochMilli()

        val (start, end) = LocalDayBounds.pickerMillisToLocalRange(a, b, ZoneOffset.UTC)

        assertEquals(Instant.parse("2026-05-01T00:00:00Z").toEpochMilli(), start)
        assertTrue(end > start)
    }
}
