package com.example.geonote.data.repository

import kotlinx.coroutines.CancellationException

/**
 * Her öğeyi ayrı ayrı dönüştürür; hata fırlatan veya null dönen öğe atlanır (hata onError'a bildirilir).
 * Böylece tek bozuk belge tüm listeyi düşürmez.
 */
internal inline fun <T, R : Any> Iterable<T>.mapSafely(
    onError: (Exception) -> Unit,
    transform: (T) -> R?
): List<R> {
    val out = ArrayList<R>()
    for (item in this) {
        try {
            transform(item)?.let { out.add(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e)
        }
    }
    return out
}
