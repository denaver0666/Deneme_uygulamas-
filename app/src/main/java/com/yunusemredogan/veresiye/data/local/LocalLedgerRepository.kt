package com.yunusemredogan.veresiye.data.local

import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidationResult
import com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidator
import com.yunusemredogan.veresiye.domain.logic.DateValidationError
import com.yunusemredogan.veresiye.domain.logic.DateValidationResult
import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import com.yunusemredogan.veresiye.domain.logic.RefundEntryRules
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.ArchiveCustomerResult
import com.yunusemredogan.veresiye.domain.model.CappedPaymentResult
import com.yunusemredogan.veresiye.domain.model.CorrectionResult
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.DeleteGroupResult
import com.yunusemredogan.veresiye.domain.model.EntryMutationResult
import com.yunusemredogan.veresiye.domain.model.GroupMutationResult
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod
import com.yunusemredogan.veresiye.domain.model.TaxNumberValidator
import com.yunusemredogan.veresiye.domain.model.UnarchiveCustomerResult
import com.yunusemredogan.veresiye.domain.model.ValidationReason
import com.yunusemredogan.veresiye.domain.backup.BackupCryptoResult
import com.yunusemredogan.veresiye.domain.backup.BackupPayload
import com.yunusemredogan.veresiye.domain.backup.BackupPayloadValidator
import com.yunusemredogan.veresiye.domain.csv.CsvImportAnalyzer
import com.yunusemredogan.veresiye.domain.csv.CsvImportCandidate
import com.yunusemredogan.veresiye.domain.repository.CsvExportSnapshot
import com.yunusemredogan.veresiye.domain.repository.LedgerBackupStore
import com.yunusemredogan.veresiye.domain.repository.LedgerCsvStore
import com.yunusemredogan.veresiye.domain.repository.LedgerRecordCounts
import com.yunusemredogan.veresiye.domain.repository.LedgerRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Şifreli yerel Room veritabanı üzerinde çalışan LedgerRepository, LedgerBackupStore ve LedgerCsvStore uygulaması.
 * Tüm yazma işlemleri Room withTransaction içinde atomik olarak yürütülür.
 * Normal defter kullanımında kalıcı silme işlemi yoktur; yalnızca doğrulanmış yedek geri yükleme
 * tek bir atomik transaction içinde tüm kayıtları değiştirir.
 */
class LocalLedgerRepository(
    private val database: VeresiyeDatabase,
) : LedgerRepository, LedgerBackupStore, LedgerCsvStore {

    private val customerGroupDao: CustomerGroupDao = database.customerGroupDao()
    private val customerDao: CustomerDao = database.customerDao()
    private val ledgerEntryDao: LedgerEntryDao = database.ledgerEntryDao()

    override fun observeCustomersWithBalance(includeArchived: Boolean): Flow<List<CustomerWithBalance>> {
        return customerDao.observeCustomersWithBalance(includeArchived).map { rows ->
            rows.map { it.toDomain() }
        }
    }

    override fun observeCustomer(customerId: Long): Flow<Customer?> {
        return customerDao.observeCustomerById(customerId).map { it?.toDomain() }
    }

    override fun observeCustomerEntries(customerId: Long): Flow<List<LedgerEntry>> {
        return ledgerEntryDao.observeEntriesForCustomer(customerId).map { rows ->
            rows.map { it.toDomain() }
        }
    }

    override fun observeActiveTotalReceivableKurus(): Flow<Long> {
        return customerDao.observeActiveTotalReceivableKurus()
    }

    override fun observeActiveCustomerEntries(): Flow<List<LedgerEntry>> {
        return ledgerEntryDao.observeActiveCustomerEntries().map { rows ->
            rows.map { it.toDomain() }
        }
    }

    override fun observeGroups(): Flow<List<CustomerGroup>> {
        return customerGroupDao.observeAllGroups().map { rows ->
            CustomerGroupValidator.sortGroupsTurkish(rows.map { it.toDomain() })
        }
    }

    override suspend fun getCustomerBalanceKurus(customerId: Long): Long {
        return ledgerEntryDao.getCustomerBalanceKurus(customerId)
    }

    override suspend fun addGroup(
        name: String,
        nowMillis: Long,
    ): GroupMutationResult {
        return database.withTransaction {
            val existingGroups = customerGroupDao.getAllGroupsOnce().map { it.toDomain() }
            when (val validation = CustomerGroupValidator.validate(name, existingGroups)) {
                is CustomerGroupValidationResult.Invalid -> {
                    GroupMutationResult.ValidationError(validation.error)
                }
                is CustomerGroupValidationResult.Valid -> {
                    val newId = customerGroupDao.insertGroup(
                        CustomerGroupEntity(
                            name = validation.normalizedName,
                            createdAtMillis = nowMillis,
                        ),
                    )
                    GroupMutationResult.Success(newId)
                }
            }
        }
    }

    override suspend fun renameGroup(
        groupId: Long,
        newName: String,
    ): GroupMutationResult {
        return database.withTransaction {
            customerGroupDao.getGroupById(groupId)
                ?: return@withTransaction GroupMutationResult.GroupNotFound
            val existingGroups = customerGroupDao.getAllGroupsOnce().map { it.toDomain() }
            when (
                val validation = CustomerGroupValidator.validate(
                    rawName = newName,
                    existingGroups = existingGroups,
                    excludingGroupId = groupId,
                )
            ) {
                is CustomerGroupValidationResult.Invalid -> {
                    GroupMutationResult.ValidationError(validation.error)
                }
                is CustomerGroupValidationResult.Valid -> {
                    customerGroupDao.updateGroupName(groupId, validation.normalizedName)
                    GroupMutationResult.Success(groupId)
                }
            }
        }
    }

    override suspend fun deleteGroup(
        groupId: Long,
    ): DeleteGroupResult {
        return database.withTransaction {
            customerGroupDao.getGroupById(groupId)
                ?: return@withTransaction DeleteGroupResult.GroupNotFound
            // Müşteriler ve hareketleri ASLA silinmez; yalnızca grup bağlantısı NULL yapılır.
            customerDao.clearGroupForCustomers(groupId)
            customerGroupDao.deleteGroupById(groupId)
            DeleteGroupResult.Deleted
        }
    }

    override suspend fun addCustomer(
        name: String,
        phone: String?,
        nowMillis: Long,
        accountType: AccountType,
        companyTitle: String?,
        taxOffice: String?,
        taxNumber: String?,
        groupId: Long?,
    ): CustomerMutationResult {
        val cleanName = BalanceCalculator.normalizeCustomerName(name)
            ?: return CustomerMutationResult.ValidationError(ValidationReason.CUSTOMER_NAME_BLANK)
        val cleanPhone = BalanceCalculator.normalizePhone(phone)
        val normalizedCompany = normalizeCompanyFields(accountType, companyTitle, taxOffice, taxNumber)

        val newId = database.withTransaction {
            val resolvedGroupId = groupId?.takeIf { customerGroupDao.getGroupById(it) != null }
            customerDao.insertCustomer(
                CustomerEntity(
                    name = cleanName,
                    phone = cleanPhone,
                    isArchived = false,
                    createdAtMillis = nowMillis,
                    updatedAtMillis = nowMillis,
                    accountType = accountType,
                    companyTitle = normalizedCompany.companyTitle,
                    taxOffice = normalizedCompany.taxOffice,
                    taxNumber = normalizedCompany.taxNumber,
                    groupId = resolvedGroupId,
                ),
            )
        }
        return CustomerMutationResult.Success(newId)
    }

    override suspend fun updateCustomer(
        customerId: Long,
        name: String,
        phone: String?,
        nowMillis: Long,
        accountType: AccountType,
        companyTitle: String?,
        taxOffice: String?,
        taxNumber: String?,
        groupId: Long?,
    ): CustomerMutationResult {
        val cleanName = BalanceCalculator.normalizeCustomerName(name)
            ?: return CustomerMutationResult.ValidationError(ValidationReason.CUSTOMER_NAME_BLANK)
        val cleanPhone = BalanceCalculator.normalizePhone(phone)
        val normalizedCompany = normalizeCompanyFields(accountType, companyTitle, taxOffice, taxNumber)

        return database.withTransaction {
            val existing = customerDao.getCustomerById(customerId)
                ?: return@withTransaction CustomerMutationResult.CustomerNotFound
            val resolvedGroupId = groupId?.takeIf { customerGroupDao.getGroupById(it) != null }
            customerDao.updateCustomerDetails(
                customerId = existing.id,
                name = cleanName,
                phone = cleanPhone,
                accountType = accountType,
                companyTitle = normalizedCompany.companyTitle,
                taxOffice = normalizedCompany.taxOffice,
                taxNumber = normalizedCompany.taxNumber,
                groupId = resolvedGroupId,
                updatedAtMillis = nowMillis,
            )
            CustomerMutationResult.Success(existing.id)
        }
    }

    override suspend fun archiveCustomer(
        customerId: Long,
        nowMillis: Long,
    ): ArchiveCustomerResult {
        return database.withTransaction {
            val customer = customerDao.getCustomerById(customerId)
                ?: return@withTransaction ArchiveCustomerResult.CustomerNotFound

            if (customer.isArchived) {
                return@withTransaction ArchiveCustomerResult.AlreadyArchived
            }

            // Bakiyesi sıfır olmayan müşteri arşivlenemez; alacak toplamdan sessizce kaybolamaz.
            val currentBalance = ledgerEntryDao.getCustomerBalanceKurus(customerId)
            if (!BalanceCalculator.canArchiveCustomer(currentBalance)) {
                return@withTransaction ArchiveCustomerResult.NonZeroBalance(currentBalance)
            }

            customerDao.setArchived(
                customerId = customerId,
                isArchived = true,
                updatedAtMillis = nowMillis,
            )
            ArchiveCustomerResult.Archived
        }
    }

    override suspend fun unarchiveCustomer(
        customerId: Long,
        nowMillis: Long,
    ): UnarchiveCustomerResult {
        return database.withTransaction {
            val customer = customerDao.getCustomerById(customerId)
                ?: return@withTransaction UnarchiveCustomerResult.CustomerNotFound

            if (!customer.isArchived) {
                return@withTransaction UnarchiveCustomerResult.AlreadyActive
            }

            customerDao.setArchived(
                customerId = customerId,
                isArchived = false,
                updatedAtMillis = nowMillis,
            )
            UnarchiveCustomerResult.Unarchived
        }
    }

    override suspend fun addDebt(
        customerId: Long,
        amountKurus: Long,
        entryDateMillis: Long,
        dueDateMillis: Long?,
        note: String?,
        nowMillis: Long,
    ): EntryMutationResult {
        return addPrimaryEntry(
            customerId = customerId,
            entryType = LedgerEntryType.DEBT,
            amountKurus = amountKurus,
            entryDateMillis = entryDateMillis,
            dueDateMillis = dueDateMillis,
            note = note,
            nowMillis = nowMillis,
            paymentMethod = null,
        )
    }

    override suspend fun addPayment(
        customerId: Long,
        amountKurus: Long,
        entryDateMillis: Long,
        note: String?,
        nowMillis: Long,
        paymentMethod: PaymentMethod?,
    ): EntryMutationResult {
        return addPrimaryEntry(
            customerId = customerId,
            entryType = LedgerEntryType.PAYMENT,
            amountKurus = amountKurus,
            entryDateMillis = entryDateMillis,
            dueDateMillis = null,
            note = note,
            nowMillis = nowMillis,
            paymentMethod = paymentMethod,
        )
    }

    override suspend fun addPaymentCappedToCurrentDebt(
        customerId: Long,
        tenderedAmountKurus: Long,
        entryDateMillis: Long,
        note: String?,
        nowMillis: Long,
        paymentMethod: PaymentMethod?,
    ): CappedPaymentResult {
        if (!BalanceCalculator.isPositiveAmountKurus(tenderedAmountKurus)) {
            return CappedPaymentResult.ValidationError(ValidationReason.AMOUNT_MUST_BE_POSITIVE)
        }

        val todayUtcMidnight = LedgerDateUtil.todayUtcMidnightMillis(nowMillis)
        when (
            val dateCheck = LedgerDateUtil.validateEntryAndDueDate(
                entryDateUtcMidnight = entryDateMillis,
                dueDateUtcMidnight = null,
                todayUtcMidnight = todayUtcMidnight,
            )
        ) {
            DateValidationResult.Valid -> Unit
            is DateValidationResult.Invalid -> {
                val reason = when (dateCheck.error) {
                    DateValidationError.ENTRY_DATE_IN_FUTURE -> ValidationReason.ENTRY_DATE_IN_FUTURE
                    DateValidationError.DUE_DATE_BEFORE_ENTRY_DATE -> ValidationReason.DUE_DATE_BEFORE_ENTRY_DATE
                }
                return CappedPaymentResult.ValidationError(reason)
            }
        }

        val normalizedEntryDate = LedgerDateUtil.normalizePickerUtcMillis(entryDateMillis)
        val cleanNote = BalanceCalculator.normalizeNote(note)

        return database.withTransaction {
            val customer = customerDao.getCustomerById(customerId)
                ?: return@withTransaction CappedPaymentResult.CustomerNotFound
            if (customer.isArchived) {
                return@withTransaction CappedPaymentResult.CustomerArchived
            }

            // Güncel borç aynı transaction içinde okunur; borç yoksa tahsilat yapılmaz.
            val currentBalance = ledgerEntryDao.getCustomerBalanceKurus(customerId)
            if (currentBalance <= 0L) {
                return@withTransaction CappedPaymentResult.NoDebtToPay
            }

            val recordedAmount = minOf(tenderedAmountKurus, currentBalance)
            val changeReturned = tenderedAmountKurus - recordedAmount
            val signedAmount = BalanceCalculator.computeSignedAmountKurus(
                entryType = LedgerEntryType.PAYMENT,
                positiveAmountKurus = recordedAmount,
            )

            val insertedId = ledgerEntryDao.insertEntry(
                LedgerEntryEntity(
                    customerId = customerId,
                    entryType = LedgerEntryType.PAYMENT,
                    signedAmountKurus = signedAmount,
                    entryDateMillis = normalizedEntryDate,
                    dueDateMillis = null,
                    note = cleanNote,
                    reversesEntryId = null,
                    createdAtMillis = nowMillis,
                    paymentMethod = paymentMethod,
                ),
            )

            CappedPaymentResult.Success(
                entryId = insertedId,
                recordedAmountKurus = recordedAmount,
                changeReturnedKurus = changeReturned,
            )
        }
    }

    override suspend fun addRefund(
        customerId: Long,
        amountKurus: Long,
        entryDateMillis: Long,
        note: String?,
        nowMillis: Long,
    ): EntryMutationResult {
        if (!BalanceCalculator.isPositiveAmountKurus(amountKurus)) {
            return EntryMutationResult.ValidationError(ValidationReason.AMOUNT_MUST_BE_POSITIVE)
        }

        val todayUtcMidnight = LedgerDateUtil.todayUtcMidnightMillis(nowMillis)
        when (
            val dateCheck = LedgerDateUtil.validateEntryAndDueDate(
                entryDateUtcMidnight = entryDateMillis,
                dueDateUtcMidnight = null,
                todayUtcMidnight = todayUtcMidnight,
            )
        ) {
            DateValidationResult.Valid -> Unit
            is DateValidationResult.Invalid -> {
                val reason = when (dateCheck.error) {
                    DateValidationError.ENTRY_DATE_IN_FUTURE -> ValidationReason.ENTRY_DATE_IN_FUTURE
                    DateValidationError.DUE_DATE_BEFORE_ENTRY_DATE -> ValidationReason.DUE_DATE_BEFORE_ENTRY_DATE
                }
                return EntryMutationResult.ValidationError(reason)
            }
        }

        val normalizedEntryDate = LedgerDateUtil.normalizePickerUtcMillis(entryDateMillis)
        val refundNote = RefundEntryRules.buildRefundNote(note)

        return database.withTransaction {
            val customer = customerDao.getCustomerById(customerId)
                ?: return@withTransaction EntryMutationResult.CustomerNotFound
            if (customer.isArchived) {
                return@withTransaction EntryMutationResult.CustomerArchived
            }

            // Güncel alacak aynı transaction içinde okunur; alacak yoksa veya aşıldıysa reddedilir.
            val currentBalance = ledgerEntryDao.getCustomerBalanceKurus(customerId)
            if (currentBalance >= 0L) {
                return@withTransaction EntryMutationResult.NoCreditToRefund
            }

            val maxRefundableKurus = if (currentBalance == Long.MIN_VALUE) {
                Long.MAX_VALUE
            } else {
                -currentBalance
            }
            if (amountKurus > maxRefundableKurus) {
                return@withTransaction EntryMutationResult.RefundExceedsCredit(maxRefundableKurus)
            }

            // Şema değişmeden mevcut DEBT türü, vadesiz (null) ve "Para iadesi" notuyla kaydedilir.
            val insertedId = ledgerEntryDao.insertEntry(
                LedgerEntryEntity(
                    customerId = customerId,
                    entryType = LedgerEntryType.DEBT,
                    signedAmountKurus = BalanceCalculator.computeSignedAmountKurus(
                        entryType = LedgerEntryType.DEBT,
                        positiveAmountKurus = amountKurus,
                    ),
                    entryDateMillis = normalizedEntryDate,
                    dueDateMillis = null,
                    note = refundNote,
                    reversesEntryId = null,
                    createdAtMillis = nowMillis,
                ),
            )
            EntryMutationResult.Success(insertedId)
        }
    }

    private suspend fun addPrimaryEntry(
        customerId: Long,
        entryType: LedgerEntryType,
        amountKurus: Long,
        entryDateMillis: Long,
        dueDateMillis: Long?,
        note: String?,
        nowMillis: Long,
        paymentMethod: PaymentMethod?,
    ): EntryMutationResult {
        if (!BalanceCalculator.isPositiveAmountKurus(amountKurus)) {
            return EntryMutationResult.ValidationError(ValidationReason.AMOUNT_MUST_BE_POSITIVE)
        }

        val todayUtcMidnight = LedgerDateUtil.todayUtcMidnightMillis(nowMillis)
        val effectiveDueDate = if (entryType == LedgerEntryType.DEBT) dueDateMillis else null
        when (
            val dateCheck = LedgerDateUtil.validateEntryAndDueDate(
                entryDateUtcMidnight = entryDateMillis,
                dueDateUtcMidnight = effectiveDueDate,
                todayUtcMidnight = todayUtcMidnight,
            )
        ) {
            DateValidationResult.Valid -> Unit
            is DateValidationResult.Invalid -> {
                val reason = when (dateCheck.error) {
                    DateValidationError.ENTRY_DATE_IN_FUTURE -> ValidationReason.ENTRY_DATE_IN_FUTURE
                    DateValidationError.DUE_DATE_BEFORE_ENTRY_DATE -> ValidationReason.DUE_DATE_BEFORE_ENTRY_DATE
                }
                return EntryMutationResult.ValidationError(reason)
            }
        }

        val normalizedEntryDate = LedgerDateUtil.normalizePickerUtcMillis(entryDateMillis)
        val normalizedDueDate = effectiveDueDate?.let { LedgerDateUtil.normalizePickerUtcMillis(it) }
        val signedAmount = BalanceCalculator.computeSignedAmountKurus(entryType, amountKurus)
        val cleanNote = BalanceCalculator.normalizeNote(note)
        val effectivePaymentMethod = if (entryType == LedgerEntryType.PAYMENT) paymentMethod else null

        return database.withTransaction {
            val customer = customerDao.getCustomerById(customerId)
                ?: return@withTransaction EntryMutationResult.CustomerNotFound
            if (customer.isArchived) {
                return@withTransaction EntryMutationResult.CustomerArchived
            }

            val insertedId = ledgerEntryDao.insertEntry(
                LedgerEntryEntity(
                    customerId = customerId,
                    entryType = entryType,
                    signedAmountKurus = signedAmount,
                    entryDateMillis = normalizedEntryDate,
                    dueDateMillis = normalizedDueDate,
                    note = cleanNote,
                    reversesEntryId = null,
                    createdAtMillis = nowMillis,
                    paymentMethod = effectivePaymentMethod,
                ),
            )
            EntryMutationResult.Success(insertedId)
        }
    }

    override suspend fun reverseEntry(
        entryId: Long,
        reasonNote: String?,
        nowMillis: Long,
    ): EntryMutationResult {
        val cleanReason = BalanceCalculator.normalizeNote(reasonNote)

        return try {
            database.withTransaction {
                val original = ledgerEntryDao.getEntryById(entryId)
                    ?: return@withTransaction EntryMutationResult.EntryNotFound

                val customer = customerDao.getCustomerById(original.customerId)
                    ?: return@withTransaction EntryMutationResult.CustomerNotFound
                if (customer.isArchived) {
                    return@withTransaction EntryMutationResult.CustomerArchived
                }

                // İptal kaydı (REVERSAL) tekrar iptal edilemez.
                if (original.entryType == LedgerEntryType.REVERSAL) {
                    return@withTransaction EntryMutationResult.CannotReverseReversal
                }

                // Aynı kayıt ikinci kez iptal edilemez (hem uygulama hem DB UNIQUE indeksi korur).
                if (ledgerEntryDao.existsReversalFor(original.id)) {
                    return@withTransaction EntryMutationResult.AlreadyReversed
                }

                val reversalAmount = BalanceCalculator.computeReversalAmountKurus(
                    original.signedAmountKurus,
                )

                val reversalDateUtc = LedgerDateUtil.todayUtcMidnightMillis(nowMillis)
                val reversalId = ledgerEntryDao.insertEntry(
                    LedgerEntryEntity(
                        customerId = original.customerId,
                        entryType = LedgerEntryType.REVERSAL,
                        signedAmountKurus = reversalAmount,
                        entryDateMillis = reversalDateUtc,
                        dueDateMillis = null,
                        note = cleanReason,
                        reversesEntryId = original.id,
                        createdAtMillis = nowMillis,
                        paymentMethod = original.paymentMethod,
                    ),
                )
                EntryMutationResult.Success(reversalId)
            }
        } catch (_: SQLiteConstraintException) {
            EntryMutationResult.AlreadyReversed
        }
    }

    override suspend fun correctEntry(
        originalEntryId: Long,
        newEntryType: LedgerEntryType,
        newAmountKurus: Long,
        newEntryDateMillis: Long,
        newDueDateMillis: Long?,
        newNote: String?,
        reversalNote: String?,
        nowMillis: Long,
        newPaymentMethod: PaymentMethod?,
    ): CorrectionResult {
        if (newEntryType == LedgerEntryType.REVERSAL) {
            return CorrectionResult.ValidationError(ValidationReason.INVALID_CORRECTION_TYPE)
        }
        if (!BalanceCalculator.isPositiveAmountKurus(newAmountKurus)) {
            return CorrectionResult.ValidationError(ValidationReason.AMOUNT_MUST_BE_POSITIVE)
        }

        val todayUtcMidnight = LedgerDateUtil.todayUtcMidnightMillis(nowMillis)
        val effectiveNewDueDate = if (newEntryType == LedgerEntryType.DEBT) newDueDateMillis else null
        when (
            val dateCheck = LedgerDateUtil.validateEntryAndDueDate(
                entryDateUtcMidnight = newEntryDateMillis,
                dueDateUtcMidnight = effectiveNewDueDate,
                todayUtcMidnight = todayUtcMidnight,
            )
        ) {
            DateValidationResult.Valid -> Unit
            is DateValidationResult.Invalid -> {
                val reason = when (dateCheck.error) {
                    DateValidationError.ENTRY_DATE_IN_FUTURE -> ValidationReason.ENTRY_DATE_IN_FUTURE
                    DateValidationError.DUE_DATE_BEFORE_ENTRY_DATE -> ValidationReason.DUE_DATE_BEFORE_ENTRY_DATE
                }
                return CorrectionResult.ValidationError(reason)
            }
        }

        val normalizedNewEntryDate = LedgerDateUtil.normalizePickerUtcMillis(newEntryDateMillis)
        val normalizedNewDueDate = effectiveNewDueDate?.let { LedgerDateUtil.normalizePickerUtcMillis(it) }
        val cleanReversalNote = BalanceCalculator.normalizeNote(reversalNote)
        val cleanNewNote = BalanceCalculator.normalizeNote(newNote)
        val newSignedAmount = BalanceCalculator.computeSignedAmountKurus(newEntryType, newAmountKurus)

        return try {
            database.withTransaction {
                val original = ledgerEntryDao.getEntryById(originalEntryId)
                    ?: return@withTransaction CorrectionResult.EntryNotFound

                val customer = customerDao.getCustomerById(original.customerId)
                    ?: return@withTransaction CorrectionResult.CustomerNotFound
                if (customer.isArchived) {
                    return@withTransaction CorrectionResult.CustomerArchived
                }

                if (original.entryType == LedgerEntryType.REVERSAL) {
                    return@withTransaction CorrectionResult.CannotReverseReversal
                }

                // Para iadesi kayıtları düzeltilemez; yalnızca iptal edilebilir.
                if (RefundEntryRules.isRefundEntry(original.entryType, original.note)) {
                    return@withTransaction CorrectionResult.CannotCorrectRefund
                }

                if (ledgerEntryDao.existsReversalFor(original.id)) {
                    return@withTransaction CorrectionResult.AlreadyReversed
                }

                val reversalId = ledgerEntryDao.insertEntry(
                    LedgerEntryEntity(
                        customerId = original.customerId,
                        entryType = LedgerEntryType.REVERSAL,
                        signedAmountKurus = BalanceCalculator.computeReversalAmountKurus(
                            original.signedAmountKurus,
                        ),
                        entryDateMillis = todayUtcMidnight,
                        dueDateMillis = null,
                        note = cleanReversalNote,
                        reversesEntryId = original.id,
                        createdAtMillis = nowMillis,
                        paymentMethod = original.paymentMethod,
                    ),
                )

                val effectiveNewPaymentMethod = if (newEntryType == LedgerEntryType.PAYMENT) {
                    newPaymentMethod ?: original.paymentMethod
                } else {
                    null
                }
                val newEntryId = ledgerEntryDao.insertEntry(
                    LedgerEntryEntity(
                        customerId = original.customerId,
                        entryType = newEntryType,
                        signedAmountKurus = newSignedAmount,
                        entryDateMillis = normalizedNewEntryDate,
                        dueDateMillis = normalizedNewDueDate,
                        note = cleanNewNote,
                        reversesEntryId = null,
                        createdAtMillis = nowMillis,
                        paymentMethod = effectiveNewPaymentMethod,
                    ),
                )

                CorrectionResult.Success(
                    reversalEntryId = reversalId,
                    newEntryId = newEntryId,
                )
            }
        } catch (_: SQLiteConstraintException) {
            CorrectionResult.AlreadyReversed
        }
    }

    override suspend fun exportBackupSnapshot(
        exportedAtMillis: Long,
        appVersionName: String,
    ): BackupPayload {
        return database.withTransaction {
            val groups = customerGroupDao.getAllGroupsForBackup().map { it.toDomain() }
            val customers = customerDao.getAllCustomersForBackup().map { it.toDomain() }
            val entries = ledgerEntryDao.getAllEntriesForBackup().map { it.toDomain() }
            BackupPayload(
                backupFormatVersion = BackupPayloadValidator.SUPPORTED_FORMAT_VERSION,
                schemaVersion = BackupPayloadValidator.SUPPORTED_SCHEMA_VERSION,
                exportedAtMillis = exportedAtMillis,
                appVersionName = appVersionName,
                customers = customers,
                ledgerEntries = entries,
                customerGroups = groups,
            )
        }
    }

    override suspend fun getCurrentRecordCounts(): LedgerRecordCounts {
        return database.withTransaction {
            LedgerRecordCounts(
                customerCount = customerDao.getCustomerCountForBackup(),
                entryCount = ledgerEntryDao.getEntryCountForBackup(),
            )
        }
    }

    override suspend fun replaceAllDataFromBackup(payload: BackupPayload) {
        replaceAllDataFromBackupInternal(payload = payload, beforeCommitHook = {})
    }

    /**
     * Doğrulanmış yedeği tek bir Room veritabanı işlemi (transaction) içinde geri yükler.
     * Hata fırlatılırsa SQLite tüm silme ve yazma işlemlerini geri alır; eski veriler aynen kalır.
     */
    internal suspend fun replaceAllDataFromBackupInternal(
        payload: BackupPayload,
        beforeCommitHook: () -> Unit = {},
    ) {
        when (val validation = BackupPayloadValidator.validate(payload)) {
            is BackupCryptoResult.Failure -> {
                throw IllegalArgumentException("Doğrulanmamış yedek veritabanına yazılamaz.")
            }
            is BackupCryptoResult.Success -> Unit
        }

        val groupEntities = payload.customerGroups
            .sortedBy { it.id }
            .map { group ->
                CustomerGroupEntity(
                    id = group.id,
                    name = group.name.trim(),
                    createdAtMillis = group.createdAtMillis,
                )
            }

        val customerEntities = payload.customers
            .sortedBy { it.id }
            .map { customer ->
                val normalizedCompany = normalizeCompanyFields(
                    accountType = customer.accountType,
                    companyTitle = customer.companyTitle,
                    taxOffice = customer.taxOffice,
                    taxNumber = customer.taxNumber,
                )
                CustomerEntity(
                    id = customer.id,
                    name = customer.name,
                    phone = customer.phone,
                    isArchived = customer.isArchived,
                    createdAtMillis = customer.createdAtMillis,
                    updatedAtMillis = customer.updatedAtMillis,
                    accountType = customer.accountType,
                    companyTitle = normalizedCompany.companyTitle,
                    taxOffice = normalizedCompany.taxOffice,
                    taxNumber = normalizedCompany.taxNumber,
                    groupId = customer.groupId,
                )
            }

        val primaryEntries = payload.ledgerEntries
            .filter { it.reversesEntryId == null }
            .sortedBy { it.id }
            .map { it.toEntity() }

        val reversalEntries = payload.ledgerEntries
            .filter { it.reversesEntryId != null }
            .sortedBy { it.id }
            .map { it.toEntity() }

        database.withTransaction {
            // Foreign key (ON DELETE RESTRICT) nedeniyle önce iptal kayıtları, sonra diğer hareketler, sonra müşteriler ve gruplar silinir.
            ledgerEntryDao.deleteAllReversalEntriesForRestore()
            ledgerEntryDao.deleteAllRemainingEntriesForRestore()
            customerDao.deleteAllCustomersForRestore()
            customerGroupDao.deleteAllGroupsForRestore()

            if (groupEntities.isNotEmpty()) {
                customerGroupDao.insertGroupsForRestore(groupEntities)
            }
            if (customerEntities.isNotEmpty()) {
                customerDao.insertCustomersForRestore(customerEntities)
            }
            if (primaryEntries.isNotEmpty()) {
                ledgerEntryDao.insertEntriesForRestore(primaryEntries)
            }
            if (reversalEntries.isNotEmpty()) {
                ledgerEntryDao.insertEntriesForRestore(reversalEntries)
            }

            beforeCommitHook()
        }
    }

    override suspend fun readExportSnapshot(): CsvExportSnapshot {
        return database.withTransaction {
            val groups = CustomerGroupValidator.sortGroupsTurkish(
                customerGroupDao.getAllGroupsForBackup().map { it.toDomain() },
            )
            val customers = customerDao.getAllCustomersForBackup().map { it.toDomain() }
            val entries = ledgerEntryDao.getAllEntriesForBackup().map { it.toDomain() }
            val balanceByCustomerId = HashMap<Long, Long>(customers.size)
            for (entry in entries) {
                balanceByCustomerId[entry.customerId] =
                    (balanceByCustomerId[entry.customerId] ?: 0L) + entry.signedAmountKurus
            }
            val customersWithBalance = customers.map { customer ->
                CustomerWithBalance(
                    customer = customer,
                    balanceKurus = balanceByCustomerId[customer.id] ?: 0L,
                )
            }
            CsvExportSnapshot(
                customers = customers,
                customersWithBalance = customersWithBalance,
                entries = entries,
                groups = groups,
            )
        }
    }

    override suspend fun getAllCustomersForDuplicateCheck(): List<Customer> {
        return customerDao.getAllCustomersForBackup().map { it.toDomain() }
    }

    override suspend fun getAllGroupsForCsv(): List<CustomerGroup> {
        return CustomerGroupValidator.sortGroupsTurkish(
            customerGroupDao.getAllGroupsOnce().map { it.toDomain() },
        )
    }

    override suspend fun getCurrentRecordCountsForCsv(): LedgerRecordCounts {
        return getCurrentRecordCounts()
    }

    override suspend fun importCsvCustomersAtomic(
        candidates: List<CsvImportCandidate>,
        entryDateUtcMidnightMillis: Long,
        nowMillis: Long,
    ): Int {
        return importCsvCustomersAtomicInternal(
            candidates = candidates,
            entryDateUtcMidnightMillis = entryDateUtcMidnightMillis,
            nowMillis = nowMillis,
            beforeCommitHook = {},
        )
    }

    /**
     * CSV içe aktarmayı tek bir Room veritabanı işlemi (transaction) içinde yalnızca EKLEME yaparak yürütür.
     * Mevcut müşteri veya hareketlere asla dokunmaz; herhangi bir hata fırlatılırsa SQLite tüm eklemeleri geri alır.
     */
    internal suspend fun importCsvCustomersAtomicInternal(
        candidates: List<CsvImportCandidate>,
        entryDateUtcMidnightMillis: Long,
        nowMillis: Long,
        beforeCommitHook: () -> Unit = {},
    ): Int {
        if (candidates.isEmpty()) return 0
        val normalizedEntryDate = LedgerDateUtil.normalizePickerUtcMillis(entryDateUtcMidnightMillis)

        return database.withTransaction {
            val groupIdByNormalizedName = HashMap<String, Long>()
            for (existingGroup in customerGroupDao.getAllGroupsOnce()) {
                groupIdByNormalizedName[CustomerGroupValidator.normalizeForComparison(existingGroup.name)] =
                    existingGroup.id
            }

            var addedCount = 0
            for (candidate in candidates) {
                val cleanName = BalanceCalculator.normalizeCustomerName(candidate.name)
                    ?: throw IllegalArgumentException("Boş müşteri adı içe aktarılamaz.")
                val cleanPhone = BalanceCalculator.normalizePhone(candidate.phone)

                val normalizedCompany = normalizeCompanyFields(
                    accountType = candidate.accountType,
                    companyTitle = candidate.companyTitle,
                    taxOffice = candidate.taxOffice,
                    taxNumber = candidate.taxNumber,
                )

                val sanitizedGroupName = CustomerGroupValidator.sanitizeForCsvImport(candidate.groupName)
                val resolvedGroupId = if (sanitizedGroupName != null) {
                    val normalizedGroupKey = CustomerGroupValidator.normalizeForComparison(sanitizedGroupName)
                    groupIdByNormalizedName[normalizedGroupKey] ?: run {
                        val createdGroupId = customerGroupDao.insertGroup(
                            CustomerGroupEntity(
                                name = sanitizedGroupName,
                                createdAtMillis = nowMillis,
                            ),
                        )
                        groupIdByNormalizedName[normalizedGroupKey] = createdGroupId
                        createdGroupId
                    }
                } else {
                    null
                }

                val newCustomerId = customerDao.insertCustomer(
                    CustomerEntity(
                        name = cleanName,
                        phone = cleanPhone,
                        isArchived = false,
                        createdAtMillis = nowMillis,
                        updatedAtMillis = nowMillis,
                        accountType = candidate.accountType,
                        companyTitle = normalizedCompany.companyTitle,
                        taxOffice = normalizedCompany.taxOffice,
                        taxNumber = normalizedCompany.taxNumber,
                        groupId = resolvedGroupId,
                    ),
                )

                val balance = candidate.balanceKurus
                if (balance > 0L) {
                    ledgerEntryDao.insertEntry(
                        LedgerEntryEntity(
                            customerId = newCustomerId,
                            entryType = LedgerEntryType.DEBT,
                            signedAmountKurus = balance,
                            entryDateMillis = normalizedEntryDate,
                            dueDateMillis = null,
                            note = CsvImportAnalyzer.DEVIR_NOTE,
                            reversesEntryId = null,
                            createdAtMillis = nowMillis,
                            paymentMethod = null,
                        ),
                    )
                } else if (balance < 0L) {
                    ledgerEntryDao.insertEntry(
                        LedgerEntryEntity(
                            customerId = newCustomerId,
                            entryType = LedgerEntryType.PAYMENT,
                            signedAmountKurus = balance,
                            entryDateMillis = normalizedEntryDate,
                            dueDateMillis = null,
                            note = CsvImportAnalyzer.DEVIR_NOTE,
                            reversesEntryId = null,
                            createdAtMillis = nowMillis,
                            paymentMethod = null,
                        ),
                    )
                }
                addedCount++
            }
            beforeCommitHook()
            addedCount
        }
    }

    private data class NormalizedCompanyFields(
        val companyTitle: String?,
        val taxOffice: String?,
        val taxNumber: String?,
    )

    private fun normalizeCompanyFields(
        accountType: AccountType,
        companyTitle: String?,
        taxOffice: String?,
        taxNumber: String?,
    ): NormalizedCompanyFields {
        if (accountType != AccountType.COMPANY) {
            return NormalizedCompanyFields(null, null, null)
        }
        return NormalizedCompanyFields(
            companyTitle = companyTitle?.trim()?.take(MAX_COMPANY_TITLE_LENGTH)?.takeIf { it.isNotEmpty() },
            taxOffice = taxOffice?.trim()?.take(MAX_TAX_OFFICE_LENGTH)?.takeIf { it.isNotEmpty() },
            taxNumber = taxNumber?.let { TaxNumberValidator.sanitizeDigits(it) }?.takeIf { it.isNotEmpty() },
        )
    }

    private fun LedgerEntry.toEntity(): LedgerEntryEntity = LedgerEntryEntity(
        id = id,
        customerId = customerId,
        entryType = entryType,
        signedAmountKurus = signedAmountKurus,
        entryDateMillis = entryDateMillis,
        dueDateMillis = dueDateMillis,
        note = note,
        reversesEntryId = reversesEntryId,
        createdAtMillis = createdAtMillis,
        paymentMethod = paymentMethod,
    )

    companion object {
        private const val MAX_COMPANY_TITLE_LENGTH = 120
        private const val MAX_TAX_OFFICE_LENGTH = 80
    }
}
