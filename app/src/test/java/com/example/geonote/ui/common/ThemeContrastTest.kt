package com.example.geonote.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.pow

// Açık ve karanlık paletlerde metin/zemin çiftlerinin okunabilirliği (WCAG kontrastı >= 4.5)
class ThemeContrastTest {

    private fun colors(dir: String): Map<String, Long> {
        val file = listOf("src/main/res/$dir/colors.xml", "app/src/main/res/$dir/colors.xml")
            .map(::File).first { it.exists() }
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            .getElementsByTagName("color")
        return (0 until nodes.length).associate { i ->
            val node = nodes.item(i)
            val hex = node.textContent.trim().removePrefix("#")
            val argb = if (hex.length == 6) "FF$hex" else hex
            node.attributes.getNamedItem("name").nodeValue to argb.toLong(16)
        }
    }

    private fun channel(argb: Long, shift: Int) = ((argb shr shift) and 0xFF).toDouble()

    private fun luminance(argb: Long): Double {
        fun lin(v: Double): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * lin(channel(argb, 16)) + 0.7152 * lin(channel(argb, 8)) + 0.0722 * lin(channel(argb, 0))
    }

    // Yarı saydam ön rengi zemine bindirir
    private fun over(fg: Long, bg: Long): Long {
        val a = channel(fg, 24) / 255.0
        fun mix(shift: Int) = (channel(fg, shift) * a + channel(bg, shift) * (1 - a)).toLong()
        return (0xFFL shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    private fun contrast(fg: Long, bg: Long): Double {
        val a = luminance(over(fg, bg))
        val b = luminance(bg)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }

    private fun assertPairs(dir: String, palette: Map<String, Long>, pairs: List<Pair<String, String>>) {
        val failures = pairs.mapNotNull { (fg, bg) ->
            val ratio = contrast(palette.getValue(fg), palette.getValue(bg))
            if (ratio >= 4.5) null else "$dir $fg/$bg = %.2f".format(ratio)
        }
        assertTrue(failures.joinToString("; "), failures.isEmpty())
    }

    private val common = listOf(
        "murekkep" to "kum", "murekkep" to "yuzey", "murekkep_85" to "kum",
        "soluk" to "kum", "soluk" to "yuzey",
        "okyanus" to "kum", "okyanus" to "yuzey",
        "gunbatimi_koyu" to "kum", "gunbatimi_koyu" to "yuzey",
        "orman" to "yuzey", "kirmizi" to "yuzey", "kirmizi_koyu" to "kum",
        "white" to "okyanus_dolgu", "white" to "gunbatimi_dolgu",
        "birincil_ustu" to "okyanus"
    )

    @Test
    fun `acik tema metin ciftleri okunur`() = assertPairs("values", colors("values"), common)

    @Test
    fun `karanlik tema metin ciftleri okunur`() = assertPairs(
        "values-night", colors("values") + colors("values-night"),
        common + listOf("orman" to "kum", "kirmizi" to "kum")
    )

    @Test
    fun `karanlik palet yeni renk adi eklemez ve white beyaz kalir`() {
        val light = colors("values")
        val night = colors("values-night")
        assertEquals(emptySet<String>(), night.keys - light.keys)
        assertEquals(0xFFFFFFFF, night["white"] ?: light.getValue("white"))
    }
}
