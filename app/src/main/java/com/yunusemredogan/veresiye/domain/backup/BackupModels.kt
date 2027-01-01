package com.yunusemredogan.veresiye.domain.backup

import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import java.util.Calendar
import java.util.TimeZone

data class BackupPayload(
    val backupFormatVersion: Int,
    val schemaVersion: Int,
    val exportedAtMillis: Long,
    val appVersionName: String,
    val customers: List<Customer>,
    val ledgerEntries: List<LedgerEntry>,
    val customerGroups: List<CustomerGroup> = emptyList(),
)

data class BackupSummary(
    val exportedAtMillis: Long,
    val totalCustomerCount: Int,
    val archivedCustomerCount: Int,
    val entryCount: Int,
    val totalReceivableKurus: Long,
)

data class ValidatedBackup(
    val payload: BackupPayload,
    val summary: BackupSummary,
)

enum class PayloadCorruptionReason {
    UNSUPPORTED_VERSION,
    INVALID_JSON,
    INVALID_CUSTOMER_ID,
    DUPLICATE_CUSTOMER_ID,
    BLANK_CUSTOMER_NAME,
    INVALID_ENTRY_ID,
    DUPLICATE_ENTRY_ID,
    UNKNOWN_CUSTOMER_REFERENCE,
    INVALID_ENTRY_AMOUNT,
    INVALID_ENTRY_DATE,
    REVERSAL_MISSING_TARGET,
    REVERSAL_TARGET_NOT_FOUND,
    REVERSAL_OF_REVERSAL,
    REVERSAL_CUSTOMER_MISMATCH,
    REVERSAL_AMOUNT_MISMATCH,
    DUPLICATE_REVERSAL_TARGET,
    NON_REVERSAL_HAS_REVERSAL_TARGET,
    INVALID_GROUP_ID,
    DUPLICATE_GROUP_ID,
    INVALID_GROUP_NAME,
    UNKNOWN_GROUP_REFERENCE,
}

sealed interface BackupError {
    data object PasswordTooShort : BackupError
    data object InvalidMagic : BackupError
    data class UnsupportedFutureVersion(val version: Int) : BackupError
    data object InvalidHeader : BackupError
    data object InvalidIterations : BackupError
    data object TruncatedFile : BackupError
    data object FileTooLarge : BackupError
    data object InvalidPasswordOrCorrupted : BackupError
    data class CorruptedPayload(val reason: PayloadCorruptionReason) : BackupError
    data object ReadBackMismatch : BackupError
    data object ExistingFileNotEmpty : BackupError
    data object DestinationUnverifiable : BackupError
    data object RecordCountsReadFailed : BackupError
    data object IoFailure : BackupError
}

sealed interface BackupCryptoResult<out T> {
    data class Success<T>(val value: T) : BackupCryptoResult<T>
    data class Failure(val error: BackupError) : BackupCryptoResult<Nothing>
}

/**
 * 7 günlük yedekleme hatırlatma kuralı:
 * - Kayıt yoksa hatırlatmaz.
 * - Son yedek varsa son yedek tarihinden itibaren > 7 gün geçtiyse hatırlatır.
 * - Hiç yedek alınmamışsa ilk müşterinin eklendiği tarihten itibaren > 7 gün geçtiyse hatırlatır.
 */
object BackupReminderPolicy {

    const val REMINDER_THRESHOLD_MILLIS: Long = 7L * 24L * 60L * 60L * 1000L

    fun shouldRemindBackup(
        hasAnyRecords: Boolean,
        earliestCustomerCreatedAtMillis: Long?,
        lastBackupAtMillis: Long?,
        nowMillis: Long,
    ): Boolean {
        if (!hasAnyRecords) return false
        val referenceMillis = lastBackupAtMillis ?: earliestCustomerCreatedAtMillis ?: return false
        val elapsedMillis = nowMillis - referenceMillis
        return elapsedMillis > REMINDER_THRESHOLD_MILLIS
    }

    fun formatLocalDateTimeTurkish(
        timestampMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = timestampMillis
        }
        val day = cal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        val month = (cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        val year = cal.get(Calendar.YEAR).toString().padStart(4, '0')
        val hour = cal.get(Calendar.HOUR_OF_DAY).toString().padStart(2, '0')
        val minute = cal.get(Calendar.MINUTE).toString().padStart(2, '0')
        return "$day.$month.$year $hour:$minute"
    }

    fun buildSuggestedBackupFileName(
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
        }
        val year = cal.get(Calendar.YEAR).toString().padStart(4, '0')
        val month = (cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        val day = cal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        return "veresiye-yedek-$year-$month-$day.veresiye"
    }
}
