package com.yunusemredogan.veresiye.domain.csv

import com.yunusemredogan.veresiye.domain.model.AccountType
import java.util.Calendar
import java.util.TimeZone

enum class CsvExportType {
    CUSTOMERS,
    LEDGER_ENTRIES,
    IMPORT_TEMPLATE,
}

enum class CsvEncoding {
    UTF_8_BOM,
    UTF_8,
    WINDOWS_1254,
}

enum class CsvDelimiter(val char: Char) {
    SEMICOLON(';'),
    COMMA(','),
    TAB('\t'),
}

data class CsvParsedTable(
    val encoding: CsvEncoding,
    val delimiter: CsvDelimiter,
    val rows: List<List<String>>,
    val rowStartLineNumbers: List<Int>,
) {
    val maxColumnCount: Int
        get() = rows.maxOfOrNull { it.size } ?: 0
}

data class CsvColumnMapping(
    val nameColumnIndex: Int,
    val phoneColumnIndex: Int?,
    val balanceColumnIndex: Int?,
    val hasHeaderRow: Boolean,
    val accountTypeColumnIndex: Int? = null,
    val companyTitleColumnIndex: Int? = null,
    val taxOfficeColumnIndex: Int? = null,
    val taxNumberColumnIndex: Int? = null,
    val groupColumnIndex: Int? = null,
)

data class CsvImportCandidate(
    val sourceLineNumber: Int,
    val name: String,
    val phone: String?,
    val balanceKurus: Long,
    val accountType: AccountType = AccountType.INDIVIDUAL,
    val companyTitle: String? = null,
    val taxOffice: String? = null,
    val taxNumber: String? = null,
    val groupName: String? = null,
)

enum class CsvSkippedReason {
    DUPLICATE_EXISTING_CUSTOMER,
    DUPLICATE_IN_FILE,
}

data class CsvSkippedRow(
    val sourceLineNumber: Int,
    val rawName: String,
    val reason: CsvSkippedReason,
)

enum class CsvErrorReason {
    MISSING_NAME_COLUMN,
    BLANK_NAME,
    AMBIGUOUS_AMOUNT_USE_COMMA,
    AMOUNT_TOO_MANY_DECIMALS,
    AMOUNT_TOO_LARGE,
    INVALID_AMOUNT_FORMAT,
}

data class CsvInvalidRow(
    val sourceLineNumber: Int,
    val rawName: String?,
    val rawBalance: String?,
    val reason: CsvErrorReason,
)

data class CsvImportPreview(
    val toImport: List<CsvImportCandidate>,
    val skippedDuplicates: List<CsvSkippedRow>,
    val invalidRows: List<CsvInvalidRow>,
    val totalPositiveDebtKurus: Long,
    val totalNegativeCreditKurus: Long,
    val newGroupNamesToCreate: List<String> = emptyList(),
) {
    val importableCount: Int get() = toImport.size
    val skippedCount: Int get() = skippedDuplicates.size
    val invalidCount: Int get() = invalidRows.size
    val newGroupCount: Int get() = newGroupNamesToCreate.size
}

sealed interface CsvTransferError {
    data object FileTooLarge : CsvTransferError
    data object TooManyRows : CsvTransferError
    data object EmptyFile : CsvTransferError
    data object MalformedCsv : CsvTransferError
    data object LedgerEntriesFileNotAllowed : CsvTransferError
    data object ExistingFileNotEmpty : CsvTransferError
    data object DestinationUnverifiable : CsvTransferError
    data object DatabaseReadFailed : CsvTransferError
    data object DatabaseWriteFailed : CsvTransferError
    data object IoFailure : CsvTransferError
}

sealed interface CsvResult<out T> {
    data class Success<T>(val value: T) : CsvResult<T>
    data class Failure(val error: CsvTransferError) : CsvResult<Nothing>
}

object CsvFileNaming {
    fun buildSuggestedFileName(
        exportType: CsvExportType,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        if (exportType == CsvExportType.IMPORT_TEMPLATE) {
            return "veresiye-ornek-sablon.csv"
        }
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
        }
        val year = cal.get(Calendar.YEAR).toString().padStart(4, '0')
        val month = (cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        val day = cal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        val prefix = when (exportType) {
            CsvExportType.CUSTOMERS -> "veresiye-musteriler"
            CsvExportType.LEDGER_ENTRIES -> "veresiye-hareketler"
            CsvExportType.IMPORT_TEMPLATE -> "veresiye-ornek-sablon"
        }
        return "$prefix-$year-$month-$day.csv"
    }
}
