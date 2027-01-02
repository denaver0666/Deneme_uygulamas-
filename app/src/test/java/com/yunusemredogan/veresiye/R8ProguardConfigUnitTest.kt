package com.yunusemredogan.veresiye

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Üretim R8 / ProGuard kurallarının (`app/proguard-rules.pro`) yalnızca gerekli ve dar
 * kuralları içerdiğini, geniş paket koruma veya test kuralı sızmadığını doğrulayan birim testi.
 */
class R8ProguardConfigUnitTest {

    private fun readActiveProductionRules(): List<String> {
        val proguardFile = listOf(File("proguard-rules.pro"), File("app/proguard-rules.pro"))
            .firstOrNull { it.isFile }
            ?: error("app/proguard-rules.pro bulunamadı")

        return proguardFile.readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
    }

    @Test
    fun `production proguard rules enable conservative dontoptimize and readable stacktraces`() {
        val activeRules = readActiveProductionRules()
        val joined = activeRules.joinToString("\n")

        assertTrue(
            "1.2.3 temkinli ilk R8 geçişi için -dontoptimize tanımlı olmalıdır",
            activeRules.any { it == "-dontoptimize" },
        )
        assertTrue(
            "Play Console yığın izi çözümü için SourceFile,LineNumberTable korunmalıdır",
            joined.contains("-keepattributes SourceFile,LineNumberTable"),
        )
        assertTrue(
            "Kaynak dosya adlarını gizlemek için -renamesourcefileattribute SourceFile tanımlı olmalıdır",
            joined.contains("-renamesourcefileattribute SourceFile"),
        )
    }

    @Test
    fun `production proguard rules keep DueDebtCheckWorker Room DB and all persisted enums`() {
        val joined = readActiveProductionRules().joinToString("\n")

        val requiredTargets = listOf(
            "com.yunusemredogan.veresiye.data.notification.DueDebtCheckWorker",
            "com.yunusemredogan.veresiye.data.local.VeresiyeDatabase",
            "com.yunusemredogan.veresiye.data.local.VeresiyeDatabase_Impl",
            "-keep enum com.yunusemredogan.veresiye.domain.model.LedgerEntryType",
            "-keep enum com.yunusemredogan.veresiye.domain.model.AccountType",
            "-keep enum com.yunusemredogan.veresiye.domain.model.PaymentMethod",
            "-keep enum com.yunusemredogan.veresiye.domain.csv.CsvExportType",
            "-keep enum com.yunusemredogan.veresiye.domain.model.DatabaseErrorCode",
        )

        for (target in requiredTargets) {
            assertTrue(
                "app/proguard-rules.pro içinde '$target' kuralı bulunmalıdır",
                joined.contains(target),
            )
        }
    }

    @Test
    fun `production proguard rules avoid broad package keep wildcards and test rules`() {
        val activeRules = readActiveProductionRules()
        val joined = activeRules.joinToString("\n")

        assertFalse(
            "Geniş paket koruma kuralı (com.yunusemredogan.**) R8 küçültmesini bozar, yasaktır",
            joined.contains("com.yunusemredogan.**"),
        )
        assertFalse(
            "Geniş alt paket koruma kuralı (com.yunusemredogan.veresiye.**) yasaktır",
            joined.contains("com.yunusemredogan.veresiye.**"),
        )
        assertFalse(
            "Üretim proguard-rules.pro içinde kotlin.** koruma kuralı olmamalıdır",
            joined.contains("kotlin.**"),
        )
        assertFalse(
            "Üretim proguard-rules.pro içinde kotlinx.coroutines.** koruma kuralı olmamalıdır",
            joined.contains("kotlinx.coroutines.**"),
        )
        assertFalse(
            "Üretim proguard-rules.pro içinde work-testing kuralları (SynchronousExecutor / WorkManagerImpl / WorkSpecDao) olmamalıdır",
            joined.contains("SynchronousExecutor") ||
                joined.contains("androidx.work.impl.WorkManagerImpl") ||
                joined.contains("androidx.work.impl.model.WorkSpecDao"),
        )
        assertFalse(
            "Test sınıfları üretim proguard-rules.pro dosyasına sızmamalıdır",
            joined.contains("InstrumentedTest") || joined.contains("org.junit"),
        )
    }

    @Test
    fun `minifiedTest runner proguard rules file exists and keeps only test runner libraries`() {
        val runnerFile = listOf(
            File("proguard-minified-test-rules.pro"),
            File("app/proguard-minified-test-rules.pro"),
        ).firstOrNull { it.isFile }
            ?: error("app/proguard-minified-test-rules.pro bulunamadı")

        val activeRules = runnerFile.readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
        val joined = activeRules.joinToString("\n")

        assertTrue(
            "AndroidJUnitRunner için kotlin.** koruma kuralı tanımlı olmalıdır",
            joined.contains("-keep class kotlin.** { *; }"),
        )
        assertTrue(
            "coroutines-test / work-testing için kotlinx.coroutines.** koruma kuralı tanımlı olmalıdır",
            joined.contains("-keep class kotlinx.coroutines.** { *; }"),
        )
        assertTrue(
            "TestListenableWorkerBuilder (InstantWorkTaskExecutor) için SynchronousExecutor korunmalıdır",
            joined.contains("-keep class androidx.work.impl.utils.SynchronousExecutor { *; }"),
        )
        assertTrue(
            "work-testing için WorkManagerImpl test yardımcı metotları (closeDatabase, setDelegate) korunmalıdır",
            joined.contains("-keepclassmembers class androidx.work.impl.WorkManagerImpl") &&
                joined.contains("public void closeDatabase();") &&
                joined.contains("public static void setDelegate(androidx.work.impl.WorkManagerImpl);"),
        )
        assertTrue(
            "work-testing için WorkSpecDao.setNextScheduleTimeOverride metodu korunmalıdır",
            joined.contains("-keepclassmembers class androidx.work.impl.model.WorkSpecDao") &&
                joined.contains("public abstract void setNextScheduleTimeOverride(java.lang.String, long);"),
        )
        assertFalse(
            "minifiedTest kuralları uygulamanın kendi sınıflarını (com.yunusemredogan.**) korumamalıdır",
            joined.contains("com.yunusemredogan.**") || joined.contains("com.yunusemredogan.veresiye.**"),
        )
        assertFalse(
            "Geniş androidx.** / androidx.room.* / androidx.work.impl.background.* kuralları üretim davranışını maskeleyeceği için yasaktır",
            joined.contains("androidx.**") ||
                joined.contains("androidx.room.") ||
                joined.contains("androidx.work.impl.background."),
        )
    }
}
