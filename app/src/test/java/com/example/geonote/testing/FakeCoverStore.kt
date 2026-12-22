package com.example.geonote.testing

import com.example.geonote.data.repository.CoverStore

class FakeCoverStore : CoverStore {
    val files = mutableMapOf<String, ByteArray>()
    override suspend fun read(noteId: String): ByteArray? = files[noteId]
    override suspend fun write(noteId: String, bytes: ByteArray) { files[noteId] = bytes }
    override suspend fun delete(noteId: String) { files.remove(noteId) }
    override suspend fun clear() { files.clear() }
}
