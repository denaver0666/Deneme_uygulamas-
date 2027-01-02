import java.io.StringReader
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
}

val versionPropsText = providers
  .fileContents(rootProject.layout.projectDirectory.file("version.properties"))
  .asText
  .orElse(providers.provider { error("version.properties bulunamadı.") })
  .get()
val versionProps = Properties().apply { load(StringReader(versionPropsText)) }
val appVersionName = versionProps.getProperty("VERSION_NAME")?.trim()
  ?.takeIf { it.isNotEmpty() }
  ?: error("version.properties içinde VERSION_NAME tanımlı değil.")
val versionParts = appVersionName.split(".")
require(versionParts.size == 3) {
  "VERSION_NAME '$appVersionName' geçersiz; MAJOR.MINOR.PATCH biçiminde olmalıdır (ör. 1.0.1)."
}
val versionMajor = versionParts[0].toIntOrNull()
  ?: error("VERSION_NAME major değeri geçersiz: '$appVersionName'")
val versionMinor = versionParts[1].toIntOrNull()
  ?: error("VERSION_NAME minor değeri geçersiz: '$appVersionName'")
val versionPatch = versionParts[2].toIntOrNull()
  ?: error("VERSION_NAME patch değeri geçersiz: '$appVersionName'")
require(versionMajor >= 0 && versionMinor in 0..99 && versionPatch in 0..99) {
  "VERSION_NAME '$appVersionName' aralık dışında; minor ve patch 0..99 olmalıdır."
}
val computedVersionCode = versionMajor * 10000 + versionMinor * 100 + versionPatch

android {
  namespace = "com.yunusemredogan.veresiye"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.yunusemredogan.veresiye"
    minSdk = 24
    targetSdk = 36
    versionCode = computedVersionCode
    versionName = appVersionName

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  testBuildType = (findProperty("testBuildType") as String?) ?: "debug"

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      ndk {
        debugSymbolLevel = "SYMBOL_TABLE"
      }
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
    create("minifiedTest") {
      initWith(getByName("release"))
      signingConfig = signingConfigs.getByName("debugConfig")
      matchingFallbacks += listOf("release")
      proguardFiles("proguard-minified-test-rules.pro")
      testProguardFiles("proguard-test-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  sourceSets {
    getByName("androidTest").assets.srcDirs("$projectDir/schemas")
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

ksp {
  arg("room.schemaLocation", "$projectDir/schemas")
  arg("room.incremental", "true")
  arg("room.generateKotlin", "true")
}

// 2. Aşama: Yerel UI + Room + SQLCipher + SQLite bağımlılıkları aktiftir.
// Firebase, ağ (Retrofit/OkHttp), reklam, analiz ve yapay zekâ kütüphaneleri yoktur.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)

  // 2. Aşama: Şifreli yerel veritabanı (Room + SQLCipher + SQLite)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.sqlcipher.android)
  implementation(libs.androidx.sqlite.ktx)
  "ksp"(libs.androidx.room.compiler)

  // 3. Aşama: Ekranlar arası gezinme
  implementation(libs.androidx.navigation.compose)

  // 4. Aşama: Yerel ayarlar (DataStore), telefon kilidi (Biometric) ve günlük yerel vade kontrolü (WorkManager)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.fragment.ktx)
  implementation(libs.androidx.work.runtime.ktx)

  testImplementation(libs.androidx.compose.material.icons.extended)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  androidTestImplementation(libs.androidx.work.testing)
  androidTestImplementation(libs.androidx.room.testing)
  androidTestImplementation(libs.kotlinx.coroutines.test)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
}
