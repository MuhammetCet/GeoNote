package com.example.geonote.ui.discover

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatDistanceTest {
    @Test fun under1000_roundedTo10() {
        assertEquals("350 m", formatDistance(352.0))
        assertEquals("360 m", formatDistance(356.0))
        assertEquals("0 m", formatDistance(3.0))
    }

    @Test fun over1000_oneDecimalComma() {
        assertEquals("2,4 km", formatDistance(2410.0))
        assertEquals("1,0 km", formatDistance(1000.0))
    }

    @Test fun over10km_noDecimal() {
        assertEquals("12 km", formatDistance(12_340.0))
        assertEquals("10 km", formatDistance(10_000.0))
    }

    @Test fun roundingNear1000_staysConsistent() {
        assertEquals("1,0 km", formatDistance(998.0))
    }
}
