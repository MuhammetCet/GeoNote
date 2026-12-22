package com.example.geonote.data.repository

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import javax.inject.Inject
import kotlin.coroutines.resume

// Android'in yerleşik Geocoder'ı ile koordinattan en yakın adresi bulur (ek kütüphane/anahtar gerekmez).
class GeocoderPlaceNameRepository @Inject constructor(
    @ApplicationContext private val context: Context
) : PlaceNameRepository {

    private val nameCache = TimedLruCache<String, String>(200, CACHE_TTL_MILLIS)
    private val searchCache = TimedLruCache<String, List<PlaceSearchResult>>(50, CACHE_TTL_MILLIS)

    override suspend fun placeName(latitude: Double, longitude: Double): String? {
        val key = coordKey(latitude, longitude)
        nameCache.get(key)?.let { return it }
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale("tr", "TR"))
        return try {
            // Ağ yavaşsa ekranı bekletmemek için 8 sn sınırı
            val address = withTimeoutOrNull(8_000) { firstAddress(geocoder, latitude, longitude) }
            address?.let {
                formatPlaceName(it.featureName, it.thoroughfare, it.subLocality, it.subAdminArea, it.locality, it.adminArea)
            }?.also { nameCache.put(key, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("PlaceName", "Yer adı bulunamadı: ${e.message}")
            null
        }
    }

    override suspend fun searchPlace(query: String): PlaceSearchResult? = searchPlaces(query, 1).firstOrNull()

    override suspend fun searchPlaces(query: String, max: Int): List<PlaceSearchResult> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        val key = "${normalizeQuery(q)}|$max"
        searchCache.get(key)?.let { return it }
        if (!Geocoder.isPresent()) return emptyList()
        val geocoder = Geocoder(context, Locale("tr", "TR"))
        return try {
            var addresses = withTimeoutOrNull(8_000) { addressesByName(geocoder, q, max) } ?: return emptyList()
            var usedQuery = q
            if (addresses.isEmpty()) {
                // Türkçe harfsiz yazım ("anitkabir") için bir kez daha dene
                for (variant in turkishVariants(q)) {
                    addresses = withTimeoutOrNull(5_000) { addressesByName(geocoder, variant, max) }.orEmpty()
                    if (addresses.isNotEmpty()) { usedQuery = variant; break }
                }
            }
            val results = addresses.filter { it.hasLatitude() && it.hasLongitude() }.map { address ->
                val area = formatPlaceName(address.featureName, address.thoroughfare, address.subLocality,
                    address.subAdminArea, address.locality, address.adminArea)
                val name = placeDisplayName(usedQuery, address.featureName, area)
                PlaceSearchResult(name, address.latitude, address.longitude)
            }
            searchCache.put(key, results)
            results
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("PlaceName", "Yer aranamadı: ${e.message}")
            emptyList()
        }
    }

    private suspend fun addressesByName(geocoder: Geocoder, query: String, max: Int): List<Address> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocationName(query, max, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (cont.isActive) cont.resume(addresses.toList())
                    }
                    override fun onError(errorMessage: String?) {
                        if (cont.isActive) cont.resume(emptyList())
                    }
                })
            }
        } else {
            withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                geocoder.getFromLocationName(query, max).orEmpty()
            }
        }

    private suspend fun firstAddress(geocoder: Geocoder, lat: Double, lng: Double): Address? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+: eşzamansız (callback) sürüm
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (cont.isActive) cont.resume(addresses.firstOrNull())
                    }
                    override fun onError(errorMessage: String?) {
                        if (cont.isActive) cont.resume(null)
                    }
                })
            }
        } else {
            // Eski sürümler: engelleyen çağrı, bu yüzden IO iş parçacığında
            withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
            }
        }

    private companion object {
        const val CACHE_TTL_MILLIS = 10 * 60 * 1000L
    }
}
