package com.netscope.watcher.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class FiltersAndValidationTest {

    @Test
    fun `yesterday and previous month windows do not overlap today or this month`() {
        val now = 1_764_590_400_000L // Dec 1, 2026 UTC
        val (todayStart, todayEnd) = TimeRangeFilter.Today.resolveRange(now, ZoneOffset.UTC)
        val (yStart, yEnd) = TimeRangeFilter.Yesterday.resolveRange(now, ZoneOffset.UTC)
        assertTrue(yEnd < todayStart)
        assertTrue(yStart < yEnd)
        assertTrue(todayStart <= todayEnd)

        val (monthStart, _) = TimeRangeFilter.ThisMonth.resolveRange(now, ZoneOffset.UTC)
        val (prevStart, prevEnd) = TimeRangeFilter.PreviousMonth.resolveRange(now, ZoneOffset.UTC)
        assertTrue(prevEnd < monthStart)
        assertTrue(prevStart < prevEnd)
    }

    @Test
    fun `custom range normalizes inverted start and end arguments`() {
        val (start, end) = TimeRangeFilter.Custom(5_000L, 1_000L).resolveRange(10_000L, ZoneOffset.UTC)
        assertEquals(1_000L, start)
        assertEquals(5_000L, end)
    }

    @Test
    fun `network filter keys uniquely identify networks and SIM slots`() {
        val net1 = NetworkFilter.SingleNetwork(1L, "FFRA2")
        val net2 = NetworkFilter.SingleNetwork(2L, "DUN#2")
        val sim1 = NetworkFilter.SimSlot(0)
        val sim2 = NetworkFilter.SimSlot(1)

        assertNotEquals(net1.persistenceKey, net2.persistenceKey)
        assertNotEquals(sim1.persistenceKey, sim2.persistenceKey)
        assertNotEquals(NetworkFilter.AllWifi.persistenceKey, NetworkFilter.AllMobile.persistenceKey)
        assertEquals("SIM 1", sim1.displayLabel)
        assertEquals("SIM 2", sim2.displayLabel)
    }
}
