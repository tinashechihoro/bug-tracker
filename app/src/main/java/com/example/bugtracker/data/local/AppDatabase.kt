package com.example.bugtracker.data.local

import android.content.Context
import androidx.room.*

@Database(entities = [Issue::class], version = 1, exportSchema = true)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun issueDao(): IssueDao

    companion object {
        @Volatile private var INSTANCE: AppDatabase? = null
        fun get(context: Context): AppDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(context, AppDatabase::class.java, "bugtracker.db")
                .build().also { INSTANCE = it }
        }
    }
}
