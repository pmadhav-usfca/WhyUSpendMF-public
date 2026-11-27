package com.whyuspendmf.app

import android.app.Application
import com.whyuspendmf.app.data.Db
import com.whyuspendmf.app.data.Notifier
import com.whyuspendmf.app.data.Repo
import com.whyuspendmf.app.data.SyncEngine
import com.whyuspendmf.app.work.SyncWorker

/** Owns the single encrypted database and sync engine shared by the screens and background sync. */
class WhyUSpendApp : Application() {
    val db: Db by lazy { Db.get(this) }
    val engine: SyncEngine by lazy { SyncEngine(db) }
    val repo: Repo by lazy { Repo(db) }

    override fun onCreate() {
        super.onCreate()
        Notifier.createChannel(this)
        SyncWorker.schedule(this)
    }
}
