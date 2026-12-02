package com.yunusemredogan.veresiye.domain.logic

/**
 * Ekran görüntüsü izni açılırken cihaz kimlik doğrulamasının (DeviceAuthenticator) sonucu.
 */
enum class ScreenshotAuthOutcome {
    SUCCEEDED,
    CANCELLED,
    NO_SCREEN_LOCK,
    FAILED,
}

/**
 * Anahtar etkileşimi sonucunda kullanıcıya gösterilecek kısa geri bildirim türü.
 */
enum class ScreenshotToggleFeedback {
    ENABLED,
    DISABLED,
    CANCELLED,
    NO_SCREEN_LOCK,
    FAILED,
    IGNORED_WHILE_LOCKED,
}

/**
 * Release ve debug sürümleri için pencere FLAG_SECURE karar kuralı.
 * - Debug sürümünde mevcut davranış korunur (FLAG_SECURE uygulanmaz).
 * - Release sürümünde uygulama kilitliyken veya ekran görüntüsü izni kapalıyken FLAG_SECURE aktiftir.
 */
object ScreenshotProtectionPolicy {

    fun shouldApplyFlagSecure(
        isDebugBuild: Boolean,
        allowScreenshots: Boolean,
        isAppLocked: Boolean,
    ): Boolean {
        if (isDebugBuild) return false
        if (isAppLocked) return true
        return !allowScreenshots
    }
}

/**
 * Yalnızca bellekte tutulan geçici "Ekran görüntüsüne izin ver" durum kontrolcüsü.
 * DataStore'a veya diske kesinlikle yazılmaz; her süreç başlangıcında kapalı başlar.
 * Uygulama kilitlendiğinde veya arka plana alındığında (ekran dönmesi hariç) otomatik kapanır.
 */
class ScreenshotAllowanceController {

    private var _allowScreenshots: Boolean = false

    val allowScreenshots: Boolean
        get() = _allowScreenshots

    fun onAuthResultForEnable(
        outcome: ScreenshotAuthOutcome,
        isAppLocked: Boolean,
    ): ScreenshotToggleFeedback {
        if (isAppLocked) {
            _allowScreenshots = false
            return ScreenshotToggleFeedback.IGNORED_WHILE_LOCKED
        }
        return when (outcome) {
            ScreenshotAuthOutcome.SUCCEEDED -> {
                _allowScreenshots = true
                ScreenshotToggleFeedback.ENABLED
            }
            ScreenshotAuthOutcome.CANCELLED -> {
                _allowScreenshots = false
                ScreenshotToggleFeedback.CANCELLED
            }
            ScreenshotAuthOutcome.NO_SCREEN_LOCK -> {
                _allowScreenshots = false
                ScreenshotToggleFeedback.NO_SCREEN_LOCK
            }
            ScreenshotAuthOutcome.FAILED -> {
                _allowScreenshots = false
                ScreenshotToggleFeedback.FAILED
            }
        }
    }

    fun disableWithoutAuth(): ScreenshotToggleFeedback {
        _allowScreenshots = false
        return ScreenshotToggleFeedback.DISABLED
    }

    /**
     * Ekran dönmesinde (isChangingConfigurations = true) anahtar durumu korunur;
     * gerçek arka plana geçişte (false) hemen kapatılır.
     */
    fun onAppBackgrounded(isChangingConfigurations: Boolean): Boolean {
        if (!isChangingConfigurations) {
            _allowScreenshots = false
        }
        return _allowScreenshots
    }

    /**
     * Uygulama kilitlendiğinde (açılış veya 60 sn arka plan kuralı dahil) otomatik kapatılır.
     */
    fun onLockStateChanged(isLocked: Boolean): Boolean {
        if (isLocked) {
            _allowScreenshots = false
        }
        return _allowScreenshots
    }

    fun shouldApplyFlagSecure(
        isDebugBuild: Boolean,
        isAppLocked: Boolean,
    ): Boolean = ScreenshotProtectionPolicy.shouldApplyFlagSecure(
        isDebugBuild = isDebugBuild,
        allowScreenshots = _allowScreenshots,
        isAppLocked = isAppLocked,
    )
}
