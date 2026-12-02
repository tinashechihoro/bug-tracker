package com.example.bugtracker

import android.app.Application
import android.content.Context
import androidx.work.*
import com.example.bugtracker.data.IssueRepository
import com.example.bugtracker.data.local.AppDatabase
import com.example.bugtracker.data.remote.FakeServerInterceptor
import com.example.bugtracker.data.remote.IssueApi
import com.example.bugtracker.data.sync.SyncWorker
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Manual dependency container (a small app does not need Hilt). */
class BugTrackerApp : Application(), Configuration.Provider {

    lateinit var repository: IssueRepository
        private set

    override fun onCreate() {
        super.onCreate()
        val db = AppDatabase.get(this)
        // The demo talks to an in-app fake backend so it runs without a server.
        // Replace FakeServerInterceptor with a real base URL to use a live API.
        val client = OkHttpClient.Builder().addInterceptor(FakeServerInterceptor).build()
        val api = Retrofit.Builder()
            .baseUrl("https://bugtracker.example.com/api/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(IssueApi::class.java)
        repository = IssueRepository(db.issueDao(), api, SyncWorker.scheduler(this))
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(object : WorkerFactory() {
            override fun createWorker(ctx: Context, name: String, params: WorkerParameters) =
                if (name == SyncWorker::class.java.name) SyncWorker(ctx, params, repository) else null
        }).build()
}
