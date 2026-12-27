package io.github.jnesew.prss.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object TimeText {
    fun relative(time: Long, now: Long): String {
        if (time <= 0) return ""
        val seconds = maxOf(0L, (now - time) / 1000)
        if (seconds < 60) return "now"
        val minutes = seconds / 60
        if (minutes < 60) return "${minutes}m"
        val hours = minutes / 60
        if (hours < 24) return "${hours}h"
        val days = hours / 24
        return if (days < 7) "${days}d" else date(time)
    }

    fun date(time: Long): String =
        if (time <= 0) ""
        else
            DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm", Locale.getDefault())
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(time))
}
