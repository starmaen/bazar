package com.bazar.app

import android.app.Application
import com.bazar.app.data.AppDatabase
import com.bazar.app.data.Repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BazarApp : Application() {
    lateinit var repo: Repository
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        repo = Repository(AppDatabase.get(this))
        appScope.launch { repo.ensureSeed() }
    }
}
