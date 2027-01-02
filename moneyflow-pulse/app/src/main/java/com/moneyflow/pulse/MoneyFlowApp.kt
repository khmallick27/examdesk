package com.moneyflow.pulse

import android.app.Application
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.moneyflow.pulse.data.AppDatabase
import com.moneyflow.pulse.data.Repository
import com.moneyflow.pulse.data.SettingsStore
import com.moneyflow.pulse.notify.DailyWorker
import com.moneyflow.pulse.notify.Notifier
import com.moneyflow.pulse.notify.SmsInbox
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** WorkManager is initialised on demand (Configuration.Provider) instead of through the startup provider. */
class MoneyFlowApp : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration get() = Configuration.Builder().build()

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val db by lazy { AppDatabase.build(this) }
    val settings by lazy { SettingsStore(this) }
    val repo by lazy { Repository(db, settings, Notifier(this)) }

    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        scope.launch { repo.ensureSeeded(); SmsInbox.catchUp(this@MoneyFlowApp); repo.runDaily(System.currentTimeMillis()) }
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "daily", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<DailyWorker>(6, TimeUnit.HOURS).build(),
        )
    }
}
