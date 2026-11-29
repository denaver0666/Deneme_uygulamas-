package com.yunusemredogan.veresiye.data.notification

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Günlük yerel vade kontrol görevini ağ kısıtı olmadan (tamamen çevrimdışı) planlar ve iptal eder.
 */
object DueNotificationScheduler {

    const val UNIQUE_WORK_NAME = "veresiye_daily_due_debt_check"

    fun scheduleDailyCheck(context: Context) {
        val workRequest = PeriodicWorkRequestBuilder<DueDebtCheckWorker>(
            repeatInterval = 24L,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
        ).build()

        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest,
        )
    }

    fun cancelDailyCheck(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        DueNotificationHelper.cancelDueNotification(context.applicationContext)
    }
}
