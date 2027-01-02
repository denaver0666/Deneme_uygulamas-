# ==============================================================================
# Veresiye Defteri — Üretim R8 / ProGuard Kuralları (1.2.3)
# ==============================================================================

# 1) Temkinli ilk R8 geçişi (AGP 9.1.1'de proguard-android.txt kaldırıldığı için
#    AGP'nin önerdiği birebir eşdeğer): kod/kaynak küçültme, karartma ve
#    mapping.txt aktiftir; agresif bytecode/sınıf birleştirme optimizasyonları
#    kapalı tutulur.
-dontoptimize

# 2) Play Console / Android Vitals çökme yığın izlerinin mapping.txt ile
#    satır numarası düzeyinde okunabilir çözülmesi (kaynak dosya adları gizli).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# 3) WorkManager arka plan görevi: yerel WorkManager DB'sinde sınıf adı metin
#    olarak saklanır ve yansıma ile örneklenir.
-keep class com.yunusemredogan.veresiye.data.notification.DueDebtCheckWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# 4) Room veritabanı ve KSP üretimi _Impl sınıfı: Room.databaseBuilder()
#    sınıf adına "_Impl" ekleyerek Class.forName ile yükler.
-keep class com.yunusemredogan.veresiye.data.local.VeresiyeDatabase
-keep class com.yunusemredogan.veresiye.data.local.VeresiyeDatabase_Impl {
    public <init>();
}

# 5) Kalıcı depolanan (.name / valueOf), şifreli yedeğe yazılan,
#    SavedStateHandle'da saklanan veya tanı kodu olarak gösterilen 5 enum.
-keep enum com.yunusemredogan.veresiye.domain.model.LedgerEntryType { *; }
-keep enum com.yunusemredogan.veresiye.domain.model.AccountType { *; }
-keep enum com.yunusemredogan.veresiye.domain.model.PaymentMethod { *; }
-keep enum com.yunusemredogan.veresiye.domain.csv.CsvExportType { *; }
-keep enum com.yunusemredogan.veresiye.domain.model.DatabaseErrorCode { *; }
