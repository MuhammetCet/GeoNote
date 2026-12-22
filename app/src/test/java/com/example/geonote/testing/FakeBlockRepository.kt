package com.example.geonote.testing

import com.example.geonote.data.repository.BlockRepository
import com.example.geonote.data.repository.BlockedUser
import kotlinx.coroutines.flow.MutableStateFlow

class FakeBlockRepository : BlockRepository {
    override val blocked = MutableStateFlow<List<BlockedUser>>(emptyList())
    override val blockedBy = MutableStateFlow<Set<String>>(emptySet())
    var fail = false

    override suspend fun ensureLoaded() = Unit

    override suspend fun block(uid: String, name: String): Result<Unit> {
        if (fail) return Result.failure(IllegalStateException("reddedildi"))
        blocked.value = blocked.value + BlockedUser(uid, name)
        return Result.success(Unit)
    }

    override suspend fun unblock(uid: String): Result<Unit> {
        if (fail) return Result.failure(IllegalStateException("reddedildi"))
        blocked.value = blocked.value.filter { it.uid != uid }
        return Result.success(Unit)
    }
}
