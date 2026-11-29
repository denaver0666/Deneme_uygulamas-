package com.yunusemredogan.veresiye

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import com.yunusemredogan.veresiye.data.local.VeresiyeDatabase
import com.yunusemredogan.veresiye.data.local.VeresiyeDatabaseProvider
import com.yunusemredogan.veresiye.data.notification.DueDebtCheckWorker
import com.yunusemredogan.veresiye.data.notification.DueNotificationScheduler
import com.yunusemredogan.veresiye.data.security.DatabaseKeyManager
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Gerçek Android emülatöründe:
 * 1. Manifestte INTERNET, ACCESS_NETWORK_STATE ve FOREGROUND_SERVICE izinlerinin bulunmadığını,
 * 2. ACCESS_NETWORK_STATE kaldırılmışken gerçek WorkManager'ın planlama/sorgulama/iptal
 *    sırasında çökmediğini,
 * 3. DueDebtCheckWorker'ın kurulu veritabanı yokken sessizce çıkıp yeni DB/anahtar üretmediğini
 * doğrular.
 */
@RunWith(AndroidJUnit4::class)
class WorkManagerOfflineInstrumentedTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        DueNotificationScheduler.cancelDailyCheck(context)
    }

    @Test
    fun mergedManifest_excludesInternetAccessNetworkStateAndForegroundService() {
        val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        }
        val permissions = packageInfo.requestedPermissions?.toSet().orEmpty()

        assertFalse("INTERNET izni asla eklenmemelidir", permissions.contains("android.permission.INTERNET"))
        assertFalse(
            "ACCESS_NETWORK_STATE izni manifestte olmamalıdır",
            permissions.contains("android.permission.ACCESS_NETWORK_STATE"),
        )
        assertFalse(
            "Kullanılmayan FOREGROUND_SERVICE izni manifestte olmamalıdır",
            permissions.contains("android.permission.FOREGROUND_SERVICE"),
        )
        assertTrue(
            "POST_NOTIFICATIONS izni manifestte tanımlı olmalıdır",
            permissions.contains("android.permission.POST_NOTIFICATIONS"),
        )
    }

    @Test
    fun workManager_schedulesQueriesAndCancelsWithoutAccessNetworkStatePermission() {
        // Gerçek WorkManager başlatma, günlük görev planlama, sorgulama ve iptal
        DueNotificationScheduler.scheduleDailyCheck(context)

        val workInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(DueNotificationScheduler.UNIQUE_WORK_NAME)
            .get()
        assertTrue(
            "Günlük vade görevi WorkManager'da planlanmış olmalıdır",
            workInfos.isNotEmpty(),
        )

        DueNotificationScheduler.cancelDailyCheck(context)
    }

    @Test
    fun dueDebtCheckWorker_silentlySucceedsWithoutCreatingDatabaseWhenUninitialized() = runTest {
        VeresiyeDatabaseProvider.clearCachedInstanceForTesting()

        val dbExistedBefore = VeresiyeDatabaseProvider.hasAnyDatabaseFiles(
            context,
            VeresiyeDatabase.DATABASE_NAME,
        )
        val keyFile = File(context.noBackupFilesDir, DatabaseKeyManager.DEFAULT_KEY_FILE_NAME)
        val keyExistedBefore = keyFile.exists()

        val worker = TestListenableWorkerBuilder<DueDebtCheckWorker>(context).build()
        val result = worker.doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        if (!dbExistedBefore) {
            assertFalse(
                "Arka plan görevi olmayan veritabanını yeni oluşturmamalıdır",
                VeresiyeDatabaseProvider.hasAnyDatabaseFiles(context, VeresiyeDatabase.DATABASE_NAME),
            )
        }
        if (!keyExistedBefore) {
            assertFalse(
                "Arka plan görevi olmayan anahtar dosyasını yeni oluşturmamalıdır",
                keyFile.exists(),
            )
        }
    }
}
