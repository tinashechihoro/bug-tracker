package com.example.bugtracker

import com.example.bugtracker.data.IssueRepository
import com.example.bugtracker.data.local.Issue
import com.example.bugtracker.data.local.IssueDao
import com.example.bugtracker.data.local.Priority
import com.example.bugtracker.data.local.SyncState
import com.example.bugtracker.data.remote.IssueApi
import com.example.bugtracker.data.remote.IssueDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException

/** In-memory stand-in for Room, so the outbox logic can be tested on the JVM. */
private class FakeDao : IssueDao {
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
private class FlakyApi(private var failures: Int) : IssueApi {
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

class SyncRetryTest {

    @Test
    fun `a queued create survives two failed syncs and is retried until it succeeds`() = runTest {
        val dao = FakeDao()
        val api = FlakyApi(failures = 2)
        var syncRequests = 0
        val repo = IssueRepository(dao, api) { syncRequests++ }

        repo.create("Crash on login", "Tapping sign-in twice kills the app", Priority.HIGH)

        // Written to Room immediately, sync merely requested -> the UI never waits on the network.
        assertEquals(1, syncRequests)
        dao.all().single().let {
            assertEquals(SyncState.PENDING_CREATE, it.syncState)
            assertNull(it.remoteId)
        }

        // Two failures: the row stays in the outbox and records why.
        assertFalse(repo.sync())
        assertFalse(repo.sync())
        dao.all().single().let {
            assertEquals(SyncState.PENDING_CREATE, it.syncState)
            assertEquals(2, it.syncAttempts)
            assertEquals("simulated offline", it.lastSyncError)
        }

        // Third attempt lands: the row is reconciled and the outbox drains.
        assertTrue(repo.sync())
        dao.all().single().let {
            assertEquals(SyncState.SYNCED, it.syncState)
            assertNotNull(it.remoteId)
            assertEquals(0, it.syncAttempts)
            assertNull(it.lastSyncError)
        }
        assertTrue(dao.pending().isEmpty())

        // The retries must not post the same issue three times.
        assertEquals(1, api.createCalls)
    }

    @Test
    fun `editing a synced issue re-queues it as a pending update`() = runTest {
        val dao = FakeDao()
        val api = FlakyApi(failures = 0)
        val repo = IssueRepository(dao, api) { }

        repo.create("Export button misaligned", "", Priority.LOW)
        assertTrue(repo.sync())

        val synced = dao.all().single()
        repo.update(synced.copy(title = "Export button misaligned on tablets"))
        assertEquals(SyncState.PENDING_UPDATE, dao.all().single().syncState)

        assertTrue(repo.sync())
        assertEquals(SyncState.SYNCED, dao.all().single().syncState)
        assertEquals("Export button misaligned on tablets", dao.all().single().title)
    }

    /**
     * Regression test for the v1.1 hotfix.
     *
     * Observed on the emulator: a ticket vanished from the list after a sync.
     * The server handed a new ticket an id that an older ticket already held, and the
     * REPLACE upsert deleted the older row to satisfy the unique index on remoteId.
     */
    @Test
    fun `a reused server id must not delete the ticket that already holds it`() = runTest {
        val dao = FakeDao()
        val api = FlakyApi(failures = 0)
        val repo = IssueRepository(dao, api) { }

        // An older ticket already linked to server id 101.
        dao.upsert(
            Issue(
                title = "Login crashes on double tap",
                description = "Tapping Sign in twice quickly closes the app",
                remoteId = 101L,
                syncState = SyncState.SYNCED
            )
        )

        // A fresh ticket, which this server will also assign id 101.
        repo.create("Export to CSV drops the last row", "Only 49 of 50 rows", Priority.HIGH)
        assertTrue(repo.sync())

        assertEquals(2, dao.all().size)                       // nothing was destroyed
        val older = dao.all().single { it.title.startsWith("Login") }
        assertEquals("Tapping Sign in twice quickly closes the app", older.description)
        assertNull(older.remoteId)                            // the stale link was released
        assertEquals(SyncState.PENDING_CREATE, older.syncState)  // and it is queued for re-upload
    }

    @Test
    fun `deleting an issue that never reached the server stays local`() = runTest {
        val dao = FakeDao()
        val api = FlakyApi(failures = 0)
        var syncRequests = 0
        val repo = IssueRepository(dao, api) { syncRequests++ }

        repo.create("Typo in footer", "", Priority.LOW)
        repo.delete(dao.all().single())

        assertTrue(dao.all().isEmpty())
        assertEquals(0, api.createCalls)
        assertEquals(1, syncRequests)   // only the create asked for a sync, not the delete
    }
}
