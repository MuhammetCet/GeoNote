package com.example.geonote.testing

import com.example.geonote.data.model.PublicNote
import com.example.geonote.data.repository.DiscoverRepository
import com.example.geonote.data.repository.Vote
import kotlinx.coroutines.CompletableDeferred

// Keşfet testleri için sahte depo: çağrı sayısı ve ayarlanabilir sonuç
class FakeDiscoverRepository : DiscoverRepository {
    var areaResult: Result<List<PublicNote>> = Result.success(emptyList())
    var areaCalls = 0

    var userNotesResult: Result<List<PublicNote>> = Result.success(emptyList())
    var noteResult: Result<PublicNote> = Result.failure(NoSuchElementException("yok"))
    var helpfulByMe = false
    var unhelpfulByMe = false
    var setUnhelpfulResult: Result<Unit> = Result.success(Unit)
    var setUnhelpfulGate: CompletableDeferred<Unit>? = null
    var setUnhelpfulCalls = mutableListOf<Boolean>()
    // Sıra denetimi için tüm oy çağrıları: "helpful:true", "unhelpful:false" ...
    var voteCalls = mutableListOf<String>()
    var setHelpfulResult: Result<Unit> = Result.success(Unit)
    // Doluysa setHelpful bu değer tamamlanana kadar bekler (istek sürerken dokunma testi)
    var setHelpfulGate: CompletableDeferred<Unit>? = null
    var setHelpfulResultFor: ((Boolean) -> Result<Unit>)? = null
    var setHelpfulCalls = mutableListOf<Boolean>()
    var reportResult: Result<Unit> = Result.success(Unit)
    var reportGate: CompletableDeferred<Unit>? = null
    var reportedReasons = mutableListOf<String>()

    override suspend fun notesInArea(centerLat: Double, centerLng: Double, radiusMeters: Double): Result<List<PublicNote>> {
        areaCalls++
        return areaResult
    }

    override suspend fun userPublicNotes(uid: String): Result<List<PublicNote>> = userNotesResult
    var coverResult: ByteArray? = null
    var coverCalls = 0
    override suspend fun cover(noteId: String): ByteArray? { coverCalls++; return coverResult }

    override suspend fun getNote(id: String): Result<PublicNote> = noteResult
    // Doluysa myVote bunu döndürür (okuma hatası / sunucudaki gerçek oy testleri)
    var myVoteOverride: Result<Vote>? = null
    override suspend fun myVote(noteId: String): Result<Vote> = myVoteOverride ?: Result.success(
        when {
            helpfulByMe -> Vote.HELPFUL
            unhelpfulByMe -> Vote.UNHELPFUL
            else -> Vote.NONE
        }
    )
    override suspend fun setUnhelpful(noteId: String, unhelpful: Boolean): Result<Unit> {
        setUnhelpfulCalls.add(unhelpful)
        voteCalls.add("unhelpful:$unhelpful")
        setUnhelpfulGate?.await()
        return setUnhelpfulResult
    }
    override suspend fun setHelpful(noteId: String, helpful: Boolean): Result<Unit> {
        setHelpfulCalls.add(helpful)
        voteCalls.add("helpful:$helpful")
        setHelpfulGate?.await()
        return setHelpfulResultFor?.invoke(helpful) ?: setHelpfulResult
    }
    val userReports = mutableListOf<Pair<String, String>>()
    override suspend fun reportUser(uid: String, reason: String): Result<Unit> {
        userReports += uid to reason
        return reportResult
    }
    override suspend fun report(noteId: String, reason: String): Result<Unit> {
        reportedReasons.add(reason)
        reportGate?.await()
        return reportResult
    }
}
