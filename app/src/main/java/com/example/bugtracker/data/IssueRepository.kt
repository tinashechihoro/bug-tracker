package com.example.bugtracker.data

import com.example.bugtracker.data.local.*
import com.example.bugtracker.data.remote.*
import kotlinx.coroutines.flow.Flow

/** Single source of truth = Room. The UI never calls Retrofit directly. */
class IssueRepository(
    private val dao: IssueDao,
    private val api: IssueApi,
    private val scheduler: SyncScheduler
) {
    val issues: Flow<List<Issue>> = dao.observeAll()

    suspend fun create(title: String, description: String, priority: Priority) {
        dao.upsert(Issue(title = title, description = description, priority = priority))
        scheduler.requestSync()                       // write locally first, sync later
    }

    suspend fun update(issue: Issue) {
        val state = if (issue.remoteId == null) SyncState.PENDING_CREATE else SyncState.PENDING_UPDATE
        dao.upsert(issue.copy(updatedAt = System.currentTimeMillis(), syncState = state))
        scheduler.requestSync()
    }

    suspend fun delete(issue: Issue) {
        if (issue.remoteId == null) dao.hardDelete(issue.localId)   // never reached the server
        else {
            dao.markDeleted(issue.localId, System.currentTimeMillis())
            scheduler.requestSync()
        }
    }

    /** Pushes the outbox, then pulls server changes. Returns false if any item must be retried. */
    suspend fun sync(): Boolean {
        var allOk = true
        for (item in dao.pending()) {
            try {
                when (item.syncState) {
                    SyncState.PENDING_CREATE -> {
                        val saved = api.create(item.toDto())
                        dao.upsert(item.copy(remoteId = saved.id, syncState = SyncState.SYNCED,
                            syncAttempts = 0, lastSyncError = null))
                    }
                    SyncState.PENDING_UPDATE -> {
                        api.update(item.remoteId!!, item.toDto())
                        dao.upsert(item.copy(syncState = SyncState.SYNCED, syncAttempts = 0, lastSyncError = null))
                    }
                    SyncState.PENDING_DELETE -> {
                        val r = api.delete(item.remoteId!!)
                        if (r.isSuccessful || r.code() == 404) dao.hardDelete(item.localId)
                        else throw retrofit2.HttpException(r)
                    }
                    SyncState.SYNCED -> Unit
                }
            } catch (e: Exception) {
                allOk = false                          // keep the item PENDING; record the failure
                dao.upsert(item.copy(syncAttempts = item.syncAttempts + 1, lastSyncError = e.message))
            }
        }
        if (allOk) pull()
        return allOk
    }

    private suspend fun pull() {
        for (dto in api.list()) {
            val local = dto.id?.let { dao.getByRemoteId(it) }
            if (local == null || dto.updatedAt > local.updatedAt)          // last write wins
                dao.upsert(dto.toEntity(local?.localId ?: dto.clientId))
        }
    }
}

fun interface SyncScheduler { fun requestSync() }

fun Issue.toDto() = IssueDto(remoteId, localId, title, description, priority.name, status.name, createdAt, updatedAt)

fun IssueDto.toEntity(localId: String) = Issue(
    localId, id, title, description, Priority.valueOf(priority), Status.valueOf(status),
    createdAt, updatedAt, SyncState.SYNCED
)
