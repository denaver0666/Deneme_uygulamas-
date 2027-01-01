package com.yunusemredogan.veresiye.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.ui.backup.BackupRestoreUiState
import com.yunusemredogan.veresiye.ui.csv.CsvTransferUiState
import com.yunusemredogan.veresiye.ui.lock.AppLockAndSettingsUiState
import com.yunusemredogan.veresiye.ui.lock.LocalAppLocked

/**
 * Yan menüden açılan tam ekran Ayarlar rotası.
 * Yedekleme ve CSV ViewModel'leri ile diyaloglar MainActivity üst kapsamında yaşadığından
 * geri tuşu, ekran dönmesi veya dosya seçici geçişlerinde devam eden işlem kaybolmaz.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    uiState: AppLockAndSettingsUiState,
    backupUiState: BackupRestoreUiState = BackupRestoreUiState(),
    csvUiState: CsvTransferUiState = CsvTransferUiState(),
    isActiveRoute: Boolean = true,
    onNavigateBack: () -> Unit,
    onRequestAppLockToggle: (Boolean) -> Unit,
    onRequestAllowScreenshotsToggle: (Boolean) -> Unit = {},
    onDueNotificationsToggle: (Boolean) -> Unit,
    onNotificationPermissionDenied: () -> Unit,
    onSaveBusinessName: (String) -> Unit = {},
    onStartBackup: () -> Unit = {},
    onStartRestore: () -> Unit = {},
    onExportCustomersCsv: () -> Unit = {},
    onExportEntriesCsv: () -> Unit = {},
    onStartCsvImport: () -> Unit = {},
    onDownloadCsvTemplate: () -> Unit = {},
    onSettingsMessageShown: () -> Unit = {},
    onBackupMessageShown: () -> Unit = {},
    onCsvMessageShown: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val isAppLocked = LocalAppLocked.current

    LaunchedEffect(isAppLocked) {
        if (isAppLocked) {
            snackbarHostState.currentSnackbarData?.dismiss()
        }
    }

    LaunchedEffect(uiState.settingsMessageRes, isAppLocked, isActiveRoute) {
        if (isAppLocked || !isActiveRoute) return@LaunchedEffect
        val messageRes = uiState.settingsMessageRes ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(context.getString(messageRes))
        onSettingsMessageShown()
    }

    LaunchedEffect(backupUiState.statusMessageRes, isAppLocked, isActiveRoute) {
        if (isAppLocked || !isActiveRoute) return@LaunchedEffect
        val messageRes = backupUiState.statusMessageRes ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(context.getString(messageRes))
        onBackupMessageShown()
    }

    LaunchedEffect(csvUiState.statusMessage, isAppLocked, isActiveRoute) {
        if (isAppLocked || !isActiveRoute) return@LaunchedEffect
        val status = csvUiState.statusMessage ?: return@LaunchedEffect
        val formatted = if (status.argInt != null) {
            context.getString(status.messageRes, status.argInt)
        } else {
            context.getString(status.messageRes)
        }
        snackbarHostState.showSnackbar(formatted)
        onCsvMessageShown()
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = {
            if (!isAppLocked) {
                SnackbarHost(hostState = snackbarHostState)
            }
        },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (!isAppLocked) {
                                onNavigateBack()
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("settings_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back_button),
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.nav_tab_settings),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            SettingsTabContent(
                uiState = uiState,
                onRequestAppLockToggle = onRequestAppLockToggle,
                onRequestAllowScreenshotsToggle = onRequestAllowScreenshotsToggle,
                onDueNotificationsToggle = onDueNotificationsToggle,
                onNotificationPermissionDenied = onNotificationPermissionDenied,
                onSaveBusinessName = onSaveBusinessName,
                isBackupBusy = backupUiState.isBusy,
                isCsvBusy = csvUiState.isBusy,
                onStartBackup = onStartBackup,
                onStartRestore = onStartRestore,
                onExportCustomersCsv = onExportCustomersCsv,
                onExportEntriesCsv = onExportEntriesCsv,
                onStartCsvImport = onStartCsvImport,
                onDownloadCsvTemplate = onDownloadCsvTemplate,
            )
        }
    }
}
