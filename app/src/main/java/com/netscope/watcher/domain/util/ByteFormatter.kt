package com.netscope.watcher.domain.util

import com.netscope.watcher.domain.model.SpeedUnit
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

object ByteFormatter {
    private val units = arrayOf("B", "KB", "MB", "GB", "TB")
    private val compactByteSpeedUnits = arrayOf("B/s", "K/s", "M/s", "G/s", "T/s")
    private val bitUnits = arrayOf("bps", "Kbps", "Mbps", "Gbps", "Tbps")

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        if (bytes < 1024L) return "$bytes B"
        val exp = (ln(bytes.toDouble()) / ln(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(exp.toDouble())
        return formatScaledValue(value, exp == 0, units[exp])
    }

    fun formatBitsPerSecond(bytesPerSecond: Long): String {
        if (bytesPerSecond <= 0L) return "0 bps"
        val bitsPerSecond = bytesPerSecond.toDouble() * 8.0
        if (bitsPerSecond < 1000.0) return "${bitsPerSecond.toLong()} bps"
        val exp = (ln(bitsPerSecond) / ln(1000.0)).toInt().coerceIn(0, bitUnits.lastIndex)
        val value = bitsPerSecond / 1000.0.pow(exp.toDouble())
        return formatScaledValue(value, exp == 0, bitUnits[exp])
    }

    fun formatSpeed(bytesPerSecond: Long, unit: SpeedUnit = SpeedUnit.BYTES): String =
        when (unit) {
            SpeedUnit.BYTES -> "${formatBytes(bytesPerSecond)}/s"
            SpeedUnit.BITS -> formatBitsPerSecond(bytesPerSecond)
        }

    /**
     * Formats throughput into compact (value, unit) strings (e.g. "1.2" to "M/s"
     * or "9.6" to "Mbps") sized for a 24dp monochrome status bar notification icon.
     */
    fun formatCompactSpeedParts(
        bytesPerSecond: Long,
        unit: SpeedUnit = SpeedUnit.BYTES
    ): Pair<String, String> {
        if (bytesPerSecond <= 0L) {
            return "0" to if (unit == SpeedUnit.BITS) "bps" else "B/s"
        }

        val (step, labels, initialValue) = when (unit) {
            SpeedUnit.BYTES -> Triple(1024.0, compactByteSpeedUnits, bytesPerSecond.toDouble())
            SpeedUnit.BITS -> Triple(1000.0, bitUnits, bytesPerSecond.toDouble() * 8.0)
        }

        if (initialValue < step) {
            return "0" to labels[0]
        }

        var value = initialValue / step
        var idx = 1
        while (value >= 999.5 && idx < labels.lastIndex) {
            value /= step
            idx++
        }

        val numberText = when {
            idx <= 1 -> String.format(Locale.US, "%.0f", value)
            value < 9.95 -> String.format(Locale.US, "%.1f", value)
            else -> String.format(Locale.US, "%.0f", value)
        }
        return numberText to labels[idx]
    }

    private fun formatScaledValue(value: Double, isBaseUnit: Boolean, unitLabel: String): String =
        if (value >= 100.0 || isBaseUnit) {
            String.format(Locale.US, "%.0f %s", value, unitLabel)
        } else if (value >= 10.0) {
            String.format(Locale.US, "%.1f %s", value, unitLabel)
        } else {
            String.format(Locale.US, "%.2f %s", value, unitLabel)
        }

    fun formatDuration(durationMillis: Long): String {
        val totalSeconds = (durationMillis / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0L -> String.format(Locale.US, "%dh %02dm %02ds", hours, minutes, seconds)
            minutes > 0L -> String.format(Locale.US, "%dm %02ds", minutes, seconds)
            else -> "${seconds}s"
        }
    }
}
