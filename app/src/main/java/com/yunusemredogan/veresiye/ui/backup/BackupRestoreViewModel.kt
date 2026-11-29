package com.yunusemredogan.veresiye.ui.backup

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AbstractSavedStateViewModelFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yunusemredogan.veresiye.BuildConfig
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.data.backup.BackupFileGateway
import com.yunusemredogan.veresiye.data.backup.BackupFileManager
import com.yunusemredogan.veresiye.domain.backup.BackupCryptoResult
import com.yunusemredogan.veresiye.domain.backup.BackupError
import com.yunusemredogan.veresiye.domain.backup.BackupSummary
import com.yunusemredogan.veresiye.domain.backup.EncryptedBackupCrypto
import com.yunusemredogan.veresiye.domain.backup.ValidatedBackup
import com.yunusemredogan.veresiye.domain.logic.SingleFlightSubmitter
import com.yunusemredogan.veresiye.domain.logic.SubmitAttempt
import com.yunusemredogan.veresiye.domain.logic.runCatchingSafe
import com.yunusemredogan.veresiye.domain.repository.LedgerBackupStore
import com.yunusemredogan.veresiye.domain.repository.LedgerRecordCounts
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class BackupBusyPhase {
    ENCRYPTING_AND_VERIFYING,
    DECRYPTING_AND_VALIDATING,
    RESTORING_DATABASE,
}

sealed interface BackupDialogStep {
    data object Idle : BackupDialogStep

    data class BackupEnterPassword(
        val targetUri: String,
        val password: String = "",
        val confirmPassword: String = "",
        @StringRes val errorRes: Int? = null,
        val errorArgInt: Int? = null,
    ) : BackupDialogStep

    data class RestoreEnterPassword(
        val sourceUri: String,
        val password: String = "",
        @StringRes val errorRes: Int? = null,
        val errorArgInt: Int? = null,
    ) : RestoreEnterPasswordMarker, BackupDialogStep

    data class RestorePreview(
        val validatedBackup: ValidatedBackup,
        val existingCounts: LedgerRecordCounts,
        @StringRes val errorRes: Int? = null,
    ) : BackupDialogStep

    data class RestoreFinalConfirm(
        val validatedBackup: ValidatedBackup,
        val existingCounts: LedgerRecordCounts,
        @StringRes val errorRes: Int? = null,
    ) : BackupDialogStep
}

private interface RestoreEnterPasswordMarker

data class BackupRestoreUiState(
    val step: BackupDialogStep = BackupDialogStep.Idle,
    val busyPhase: BackupBusyPhase? = null,
    val showCleanupWarningDialog: Boolean = false,
    @StringRes val statusMessageRes: Int? = null,
) {
    val isBusy: Boolean
        get() = busyPhase != null
}

/**
 * Şifreli yedek alma ve geri yükleme akışını yönetir.
 *
 * Süreç sonlanması (process death) kurtarma kuralı:
 * - SavedStateHandle'a YALNIZCA seçilen SAF URI ve adım türü (BACKUP_PASSWORD / RESTORE_PASSWORD) yazılır.
 * - Yedek şifresi ve çözülmüş kayıtlar ASLA SavedStateHandle'a veya diske yazılmaz.
 */
class BackupRestoreViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val fileGateway: BackupFileGateway,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val appVersionProvider: () -> String = { BuildConfig.VERSION_NAME },
) : ViewModel() {

    private val operationSubmitter = SingleFlightSubmitter()

    private val _uiState = MutableStateFlow(restoreInitialStateFromSavedState(savedStateHandle))
    val uiState: StateFlow<BackupRestoreUiState> = _uiState.asStateFlow()

    fun onBackupDestinationSelected(uriString: String?) {
        if (uriString.isNullOrBlank()) return
        persistWorkflowState(uriString = uriString, stepTag = STEP_TAG_BACKUP_PASSWORD)
        _uiState.update {
            it.copy(
                step = BackupDialogStep.BackupEnterPassword(targetUri = uriString),
                busyPhase = null,
                showCleanupWarningDialog = false,
            )
        }
    }

    fun onRestoreSourceSelected(uriString: String?) {
        if (uriString.isNullOrBlank()) return
        persistWorkflowState(uriString = uriString, stepTag = STEP_TAG_RESTORE_PASSWORD)
        _uiState.update {
            it.copy(
                step = BackupDialogStep.RestoreEnterPassword(sourceUri = uriString),
                busyPhase = null,
                showCleanupWarningDialog = false,
            )
        }
    }

    fun onBackupPasswordChange(password: String) {
        _uiState.update { state ->
            val current = state.step as? BackupDialogStep.BackupEnterPassword ?: return@update state
            state.copy(
                step = current.copy(
                    password = password,
                    errorRes = null,
                    errorArgInt = null,
                ),
            )
        }
    }

    fun onBackupConfirmPasswordChange(confirmPassword: String) {
        _uiState.update { state ->
            val current = state.step as? BackupDialogStep.BackupEnterPassword ?: return@update state
            state.copy(
                step = current.copy(
                    confirmPassword = confirmPassword,
                    errorRes = null,
                    errorArgInt = null,
                ),
            )
        }
    }

    fun onRestorePasswordChange(password: String) {
        _uiState.update { state ->
            val current = state.step as? BackupDialogStep.RestoreEnterPassword ?: return@update state
            state.copy(
                step = current.copy(
                    password = password,
                    errorRes = null,
                    errorArgInt = null,
                ),
            )
        }
    }

    /**
     * Kullanıcı şifre penceresinde vazgeçerse SAF'ın önceden oluşturduğu boş dosyayı siler.
     * Silinemezse "bu dosya geçerli yedek değil" uyarısını açar.
     */
    fun cancelBackupPasswordDialog() {
        val current = _uiState.value.step as? BackupDialogStep.BackupEnterPassword ?: return
        if (_uiState.value.isBusy) return
        val uriToDelete = current.targetUri
        clearPersistedWorkflowState()
        _uiState.update {
            it.copy(step = BackupDialogStep.Idle)
        }
        viewModelScope.launch {
            val deleted = withContext(ioDispatcher) {
                fileGateway.deleteDocumentSafe(uriToDelete)
            }
            if (!deleted) {
                _uiState.update { it.copy(showCleanupWarningDialog = true) }
            }
        }
    }

    fun cancelRestoreFlow() {
        if (_uiState.value.isBusy) return
        clearPersistedWorkflowState()
        _uiState.update {
            it.copy(step = BackupDialogStep.Idle)
        }
    }

    fun dismissCleanupWarningDialog() {
        _uiState.update { it.copy(showCleanupWarningDialog = false) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessageRes = null) }
    }

    fun submitEncryptedBackup(
        backupStore: LedgerBackupStore,
        onBackupRecorded: (Long) -> Unit,
    ) {
        val current = _uiState.value.step as? BackupDialogStep.BackupEnterPassword ?: return
        if (current.password.length < EncryptedBackupCrypto.MIN_PASSWORD_LENGTH) {
            _uiState.update {
                it.copy(
                    step = current.copy(
                        errorRes = R.string.error_backup_password_too_short,
                        errorArgInt = null,
                    ),
                )
            }
            return
        }
        if (current.password != current.confirmPassword) {
            _uiState.update {
                it.copy(
                    step = current.copy(
                        errorRes = R.string.error_backup_password_mismatch,
                        errorArgInt = null,
                    ),
                )
            }
            return
        }

        val targetUri = current.targetUri
        val passwordChars = current.password.toCharArray()

        viewModelScope.launch {
            val attempt = operationSubmitter.runIfIdle {
                _uiState.update {
                    it.copy(
                        busyPhase = BackupBusyPhase.ENCRYPTING_AND_VERIFYING,
                        step = current.copy(errorRes = null, errorArgInt = null),
                    )
                }
                val exportedAt = nowProvider()
                try {
                    val outcome = withContext(ioDispatcher) {
                        val snapshotResult = runCatchingSafe {
                            backupStore.exportBackupSnapshot(
                                exportedAtMillis = exportedAt,
                                appVersionName = appVersionProvider(),
                            )
                        }
                        val payload = snapshotResult.getOrElse {
                            return@withContext BackupCryptoResult.Failure(BackupError.IoFailure)
                        }
                        fileGateway.writeAndVerifyEncryptedBackup(
                            uriString = targetUri,
                            payload = payload,
                            passwordChars = passwordChars,
                        )
                    }
                    Pair(exportedAt, outcome)
                } finally {
                    passwordChars.fill('\u0000')
                }
            }

            when (attempt) {
                SubmitAttempt.IgnoredAlreadyInFlight -> {
                    passwordChars.fill('\u0000')
                }
                is SubmitAttempt.Executed -> {
                    val (exportedAt, result) = attempt.value
                    when (result) {
                        is BackupCryptoResult.Success -> {
                            clearPersistedWorkflowState()
                            onBackupRecorded(exportedAt)
                            _uiState.update {
                                it.copy(
                                    step = BackupDialogStep.Idle,
                                    busyPhase = null,
                                    statusMessageRes = R.string.msg_backup_success,
                                )
                            }
                        }
                        is BackupCryptoResult.Failure -> {
                            // Yazma veya geri okuma doğrulaması başarısız oldu: yarım/boş dosyayı temizle.
                            val deleted = withContext(ioDispatcher) {
                                fileGateway.deleteDocumentSafe(targetUri)
                            }
                            clearPersistedWorkflowState()
                            val mappedError = mapBackupError(result.error)
                            _uiState.update {
                                it.copy(
                                    step = BackupDialogStep.Idle,
                                    busyPhase = null,
                                    showCleanupWarningDialog = !deleted,
                                    statusMessageRes = mappedError.first,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun submitRestoreDecryptAndInspect(
        backupStore: LedgerBackupStore,
    ) {
        val current = _uiState.value.step as? BackupDialogStep.RestoreEnterPassword ?: return
        if (current.password.isEmpty()) {
            _uiState.update {
                it.copy(
                    step = current.copy(
                        errorRes = R.string.error_restore_password_empty,
                        errorArgInt = null,
                    ),
                )
            }
            return
        }

        val sourceUri = current.sourceUri
        val passwordChars = current.password.toCharArray()

        viewModelScope.launch {
            val attempt = operationSubmitter.runIfIdle {
                _uiState.update {
                    it.copy(
                        busyPhase = BackupBusyPhase.DECRYPTING_AND_VALIDATING,
                        step = current.copy(errorRes = null, errorArgInt = null),
                    )
                }
                try {
                    withContext(ioDispatcher) {
                        val decrypted = fileGateway.readAndValidateBackup(
                            uriString = sourceUri,
                            passwordChars = passwordChars,
                        )
                        when (decrypted) {
                            is BackupCryptoResult.Failure -> decrypted
                            is BackupCryptoResult.Success -> {
                                val counts = runCatchingSafe {
                                    backupStore.getCurrentRecordCounts()
                                }.getOrDefault(LedgerRecordCounts(0, 0))
                                BackupCryptoResult.Success(Pair(decrypted.value, counts))
                            }
                        }
                    }
                } finally {
                    passwordChars.fill('\u0000')
                }
            }

            when (attempt) {
                SubmitAttempt.IgnoredAlreadyInFlight -> {
                    passwordChars.fill('\u0000')
                }
                is SubmitAttempt.Executed -> {
                    when (val result = attempt.value) {
                        is BackupCryptoResult.Success -> {
                            val (validatedBackup, existingCounts) = result.value
                            clearPersistedWorkflowState()
                            _uiState.update {
                                it.copy(
                                    step = BackupDialogStep.RestorePreview(
                                        validatedBackup = validatedBackup,
                                        existingCounts = existingCounts,
                                    ),
                                    busyPhase = null,
                                )
                            }
                        }
                        is BackupCryptoResult.Failure -> {
                            val (errorRes, errorArgInt) = mapBackupError(result.error)
                            _uiState.update { state ->
                                val latest = state.step as? BackupDialogStep.RestoreEnterPassword
                                state.copy(
                                    step = (latest ?: current).copy(
                                        errorRes = errorRes,
                                        errorArgInt = errorArgInt,
                                    ),
                                    busyPhase = null,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Özet ekranından devam etme:
     * - Mevcut kayıt varsa ikinci açık onay penceresini açar.
     * - Mevcut veritabanı tamamen boşsa doğrudan tek transaction içinde geri yükler.
     */
    fun proceedFromRestorePreview(backupStore: LedgerBackupStore) {
        val current = _uiState.value.step as? BackupDialogStep.RestorePreview ?: return
        if (_uiState.value.isBusy) return

        if (current.existingCounts.hasAnyRecords) {
            _uiState.update {
                it.copy(
                    step = BackupDialogStep.RestoreFinalConfirm(
                        validatedBackup = current.validatedBackup,
                        existingCounts = current.existingCounts,
                    ),
                )
            }
        } else {
            executeAtomicRestore(
                backupStore = backupStore,
                validatedBackup = current.validatedBackup,
            )
        }
    }

    fun returnToRestorePreviewFromFinalConfirm() {
        val current = _uiState.value.step as? BackupDialogStep.RestoreFinalConfirm ?: return
        if (_uiState.value.isBusy) return
        _uiState.update {
            it.copy(
                step = BackupDialogStep.RestorePreview(
                    validatedBackup = current.validatedBackup,
                    existingCounts = current.existingCounts,
                ),
            )
        }
    }

    fun confirmFinalRestoreOverwrite(backupStore: LedgerBackupStore) {
        val current = _uiState.value.step as? BackupDialogStep.RestoreFinalConfirm ?: return
        executeAtomicRestore(
            backupStore = backupStore,
            validatedBackup = current.validatedBackup,
        )
    }

    private fun executeAtomicRestore(
        backupStore: LedgerBackupStore,
        validatedBackup: ValidatedBackup,
    ) {
        viewModelScope.launch {
            val attempt = operationSubmitter.runIfIdle {
                _uiState.update { it.copy(busyPhase = BackupBusyPhase.RESTORING_DATABASE) }
                withContext(ioDispatcher) {
                    runCatchingSafe {
                        backupStore.replaceAllDataFromBackup(validatedBackup.payload)
                    }
                }
            }

            when (attempt) {
                SubmitAttempt.IgnoredAlreadyInFlight -> Unit
                is SubmitAttempt.Executed -> {
                    attempt.value.fold(
                        onSuccess = {
                            clearPersistedWorkflowState()
                            _uiState.update {
                                it.copy(
                                    step = BackupDialogStep.Idle,
                                    busyPhase = null,
                                    statusMessageRes = R.string.msg_restore_success,
                                )
                            }
                        },
                        onFailure = {
                            _uiState.update { state ->
                                val updatedStep = when (val s = state.step) {
                                    is BackupDialogStep.RestoreFinalConfirm -> s.copy(
                                        errorRes = R.string.error_backup_db_restore_failed,
                                    )
                                    is BackupDialogStep.RestorePreview -> s.copy(
                                        errorRes = R.string.error_backup_db_restore_failed,
                                    )
                                    else -> s
                                }
                                state.copy(
                                    step = updatedStep,
                                    busyPhase = null,
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    private fun persistWorkflowState(uriString: String, stepTag: String) {
        savedStateHandle[KEY_PENDING_URI] = uriString
        savedStateHandle[KEY_WORKFLOW_STEP] = stepTag
    }

    private fun clearPersistedWorkflowState() {
        savedStateHandle.remove<String>(KEY_PENDING_URI)
        savedStateHandle.remove<String>(KEY_WORKFLOW_STEP)
    }

    companion object {
        internal const val KEY_PENDING_URI = "backup_pending_uri"
        internal const val KEY_WORKFLOW_STEP = "backup_workflow_step"
        internal const val STEP_TAG_BACKUP_PASSWORD = "BACKUP_PASSWORD"
        internal const val STEP_TAG_RESTORE_PASSWORD = "RESTORE_PASSWORD"

        private fun restoreInitialStateFromSavedState(
            savedStateHandle: SavedStateHandle,
        ): BackupRestoreUiState {
            val uri = savedStateHandle.get<String>(KEY_PENDING_URI)
            val stepTag = savedStateHandle.get<String>(KEY_WORKFLOW_STEP)
            val step = when {
                uri.isNullOrBlank() -> BackupDialogStep.Idle
                stepTag == STEP_TAG_BACKUP_PASSWORD -> BackupDialogStep.BackupEnterPassword(targetUri = uri)
                stepTag == STEP_TAG_RESTORE_PASSWORD -> BackupDialogStep.RestoreEnterPassword(sourceUri = uri)
                else -> BackupDialogStep.Idle
            }
            return BackupRestoreUiState(step = step)
        }

        internal fun mapBackupError(error: BackupError): Pair<Int, Int?> = when (error) {
            BackupError.PasswordTooShort -> R.string.error_backup_password_too_short to null
            BackupError.InvalidMagic -> R.string.error_backup_invalid_magic to null
            is BackupError.UnsupportedFutureVersion -> R.string.error_backup_future_version to error.version
            BackupError.InvalidHeader -> R.string.error_backup_invalid_header to null
            BackupError.InvalidIterations -> R.string.error_backup_invalid_iterations to null
            BackupError.TruncatedFile -> R.string.error_backup_truncated to null
            BackupError.FileTooLarge -> R.string.error_backup_file_too_large to null
            BackupError.InvalidPasswordOrCorrupted -> R.string.error_backup_wrong_password_or_corrupt to null
            is BackupError.CorruptedPayload -> R.string.error_backup_corrupted_payload to null
            BackupError.ReadBackMismatch -> R.string.error_backup_readback_mismatch to null
            BackupError.IoFailure -> R.string.error_backup_io_failure to null
        }

        fun provideFactory(
            application: Application,
        ): AbstractSavedStateViewModelFactory = object : AbstractSavedStateViewModelFactory() {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(
                key: String,
                modelClass: Class<T>,
                handle: SavedStateHandle,
            ): T {
                return BackupRestoreViewModel(
                    savedStateHandle = handle,
                    fileGateway = BackupFileManager(application),
                ) as T
            }
        }
    }
}
