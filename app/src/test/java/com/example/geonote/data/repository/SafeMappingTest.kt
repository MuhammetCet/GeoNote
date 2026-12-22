package com.example.geonote.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class SafeMappingTest {

    @Test
    fun `bozuk belge atlanir, digerleri korunur`() {
        val logged = mutableListOf<String>()
        val result = listOf("1", "x", "3").mapSafely({ logged.add(it.message ?: "") }) { it.toInt() }
        assertEquals(listOf(1, 3), result)
        assertEquals(1, logged.size)
    }

    @Test
    fun `null donen belge atlanir`() {
        val result = listOf(1, 2, 3).mapSafely({}) { if (it == 2) null else it }
        assertEquals(listOf(1, 3), result)
    }
}
