package com.netscope.watcher.domain.model

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

sealed interface NetworkFilter {
    val persistenceKey: String
    val displayLabel: String

    data object AllNetworks : NetworkFilter {
        override val persistenceKey: String = "ALL_NETWORKS"
        override val displayLabel: String = "All Networks"
    }

    data object AllWifi : NetworkFilter {
        override val persistenceKey: String = "ALL_WIFI"
        override val displayLabel: String = "All Wi-Fi"
    }

    data class SingleNetwork(
        val networkId: Long,
        val name: String = "Selected Network"
    ) : NetworkFilter {
        override val persistenceKey: String = "NETWORK:$networkId"
        override val displayLabel: String = name
    }

    data object AllMobile : NetworkFilter {
        override val persistenceKey: String = "ALL_MOBILE"
        override val displayLabel: String = "Mobile Data"
    }

    data class SimSlot(val slotIndex: Int) : NetworkFilter {
        override val persistenceKey: String = "SIM:$slotIndex"
        override val displayLabel: String = "SIM ${slotIndex + 1}"
    }

    companion object {
        fun fromPersistenceKey(key: String?): NetworkFilter {
            if (key.isNullOrBlank()) return AllNetworks
            return when {
                key == "ALL_NETWORKS" -> AllNetworks
                key == "ALL_WIFI" -> AllWifi
                key == "ALL_MOBILE" -> AllMobile
                key.startsWith("NETWORK:") -> {
                    val id = key.removePrefix("NETWORK:").toLongOrNull()
                    if (id != null) SingleNetwork(id) else AllNetworks
                }
                key.startsWith("SIM:") -> {
                    val slot = key.removePrefix("SIM:").toIntOrNull()
                    if (slot != null && slot >= 0) SimSlot(slot) else AllMobile
                }
                else -> AllNetworks
            }
        }
    }
}

sealed interface TimeRangeFilter {
    val label: String

    data object LastHour : TimeRangeFilter {
        override val label: String = "Last Hour"
    }

    data object Today : TimeRangeFilter {
        override val label: String = "Today"
    }

    data object Yesterday : TimeRangeFilter {
        override val label: String = "Yesterday"
    }

    data object Last7Days : TimeRangeFilter {
        override val label: String = "Last 7 Days"
    }

    data object Last30Days : TimeRangeFilter {
        override val label: String = "Last 30 Days"
    }

    data object ThisMonth : TimeRangeFilter {
        override val label: String = "This Month"
    }

    data object PreviousMonth : TimeRangeFilter {
        override val label: String = "Previous Month"
    }

    data class Custom(
        val startMillis: Long,
        val endMillis: Long
    ) : TimeRangeFilter {
        override val label: String = "Custom"
    }

    fun resolveRange(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Pair<Long, Long> {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        return when (this) {
            LastHour -> (nowMillis - 3_600_000L) to nowMillis
            Today -> today.atStartOfDay(zoneId).toInstant().toEpochMilli() to nowMillis
            Yesterday -> {
                val yStart = today.minusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                val yEnd = today.atStartOfDay(zoneId).toInstant().toEpochMilli() - 1L
                yStart to yEnd
            }
            Last7Days -> today.minusDays(6).atStartOfDay(zoneId).toInstant().toEpochMilli() to nowMillis
            Last30Days -> today.minusDays(29).atStartOfDay(zoneId).toInstant().toEpochMilli() to nowMillis
            ThisMonth -> {
                val monthStart = YearMonth.from(today).atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                monthStart to nowMillis
            }
            PreviousMonth -> {
                val prevMonth = YearMonth.from(today).minusMonths(1)
                val start = prevMonth.atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                val end = YearMonth.from(today).atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli() - 1L
                start to end
            }
            is Custom -> minOf(startMillis, endMillis) to maxOf(startMillis, endMillis)
        }
    }
}

enum class SortOrder(val label: String) {
    HIGHEST_USAGE("Highest Usage"),
    LOWEST_USAGE("Lowest Usage"),
    APP_NAME("App Name"),
    DOWNLOAD("Download"),
    UPLOAD("Upload")
}

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System")
}

enum class SpeedUnit(val label: String, val shortLabel: String) {
    BYTES("Bytes/s", "B/s"),
    BITS("Bits/s", "bps")
}
