package com.yunusemredogan.veresiye.domain.logic

import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType

data class UnpaidDebt(
    val entry: LedgerEntry,
    val unpaidAmountKurus: Long,
    val isDueOrOverdue: Boolean,
)

data class CustomerDueSummary(
    val customerId: Long,
    val balanceKurus: Long,
    val usablePaymentKurus: Long,
    val unpaidDebts: List<UnpaidDebt>,
) {
    val totalUnpaidDebtKurus: Long
        get() = unpaidDebts.sumOf { it.unpaidAmountKurus }

    val dueOrOverdueDebts: List<UnpaidDebt>
        get() = unpaidDebts.filter { it.isDueOrOverdue }

    val hasDueDebts: Boolean
        get() = unpaidDebts.any { it.isDueOrOverdue }
}

data class DueDebtEvaluation(
    val customerSummaries: List<CustomerDueSummary>,
) {
    val hasDueDebts: Boolean
        get() = customerSummaries.any { it.hasDueDebts }

    val dueCustomerCount: Int
        get() = customerSummaries.count { it.hasDueDebts }
}

/**
 * Vadesi gelen/geçen ödenmemiş borçları net tahsilatlı FIFO kuralıyla hesaplar:
 * 1. Arşivli müşteriler, iptal edilmiş kayıtlar, REVERSAL kayıtları ve Para İadesi borçları hariç tutulur.
 * 2. Kullanılabilir tahsilat = max(0, iptal edilmemiş tahsilatlar toplamı - iptal edilmemiş para iadeleri toplamı).
 * 3. Net tahsilat en eski borçtan başlayarak (entryDate -> createdAt -> id) düşülür.
 * 4. Normal defter koşullarında ödenmemiş borçların toplamı daima max(0, bakiye) değerine eşittir.
 * 5. Ödenmemiş kalan tutarı > 0 ve vade tarihi <= bugün olan en az bir borç varsa bildirim üretilir.
 */
object DueDebtCalculator {

    fun evaluateForActiveCustomer(
        customerId: Long,
        entries: List<LedgerEntry>,
        todayUtcMidnightMillis: Long,
    ): CustomerDueSummary {
        val normalizedToday = LedgerDateUtil.normalizePickerUtcMillis(todayUtcMidnightMillis)
        val balanceKurus = BalanceCalculator.calculateCustomerBalanceKurus(entries)

        val reversedEntryIds = entries.mapNotNull { it.reversesEntryId }.toSet()
        val activeEntries = entries.filter { entry ->
            entry.entryType != LedgerEntryType.REVERSAL && !reversedEntryIds.contains(entry.id)
        }

        var totalPaymentsKurus = 0L
        var totalRefundsKurus = 0L
        val normalDebts = mutableListOf<LedgerEntry>()

        for (entry in activeEntries) {
            when {
                entry.entryType == LedgerEntryType.PAYMENT -> {
                    val positivePayment = -entry.signedAmountKurus
                    if (positivePayment > 0L) {
                        totalPaymentsKurus = safeAdd(totalPaymentsKurus, positivePayment)
                    }
                }
                RefundEntryRules.isRefundEntry(entry) -> {
                    if (entry.signedAmountKurus > 0L) {
                        totalRefundsKurus = safeAdd(totalRefundsKurus, entry.signedAmountKurus)
                    }
                }
                entry.entryType == LedgerEntryType.DEBT -> {
                    if (entry.signedAmountKurus > 0L) {
                        normalDebts.add(entry)
                    }
                }
            }
        }

        val usablePaymentKurus = (totalPaymentsKurus - totalRefundsKurus).coerceAtLeast(0L)

        val sortedDebts = normalDebts.sortedWith(
            compareBy<LedgerEntry>(
                { LedgerDateUtil.normalizePickerUtcMillis(it.entryDateMillis) },
                { it.createdAtMillis },
                { it.id },
            ),
        )

        var remainingPaymentKurus = usablePaymentKurus
        val unpaidDebts = mutableListOf<UnpaidDebt>()

        for (debt in sortedDebts) {
            val debtAmountKurus = debt.signedAmountKurus
            val appliedKurus = minOf(debtAmountKurus, remainingPaymentKurus)
            remainingPaymentKurus -= appliedKurus
            val unpaidKurus = debtAmountKurus - appliedKurus

            if (unpaidKurus > 0L) {
                val dueDateNormalized = debt.dueDateMillis?.let {
                    LedgerDateUtil.normalizePickerUtcMillis(it)
                }
                val isDueOrOverdue = dueDateNormalized != null && dueDateNormalized <= normalizedToday
                unpaidDebts.add(
                    UnpaidDebt(
                        entry = debt,
                        unpaidAmountKurus = unpaidKurus,
                        isDueOrOverdue = isDueOrOverdue,
                    ),
                )
            }
        }

        return CustomerDueSummary(
            customerId = customerId,
            balanceKurus = balanceKurus,
            usablePaymentKurus = usablePaymentKurus,
            unpaidDebts = unpaidDebts,
        )
    }

    fun evaluate(
        customers: List<Customer>,
        entries: List<LedgerEntry>,
        todayUtcMidnightMillis: Long,
    ): DueDebtEvaluation {
        val activeCustomerIds = customers
            .asSequence()
            .filter { !it.isArchived }
            .map { it.id }
            .toSet()

        if (activeCustomerIds.isEmpty()) {
            return DueDebtEvaluation(emptyList())
        }

        val entriesByCustomer = entries
            .filter { activeCustomerIds.contains(it.customerId) }
            .groupBy { it.customerId }

        val summaries = activeCustomerIds
            .sorted()
            .map { customerId ->
                evaluateForActiveCustomer(
                    customerId = customerId,
                    entries = entriesByCustomer[customerId].orEmpty(),
                    todayUtcMidnightMillis = todayUtcMidnightMillis,
                )
            }

        return DueDebtEvaluation(customerSummaries = summaries)
    }

    private fun safeAdd(a: Long, b: Long): Long {
        val result = a + b
        if (((a xor result) and (b xor result)) < 0L) {
            throw ArithmeticException("Vade hesabı kuruş toplamı sınırını aştı.")
        }
        return result
    }
}
