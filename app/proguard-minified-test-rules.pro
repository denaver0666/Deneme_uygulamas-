# ==============================================================================
# YALNIZCA minifiedTest buildType'ı için R8 test çalıştırıcısı kuralları.
# Üretim release APK / AAB paketine ve app/proguard-rules.pro'ya DAHİL EDİLMEZ.
# Uygulamanın kendi sınıflarını (com.yunusemredogan.**) korumak için kural YOKTUR.
# ==============================================================================

# 1) Kotlin stdlib: AndroidJUnitRunner (TestDirCalculator.<init> -> kotlin.LazyKt),
#    androidx.test.*, kotlinx-coroutines-test ve test APK'sının ortak kullandığı
#    kotlin.* yardımcı sınıflarının (LazyKt, CollectionsKt, StringsKt, RangesKt,
#    SequencesKt, FilesKt, ComparisonsKt, IntrinsicsKt vb.) budanmasını önler.
-keep class kotlin.** { *; }
-dontwarn kotlin.**

# 2) Kotlin Coroutines: runTest { ... } (kotlinx-coroutines-test) ve work-testing
#    tarafından ortak kullanılan coroutine alt sınıfları/metotlarının
#    (SelectImplementation, DebugProbesImpl, AbstractCoroutine, BuildersKt vb.)
#    budanmasını önler.
-keep class kotlinx.coroutines.** { *; }
-dontwarn kotlinx.coroutines.**

# 3) AndroidX Tracing (yalnızca tek sınıf): androidx.test runner/monitor
#    tarafından kullanılan Trace.beginSection/endSection/forceEnableAppTracing
#    metotlarının budanmasını önler. Geniş androidx.** kuralı KULLANILMAZ.
-keep class androidx.tracing.Trace { *; }

# 4) WorkManager Test (yalnızca Configuration sınıfları): work-testing içindeki
#    TestListenableWorkerBuilder / WorkManagerTestInitHelper tarafından çağrılan
#    setExecutor, setTaskExecutor ve isUsingDefaultTaskExecutor metotlarının
#    budanmasını önler. Room/WorkManager/DataStore consumer kuralları maskelenmez.
-keep class androidx.work.Configuration { *; }
-keep class androidx.work.Configuration$Builder { *; }

# 5) WorkManager Test (work-testing-2.10.0) iç yardımcı sınıf/metotları:
#    - SynchronousExecutor: InstantWorkTaskExecutor.<init> (TestListenableWorkerBuilder)
#      tarafından doğrudan örneklendiği için tamamen budanması önlenir.
#    - WorkManagerImpl (closeDatabase, setDelegate) ve WorkSpecDao
#      (setNextScheduleTimeOverride): yalnızca work-testing (WorkManagerTestInitHelper,
#      TestScheduler) tarafından çağrılan budanmış 3 test yardımcı metodunu korur;
#      sınıfların geri kalanı ve androidx.work.impl.background.* karartılmaya devam eder.
-keep class androidx.work.impl.utils.SynchronousExecutor { *; }
-keepclassmembers class androidx.work.impl.WorkManagerImpl {
    public void closeDatabase();
    public static void setDelegate(androidx.work.impl.WorkManagerImpl);
}
-keepclassmembers class androidx.work.impl.model.WorkSpecDao {
    public abstract void setNextScheduleTimeOverride(java.lang.String, long);
}
