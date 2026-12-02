package com.example.bugtracker.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface IssueDao {
    @Query("SELECT * FROM issues WHERE syncState != 'PENDING_DELETE' ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<Issue>>                       // Read (observable)

    @Query("SELECT * FROM issues WHERE localId = :id")
    suspend fun getById(id: String): Issue?

    @Query("SELECT * FROM issues WHERE remoteId = :remoteId")
    suspend fun getByRemoteId(remoteId: Long): Issue?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(issue: Issue)                          // Create / Update

    @Query("UPDATE issues SET syncState = 'PENDING_DELETE', updatedAt = :now WHERE localId = :id")
    suspend fun markDeleted(id: String, now: Long)            // soft Delete (tombstone)

    @Query("DELETE FROM issues WHERE localId = :id")
    suspend fun hardDelete(id: String)

    /**
     * Releases [remoteId] from every row except [keepLocalId].
     *
     * remoteId carries a unique index, and upsert uses OnConflictStrategy.REPLACE,
     * so assigning an id that another row already holds makes SQLite DELETE that row.
     * Detaching first keeps the row and its contents, and re-queues it for upload.
     */
    @Query("UPDATE issues SET remoteId = NULL, syncState = 'PENDING_CREATE' " +
            "WHERE remoteId = :remoteId AND localId != :keepLocalId")
    suspend fun detachRemoteId(remoteId: Long, keepLocalId: String)

    @Query("SELECT * FROM issues WHERE syncState != 'SYNCED'")
    suspend fun pending(): List<Issue>                        // the outbox for sync
}
