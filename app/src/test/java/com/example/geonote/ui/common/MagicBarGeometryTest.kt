package com.example.geonote.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MagicBarGeometryTest {

    @Test
    fun itemCenterX_dividesWidthEqually() {
        assertEquals(60f, MagicBarGeometry.itemCenterX(0, 3, 360f), 0.001f)
        assertEquals(180f, MagicBarGeometry.itemCenterX(1, 3, 360f), 0.001f)
        assertEquals(300f, MagicBarGeometry.itemCenterX(2, 3, 360f), 0.001f)
    }

    @Test
    fun itemCenterX_emptyBarIsZero() {
        assertEquals(0f, MagicBarGeometry.itemCenterX(0, 0, 360f), 0f)
    }

    @Test
    fun indexAt_mapsTouchXToItem() {
        assertEquals(0, MagicBarGeometry.indexAt(10f, 3, 360f))
        assertEquals(1, MagicBarGeometry.indexAt(120f, 3, 360f))
        assertEquals(2, MagicBarGeometry.indexAt(359f, 3, 360f))
        assertEquals(2, MagicBarGeometry.indexAt(900f, 3, 360f))
    }

    @Test
    fun notch_isSymmetricAroundCenter() {
        val n = MagicBarGeometry.notch(cx = 180f, radius = 36f, smoothing = 14f)
        assertEquals(180f - 50f, n.startX, 0.001f)
        assertEquals(180f + 50f, n.endX, 0.001f)
        assertEquals(180f, n.bottomX, 0.001f)
        assertEquals(36f, n.depth, 0.001f)
        // simetri: sol segmentin kontrol noktaları sağdakinin aynası
        assertEquals(n.c1x - 180f, -(n.c4x - 180f), 0.001f)
        assertEquals(n.c2x - 180f, -(n.c3x - 180f), 0.001f)
    }

    @Test
    fun notch_tangentsAreHorizontalAtEnds() {
        val n = MagicBarGeometry.notch(100f, 36f, 14f)
        assertEquals(0f, n.c1y, 0f)       // başlangıç yatay
        assertEquals(n.depth, n.c2y, 0f)  // dip yatay
        assertEquals(n.depth, n.c3y, 0f)
        assertEquals(0f, n.c4y, 0f)       // bitiş yatay
        assertTrue(n.c1x > n.startX && n.c1x < n.c2x && n.c2x < n.bottomX)
    }
}
