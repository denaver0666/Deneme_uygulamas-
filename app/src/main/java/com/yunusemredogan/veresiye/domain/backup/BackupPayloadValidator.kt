package com.yunusemredogan.veresiye.domain.backup

import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidator
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType

/**
 * Geri yükleme öncesi tüm yedek verisini bellekte katı biçimde doğrular.
 * Aşağıdaki kurallardan biri bile ihlal edilirse hiçbir kayıt veritabanına yazılmaz:
 * - Geçerli biçim (v1) ve şema sürümü (v1, v2 veya v3; v4+ gelecek sürüm olarak reddedilir)
 * - Geçerli müşteri grupları ve müşteri grup referansları
 * - Benzersiz pozitif müşteri kimlikleri ve boş olmayan müşteri adları
 * - Benzersiz pozitif hareket kimlikleri, geçerli müşteri referansları ve tutar işaretleri
 * - İptal kaydı (REVERSAL):
 *   1. Asıl kayıt mevcut olmalı ve aynı müşteriye ait olmalı
 *   2. İptal tutarı asıl kaydın tam tersi (-original) olmalı
 *   3. Bir kayıt en fazla bir kez iptal edilmiş olmalı
 *   4. İptalin iptali (REVERSAL -> REVERSAL) ve kendi kendini iptal kesinlikle reddedilmeli
 * - İptal olmayan kayıtlarda reversesEntryId null olmalı
 */
object BackupPayloadValidator {

    const val SUPPORTED_FORMAT_VERSION = 1
    const val MIN_SUPPORTED_SCHEMA_VERSION = 1
    const val SUPPORTED_SCHEMA_VERSION = 3

    fun validate(payload: BackupPayload): BackupCryptoResult<ValidatedBackup> {
        if (payload.backupFormatVersion > SUPPORTED_FORMAT_VERSION) {
            return BackupCryptoResult.Failure(
                BackupError.UnsupportedFutureVersion(payload.backupFormatVersion),
            )
        }
        if (payload.schemaVersion > SUPPORTED_SCHEMA_VERSION) {
            return BackupCryptoResult.Failure(
                BackupError.UnsupportedFutureVersion(payload.schemaVersion),
            )
        }
        if (payload.backupFormatVersion != SUPPORTED_FORMAT_VERSION ||
            payload.schemaVersion < MIN_SUPPORTED_SCHEMA_VERSION
        ) {
            return fail(PayloadCorruptionReason.UNSUPPORTED_VERSION)
        }

        val groupsById = HashMap<Long, CustomerGroup>(payload.customerGroups.size)
        for (group in payload.customerGroups) {
            if (group.id <= 0L) {
                return fail(PayloadCorruptionReason.INVALID_GROUP_ID)
            }
            if (groupsById.put(group.id, group) != null) {
                return fail(PayloadCorruptionReason.DUPLICATE_GROUP_ID)
            }
            val trimmedGroupName = group.name.trim()
            if (trimmedGroupName.isEmpty() || trimmedGroupName.length > CustomerGroupValidator.MAX_NAME_LENGTH) {
                return fail(PayloadCorruptionReason.INVALID_GROUP_NAME)
            }
        }

        val customersById = HashMap<Long, Customer>(payload.customers.size)
        for (customer in payload.customers) {
            if (customer.id <= 0L) {
                return fail(PayloadCorruptionReason.INVALID_CUSTOMER_ID)
            }
            if (customersById.put(customer.id, customer) != null) {
                return fail(PayloadCorruptionReason.DUPLICATE_CUSTOMER_ID)
            }
            if (customer.name.trim().isEmpty()) {
                return fail(PayloadCorruptionReason.BLANK_CUSTOMER_NAME)
            }
            val groupId = customer.groupId
            if (groupId != null && !groupsById.containsKey(groupId)) {
                return fail(PayloadCorruptionReason.UNKNOWN_GROUP_REFERENCE)
            }
        }

        val entriesById = HashMap<Long, LedgerEntry>(payload.ledgerEntries.size)
        for (entry in payload.ledgerEntries) {
            if (entry.id <= 0L) {
                return fail(PayloadCorruptionReason.INVALID_ENTRY_ID)
            }
            if (entriesById.put(entry.id, entry) != null) {
                return fail(PayloadCorruptionReason.DUPLICATE_ENTRY_ID)
            }
            if (!customersById.containsKey(entry.customerId)) {
                return fail(PayloadCorruptionReason.UNKNOWN_CUSTOMER_REFERENCE)
            }
            if (entry.entryDateMillis <= 0L) {
                return fail(PayloadCorruptionReason.INVALID_ENTRY_DATE)
            }
            val amountValid = when (entry.entryType) {
                LedgerEntryType.DEBT -> entry.signedAmountKurus > 0L
                LedgerEntryType.PAYMENT -> entry.signedAmountKurus < 0L && entry.signedAmountKurus != Long.MIN_VALUE
                LedgerEntryType.REVERSAL -> entry.signedAmountKurus != 0L && entry.signedAmountKurus != Long.MIN_VALUE
            }
            if (!amountValid) {
                return fail(PayloadCorruptionReason.INVALID_ENTRY_AMOUNT)
            }
        }

        val reversedTargetsSeen = HashSet<Long>()
        for (entry in payload.ledgerEntries) {
            if (entry.entryType == LedgerEntryType.REVERSAL) {
                val targetId = entry.reversesEntryId
                    ?: return fail(PayloadCorruptionReason.REVERSAL_MISSING_TARGET)
                if (targetId == entry.id) {
                    return fail(PayloadCorruptionReason.REVERSAL_OF_REVERSAL)
                }
                val target = entriesById[targetId]
                    ?: return fail(PayloadCorruptionReason.REVERSAL_TARGET_NOT_FOUND)
                if (target.entryType == LedgerEntryType.REVERSAL) {
                    return fail(PayloadCorruptionReason.REVERSAL_OF_REVERSAL)
                }
                if (target.customerId != entry.customerId) {
                    return fail(PayloadCorruptionReason.REVERSAL_CUSTOMER_MISMATCH)
                }
                if (target.signedAmountKurus == Long.MIN_VALUE ||
                    entry.signedAmountKurus != -target.signedAmountKurus
                ) {
                    return fail(PayloadCorruptionReason.REVERSAL_AMOUNT_MISMATCH)
                }
                if (!reversedTargetsSeen.add(targetId)) {
                    return fail(PayloadCorruptionReason.DUPLICATE_REVERSAL_TARGET)
                }
            } else {
                if (entry.reversesEntryId != null) {
                    return fail(PayloadCorruptionReason.NON_REVERSAL_HAS_REVERSAL_TARGET)
                }
            }
        }

        val entriesByCustomer = payload.ledgerEntries.groupBy { it.customerId }
        val customersWithBalance = try {
            payload.customers.map { customer ->
                val balance = BalanceCalculator.calculateCustomerBalanceKurus(
                    entriesByCustomer[customer.id].orEmpty(),
                )
                CustomerWithBalance(customer = customer, balanceKurus = balance)
            }
        } catch (_: ArithmeticException) {
            return fail(PayloadCorruptionReason.INVALID_ENTRY_AMOUNT)
        }

        val totalReceivable = try {
            BalanceCalculator.calculateTotalReceivableKurus(customersWithBalance)
        } catch (_: ArithmeticException) {
            return fail(PayloadCorruptionReason.INVALID_ENTRY_AMOUNT)
        }

        val summary = BackupSummary(
            exportedAtMillis = payload.exportedAtMillis,
            totalCustomerCount = payload.customers.size,
            archivedCustomerCount = payload.customers.count { it.isArchived },
            entryCount = payload.ledgerEntries.size,
            totalReceivableKurus = totalReceivable,
        )

        return BackupCryptoResult.Success(
            ValidatedBackup(
                payload = payload,
                summary = summary,
            ),
        )
    }

    private fun fail(reason: PayloadCorruptionReason): BackupCryptoResult<Nothing> =
        BackupCryptoResult.Failure(BackupError.CorruptedPayload(reason))
}
