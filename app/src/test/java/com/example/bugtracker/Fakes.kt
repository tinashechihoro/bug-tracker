package com.example.bugtracker

import com.example.bugtracker.data.local.Issue
import com.example.bugtracker.data.local.IssueDao
import com.example.bugtracker.data.local.SyncState
import com.example.bugtracker.data.remote.IssueApi
import com.example.bugtracker.data.remote.IssueDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import retrofit2.Response
import java.io.IOException

/** In-memory stand-in for Room, so the outbox logic can be tested on the JVM. */
internal class FakeDao : IssueDao {
    private val rows = linkedMapOf<String, Issue>()
    private val stream = MutableStateFlow<List<Issue>>(emptyList())

    fun all(): List<Issue> = rows.values.toList()
    private fun publish() {
        stream.value = rows.values.filter { it.syncState != SyncState.PENDING_DELETE }
    }

    override fun observeAll(): Flow<List<Issue>> = stream
    override suspend fun getById(id: String): Issue? = rows[id]
    override suspend fun getByRemoteId(remoteId: Long): Issue? =
        rows.values.firstOrNull { it.remoteId == remoteId }

    override suspend fun upsert(issue: Issue) {
        // Mirror SQLite: REPLACE against the unique remoteId index DELETES the row that holds it.
        issue.remoteId?.let { rid ->
            rows.entries.removeIf { it.value.remoteId == rid && it.key != issue.localId }
        }
        rows[issue.localId] = issue
        publish()
    }

    override suspend fun detachRemoteId(remoteId: Long, keepLocalId: String) {
        for ((k, v) in rows.toMap()) {
            if (v.remoteId == remoteId && k != keepLocalId) {
                rows[k] = v.copy(remoteId = null, syncState = SyncState.PENDING_CREATE)
            }
        }
        publish()
    }

    override suspend fun markDeleted(id: String, now: Long) {
        rows[id]?.let { rows[id] = it.copy(syncState = SyncState.PENDING_DELETE, updatedAt = now) }
        publish()
    }

    override suspend fun hardDelete(id: String) {
        rows.remove(id)
        publish()
    }

    override suspend fun pending(): List<Issue> = rows.values.filter { it.syncState != SyncState.SYNCED }
}

/** Server that refuses the first [failures] calls, the way a flaky/absent network does. */
internal class FlakyApi(private var failures: Int) : IssueApi {
    private val store = linkedMapOf<Long, IssueDto>()
    private var nextId = 100L
    var createCalls = 0
        private set

    private fun gate() {
        if (failures-- > 0) throw IOException("simulated offline")
    }

    override suspend fun list(): List<IssueDto> = store.values.toList()

    override suspend fun create(dto: IssueDto): IssueDto {
        gate()
        createCalls++
        val saved = dto.copy(id = ++nextId)
        store[saved.id!!] = saved
        return saved
    }

    override suspend fun update(id: Long, dto: IssueDto): IssueDto {
        gate()
        val saved = dto.copy(id = id)
        store[id] = saved
        return saved
    }

    override suspend fun delete(id: Long): Response<Unit> {
        gate()
        store.remove(id)
        return Response.success(Unit)
    }
}
