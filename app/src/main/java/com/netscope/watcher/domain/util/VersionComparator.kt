package com.netscope.watcher.domain.util

/**
 * Compares dotted version names ("1.2.0" vs "1.10.0") numerically, ignoring any
 * pre-release/build suffix such as "-debug". Returns a negative number when
 * [remote] is older, zero when equal, and a positive number when [remote] is
 * newer than [current].
 */
object VersionComparator {

    fun compare(remote: String, current: String): Int {
        val remoteParts = normalize(remote)
        val currentParts = normalize(current)
        val size = maxOf(remoteParts.size, currentParts.size)
        for (index in 0 until size) {
            val r = remoteParts.getOrElse(index) { 0 }
            val c = currentParts.getOrElse(index) { 0 }
            if (r != c) return r.compareTo(c)
        }
        return 0
    }

    fun isNewer(remote: String, current: String): Boolean = compare(remote, current) > 0

    private fun normalize(version: String): List<Int> =
        version.trim()
            .removePrefix("v")
            .substringBefore('-')
            .substringBefore('+')
            .split('.')
            .map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
}
