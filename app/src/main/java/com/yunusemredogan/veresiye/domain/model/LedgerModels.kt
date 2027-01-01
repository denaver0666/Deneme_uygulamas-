package com.yunusemredogan.veresiye.domain.model

enum class AccountType {
    INDIVIDUAL,
    COMPANY,
    ;

    companion object {
        fun fromStorageOrDefault(raw: String?): AccountType {
            if (raw.isNullOrBlank()) return INDIVIDUAL
            return entries.firstOrNull { it.name == raw.trim().uppercase() } ?: INDIVIDUAL
        }

        fun fromStorageStrictOrNull(raw: String?): AccountType? {
            if (raw.isNullOrBlank()) return null
            return entries.firstOrNull { it.name == raw.trim().uppercase() }
        }
    }
}

enum class PaymentMethod {
    CASH,
    CARD,
    BANK_TRANSFER,
    OTHER,
    ;

    companion object {
        fun fromStorageOrNull(raw: String?): PaymentMethod? {
            if (raw.isNullOrBlank()) return null
            return entries.firstOrNull { it.name == raw.trim().uppercase() }
        }
    }
}

object TaxNumberValidator {
    const val MAX_DIGITS = 11
    const val TAX_ID_LENGTH = 10
    const val NATIONAL_ID_LENGTH = 11

    fun sanitizeDigits(raw: String): String = buildString(raw.length.coerceAtMost(MAX_DIGITS)) {
        for (ch in raw) {
            if (ch in '0'..'9') {
                append(ch)
                if (length >= MAX_DIGITS) break
            }
        }
    }

    fun shouldShowLengthWarning(rawOrSanitized: String): Boolean {
        val digits = sanitizeDigits(rawOrSanitized)
        return digits.isNotEmpty() && digits.length != TAX_ID_LENGTH && digits.length != NATIONAL_ID_LENGTH
    }
}

data class CustomerGroup(
    val id: Long,
    val name: String,
    val createdAtMillis: Long,
)

data class Customer(
    val id: Long,
    val name: String,
    val phone: String?,
    val isArchived: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val accountType: AccountType = AccountType.INDIVIDUAL,
    val companyTitle: String? = null,
    val taxOffice: String? = null,
    val taxNumber: String? = null,
    val groupId: Long? = null,
)

enum class LedgerEntryType {
    DEBT,
    PAYMENT,
    REVERSAL,
}

data class LedgerEntry(
    val id: Long,
    val customerId: Long,
    val entryType: LedgerEntryType,
    val signedAmountKurus: Long,
    val entryDateMillis: Long,
    val dueDateMillis: Long?,
    val note: String?,
    val reversesEntryId: Long?,
    val createdAtMillis: Long,
    val paymentMethod: PaymentMethod? = null,
)

data class CustomerWithBalance(
    val customer: Customer,
    val balanceKurus: Long,
)

enum class ValidationReason {
    CUSTOMER_NAME_BLANK,
    AMOUNT_MUST_BE_POSITIVE,
    INVALID_CORRECTION_TYPE,
    ENTRY_DATE_IN_FUTURE,
    DUE_DATE_BEFORE_ENTRY_DATE,
}

sealed interface CustomerMutationResult {
    data class Success(val customerId: Long) : CustomerMutationResult
    data class ValidationError(val reason: ValidationReason) : CustomerMutationResult
    data object CustomerNotFound : CustomerMutationResult
}

sealed interface GroupMutationResult {
    data class Success(val groupId: Long) : GroupMutationResult
    data class ValidationError(
        val error: com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidationError,
    ) : GroupMutationResult

    data object GroupNotFound : GroupMutationResult
}

sealed interface DeleteGroupResult {
    data object Deleted : DeleteGroupResult
    data object GroupNotFound : DeleteGroupResult
}

sealed interface ArchiveCustomerResult {
    data object Archived : ArchiveCustomerResult
    data object AlreadyArchived : ArchiveCustomerResult
    data object CustomerNotFound : ArchiveCustomerResult
    data class NonZeroBalance(val balanceKurus: Long) : ArchiveCustomerResult
}

sealed interface UnarchiveCustomerResult {
    data object Unarchived : UnarchiveCustomerResult
    data object AlreadyActive : UnarchiveCustomerResult
    data object CustomerNotFound : UnarchiveCustomerResult
}

sealed interface EntryMutationResult {
    data class Success(val entryId: Long) : EntryMutationResult
    data class ValidationError(val reason: ValidationReason) : EntryMutationResult
    data object CustomerNotFound : EntryMutationResult
    data object CustomerArchived : EntryMutationResult
    data object EntryNotFound : EntryMutationResult
    data object CannotReverseReversal : EntryMutationResult
    data object AlreadyReversed : EntryMutationResult
    data object NoCreditToRefund : EntryMutationResult
    data class RefundExceedsCredit(val maxRefundableKurus: Long) : EntryMutationResult
}

sealed interface CappedPaymentResult {
    data class Success(
        val entryId: Long,
        val recordedAmountKurus: Long,
        val changeReturnedKurus: Long,
    ) : CappedPaymentResult

    data class ValidationError(val reason: ValidationReason) : CappedPaymentResult
    data object CustomerNotFound : CappedPaymentResult
    data object CustomerArchived : CappedPaymentResult
    data object NoDebtToPay : CappedPaymentResult
}

sealed interface CorrectionResult {
    data class Success(
        val reversalEntryId: Long,
        val newEntryId: Long,
    ) : CorrectionResult

    data class ValidationError(val reason: ValidationReason) : CorrectionResult
    data object EntryNotFound : CorrectionResult
    data object CustomerNotFound : CorrectionResult
    data object CustomerArchived : CorrectionResult
    data object CannotReverseReversal : CorrectionResult
    data object AlreadyReversed : CorrectionResult
    data object CannotCorrectRefund : CorrectionResult
}

enum class DatabaseErrorCode {
    ERR_DB_MISSING,
    ERR_KEY_MISSING,
    ERR_KEY_CORRUPT,
    ERR_KEY_DECRYPT,
    ERR_KEYSTORE_UNAVAILABLE,
    ERR_SQLCIPHER_LOAD,
    ERR_DB_OPEN,
}

sealed interface DatabaseOpenState {
    data object Loading : DatabaseOpenState
    data class Ready(val cipherVersion: String) : DatabaseOpenState
    data class Error(val code: DatabaseErrorCode) : DatabaseOpenState
}
