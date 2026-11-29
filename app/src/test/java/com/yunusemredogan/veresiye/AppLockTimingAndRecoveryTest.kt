package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.data.security.DatabaseKeyManager
import com.yunusemredogan.veresiye.data.security.DatabaseKeyResult
import com.yunusemredogan.veresiye.data.security.KeyCipher
import com.yunusemredogan.veresiye.domain.logic.AppLockRecoveryPolicy
import com.yunusemredogan.veresiye.domain.logic.AppLockSessionController
import com.yunusemredogan.veresiye.domain.logic.LockAuthFailureReason
import com.yunusemredogan.veresiye.domain.model.DatabaseErrorCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AppLockTimingAndRecoveryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun lockDisabled_neverLocksOnStartupOrAfterLongBackground() {
        var now = 1_000L
        val controller = AppLockSessionController(clockMillisProvider = { now })

        assertFalse(controller.onPreferencesLoaded(lockEnabled = false))
        assertFalse(controller.isLocked)

        controller.onAppBackgrounded(isChangingConfigurations = false)
        now += 120_000L
        assertFalse(controller.onAppForegrounded())
        assertFalse(controller.isLocked)
    }

    @Test
    fun lockEnabled_locksOnStartupAndOnlyAfterStrictlyMoreThan60SecondsInBackground() {
        var now = 10_000L
        val controller = AppLockSessionController(clockMillisProvider = { now })

        // Açılışta kilitli başlamalı
        assertTrue(controller.onPreferencesLoaded(lockEnabled = true))
        assertTrue(controller.isLocked)

        // Kilit açılınca kilit kalkar
        controller.onUnlockSucceeded()
        assertFalse(controller.isLocked)

        // 59.999 ms arka planda kalma -> kilitlemez
        controller.onAppBackgrounded(isChangingConfigurations = false)
        now += 59_999L
        assertFalse(controller.onAppForegrounded())
        assertFalse(controller.isLocked)

        // Tam 60.000 ms (60 saniye) -> "60 saniyeden uzun" şartı oluşmadı -> kilitlemez
        controller.onAppBackgrounded(isChangingConfigurations = false)
        now += 60_000L
        assertFalse(controller.onAppForegrounded())
        assertFalse(controller.isLocked)

        // 60.001 ms (> 60 saniye) -> KİLİTLER
        controller.onAppBackgrounded(isChangingConfigurations = false)
        now += 60_001L
        assertTrue(controller.onAppForegrounded())
        assertTrue(controller.isLocked)

        // Kilitli haldeyken tekrar öne gelince kilitli kalır
        assertTrue(controller.onAppForegrounded())
        assertTrue(controller.isLocked)
    }

    @Test
    fun screenRotation_doesNotStartBackgroundTimerOrRelock() {
        var now = 5_000L
        val controller = AppLockSessionController(clockMillisProvider = { now })

        controller.onPreferencesLoaded(lockEnabled = true)
        controller.onUnlockSucceeded()
        assertFalse(controller.isLocked)

        // Ekran döndürmede isChangingConfigurations = true gelir
        controller.onAppBackgrounded(isChangingConfigurations = true)
        now += 120_000L
        assertFalse(controller.onAppForegrounded())
        assertFalse("Ekran döndürmede tekrar kilit sorulmamalıdır", controller.isLocked)
    }

    @Test
    fun togglingLockSettingInSettings_updatesSessionCleanly() {
        var now = 2_000L
        val controller = AppLockSessionController(clockMillisProvider = { now })
        controller.onPreferencesLoaded(lockEnabled = false)

        // Kullanıcı ayarlardan doğrulamayla kilidi açar -> o an tekrar kilitlemez
        controller.onLockSettingChanged(enabled = true)
        assertTrue(controller.isLockEnabled)
        assertFalse(controller.isLocked)

        // Sonra 61 saniye arka plana gidince kilitler
        controller.onAppBackgrounded(isChangingConfigurations = false)
        now += 61_000L
        assertTrue(controller.onAppForegrounded())
        assertTrue(controller.isLocked)

        // Kilidi kapatınca kilitli durum da kapanır
        controller.onLockSettingChanged(enabled = false)
        assertFalse(controller.isLockEnabled)
        assertFalse(controller.isLocked)
    }

    @Test
    fun recoveryDisableOption_isAllowedOnlyWhenDeviceHasNoScreenLock() {
        // Yalnızca KeyguardManager.isDeviceSecure == false olduğunda true
        assertTrue(
            AppLockRecoveryPolicy.canShowDisableLockRecovery(
                isDeviceSecure = false,
                failureReason = LockAuthFailureReason.NONE,
            ),
        )

        // Telefon kilidi varken (isDeviceSecure == true) HİÇBİR hata/iptal/lockout durumunda görünmez
        for (reason in LockAuthFailureReason.entries) {
            assertFalse(
                "isDeviceSecure=true iken $reason durumunda kurtarma seçeneği asla görünmemelidir",
                AppLockRecoveryPolicy.canShowDisableLockRecovery(
                    isDeviceSecure = true,
                    failureReason = reason,
                ),
            )
        }
    }

    @Test
    fun readExistingDatabaseKeyOnly_neverCreatesOrDeletesFilesWhenNotInitialized() {
        val keyDir = tempFolder.newFolder("bg_worker_keys")
        val fakeCipher = object : KeyCipher {
            override fun encrypt(plaintext: ByteArray): ByteArray = plaintext.copyOf()
            override fun decrypt(wrappedBytes: ByteArray): ByteArray = wrappedBytes.copyOf()
        }

        // Kurulum hiç yapılmamışken
        var dbExists = false
        val manager = DatabaseKeyManager(
            keyDirectory = keyDir,
            databaseFilesExist = { dbExists },
            cipher = fakeCipher,
        )

        val resultBeforeSetup = manager.readExistingDatabaseKeyOnly()
        assertEquals(DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_DB_MISSING), resultBeforeSetup)
        assertTrue("Arka plan okuması hiçbir dosya oluşturmamalıdır", keyDir.listFiles().orEmpty().isEmpty())

        // Normal ilk kurulum yapılsın
        val created = manager.getOrCreateDatabaseKey()
        assertTrue(created is DatabaseKeyResult.Success)
        dbExists = true
        assertTrue(manager.markSetupCompleted())

        // Bir .tmp dosyası olsa bile salt-okunur okuma hiçbir dosyayı silmemeli
        val tempArtifact = File(keyDir, "${DatabaseKeyManager.DEFAULT_KEY_FILE_NAME}.tmp")
        tempArtifact.writeBytes(byteArrayOf(1, 2, 3))

        val readOnly = manager.readExistingDatabaseKeyOnly()
        assertTrue(readOnly is DatabaseKeyResult.Success)
        assertTrue("Salt-okunur okuma dosya silmemelidir", tempArtifact.exists())
    }
}
