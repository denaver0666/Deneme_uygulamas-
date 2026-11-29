package com.yunusemredogan.veresiye.ui.lock

import android.app.Application
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.data.notification.DueNotificationScheduler
import com.yunusemredogan.veresiye.data.preferences.AppPreferencesRepository
import com.yunusemredogan.veresiye.data.preferences.AppSettingsStore
import com.yunusemredogan.veresiye.domain.logic.AppLockRecoveryPolicy
import com.yunusemredogan.veresiye.domain.logic.AppLockSessionController
import com.yunusemredogan.veresiye.domain.logic.LockAuthFailureReason
import com.yunusemredogan.veresiye.domain.logic.runCatchingSafe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AppLockAndSettingsUiState(
    val isSettingsLoaded: Boolean = false,
    val appLockEnabled: Boolean = false,
    val dueNotificationsEnabled: Boolean = false,
    val lastBackupAtMillis: Long? = null,
    val isLocked: Boolean = false,
    val isDeviceSecure: Boolean = true,
    val lockFailureReason: LockAuthFailureReason = LockAuthFailureReason.NONE,
    val lockPromptRequestId: Int = 0,
    val showNoScreenLockSettingsWarning: Boolean = false,
    val showNotificationPermissionDeniedWarning: Boolean = false,
    @StringRes val settingsMessageRes: Int? = null,
) {
    /**
     * "Kilidi Kapat ve Deftere Gir" seçeneği YALNIZCA telefonda gerçekten hiç ekran kilidi
     * yoksa (KeyguardManager.isDeviceSecure == false) görünür.
     */
    val canShowDisableLockRecovery: Boolean
        get() = AppLockRecoveryPolicy.canShowDisableLockRecovery(
            isDeviceSecure = isDeviceSecure,
            failureReason = lockFailureReason,
        )
}

class AppLockViewModel(
    application: Application,
    private val settingsStore: AppSettingsStore = AppPreferencesRepository(application),
    clockMillisProvider: () -> Long = { SystemClock.elapsedRealtime() },
    private val scheduleDailyWork: () -> Unit = { DueNotificationScheduler.scheduleDailyCheck(application) },
    private val cancelDailyWork: () -> Unit = { DueNotificationScheduler.cancelDailyCheck(application) },
) : AndroidViewModel(application) {

    private val sessionController = AppLockSessionController(clockMillisProvider = clockMillisProvider)

    private val _uiState = MutableStateFlow(
        AppLockAndSettingsUiState(
            isDeviceSecure = DeviceAuthenticator.isDeviceSecure(application),
        ),
    )
    val uiState: StateFlow<AppLockAndSettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settingsStore.settingsFlow.collect { settings ->
                val wasLoaded = _uiState.value.isSettingsLoaded
                val locked = sessionController.onPreferencesLoaded(settings.appLockEnabled)
                val deviceSecure = DeviceAuthenticator.isDeviceSecure(getApplication())

                _uiState.update { current ->
                    val shouldAutoPrompt = !wasLoaded && locked && deviceSecure
                    current.copy(
                        isSettingsLoaded = true,
                        appLockEnabled = settings.appLockEnabled,
                        dueNotificationsEnabled = settings.dueNotificationsEnabled,
                        lastBackupAtMillis = settings.lastBackupAtMillis,
                        isLocked = locked,
                        isDeviceSecure = deviceSecure,
                        lockPromptRequestId = if (shouldAutoPrompt) {
                            current.lockPromptRequestId + 1
                        } else {
                            current.lockPromptRequestId
                        },
                    )
                }
            }
        }
    }

    /**
     * Ayarlar'daki kilit doğrulama penceresi açıkken bile uygulama arka plana alınırsa
     * zaman damgası her zaman kaydedilir; 60 saniye kuralı asla atlanmaz.
     */
    fun onAppBackgrounded(isChangingConfigurations: Boolean) {
        sessionController.onAppBackgrounded(isChangingConfigurations = isChangingConfigurations)
    }

    fun onAppForegrounded(isDeviceSecure: Boolean) {
        val wasLocked = _uiState.value.isLocked
        val nowLocked = sessionController.onAppForegrounded()

        _uiState.update { current ->
            val becameLocked = !wasLocked && nowLocked
            val shouldPrompt = becameLocked && isDeviceSecure
            current.copy(
                isLocked = nowLocked,
                isDeviceSecure = isDeviceSecure,
                lockFailureReason = if (becameLocked) LockAuthFailureReason.NONE else current.lockFailureReason,
                lockPromptRequestId = if (shouldPrompt) {
                    current.lockPromptRequestId + 1
                } else {
                    current.lockPromptRequestId
                },
                showNoScreenLockSettingsWarning = if (isDeviceSecure) {
                    false
                } else {
                    current.showNoScreenLockSettingsWarning
                },
            )
        }
    }

    fun onUnlockResult(result: DeviceAuthResult, isDeviceSecure: Boolean) {
        when (result) {
            DeviceAuthResult.Succeeded -> {
                sessionController.onUnlockSucceeded()
                _uiState.update {
                    it.copy(
                        isLocked = false,
                        isDeviceSecure = isDeviceSecure,
                        lockFailureReason = LockAuthFailureReason.NONE,
                    )
                }
            }
            DeviceAuthResult.Cancelled -> {
                _uiState.update {
                    it.copy(
                        isDeviceSecure = isDeviceSecure,
                        lockFailureReason = LockAuthFailureReason.USER_CANCELLED,
                    )
                }
            }
            DeviceAuthResult.Lockout -> {
                _uiState.update {
                    it.copy(
                        isDeviceSecure = isDeviceSecure,
                        lockFailureReason = LockAuthFailureReason.LOCKOUT,
                    )
                }
            }
            DeviceAuthResult.TemporaryError -> {
                _uiState.update {
                    it.copy(
                        isDeviceSecure = isDeviceSecure,
                        lockFailureReason = LockAuthFailureReason.TEMPORARY_ERROR,
                    )
                }
            }
            DeviceAuthResult.NoScreenLock -> {
                _uiState.update {
                    it.copy(
                        isDeviceSecure = isDeviceSecure,
                        lockFailureReason = if (isDeviceSecure) {
                            LockAuthFailureReason.TEMPORARY_ERROR
                        } else {
                            LockAuthFailureReason.NONE
                        },
                    )
                }
            }
        }
    }

    /**
     * Yalnızca telefonda gerçekten hiçbir ekran kilidi kalmadığında (isDeviceSecure == false)
     * kullanıcıyı verisinden kalıcı kilitlenmekten kurtarır. Hiçbir veritabanı verisine dokunmaz.
     */
    fun disableLockAsRecovery(isDeviceSecure: Boolean) {
        if (!AppLockRecoveryPolicy.canShowDisableLockRecovery(isDeviceSecure)) {
            return
        }
        viewModelScope.launch {
            runCatchingSafe {
                settingsStore.setAppLockEnabled(false)
            }
            sessionController.onLockSettingChanged(enabled = false)
            _uiState.update {
                it.copy(
                    appLockEnabled = false,
                    isLocked = false,
                    isDeviceSecure = isDeviceSecure,
                    lockFailureReason = LockAuthFailureReason.NONE,
                    settingsMessageRes = R.string.settings_app_lock_disabled_msg,
                )
            }
        }
    }

    fun onSettingsAppLockAuthResult(
        targetEnabled: Boolean,
        result: DeviceAuthResult,
        isDeviceSecure: Boolean,
    ) {
        // Arka planda 60 saniye geçip uygulama zaten kilitlendiyse eski ayar istemi sonucu yok sayılır.
        if (_uiState.value.isLocked) {
            return
        }
        when (result) {
            DeviceAuthResult.Succeeded -> {
                viewModelScope.launch {
                    val saved = runCatchingSafe {
                        settingsStore.setAppLockEnabled(targetEnabled)
                    }
                    if (saved.isSuccess) {
                        sessionController.onLockSettingChanged(enabled = targetEnabled)
                        _uiState.update {
                            it.copy(
                                appLockEnabled = targetEnabled,
                                isLocked = false,
                                isDeviceSecure = isDeviceSecure,
                                showNoScreenLockSettingsWarning = false,
                                settingsMessageRes = if (targetEnabled) {
                                    R.string.settings_app_lock_enabled_msg
                                } else {
                                    R.string.settings_app_lock_disabled_msg
                                },
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(settingsMessageRes = R.string.settings_save_error)
                        }
                    }
                }
            }
            DeviceAuthResult.NoScreenLock -> {
                if (!targetEnabled && !isDeviceSecure) {
                    disableLockAsRecovery(isDeviceSecure = false)
                } else {
                    _uiState.update {
                        it.copy(
                            isDeviceSecure = isDeviceSecure,
                            showNoScreenLockSettingsWarning = !isDeviceSecure,
                            settingsMessageRes = if (isDeviceSecure) {
                                R.string.settings_app_lock_auth_failed_error
                            } else {
                                null
                            },
                        )
                    }
                }
            }
            DeviceAuthResult.Cancelled -> {
                _uiState.update {
                    it.copy(
                        isDeviceSecure = isDeviceSecure,
                        settingsMessageRes = R.string.settings_app_lock_auth_cancelled,
                    )
                }
            }
            DeviceAuthResult.Lockout,
            DeviceAuthResult.TemporaryError,
            -> {
                _uiState.update {
                    it.copy(
                        isDeviceSecure = isDeviceSecure,
                        settingsMessageRes = R.string.settings_app_lock_auth_failed_error,
                    )
                }
            }
        }
    }

    fun onSettingsNoScreenLockWhenEnabling() {
        _uiState.update {
            it.copy(
                isDeviceSecure = false,
                showNoScreenLockSettingsWarning = true,
            )
        }
    }

    fun setDueNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val saved = runCatchingSafe {
                settingsStore.setDueNotificationsEnabled(enabled)
            }
            if (saved.isSuccess) {
                runCatchingSafe {
                    if (enabled) scheduleDailyWork() else cancelDailyWork()
                }
                _uiState.update {
                    it.copy(
                        dueNotificationsEnabled = enabled,
                        showNotificationPermissionDeniedWarning = false,
                        settingsMessageRes = if (enabled) {
                            R.string.settings_due_notifications_enabled_msg
                        } else {
                            R.string.settings_due_notifications_disabled_msg
                        },
                    )
                }
            } else {
                _uiState.update {
                    it.copy(settingsMessageRes = R.string.settings_save_error)
                }
            }
        }
    }

    fun onNotificationPermissionDenied() {
        _uiState.update {
            it.copy(
                dueNotificationsEnabled = false,
                showNotificationPermissionDeniedWarning = true,
            )
        }
    }

    fun recordBackupCompleted(timestampMillis: Long) {
        viewModelScope.launch {
            val saved = runCatchingSafe {
                settingsStore.setLastBackupAtMillis(timestampMillis)
            }
            if (saved.isSuccess) {
                _uiState.update { it.copy(lastBackupAtMillis = timestampMillis) }
            }
        }
    }

    fun clearSettingsMessage() {
        _uiState.update { it.copy(settingsMessageRes = null) }
    }

    companion object {
        fun provideFactory(
            application: Application,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AppLockViewModel(application = application) as T
            }
        }
    }
}
