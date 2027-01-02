package com.moneyflow.pulse.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.moneyflow.pulse.MoneyFlowApp

/** Posts due auto-recurring entries and sends bill, goal and budget reminders. */
class DailyWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as MoneyFlowApp
        SmsInbox.catchUp(app)
        app.repo.runDaily(System.currentTimeMillis())
        return Result.success()
    }
}
