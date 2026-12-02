# Bug Tracker (Android)

An offline-first issue tracker for a development team, in the spirit of GitHub Issues
or Jira Mobile. Every create, read, update and delete works with no network; changes
are queued locally and reconciled with the server once connectivity returns.

## Architecture

```
UI (Jetpack Compose)  ->  ViewModel  ->  IssueRepository  ->  Room  (single source of truth)
                                                          \
                                                           ->  Retrofit  (outbox drain + pull)
```

The UI never calls Retrofit. It observes Room through a `Flow`, so a write is visible
immediately and the network is a background detail.

| Layer | Component | Responsibility |
|---|---|---|
| Local | `Issue`, `Converters` | Entity: title, description, priority, status, createdAt |
| Local | `IssueDao` | CRUD + the `pending()` outbox query |
| Local | `AppDatabase` | Room database, schema exported to `app/schemas/` |
| Remote | `IssueApi`, `IssueDto` | Retrofit endpoints (GET/POST/PUT/DELETE) |
| Remote | `FakeServerInterceptor` | In-app REST backend so the demo runs with no server |
| Sync | `IssueRepository` | Outbox drain, conflict handling, last-write-wins pull |
| Sync | `SyncWorker` | WorkManager job with exponential backoff |
| UI | `IssueListViewModel`, `IssueFormViewModel` | State holders; drafts kept in `SavedStateHandle` |

## Offline model

Each row carries a `syncState` (`SYNCED`, `PENDING_CREATE`, `PENDING_UPDATE`,
`PENDING_DELETE`), a `syncAttempts` counter and the `lastSyncError`. `IssueDao.pending()`
is the outbox. A delete on a never-synced row is removed outright; a delete on a synced
row becomes a tombstone so the server learns about it.

## Build and run

```bash
echo "sdk.dir=D:/android-sdk" > local.properties
./gradlew :app:assembleDebug :app:testDebugUnitTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Toggle the **Online/Offline** switch in the app bar to simulate loss of connectivity
and watch the retry counter climb on each queued change.

## Branching model

`main` is always releasable. Work happens on `feature/*`, urgent repairs on `hotfix/*`,
and each release is tagged (`v1.0`, `v1.1`).
