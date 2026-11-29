package com.yunusemredogan.veresiye.ui.lock

import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

sealed interface DeviceAuthResult {
    data object Succeeded : DeviceAuthResult
    data object Cancelled : DeviceAuthResult
    data object Lockout : DeviceAuthResult
    data object TemporaryError : DeviceAuthResult
    data object NoScreenLock : DeviceAuthResult
}

/**
 * Telefonun yerleşik parmak izi, yüz tanıma veya ekran kilidini (PIN/desen/şifre)
 * androidx.biometric üzerinden çağırır. Ayrı bir uygulama PIN'i oluşturmaz.
 */
object DeviceAuthenticator {

    private const val WEAK_OR_CREDENTIAL =
        BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun isDeviceSecure(context: Context): Boolean {
        val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            ?: return false
        return keyguardManager.isDeviceSecure
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onResult: (DeviceAuthResult) -> Unit,
    ) {
        if (!isDeviceSecure(activity)) {
            onResult(DeviceAuthResult.NoScreenLock)
            return
        }

        val biometricManager = BiometricManager.from(activity)
        val allowedAuthenticators = when {
            biometricManager.canAuthenticate(WEAK_OR_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS -> {
                WEAK_OR_CREDENTIAL
            }
            biometricManager.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL) ==
                BiometricManager.BIOMETRIC_SUCCESS -> {
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            }
            else -> WEAK_OR_CREDENTIAL
        }

        val executor = ContextCompat.getMainExecutor(activity)
        var delivered = false
        fun deliverOnce(result: DeviceAuthResult) {
            if (!delivered) {
                delivered = true
                onResult(result)
            }
        }

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                deliverOnce(DeviceAuthResult.Succeeded)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                val mapped = when (errorCode) {
                    BiometricPrompt.ERROR_USER_CANCELED,
                    BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                    BiometricPrompt.ERROR_CANCELED,
                    -> DeviceAuthResult.Cancelled

                    BiometricPrompt.ERROR_LOCKOUT,
                    BiometricPrompt.ERROR_LOCKOUT_PERMANENT,
                    -> DeviceAuthResult.Lockout

                    BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL,
                    BiometricPrompt.ERROR_NO_BIOMETRICS,
                    -> if (!isDeviceSecure(activity)) {
                        DeviceAuthResult.NoScreenLock
                    } else {
                        DeviceAuthResult.TemporaryError
                    }

                    else -> DeviceAuthResult.TemporaryError
                }
                deliverOnce(mapped)
            }

            override fun onAuthenticationFailed() {
                // Tekil hatalı parmak izi/yüz okumasında sistem penceresi açık kalır ve kullanıcı
                // tekrar deneyebilir; kalıcı hata yalnızca onAuthenticationError ile gelir.
            }
        }

        try {
            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(allowedAuthenticators)
                .build()
            BiometricPrompt(activity, executor, callback).authenticate(promptInfo)
        } catch (_: Throwable) {
            val fallback = if (!isDeviceSecure(activity)) {
                DeviceAuthResult.NoScreenLock
            } else {
                DeviceAuthResult.TemporaryError
            }
            deliverOnce(fallback)
        }
    }

    fun openDeviceSecuritySettings(context: Context) {
        val primaryIntent = Intent(Settings.ACTION_SECURITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(primaryIntent)
        } catch (_: ActivityNotFoundException) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    },
                )
            } catch (_: ActivityNotFoundException) {
                // Cihaz ayarları açılamazsa çökme engellenir.
            }
        }
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    },
                )
            } catch (_: ActivityNotFoundException) {
                // Ayar ekranı bulunamazsa çökme engellenir.
            }
        }
    }
}
