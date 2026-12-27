package io.github.jnesew.prss.util

import java.time.Instant
import java.util.Locale
import java.util.TimeZone
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TimeTextTest {
    @Test
    fun dateFormattingFollowsRuntimeTimeZoneChanges() {
        val locale = Locale.getDefault()
        val zone = TimeZone.getDefault()
        val instant = Instant.parse("2026-01-01T00:00:00Z").toEpochMilli()
        try {
            Locale.setDefault(Locale.US)
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            assertEquals("1 Jan 2026 · 00:00", TimeText.date(instant))
            TimeZone.setDefault(TimeZone.getTimeZone("GMT+02:00"))
            assertEquals("1 Jan 2026 · 02:00", TimeText.date(instant))
        } finally {
            Locale.setDefault(locale)
            TimeZone.setDefault(zone)
        }
    }
}
