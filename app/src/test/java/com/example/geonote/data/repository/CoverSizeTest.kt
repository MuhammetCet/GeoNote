package com.example.geonote.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class CoverSizeTest {
    @Test
    fun fitWithin_keepsRatio() {
        assertEquals(1080 to 810, fitWithin(4000, 3000, 1080))
        assertEquals(810 to 1080, fitWithin(3000, 4000, 1080))
    }

    @Test
    fun fitWithin_neverUpscales() {
        assertEquals(100 to 60, fitWithin(100, 60, 160))
    }

    @Test
    fun fitWithin_neverZero() {
        assertEquals(160 to 1, fitWithin(10000, 5, 160))
    }

    @Test
    fun base64Length_roundsUpToQuads() {
        assertEquals(0, base64Length(0))
        assertEquals(4, base64Length(1))
        assertEquals(4, base64Length(3))
        assertEquals(400_000, base64Length(300_000))
    }
}
