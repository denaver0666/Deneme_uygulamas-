package com.yunusemredogan.veresiye

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yunusemredogan.veresiye.ui.app.AppDatabaseState
import com.yunusemredogan.veresiye.ui.app.DatabaseErrorScreen
import com.yunusemredogan.veresiye.ui.app.DatabaseLoadingScreen
import com.yunusemredogan.veresiye.ui.app.VeresiyeAppViewModel
import com.yunusemredogan.veresiye.ui.app.VeresiyeLockContainer
import com.yunusemredogan.veresiye.ui.app.VeresiyeNavGraph
import com.yunusemredogan.veresiye.ui.lock.AppLockViewModel
import com.yunusemredogan.veresiye.ui.lock.DeviceAuthenticator
import com.yunusemredogan.veresiye.ui.theme.VeresiyeDefteriTheme

class MainActivity : FragmentActivity() {

    private val appLockViewModel: AppLockViewModel by viewModels {
        AppLockViewModel.provideFactory(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // FLAG_SECURE yalnızca release (yayın) sürümünde açıktır; debug APK'da test ve ekran görüntüsü için kapalı tutulur.
        if (!BuildConfig.DEBUG) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE,
            )
        }

        enableEdgeToEdge()
        setContent {
            VeresiyeDefteriTheme {
                val appViewModel: VeresiyeAppViewModel = viewModel()
                val databaseState by appViewModel.databaseState.collectAsStateWithLifecycle()
                val lockUiState by appLockViewModel.uiState.collectAsStateWithLifecycle()

                if (!lockUiState.isSettingsLoaded) {
                    DatabaseLoadingScreen()
                } else {
                    VeresiyeLockContainer(
                        lockUiState = lockUiState,
                        onRequestUnlock = ::promptUnlock,
                        onOpenDeviceSecuritySettings = {
                            DeviceAuthenticator.openDeviceSecuritySettings(this)
                        },
                        onDisableLockAsRecovery = {
                            appLockViewModel.disableLockAsRecovery(
                                isDeviceSecure = DeviceAuthenticator.isDeviceSecure(this),
                            )
                        },
                    ) {
                        when (val state = databaseState) {
                            AppDatabaseState.Loading -> {
                                DatabaseLoadingScreen()
                            }
                            is AppDatabaseState.Error -> {
                                DatabaseErrorScreen(
                                    errorCode = state.code,
                                    onRetryOpen = appViewModel::retryOpen,
                                )
                            }
                            is AppDatabaseState.Ready -> {
                                VeresiyeNavGraph(
                                    repository = state.repository,
                                    settingsUiState = lockUiState,
                                    onRequestAppLockToggle = ::handleAppLockToggleRequest,
                                    onDueNotificationsToggle = appLockViewModel::setDueNotificationsEnabled,
                                    onNotificationPermissionDenied = appLockViewModel::onNotificationPermissionDenied,
                                    onSettingsMessageShown = appLockViewModel::clearSettingsMessage,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        appLockViewModel.onAppForegrounded(
            isDeviceSecure = DeviceAuthenticator.isDeviceSecure(this),
        )
    }

    override fun onStop() {
        super.onStop()
        appLockViewModel.onAppBackgrounded(
            isChangingConfigurations = isChangingConfigurations,
        )
    }

    private fun promptUnlock() {
        DeviceAuthenticator.authenticate(
            activity = this,
            title = getString(R.string.biometric_unlock_title),
            subtitle = getString(R.string.biometric_unlock_subtitle),
            onResult = { result ->
                appLockViewModel.onUnlockResult(
                    result = result,
                    isDeviceSecure = DeviceAuthenticator.isDeviceSecure(this),
                )
            },
        )
    }

    private fun handleAppLockToggleRequest(targetEnabled: Boolean) {
        val deviceSecure = DeviceAuthenticator.isDeviceSecure(this)
        if (targetEnabled && !deviceSecure) {
            appLockViewModel.onSettingsNoScreenLockWhenEnabling()
            return
        }
        if (!targetEnabled && !deviceSecure) {
            appLockViewModel.disableLockAsRecovery(isDeviceSecure = false)
            return
        }

        val titleRes = if (targetEnabled) {
            R.string.biometric_enable_lock_title
        } else {
            R.string.biometric_disable_lock_title
        }
        val subtitleRes = if (targetEnabled) {
            R.string.biometric_enable_lock_subtitle
        } else {
            R.string.biometric_disable_lock_subtitle
        }

        appLockViewModel.beginSettingsAuthentication()
        DeviceAuthenticator.authenticate(
            activity = this,
            title = getString(titleRes),
            subtitle = getString(subtitleRes),
            onResult = { result ->
                appLockViewModel.onSettingsAppLockAuthResult(
                    targetEnabled = targetEnabled,
                    result = result,
                    isDeviceSecure = DeviceAuthenticator.isDeviceSecure(this),
                )
            },
        )
    }
}
