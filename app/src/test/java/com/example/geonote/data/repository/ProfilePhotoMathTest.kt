package com.example.geonote.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfilePhotoMathTest {

    @Test
    fun landscape_isCroppedFromTheMiddle() {
        assertEquals(SquareCrop(x = 200, y = 0, size = 600), centerSquare(width = 1000, height = 600))
    }

    @Test
    fun portrait_isCroppedFromTheMiddle() {
        assertEquals(SquareCrop(x = 0, y = 150, size = 300), centerSquare(width = 300, height = 600))
    }

    @Test
    fun square_isKept() {
        assertEquals(SquareCrop(x = 0, y = 0, size = 512), centerSquare(width = 512, height = 512))
    }

    @Test
    fun sampleSize_keepsAtLeastTarget() {
        // 4000 px'lik fotoğrafı 256'ya indirirken önce 8 kat küçük okunur (4000/8 = 500 ≥ 256)
        assertEquals(8, decodeSampleSize(shortSide = 4000, target = 256))
        assertEquals(1, decodeSampleSize(shortSide = 300, target = 256))
    }
}
