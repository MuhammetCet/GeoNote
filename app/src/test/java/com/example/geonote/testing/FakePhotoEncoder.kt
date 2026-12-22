package com.example.geonote.testing

import com.example.geonote.data.repository.CoverPhoto
import com.example.geonote.data.repository.PhotoEncoder

class FakePhotoEncoder(var result: String? = "BASE64DATA") : PhotoEncoder {
    val calls = mutableListOf<String>()
    override suspend fun encodeProfilePhoto(uri: String): String? {
        calls += uri
        return result
    }

    var cover: CoverPhoto? = CoverPhoto(byteArrayOf(7), "THUMB")
    var coverGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    override suspend fun encodeCover(uri: String): CoverPhoto? {
        coverGate?.await()
        return cover
    }
}
