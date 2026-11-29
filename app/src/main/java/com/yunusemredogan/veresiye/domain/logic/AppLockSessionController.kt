package com.yunusemredogan.veresiye.domain.logic

enum class LockAuthFailureReason {
    NONE,
    USER_CANCELLED,
    TEMPORARY_ERROR,
    LOCKOUT,
    HARDWARE_UNAVAILABLE,
}

/**
 * Uygulama kilidi kurtarma politikası:
 * "Kilidi Kapat ve Deftere Gir" seçeneği YALNIZCA telefonda gerçekten hiçbir ekran kilidi
 * tanımlı değilse (KeyguardManager.isDeviceSecure == false) gösterilir.
 * Geçici biyometrik hata, çok fazla yanlış deneme (lockout), donanım hatası veya iptal
 * durumlarında ASLA gösterilmez.
 */
object AppLockRecoveryPolicy {

    fun canShowDisableLockRecovery(
        isDeviceSecure: Boolean,
        failureReason: LockAuthFailureReason = LockAuthFailureReason.NONE,
    ): Boolean {
        return !isDeviceSecure
    }
}

/**
 * Uygulama kilidinin açılış, arka plan zaman aşımı (> 60 sn) ve ekran döndürme
 * durumlarını saat bağımsız ve deterministik biçimde yönetir.
 */
class AppLockSessionController(
    private val clockMillisProvider: () -> Long,
    val lockTimeoutMillis: Long = DEFAULT_LOCK_TIMEOUT_MILLIS,
) {
    var isLockEnabled: Boolean = false
        private set

    var isLocked: Boolean = false
        private set

    var hasInitializedStartupState: Boolean = false
        private set

    private var backgroundedAtMillis: Long? = null

    fun onPreferencesLoaded(lockEnabled: Boolean): Boolean {
        if (!hasInitializedStartupState) {
            hasInitializedStartupState = true
            isLockEnabled = lockEnabled
            isLocked = lockEnabled
            backgroundedAtMillis = null
            return isLocked
        }

        isLockEnabled = lockEnabled
        if (!lockEnabled) {
            isLocked = false
            backgroundedAtMillis = null
        }
        return isLocked
    }

    fun onAppBackgrounded(isChangingConfigurations: Boolean) {
        if (isChangingConfigurations) {
            return
        }
        if (!isLockEnabled || isLocked) {
            return
        }
        backgroundedAtMillis = clockMillisProvider()
    }

    /**
     * Uygulama öne geldiğinde kilitlenip kilitlenmeyeceğini değerlendirir.
     * Arka planda geçirilen süre kesin olarak 60 saniyeden uzunsa (> 60.000 ms) kilitler.
     * 60 saniye ve daha kısa sürelerde kilitlemez.
     */
    fun onAppForegrounded(): Boolean {
        val bgAt = backgroundedAtMillis
        backgroundedAtMillis = null

        if (!isLockEnabled) {
            isLocked = false
            return false
        }
        if (isLocked) {
            return true
        }
        if (bgAt != null) {
            val elapsedMillis = clockMillisProvider() - bgAt
            if (elapsedMillis > lockTimeoutMillis || elapsedMillis < 0L) {
                isLocked = true
                return true
            }
        }
        return false
    }

    fun onUnlockSucceeded() {
        isLocked = false
        backgroundedAtMillis = null
    }

    fun onLockSettingChanged(enabled: Boolean) {
        hasInitializedStartupState = true
        isLockEnabled = enabled
        backgroundedAtMillis = null
        if (!enabled) {
            isLocked = false
        }
    }

    companion object {
        const val DEFAULT_LOCK_TIMEOUT_MILLIS = 60_000L
    }
}
