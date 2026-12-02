package com.example.bugtracker.data.sync

import android.content.Context
import androidx.work.*
import com.example.bugtracker.data.IssueRepository
import com.example.bugtracker.data.SyncScheduler
import java.io.IOException
import java.util.concurrent.TimeUnit

class SyncWorker(
    ctx: Context,
    params: WorkerParameters,
    private val repo: IssueRepository          // supplied by a WorkerFactory (e.g. Hilt)
) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result = try {
        when {
            repo.sync() -> Result.success()
            runAttemptCount < MAX_ATTEMPTS -> Result.retry()   // WorkManager applies the backoff
            else -> Result.failure()                            // items stay PENDING for the next trigger
        }
    } catch (e: IOException) {
        if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
    }

    companion object {
        private const val MAX_ATTEMPTS = 5
        private const val NAME = "issue-sync"

        fun scheduler(context: Context) = SyncScheduler {
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS) // 30 s, 60 s, 120 s ...
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
