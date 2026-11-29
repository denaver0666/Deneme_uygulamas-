package com.yunusemredogan.veresiye

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.yunusemredogan.veresiye.domain.backup.BackupReminderPolicy
import com.yunusemredogan.veresiye.domain.csv.CsvExportType
import com.yunusemredogan.veresiye.domain.csv.CsvFileNaming
import com.yunusemredogan.veresiye.ui.app.AppDatabaseState
import com.yunusemredogan.veresiye.ui.app.DatabaseErrorScreen
import com.yunusemredogan.veresiye.ui.app.DatabaseLoadingScreen
import com.yunusemredogan.veresiye.ui.app.VeresiyeAppViewModel
import com.yunusemredogan.veresiye.ui.app.VeresiyeLockContainer
import com.yunusemredogan.veresiye.ui.app.VeresiyeNavGraph
import com.yunusemredogan.veresiye.ui.backup.BackupRestoreDialogs
import com.yunusemredogan.veresiye.ui.backup.BackupRestoreViewModel
import com.yunusemredogan.veresiye.ui.csv.CsvTransferDialogs
import com.yunusemredogan.veresiye.ui.csv.CsvTransferViewModel
import com.yunusemredogan.veresiye.ui.lock.AppLockViewModel
import com.yunusemredogan.veresiye.ui.lock.DeviceAuthenticator
import com.yunusemredogan.veresiye.ui.theme.VeresiyeDefteriTheme

class MainActivity : FragmentActivity() {

    private val appLockViewModel: AppLockViewModel by viewModels {
        AppLockViewModel.provideFactory(application)
    }

    private val backupRestoreViewModel: BackupRestoreViewModel by viewModels {
        BackupRestoreViewModel.provideFactory(application)
    }

    private val csvTransferViewModel: CsvTransferViewModel by viewModels {
        CsvTransferViewModel.provideFactory(application)
    }

    // SAF dosya seçicileri Activity düzeyinde kaydedilir: dosya seçicide 60 sn+ kalınsa
    // veya Android uygulamayı arka planda kapatsa dahi seçilen konum ve adım güvenle geri gelir.
    private val createBackupDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        backupRestoreViewModel.onBackupDestinationSelected(uri?.toString())
    }

    private val openBackupDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        backupRestoreViewModel.onRestoreSourceSelected(uri?.toString())
    }

    private val createCsvDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        csvTransferViewModel.onExportDestinationSelected(uri?.toString())
    }

    private val openCsvDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        csvTransferViewModel.onImportSourceSelected(uri?.toString())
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
                val backupUiState by backupRestoreViewModel.uiState.collectAsStateWithLifecycle()
                val csvUiState by csvTransferViewModel.uiState.collectAsStateWithLifecycle()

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
                                LaunchedEffect(csvUiState.step, state.csvStore) {
                                    csvTransferViewModel.continuePendingWorkflowIfNeeded(state.csvStore)
                                }

                                VeresiyeNavGraph(
                                    repository = state.repository,
                                    settingsUiState = lockUiState,
                                    backupUiState = backupUiState,
                                    csvUiState = csvUiState,
                                    onRequestAppLockToggle = ::handleAppLockToggleRequest,
                                    onDueNotificationsToggle = appLockViewModel::setDueNotificationsEnabled,
                                    onNotificationPermissionDenied = appLockViewModel::onNotificationPermissionDenied,
                                    onStartBackup = ::launchBackupFilePicker,
                                    onStartRestore = ::launchRestoreFilePicker,
                                    onExportCustomersCsv = {
                                        if (!backupUiState.isBusy && !csvUiState.isBusy) {
                                            csvTransferViewModel.requestExport(CsvExportType.CUSTOMERS)
                                        }
                                    },
                                    onExportEntriesCsv = {
                                        if (!backupUiState.isBusy && !csvUiState.isBusy) {
                                            csvTransferViewModel.requestExport(CsvExportType.LEDGER_ENTRIES)
                                        }
                                    },
                                    onStartCsvImport = {
                                        if (!backupUiState.isBusy && !csvUiState.isBusy) {
                                            csvTransferViewModel.requestImportStart(state.csvStore)
                                        }
                                    },
                                    onDownloadCsvTemplate = {
                                        launchCsvExportPicker(CsvExportType.IMPORT_TEMPLATE)
                                    },
                                    onSettingsMessageShown = appLockViewModel::clearSettingsMessage,
                                    onBackupMessageShown = backupRestoreViewModel::clearStatusMessage,
                                    onCsvMessageShown = csvTransferViewModel::clearStatusMessage,
                                )

                                BackupRestoreDialogs(
                                    uiState = backupUiState,
                                    onBackupPasswordChange = backupRestoreViewModel::onBackupPasswordChange,
                                    onBackupConfirmPasswordChange = backupRestoreViewModel::onBackupConfirmPasswordChange,
                                    onCancelBackupPassword = backupRestoreViewModel::cancelBackupPasswordDialog,
                                    onSubmitBackup = {
                                        backupRestoreViewModel.submitEncryptedBackup(
                                            backupStore = state.backupStore,
                                            onBackupRecorded = appLockViewModel::recordBackupCompleted,
                                        )
                                    },
                                    onRestorePasswordChange = backupRestoreViewModel::onRestorePasswordChange,
                                    onCancelRestore = backupRestoreViewModel::cancelRestoreFlow,
                                    onSubmitRestoreDecrypt = {
                                        backupRestoreViewModel.submitRestoreDecryptAndInspect(
                                            backupStore = state.backupStore,
                                        )
                                    },
                                    onBackupCurrentFirst = {
                                        backupRestoreViewModel.cancelRestoreFlow()
                                        launchBackupFilePicker()
                                    },
                                    onProceedFromRestorePreview = {
                                        backupRestoreViewModel.proceedFromRestorePreview(
                                            backupStore = state.backupStore,
                                        )
                                    },
                                    onBackToRestorePreview = backupRestoreViewModel::returnToRestorePreviewFromFinalConfirm,
                                    onConfirmFinalRestoreOverwrite = {
                                        backupRestoreViewModel.confirmFinalRestoreOverwrite(
                                            backupStore = state.backupStore,
                                        )
                                    },
                                    onDismissCleanupWarning = backupRestoreViewModel::dismissCleanupWarningDialog,
                                    onDismissDestinationRejected = backupRestoreViewModel::dismissDestinationRejectedDialog,
                                )

                                CsvTransferDialogs(
                                    uiState = csvUiState,
                                    onConfirmExportWarning = ::launchCsvExportPicker,
                                    onBackupBeforeImport = {
                                        csvTransferViewModel.cancelActiveDialog()
                                        launchBackupFilePicker()
                                    },
                                    onChooseImportFile = ::launchCsvImportPicker,
                                    onNameColumnChange = csvTransferViewModel::updateNameColumn,
                                    onPhoneColumnChange = csvTransferViewModel::updatePhoneColumn,
                                    onBalanceColumnChange = csvTransferViewModel::updateBalanceColumn,
                                    onHasHeaderRowChange = csvTransferViewModel::updateHasHeaderRow,
                                    onProceedToPreview = csvTransferViewModel::proceedToImportPreview,
                                    onToggleIncludeDuplicates = csvTransferViewModel::toggleIncludeDuplicates,
                                    onBackToMapping = csvTransferViewModel::returnToMappingFromPreview,
                                    onConfirmImport = {
                                        csvTransferViewModel.confirmImport(state.csvStore)
                                    },
                                    onCancelDialog = csvTransferViewModel::cancelActiveDialog,
                                    onDismissCleanupWarning = csvTransferViewModel::dismissCleanupWarningDialog,
                                    onDismissDestinationRejected = csvTransferViewModel::dismissDestinationRejectedDialog,
                                    onDismissErrorDialog = csvTransferViewModel::dismissErrorDialog,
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

    private fun launchBackupFilePicker() {
        if (backupRestoreViewModel.uiState.value.isBusy || csvTransferViewModel.uiState.value.isBusy) return
        createBackupDocumentLauncher.launch(BackupReminderPolicy.buildSuggestedBackupFileName())
    }

    private fun launchRestoreFilePicker() {
        if (backupRestoreViewModel.uiState.value.isBusy || csvTransferViewModel.uiState.value.isBusy) return
        openBackupDocumentLauncher.launch(arrayOf("*/*"))
    }

    private fun launchCsvExportPicker(exportType: CsvExportType) {
        if (backupRestoreViewModel.uiState.value.isBusy || csvTransferViewModel.uiState.value.isBusy) return
        csvTransferViewModel.prepareExportPicker(exportType)
        createCsvDocumentLauncher.launch(CsvFileNaming.buildSuggestedFileName(exportType))
    }

    private fun launchCsvImportPicker() {
        if (backupRestoreViewModel.uiState.value.isBusy || csvTransferViewModel.uiState.value.isBusy) return
        csvTransferViewModel.cancelActiveDialog()
        openCsvDocumentLauncher.launch(
            arrayOf(
                "text/csv",
                "text/comma-separated-values",
                "text/tab-separated-values",
                "text/plain",
                "application/vnd.ms-excel",
                "*/*",
            ),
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
