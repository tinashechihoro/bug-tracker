package com.example.bugtracker.data.local

import androidx.room.*

enum class Priority { LOW, MEDIUM, HIGH, CRITICAL }
enum class Status { OPEN, IN_PROGRESS, RESOLVED, CLOSED }
enum class SyncState { SYNCED, PENDING_CREATE, PENDING_UPDATE, PENDING_DELETE }

@Entity(tableName = "issues", indices = [Index(value = ["remoteId"], unique = true)])
data class Issue(
    @PrimaryKey val localId: String = java.util.UUID.randomUUID().toString(), // created offline
    val remoteId: Long? = null,                 // assigned by the server after first sync
    val title: String,
    val description: String,
    val priority: Priority = Priority.MEDIUM,
    val status: Status = Status.OPEN,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(), // used for last-write-wins
    val syncState: SyncState = SyncState.PENDING_CREATE,
    val syncAttempts: Int = 0,
    val lastSyncError: String? = null
)

class Converters {   // Room stores enums as TEXT
    @TypeConverter fun fromPriority(p: Priority) = p.name
    @TypeConverter fun toPriority(s: String) = Priority.valueOf(s)
    @TypeConverter fun fromStatus(s: Status) = s.name
    @TypeConverter fun toStatus(s: String) = Status.valueOf(s)
    @TypeConverter fun fromSync(s: SyncState) = s.name
    @TypeConverter fun toSync(s: String) = SyncState.valueOf(s)
}
