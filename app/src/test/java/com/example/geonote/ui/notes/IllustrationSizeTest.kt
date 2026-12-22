package com.example.geonote.ui.notes

import org.junit.Assert.assertEquals
import org.junit.Test

class IllustrationSizeTest {

    @Test
    fun lotsOfSpace_isCappedAtMax() {
        assertEquals(400, illustrationHeight(freeSpace = 1500, minHeight = 150, maxHeight = 400))
    }

    @Test
    fun someSpace_fillsTheGap() {
        assertEquals(260, illustrationHeight(freeSpace = 260, minHeight = 150, maxHeight = 400))
    }

    @Test
    fun tooLittleSpace_keepsMinimumSize_neverDisappears() {
        assertEquals(150, illustrationHeight(freeSpace = 120, minHeight = 150, maxHeight = 400))
        assertEquals(150, illustrationHeight(freeSpace = -50, minHeight = 150, maxHeight = 400))
    }

    @Test
    fun moreNotes_meanSmallerIllustration() {
        val oneNote = illustrationHeight(freeSpace = 900, minHeight = 150, maxHeight = 1000)
        val threeNotes = illustrationHeight(freeSpace = 500, minHeight = 150, maxHeight = 1000)
        assert(threeNotes < oneNote)
    }
}
