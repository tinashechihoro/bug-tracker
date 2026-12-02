package com.example.bugtracker

import com.example.bugtracker.data.IssueRepository
import com.example.bugtracker.data.local.Issue
import com.example.bugtracker.data.local.Priority
import com.example.bugtracker.data.local.SyncState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
