package com.netscope.watcher.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionComparatorTest {

    @Test
    fun `newer remote versions are detected`() {
        assertTrue(VersionComparator.isNewer("1.2.0", "1.1.0"))
        assertTrue(VersionComparator.isNewer("1.10.0", "1.9.9"))
        assertTrue(VersionComparator.isNewer("2.0", "1.99.99"))
        assertTrue(VersionComparator.isNewer("v1.2.1", "1.2.0"))
        assertTrue(VersionComparator.isNewer("1.2.1", "1.2"))
    }

    @Test
    fun `equal versions do not prompt`() {
        assertFalse(VersionComparator.isNewer("1.2.0", "1.2.0"))
        assertFalse(VersionComparator.isNewer("1.2", "1.2.0"))
        assertFalse(VersionComparator.isNewer("1.2.0", "1.2.0-debug"))
        assertEquals(0, VersionComparator.compare("v1.2.0", "1.2.0-debug"))
    }

    @Test
    fun `older remote versions do not prompt`() {
        assertFalse(VersionComparator.isNewer("1.1.9", "1.2.0"))
        assertFalse(VersionComparator.isNewer("1.2.0", "1.2.1"))
    }

    @Test
    fun `pre-release and build suffixes are ignored`() {
        assertEquals(0, VersionComparator.compare("1.2.0-rc1", "1.2.0"))
        assertEquals(0, VersionComparator.compare("1.2.0+42", "1.2.0"))
    }

    @Test
    fun `malformed parts default to zero`() {
        assertEquals(0, VersionComparator.compare("1..0", "1.0.0"))
        assertTrue(VersionComparator.isNewer("1.0.1", "1.0"))
    }
}
