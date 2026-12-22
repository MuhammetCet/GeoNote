package com.example.geonote.util

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class RelativeTimeTest {
    private val zone = TimeZone.getTimeZone("UTC")
    private fun at(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0): Long =
        Calendar.getInstance(zone).apply { clear(); set(y, m, d, h, min) }.timeInMillis

    private val now = at(2026, Calendar.DECEMBER, 17, 12, 0)
    private fun rel(ts: Long) = relativeTimeTr(ts, now, zone)

    @Test fun justNow() = assertEquals("az önce", rel(now - 30_000))
    @Test fun future() = assertEquals("az önce", rel(now + 120_000))
    @Test fun minutes() = assertEquals("5 dakika önce", rel(now - 5 * 60_000))
    @Test fun hours() = assertEquals("2 saat önce", rel(now - 2 * 3_600_000L))
    @Test fun yesterday() = assertEquals("dün", rel(at(2026, Calendar.DECEMBER, 16, 8)))
    @Test fun daysAgo() = assertEquals("3 gün önce", rel(at(2026, Calendar.DECEMBER, 14, 9)))
    @Test fun olderDate() = assertEquals("12 Ara 2026", rel(at(2026, Calendar.DECEMBER, 12, 9)))
    @Test fun monthNames() = assertEquals("3 Oca 2025", rel(at(2025, Calendar.JANUARY, 3, 9)))
}
