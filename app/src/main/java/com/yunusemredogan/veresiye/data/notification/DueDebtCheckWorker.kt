package com.yunusemredogan.veresiye.data.notification

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.yunusemredogan.veresiye.data.local.VeresiyeDatabaseProvider
import com.yunusemredogan.veresiye.data.local.toDomain
import com.yunusemredogan.veresiye.data.preferences.AppPreferencesRepository
import com.yunusemredogan.veresiye.domain.logic.DueDebtCalculator
import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import kotlinx.coroutines.CancellationException

/**
 * Günde bir kez çalışan yerel vade kontrol görevi.
 *
 * Güvenlik kuralları:
 * - Veritabanını ASLA yeni oluşturmaz, yeni anahtar üretmez, hiçbir dosyayı silmez/sıfırlamaz.
 * - Veritabanı kurulu değilse veya o an açılamıyorsa (örn. telefon kilitli / Keystore erişilemiyor)
 *   sessizce vazgeçer ve Result.success() döner.
 * - Bildirimde müşteri adı veya tutar asla gösterilmez.
 */
class DueDebtCheckWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val preferences = AppPreferencesRepository(applicationContext)
            val settings = preferences.getCurrentSettings()
            if (!settings.dueNotificationsEnabled) {
                DueNotificationHelper.cancelDueNotification(applicationContext)
                return Result.success()
            }

            if (!DueNotificationHelper.hasNotificationPermission(applicationContext)) {
                return Result.success()
            }

            val database = VeresiyeDatabaseProvider.openExistingEncryptedDatabaseOnly(
                context = applicationContext,
            ) ?: return Result.success()

            val activeCustomers = database.customerDao().getActiveCustomersOnce().map { it.toDomain() }
            val activeEntries = database.ledgerEntryDao().getActiveCustomerEntriesOnce().map { it.toDomain() }
            val todayUtcMidnight = LedgerDateUtil.todayUtcMidnightMillis()

            val evaluation = DueDebtCalculator.evaluate(
                customers = activeCustomers,
                entries = activeEntries,
                todayUtcMidnightMillis = todayUtcMidnight,
            )

            if (evaluation.hasDueDebts) {
                DueNotificationHelper.showPrivacySafeDueNotification(applicationContext)
            } else {
                DueNotificationHelper.cancelDueNotification(applicationContext)
            }

            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Arka plan görevi hata durumunda sessizce vazgeçer; veritabanına dokunmaz.
            Result.success()
        }
    }
}
