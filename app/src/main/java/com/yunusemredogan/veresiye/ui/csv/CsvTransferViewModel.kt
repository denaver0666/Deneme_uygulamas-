package com.yunusemredogan.veresiye.ui.csv

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AbstractSavedStateViewModelFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.data.backup.BackupDestinationCheckResult
import com.yunusemredogan.veresiye.data.csv.CsvFileGateway
import com.yunusemredogan.veresiye.data.csv.CsvFileManager
import com.yunusemredogan.veresiye.domain.csv.CsvCodec
import com.yunusemredogan.veresiye.domain.csv.CsvColumnMapping
import com.yunusemredogan.veresiye.domain.csv.CsvExportType
import com.yunusemredogan.veresiye.domain.csv.CsvExporter
import com.yunusemredogan.veresiye.domain.csv.CsvImportAnalyzer
import com.yunusemredogan.veresiye.domain.csv.CsvImportPreview
import com.yunusemredogan.veresiye.domain.csv.CsvParsedTable
import com.yunusemredogan.veresiye.domain.csv.CsvResult
import com.yunusemredogan.veresiye.domain.csv.CsvTransferError
import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import com.yunusemredogan.veresiye.domain.logic.SingleFlightSubmitter
import com.yunusemredogan.veresiye.domain.logic.SubmitAttempt
import com.yunusemredogan.veresiye.domain.logic.runCatchingSafe
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.repository.LedgerCsvStore
import com.yunusemredogan.veresiye.domain.repository.LedgerRecordCounts
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CsvBusyPhase {
    EXPORTING,
    READING_AND_PARSING,
    IMPORTING_DATABASE,
}

data class CsvStatusMessage(
    @StringRes val messageRes: Int,
    val argInt: Int? = null,
)

sealed interface CsvDialogStep {
    data object Idle : CsvDialogStep

    data class ExportWarningConfirm(
        val exportType: CsvExportType,
    ) : CsvDialogStep

    data class PendingExportExecution(
        val targetUri: String,
        val exportType: CsvExportType,
        val verifiedEmptyForDeletion: Boolean,
    ) : CsvDialogStep

    data class ImportStartNotice(
        val existingCounts: LedgerRecordCounts,
    ) : CsvDialogStep

    data class PendingImportSourceLoad(
        val sourceUri: String,
    ) : CsvDialogStep

    data class ImportColumnMapping(
        val sourceUri: String,
        val table: CsvParsedTable,
        val mapping: CsvColumnMapping,
        val existingCustomers: List<Customer>,
        val existingGroups: List<CustomerGroup> = emptyList(),
        @StringRes val errorRes: Int? = null,
    ) : CsvDialogStep

    data class ImportPreview(
        val sourceUri: String,
        val table: CsvParsedTable,
        val mapping: CsvColumnMapping,
        val existingCustomers: List<Customer>,
        val existingGroups: List<CustomerGroup> = emptyList(),
        val includeDuplicates: Boolean,
        val preview: CsvImportPreview,
        @StringRes val errorRes: Int? = null,
    ) : CsvDialogStep
}

data class CsvTransferUiState(
    val step: CsvDialogStep = CsvDialogStep.Idle,
    val busyPhase: CsvBusyPhase? = null,
    val showCleanupWarningDialog: Boolean = false,
    @StringRes val destinationRejectedMessageRes: Int? = null,
    @StringRes val errorDialogMessageRes: Int? = null,
    val statusMessage: CsvStatusMessage? = null,
) {
    val isBusy: Boolean
        get() = busyPhase != null
}

/**
 * 6. Aşama CSV dışa aktarma (müşteriler, hareketler, boş şablon) ve müşteri/devir içe aktarma akışı.
 *
 * Güvenlik kuralları:
 * - Dolu veya boşluğu doğrulanamayan dışa aktarma hedeflerine ASLA yazılmaz ve bu dosyalar ASLA silinmez.
 * - Silme yalnızca işlemin başında boş olduğu doğrulanmış dosya için hata durumunda uygulanır.
 * - Mevcut kayıt sayısı veya müşteri listesi veritabanından okunamazsa 0/boş kabul edilmez, işlem durdurulur.
 * - SavedStateHandle ile süreç yeniden başlatmalarında seçilen SAF URI, export türü ve güvenlik bayrağı korunur.
 */
class CsvTransferViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val fileGateway: CsvFileGateway,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private val operationSubmitter = SingleFlightSubmitter()

    private val _uiState = MutableStateFlow(restoreInitialStateFromSavedState(savedStateHandle))
    val uiState: StateFlow<CsvTransferUiState> = _uiState.asStateFlow()

    fun requestExport(exportType: CsvExportType) {
        if (_uiState.value.isBusy) return
        if (exportType == CsvExportType.IMPORT_TEMPLATE) {
            prepareExportPicker(CsvExportType.IMPORT_TEMPLATE)
            return
        }
        _uiState.update {
            it.copy(
                step = CsvDialogStep.ExportWarningConfirm(exportType),
                destinationRejectedMessageRes = null,
                errorDialogMessageRes = null,
                showCleanupWarningDialog = false,
            )
        }
    }

    /**
     * SAF CreateDocument açılmadan hemen önce export türünü SavedStateHandle'a yazar;
     * sistem dosya seçicideyken uygulamayı kapatsa bile dönüşte doğru dışa aktarma türü korunur.
     */
    fun prepareExportPicker(exportType: CsvExportType) {
        savedStateHandle[KEY_PENDING_EXPORT_TYPE] = exportType.name
        _uiState.update {
            it.copy(
                step = CsvDialogStep.Idle,
                destinationRejectedMessageRes = null,
                errorDialogMessageRes = null,
                showCleanupWarningDialog = false,
            )
        }
    }

    fun onExportDestinationSelected(uriString: String?) {
        val pendingTypeName = savedStateHandle.get<String>(KEY_PENDING_EXPORT_TYPE)
        val exportType = pendingTypeName?.let { name ->
            CsvExportType.entries.firstOrNull { it.name == name }
        }
        if (uriString.isNullOrBlank() || exportType == null) {
            clearPersistedWorkflowState()
            _uiState.update { it.copy(step = CsvDialogStep.Idle) }
            return
        }

        viewModelScope.launch {
            val checkResult = withContext(ioDispatcher) {
                fileGateway.checkDestinationIsEmpty(uriString)
            }
            when (checkResult) {
                BackupDestinationCheckResult.ConfirmedEmpty -> {
                    savedStateHandle[KEY_PENDING_URI] = uriString
                    savedStateHandle[KEY_WORKFLOW_STEP] = STEP_TAG_EXPORT_READY
                    savedStateHandle[KEY_PENDING_EXPORT_TYPE] = exportType.name
                    savedStateHandle[KEY_VERIFIED_EMPTY_FOR_DELETION] = true
                    _uiState.update {
                        it.copy(
                            step = CsvDialogStep.PendingExportExecution(
                                targetUri = uriString,
                                exportType = exportType,
                                verifiedEmptyForDeletion = true,
                            ),
                            destinationRejectedMessageRes = null,
                            errorDialogMessageRes = null,
                            showCleanupWarningDialog = false,
                        )
                    }
                }
                BackupDestinationCheckResult.NonEmptyExistingFile -> {
                    clearPersistedWorkflowState()
                    _uiState.update {
                        it.copy(
                            step = CsvDialogStep.Idle,
                            busyPhase = null,
                            showCleanupWarningDialog = false,
                            destinationRejectedMessageRes = R.string.error_backup_existing_file_not_empty,
                        )
                    }
                }
                BackupDestinationCheckResult.Unverifiable -> {
                    clearPersistedWorkflowState()
                    _uiState.update {
                        it.copy(
                            step = CsvDialogStep.Idle,
                            busyPhase = null,
                            showCleanupWarningDialog = false,
                            destinationRejectedMessageRes = R.string.error_backup_destination_unverifiable,
                        )
                    }
                }
            }
        }
    }

    fun requestImportStart(csvStore: LedgerCsvStore) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            val attempt = operationSubmitter.runIfIdle {
                _uiState.update {
                    it.copy(
                        busyPhase = CsvBusyPhase.READING_AND_PARSING,
                        errorDialogMessageRes = null,
                        destinationRejectedMessageRes = null,
                    )
                }
                withContext(ioDispatcher) {
                    runCatchingSafe { csvStore.getCurrentRecordCountsForCsv() }
                }
            }

            when (attempt) {
                SubmitAttempt.IgnoredAlreadyInFlight -> Unit
                is SubmitAttempt.Executed -> {
                    attempt.value.fold(
                        onSuccess = { counts ->
                            _uiState.update {
                                it.copy(
                                    step = CsvDialogStep.ImportStartNotice(existingCounts = counts),
                                    busyPhase = null,
                                )
                            }
                        },
                        onFailure = {
                            // Kayıt sayısı okunamazsa ASLA 0 kabul edilmez; içe aktarma durdurulur.
                            _uiState.update {
                                it.copy(
                                    step = CsvDialogStep.Idle,
                                    busyPhase = null,
                                    errorDialogMessageRes = R.string.error_csv_db_read_failed,
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    fun onImportSourceSelected(uriString: String?) {
        if (uriString.isNullOrBlank()) {
            clearPersistedWorkflowState()
            _uiState.update { it.copy(step = CsvDialogStep.Idle) }
            return
        }
        savedStateHandle[KEY_PENDING_URI] = uriString
        savedStateHandle[KEY_WORKFLOW_STEP] = STEP_TAG_IMPORT_LOAD
        savedStateHandle.remove<String>(KEY_PENDING_EXPORT_TYPE)
        savedStateHandle[KEY_VERIFIED_EMPTY_FOR_DELETION] = false

        _uiState.update {
            it.copy(
                step = CsvDialogStep.PendingImportSourceLoad(sourceUri = uriString),
                destinationRejectedMessageRes = null,
                errorDialogMessageRes = null,
                showCleanupWarningDialog = false,
            )
        }
    }

    /**
     * Veritabanı hazır olduğunda bekleyen dışa aktarma veya içe aktarma yükleme adımını yürütür.
     * Süreç yeniden başlatma sonrasında dahi güvenli devamlılık sağlar.
     */
    fun continuePendingWorkflowIfNeeded(csvStore: LedgerCsvStore) {
        when (val current = _uiState.value.step) {
            is CsvDialogStep.PendingExportExecution -> executePendingExport(current, csvStore)
            is CsvDialogStep.PendingImportSourceLoad -> loadImportSource(current.sourceUri, csvStore)
            else -> Unit
        }
    }

    private fun executePendingExport(
        pending: CsvDialogStep.PendingExportExecution,
        csvStore: LedgerCsvStore,
    ) {
        viewModelScope.launch {
            val attempt = operationSubmitter.runIfIdle {
                _uiState.update { it.copy(busyPhase = CsvBusyPhase.EXPORTING) }
                withContext(ioDispatcher) {
                    val csvBytes: ByteArray = when (pending.exportType) {
                        CsvExportType.IMPORT_TEMPLATE -> CsvExporter.exportImportTemplateCsv()
                        CsvExportType.CUSTOMERS -> {
                            val snapshot = runCatchingSafe { csvStore.readExportSnapshot() }
                                .getOrElse { return@withContext CsvResult.Failure(CsvTransferError.DatabaseReadFailed) }
                            val groupNamesById = snapshot.groups.associate { it.id to it.name }
                            CsvExporter.exportCustomersCsv(
                                customersWithBalance = snapshot.customersWithBalance,
                                groupNamesById = groupNamesById,
                            )
                        }
                        CsvExportType.LEDGER_ENTRIES -> {
                            val snapshot = runCatchingSafe { csvStore.readExportSnapshot() }
                                .getOrElse { return@withContext CsvResult.Failure(CsvTransferError.DatabaseReadFailed) }
                            CsvExporter.exportLedgerEntriesCsv(
                                customers = snapshot.customers,
                                entries = snapshot.entries,
                            )
                        }
                    }
                    fileGateway.writeCsvBytes(
                        uriString = pending.targetUri,
                        bytes = csvBytes,
                    )
                }
            }

            when (attempt) {
                SubmitAttempt.IgnoredAlreadyInFlight -> Unit
                is SubmitAttempt.Executed -> {
                    when (val result = attempt.value) {
                        is CsvResult.Success -> {
                            clearPersistedWorkflowState()
                            val successRes = when (pending.exportType) {
                                CsvExportType.CUSTOMERS -> R.string.msg_csv_export_customers_success
                                CsvExportType.LEDGER_ENTRIES -> R.string.msg_csv_export_entries_success
                                CsvExportType.IMPORT_TEMPLATE -> R.string.msg_csv_export_template_success
                            }
                            _uiState.update {
                                it.copy(
                                    step = CsvDialogStep.Idle,
                                    busyPhase = null,
                                    statusMessage = CsvStatusMessage(successRes),
                                )
                            }
                        }
                        is CsvResult.Failure -> {
                            clearPersistedWorkflowState()
                            val errorRes = mapCsvError(result.error)
                            val isExistingOrUnverifiable =
                                result.error is CsvTransferError.ExistingFileNotEmpty ||
                                    result.error is CsvTransferError.DestinationUnverifiable
                            if (isExistingOrUnverifiable) {
                                // Dolu veya boşluğu doğrulanamayan dosyaya ASLA dokunulmaz ve silinmez!
                                _uiState.update {
                                    it.copy(
                                        step = CsvDialogStep.Idle,
                                        busyPhase = null,
                                        showCleanupWarningDialog = false,
                                        destinationRejectedMessageRes = errorRes,
                                    )
                                }
                            } else {
                                val showCleanupWarning = if (pending.verifiedEmptyForDeletion) {
                                    val deleted = withContext(ioDispatcher) {
                                        fileGateway.deleteDocumentSafe(pending.targetUri)
                                    }
                                    !deleted
                                } else {
                                    false
                                }
                                _uiState.update {
                                    it.copy(
                                        step = CsvDialogStep.Idle,
                                        busyPhase = null,
                                        showCleanupWarningDialog = showCleanupWarning,
                                        errorDialogMessageRes = errorRes,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun loadImportSource(
        sourceUri: String,
        csvStore: LedgerCsvStore,
    ) {
        viewModelScope.launch {
            val attempt = operationSubmitter.runIfIdle {
                _uiState.update { it.copy(busyPhase = CsvBusyPhase.READING_AND_PARSING) }
                withContext(ioDispatcher) {
                    val bytesResult = fileGateway.readBoundedCsvBytes(sourceUri)
                    val rawBytes = when (bytesResult) {
                        is CsvResult.Failure -> return@withContext bytesResult
                        is CsvResult.Success -> bytesResult.value
                    }
                    val tableResult = CsvCodec.parseCsvBytes(rawBytes)
                    val table = when (tableResult) {
                        is CsvResult.Failure -> return@withContext tableResult
                        is CsvResult.Success -> tableResult.value
                    }
                    if (CsvImportAnalyzer.isLedgerEntriesExportTable(table)) {
                        return@withContext CsvResult.Failure(CsvTransferError.LedgerEntriesFileNotAllowed)
                    }
                    val existingCustomers = runCatchingSafe {
                        csvStore.getAllCustomersForDuplicateCheck()
                    }.getOrElse {
                        return@withContext CsvResult.Failure(CsvTransferError.DatabaseReadFailed)
                    }
                    val existingGroups = runCatchingSafe {
                        csvStore.getAllGroupsForCsv()
                    }.getOrElse {
                        return@withContext CsvResult.Failure(CsvTransferError.DatabaseReadFailed)
                    }
                    val initialMapping = CsvImportAnalyzer.guessInitialMapping(table)
                    CsvResult.Success(
                        LoadedCsvImportSource(
                            table = table,
                            mapping = initialMapping,
                            existingCustomers = existingCustomers,
                            existingGroups = existingGroups,
                        ),
                    )
                }
            }

            when (attempt) {
                SubmitAttempt.IgnoredAlreadyInFlight -> Unit
                is SubmitAttempt.Executed -> {
                    when (val result = attempt.value) {
                        is CsvResult.Success -> {
                            val loaded = result.value
                            _uiState.update {
                                it.copy(
                                    step = CsvDialogStep.ImportColumnMapping(
                                        sourceUri = sourceUri,
                                        table = loaded.table,
                                        mapping = loaded.mapping,
                                        existingCustomers = loaded.existingCustomers,
                                        existingGroups = loaded.existingGroups,
                                    ),
                                    busyPhase = null,
                                )
                            }
                        }
                        is CsvResult.Failure -> {
                            clearPersistedWorkflowState()
                            _uiState.update {
                                it.copy(
                                    step = CsvDialogStep.Idle,
                                    busyPhase = null,
                                    errorDialogMessageRes = mapCsvError(result.error),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun updateNameColumn(columnIndex: Int) {
        _uiState.update { state ->
            val current = state.step as? CsvDialogStep.ImportColumnMapping ?: return@update state
            val clamped = columnIndex.coerceIn(0, (current.table.maxColumnCount - 1).coerceAtLeast(0))
            val updatedPhone = current.mapping.phoneColumnIndex?.takeIf { it != clamped }
            val updatedBalance = current.mapping.balanceColumnIndex?.takeIf { it != clamped }
            state.copy(
                step = current.copy(
                    mapping = current.mapping.copy(
                        nameColumnIndex = clamped,
                        phoneColumnIndex = updatedPhone,
                        balanceColumnIndex = updatedBalance,
                    ),
                    errorRes = null,
                ),
            )
        }
    }

    fun updatePhoneColumn(columnIndex: Int?) {
        _uiState.update { state ->
            val current = state.step as? CsvDialogStep.ImportColumnMapping ?: return@update state
            val valid = columnIndex?.takeIf {
                it in 0 until current.table.maxColumnCount && it != current.mapping.nameColumnIndex
            }
            val updatedBalance = current.mapping.balanceColumnIndex?.takeIf { it != valid }
            state.copy(
                step = current.copy(
                    mapping = current.mapping.copy(
                        phoneColumnIndex = valid,
                        balanceColumnIndex = updatedBalance,
                    ),
                    errorRes = null,
                ),
            )
        }
    }

    fun updateBalanceColumn(columnIndex: Int?) {
        _uiState.update { state ->
            val current = state.step as? CsvDialogStep.ImportColumnMapping ?: return@update state
            val valid = columnIndex?.takeIf {
                it in 0 until current.table.maxColumnCount && it != current.mapping.nameColumnIndex
            }
            val updatedPhone = current.mapping.phoneColumnIndex?.takeIf { it != valid }
            state.copy(
                step = current.copy(
                    mapping = current.mapping.copy(
                        phoneColumnIndex = updatedPhone,
                        balanceColumnIndex = valid,
                    ),
                    errorRes = null,
                ),
            )
        }
    }

    fun updateHasHeaderRow(hasHeaderRow: Boolean) {
        _uiState.update { state ->
            val current = state.step as? CsvDialogStep.ImportColumnMapping ?: return@update state
            state.copy(
                step = current.copy(
                    mapping = current.mapping.copy(hasHeaderRow = hasHeaderRow),
                    errorRes = null,
                ),
            )
        }
    }

    fun proceedToImportPreview() {
        val current = _uiState.value.step as? CsvDialogStep.ImportColumnMapping ?: return
        if (_uiState.value.isBusy) return
        val analysis = CsvImportAnalyzer.analyzeImport(
            table = current.table,
            mapping = current.mapping,
            existingCustomers = current.existingCustomers,
            includeDuplicates = false,
            existingGroups = current.existingGroups,
        )
        when (analysis) {
            is CsvResult.Failure -> {
                _uiState.update {
                    it.copy(
                        step = current.copy(errorRes = mapCsvError(analysis.error)),
                    )
                }
            }
            is CsvResult.Success -> {
                _uiState.update {
                    it.copy(
                        step = CsvDialogStep.ImportPreview(
                            sourceUri = current.sourceUri,
                            table = current.table,
                            mapping = current.mapping,
                            existingCustomers = current.existingCustomers,
                            existingGroups = current.existingGroups,
                            includeDuplicates = false,
                            preview = analysis.value,
                        ),
                    )
                }
            }
        }
    }

    fun toggleIncludeDuplicates(includeDuplicates: Boolean) {
        val current = _uiState.value.step as? CsvDialogStep.ImportPreview ?: return
        if (_uiState.value.isBusy) return
        val analysis = CsvImportAnalyzer.analyzeImport(
            table = current.table,
            mapping = current.mapping,
            existingCustomers = current.existingCustomers,
            includeDuplicates = includeDuplicates,
            existingGroups = current.existingGroups,
        )
        when (analysis) {
            is CsvResult.Success -> {
                _uiState.update {
                    it.copy(
                        step = current.copy(
                            includeDuplicates = includeDuplicates,
                            preview = analysis.value,
                            errorRes = null,
                        ),
                    )
                }
            }
            is CsvResult.Failure -> {
                _uiState.update {
                    it.copy(step = current.copy(errorRes = mapCsvError(analysis.error)))
                }
            }
        }
    }

    fun returnToMappingFromPreview() {
        val current = _uiState.value.step as? CsvDialogStep.ImportPreview ?: return
        if (_uiState.value.isBusy) return
        _uiState.update {
            it.copy(
                step = CsvDialogStep.ImportColumnMapping(
                    sourceUri = current.sourceUri,
                    table = current.table,
                    mapping = current.mapping,
                    existingCustomers = current.existingCustomers,
                    existingGroups = current.existingGroups,
                ),
            )
        }
    }

    fun confirmImport(csvStore: LedgerCsvStore) {
        val current = _uiState.value.step as? CsvDialogStep.ImportPreview ?: return
        if (current.preview.toImport.isEmpty()) return

        viewModelScope.launch {
            val attempt = operationSubmitter.runIfIdle {
                _uiState.update {
                    it.copy(
                        busyPhase = CsvBusyPhase.IMPORTING_DATABASE,
                        step = current.copy(errorRes = null),
                    )
                }
                val nowMillis = nowProvider()
                val todayUtcMidnight = LedgerDateUtil.todayUtcMidnightMillis(nowMillis)
                withContext(ioDispatcher) {
                    runCatchingSafe {
                        csvStore.importCsvCustomersAtomic(
                            candidates = current.preview.toImport,
                            entryDateUtcMidnightMillis = todayUtcMidnight,
                            nowMillis = nowMillis,
                        )
                    }
                }
            }

            when (attempt) {
                SubmitAttempt.IgnoredAlreadyInFlight -> Unit
                is SubmitAttempt.Executed -> {
                    attempt.value.fold(
                        onSuccess = { addedCount ->
                            clearPersistedWorkflowState()
                            _uiState.update {
                                it.copy(
                                    step = CsvDialogStep.Idle,
                                    busyPhase = null,
                                    statusMessage = CsvStatusMessage(
                                        messageRes = R.string.msg_csv_import_success,
                                        argInt = addedCount,
                                    ),
                                )
                            }
                        },
                        onFailure = {
                            _uiState.update { state ->
                                val latest = state.step as? CsvDialogStep.ImportPreview
                                state.copy(
                                    step = (latest ?: current).copy(
                                        errorRes = R.string.error_csv_db_write_failed,
                                    ),
                                    busyPhase = null,
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    fun cancelActiveDialog() {
        if (_uiState.value.isBusy) return
        clearPersistedWorkflowState()
        _uiState.update {
            it.copy(step = CsvDialogStep.Idle)
        }
    }

    fun dismissCleanupWarningDialog() {
        _uiState.update { it.copy(showCleanupWarningDialog = false) }
    }

    fun dismissDestinationRejectedDialog() {
        _uiState.update { it.copy(destinationRejectedMessageRes = null) }
    }

    fun dismissErrorDialog() {
        _uiState.update { it.copy(errorDialogMessageRes = null) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun clearPersistedWorkflowState() {
        savedStateHandle.remove<String>(KEY_PENDING_URI)
        savedStateHandle.remove<String>(KEY_WORKFLOW_STEP)
        savedStateHandle.remove<String>(KEY_PENDING_EXPORT_TYPE)
        savedStateHandle.remove<Boolean>(KEY_VERIFIED_EMPTY_FOR_DELETION)
    }

    private data class LoadedCsvImportSource(
        val table: CsvParsedTable,
        val mapping: CsvColumnMapping,
        val existingCustomers: List<Customer>,
        val existingGroups: List<CustomerGroup>,
    )

    companion object {
        internal const val KEY_PENDING_URI = "csv_pending_uri"
        internal const val KEY_WORKFLOW_STEP = "csv_workflow_step"
        internal const val KEY_PENDING_EXPORT_TYPE = "csv_pending_export_type"
        internal const val KEY_VERIFIED_EMPTY_FOR_DELETION = "csv_verified_empty_for_deletion"
        internal const val STEP_TAG_EXPORT_READY = "CSV_EXPORT_READY"
        internal const val STEP_TAG_IMPORT_LOAD = "CSV_IMPORT_LOAD"

        private fun restoreInitialStateFromSavedState(
            savedStateHandle: SavedStateHandle,
        ): CsvTransferUiState {
            val uri = savedStateHandle.get<String>(KEY_PENDING_URI)
            val stepTag = savedStateHandle.get<String>(KEY_WORKFLOW_STEP)
            val verifiedEmpty = savedStateHandle.get<Boolean>(KEY_VERIFIED_EMPTY_FOR_DELETION) == true
            val exportType = savedStateHandle.get<String>(KEY_PENDING_EXPORT_TYPE)?.let { name ->
                CsvExportType.entries.firstOrNull { it.name == name }
            }
            val step = when {
                uri.isNullOrBlank() -> CsvDialogStep.Idle
                stepTag == STEP_TAG_EXPORT_READY && exportType != null -> {
                    CsvDialogStep.PendingExportExecution(
                        targetUri = uri,
                        exportType = exportType,
                        verifiedEmptyForDeletion = verifiedEmpty,
                    )
                }
                stepTag == STEP_TAG_IMPORT_LOAD -> CsvDialogStep.PendingImportSourceLoad(sourceUri = uri)
                else -> CsvDialogStep.Idle
            }
            return CsvTransferUiState(step = step)
        }

        @StringRes
        internal fun mapCsvError(error: CsvTransferError): Int = when (error) {
            CsvTransferError.FileTooLarge -> R.string.error_csv_file_too_large
            CsvTransferError.TooManyRows -> R.string.error_csv_too_many_rows
            CsvTransferError.EmptyFile -> R.string.error_csv_empty_file
            CsvTransferError.MalformedCsv -> R.string.error_csv_malformed
            CsvTransferError.LedgerEntriesFileNotAllowed -> R.string.error_csv_ledger_entries_not_allowed
            CsvTransferError.ExistingFileNotEmpty -> R.string.error_backup_existing_file_not_empty
            CsvTransferError.DestinationUnverifiable -> R.string.error_backup_destination_unverifiable
            CsvTransferError.DatabaseReadFailed -> R.string.error_csv_db_read_failed
            CsvTransferError.DatabaseWriteFailed -> R.string.error_csv_db_write_failed
            CsvTransferError.IoFailure -> R.string.error_csv_io_failure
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
                return CsvTransferViewModel(
                    savedStateHandle = handle,
                    fileGateway = CsvFileManager(application),
                ) as T
            }
        }
    }
}
