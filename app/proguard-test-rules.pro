# ==============================================================================
# Yalnızca R8'li androidTest APK'sı (testProguardFiles) için kurallar.
# Üretim release APK / AAB paketine KESİNLİKLE DAHİL OLMAZ.
# ==============================================================================

# 1) R8 duman testi sınıfı ve JUnit yaşam döngüsü / test metotlarının
#    test APK'sında AndroidJUnitRunner tarafından yansıma ile bulunabilmesi.
-keep class com.yunusemredogan.veresiye.R8ReleaseSmokeInstrumentedTest {
    public <init>();
    @org.junit.Before *;
    @org.junit.After *;
    @org.junit.Test *;
}

# 2) JUnit 4 @RunWith(AndroidJUnit4::class) ve @Test anotasyonlarının
#    test APK'sında korunması.
-keepattributes *Annotation*

# 3) Yalnızca androidTest bağımlılıklarından (Espresso/Guava) gelen derleme-zamanı
#    error_prone_annotations sınıfının Android çalışma zamanında bulunmayan
#    javax.lang.model.element.Modifier referansını bastırır (üretim APK'ya girmez).
-dontwarn javax.lang.model.element.Modifier
