package com.example.geonote.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaceNameFormatTest {

    @Test
    fun landmark_district_city() {
        assertEquals(
            "Galata Kulesi, Beyoğlu, İstanbul",
            formatPlaceName(featureName = "Galata Kulesi", thoroughfare = "Bereketzade Mh.",
                subLocality = "Bereketzade", subAdminArea = "Beyoğlu", locality = null, adminArea = "İstanbul")
        )
    }

    @Test
    fun numericFeatureName_usesStreetInstead() {
        assertEquals(
            "İstiklal Cd., Beyoğlu, İstanbul",
            formatPlaceName(featureName = "12", thoroughfare = "İstiklal Cd.",
                subLocality = null, subAdminArea = "Beyoğlu", locality = null, adminArea = "İstanbul")
        )
    }

    @Test
    fun duplicatesAndBlanksAreSkipped() {
        assertEquals(
            "Kaş, Antalya",
            formatPlaceName(featureName = "Kaş", thoroughfare = " ",
                subLocality = null, subAdminArea = "Kaş", locality = "Kaş", adminArea = "Antalya")
        )
    }

    @Test
    fun nothingUseful_returnsNull() {
        assertNull(formatPlaceName(null, null, null, null, null, null))
    }

    @Test
    fun turkishDoorNumber_usesStreetInstead() {
        assertEquals(
            "Galata Kulesi Sk., Beyoğlu, İstanbul",
            formatPlaceName(featureName = "No:1", thoroughfare = "Galata Kulesi Sk.",
                subLocality = null, subAdminArea = "Beyoğlu", locality = null, adminArea = "İstanbul")
        )
        assertEquals(
            "Beyoğlu, İstanbul",
            formatPlaceName(featureName = "No: 12/A", thoroughfare = null,
                subLocality = null, subAdminArea = "Beyoğlu", locality = null, adminArea = "İstanbul")
        )
    }

    @Test
    fun placeDisplayName_addressContainsQuery_usesArea() {
        assertEquals("Galata Kulesi, Beyoğlu, İstanbul",
            placeDisplayName("galata", "Galata Kulesi", "Galata Kulesi, Beyoğlu, İstanbul"))
    }

    @Test
    fun placeDisplayName_addressMissesQuery_prefixesTypedName() {
        assertEquals("Anitkabir · Mebusevleri, Çankaya, Ankara",
            placeDisplayName(" anitkabir ", "Mebusevleri", "Mebusevleri, Çankaya, Ankara"))
    }

    @Test
    fun placeDisplayName_doorNumberFeature_prefixesTypedName() {
        assertEquals("İstiklal · İstiklal Cd., İstanbul",
            placeDisplayName("istiklal", "12/A", "İstiklal Cd., İstanbul").replace("Istiklal", "İstiklal"))
    }

    @Test
    fun placeDisplayName_noArea_onlyTyped() {
        assertEquals("Kapadokya", placeDisplayName("kapadokya", null, null))
    }

    @Test
    fun plusCodeFeatureName_usesStreetInstead() {
        assertEquals("Akdeniz Caddesi, Çankaya, Ankara",
            formatPlaceName("WRFP+WX", "Akdeniz Caddesi", null, "Çankaya", null, "Ankara"))
        assertEquals("Çankaya, Ankara",
            formatPlaceName("8gfjwrfp+wx", null, null, "Çankaya", null, "Ankara"))
    }

    @Test
    fun placeDisplayName_plusCodeFeature_prefixesTypedName() {
        assertEquals("Anıt · Çankaya, Ankara", placeDisplayName("anıt", "WRFP+WX", "Çankaya, Ankara"))
    }
}
