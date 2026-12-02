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

    @Query("SELECT * FROM issues WHERE syncState != 'SYNCED'")
    suspend fun pending(): List<Issue>                        // the outbox for sync
}
