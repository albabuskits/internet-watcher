package com.netscope.watcher.data.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryPayloadBuilderTest {

    @Test
    fun `buildPing normalizes and bounds approved metadata fields only`() {
        val ping = TelemetryPayloadBuilder.buildPing(
            installId = " 12345678-1234-1234-1234-1234567890ab ",
            appVersion = "1.13.0",
            versionCode = 14,
            manufacturer = "Google",
            model = "Pixel 9",
            androidRelease = "15",
            androidSdk = 35,
            countryCode = "us",
            timezone = "America/New_York"
        )
        assertEquals("12345678-1234-1234-1234-1234567890ab", ping.installId)
        assertEquals("US", ping.countryCode)
        assertEquals("America/New_York", ping.timezone)
        assertEquals(35, ping.androidSdk)
        assertEquals("Pixel 9", ping.model)
    }

    @Test
    fun `buildFeedback omits device info when user unchecks it`() {
        val fb = TelemetryPayloadBuilder.buildFeedback(
            message = "  Great app!  ",
            category = FeedbackCategory.FEATURE,
            rating = 5,
            includeDeviceInfo = false,
            installId = "abc",
            manufacturer = "Samsung",
            model = "S24"
        )
        assertEquals("Great app!", fb.message)
        assertEquals("FEATURE", fb.category)
        assertEquals(5, fb.rating)
        assertNull(fb.installId)
        assertNull(fb.deviceModel)
        assertNull(fb.appVersion)
        assertNull(fb.countryCode)
    }

    @Test
    fun `isConfigured requires https url and non-empty anon key`() {
        assertFalse(TelemetryPayloadBuilder.isConfigured("", "key"))
        assertFalse(TelemetryPayloadBuilder.isConfigured("http://example.com", "key"))
        assertFalse(TelemetryPayloadBuilder.isConfigured("https://example.supabase.co", "  "))
        assertTrue(TelemetryPayloadBuilder.isConfigured("https://example.supabase.co", "anon-key"))
    }
}
