package com.netscope.admin.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminModelsTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `decodes admin summary RPC payload cleanly`() {
        val raw = """
            {
              "total_installs": 12,
              "active_24h": 5,
              "active_7d": 9,
              "active_30d": 12,
              "total_feedback": 4,
              "open_feedback": 2,
              "by_version": [{"label": "1.13.0", "count": 7}],
              "by_country": [{"label": "US", "count": 6}]
            }
        """.trimIndent()
        val summary = json.decodeFromString<AdminSummary>(raw)
        assertEquals(12, summary.totalInstalls)
        assertEquals(5, summary.active24h)
        assertEquals(2, summary.openFeedback)
        assertEquals("1.13.0", summary.byVersion.first().label)
        assertEquals("US", summary.byCountry.first().label)
    }

    @Test
    fun `session signed-in check requires url, anon key and access token`() {
        assertFalse(AdminSession(supabaseUrl = "https://x.supabase.co", anonKey = "k").isSignedIn)
        assertTrue(AdminSession(supabaseUrl = "https://x.supabase.co", anonKey = "k", accessToken = "t").isSignedIn)
    }
}
