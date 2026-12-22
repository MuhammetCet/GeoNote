package com.example.geonote.testing

import com.example.geonote.data.repository.ModerationItem
import com.example.geonote.data.repository.ModerationRepository

class FakeModerationRepository : ModerationRepository {
    var admin = false
    var items: Result<List<ModerationItem>> = Result.success(emptyList())
    var decision: Result<Unit> = Result.success(Unit)
    val approved = mutableListOf<String>()
    val rejected = mutableListOf<String>()
    var queueCalls = 0

    override suspend fun isAdmin() = admin
    override suspend fun queue(): Result<List<ModerationItem>> { queueCalls++; return items }
    override suspend fun approve(item: ModerationItem): Result<Unit> { approved += item.key; return decision }
    override suspend fun reject(item: ModerationItem): Result<Unit> { rejected += item.key; return decision }
}
