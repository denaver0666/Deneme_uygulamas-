package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.domain.logic.DueDebtCalculator
import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import com.yunusemredogan.veresiye.domain.logic.RefundEntryRules
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max

class DueDebtCalculatorTest {

    private val day1 = LedgerDateUtil.toUtcMidnightMillis(2026, 5, 1)
    private val day2 = LedgerDateUtil.toUtcMidnightMillis(2026, 5, 2)
    private val day3 = LedgerDateUtil.toUtcMidnightMillis(2026, 5, 3)
    private val day4 = LedgerDateUtil.toUtcMidnightMillis(2026, 5, 4)
    private val day5 = LedgerDateUtil.toUtcMidnightMillis(2026, 5, 5)
    private val day6 = LedgerDateUtil.toUtcMidnightMillis(2026, 5, 6)
    private val day10 = LedgerDateUtil.toUtcMidnightMillis(2026, 5, 10)

    private fun customer(id: Long, archived: Boolean = false) = Customer(
        id = id,
        name = "Müşteri $id",
        phone = null,
        isArchived = archived,
        createdAtMillis = day1,
        updatedAtMillis = day1,
    )

    private fun debt(
        id: Long,
        customerId: Long,
        amountKurus: Long,
        entryDate: Long,
        dueDate: Long? = null,
        note: String? = null,
        createdAt: Long = entryDate + id,
    ) = LedgerEntry(
        id = id,
        customerId = customerId,
        entryType = LedgerEntryType.DEBT,
        signedAmountKurus = amountKurus,
        entryDateMillis = entryDate,
        dueDateMillis = dueDate,
        note = note,
        reversesEntryId = null,
        createdAtMillis = createdAt,
    )

    private fun payment(
        id: Long,
        customerId: Long,
        amountKurus: Long,
        entryDate: Long,
        createdAt: Long = entryDate + id,
    ) = LedgerEntry(
        id = id,
        customerId = customerId,
        entryType = LedgerEntryType.PAYMENT,
        signedAmountKurus = -amountKurus,
        entryDateMillis = entryDate,
        dueDateMillis = null,
        note = null,
        reversesEntryId = null,
        createdAtMillis = createdAt,
    )

    private fun refund(
        id: Long,
        customerId: Long,
        amountKurus: Long,
        entryDate: Long,
        extraNote: String? = null,
        createdAt: Long = entryDate + id,
    ) = LedgerEntry(
        id = id,
        customerId = customerId,
        entryType = LedgerEntryType.DEBT,
        signedAmountKurus = amountKurus,
        entryDateMillis = entryDate,
        dueDateMillis = null,
        note = RefundEntryRules.buildRefundNote(extraNote),
        reversesEntryId = null,
        createdAtMillis = createdAt,
    )

    private fun reversal(
        id: Long,
        target: LedgerEntry,
        entryDate: Long = day5,
    ) = LedgerEntry(
        id = id,
        customerId = target.customerId,
        entryType = LedgerEntryType.REVERSAL,
        signedAmountKurus = -target.signedAmountKurus,
        entryDateMillis = entryDate,
        dueDateMillis = null,
        note = "İptal",
        reversesEntryId = target.id,
        createdAtMillis = entryDate + id,
    )

    @Test
    fun refundReducesUsablePaymentInFifo_100Debt150Payment50Refund40OverdueDebt_triggersNotification() {
        // Zorunlu test senaryosu:
        // 100 TL borç, 150 TL tahsilat, 50 TL para iadesi, 40 TL vadesi geçmiş borç -> bildirim çıkmalı.
        val entries = listOf(
            debt(id = 1, customerId = 1, amountKurus = 10_000L, entryDate = day1, dueDate = day3),
            payment(id = 2, customerId = 1, amountKurus = 15_000L, entryDate = day2),
            refund(id = 3, customerId = 1, amountKurus = 5_000L, entryDate = day3, extraNote = "Nakit"),
            debt(id = 4, customerId = 1, amountKurus = 4_000L, entryDate = day4, dueDate = day5),
        )

        val summary = DueDebtCalculator.evaluateForActiveCustomer(
            customerId = 1,
            entries = entries,
            todayUtcMidnightMillis = day6,
        )

        assertEquals(4_000L, summary.balanceKurus)
        assertEquals(10_000L, summary.usablePaymentKurus)
        assertEquals(max(0L, summary.balanceKurus), summary.totalUnpaidDebtKurus)
        assertEquals(1, summary.unpaidDebts.size)
        assertEquals(4L, summary.unpaidDebts.single().entry.id)
        assertEquals(4_000L, summary.unpaidDebts.single().unpaidAmountKurus)
        assertTrue("Vadesi geçmiş 40 TL borç için bildirim çıkmalıdır", summary.hasDueDebts)
    }

    @Test
    fun oldestDebtPaidByFifo_doesNotNotifyForPaidOverdueDebt() {
        val entries = listOf(
            debt(id = 1, customerId = 1, amountKurus = 10_000L, entryDate = day1, dueDate = day3),
            debt(id = 2, customerId = 1, amountKurus = 8_000L, entryDate = day4, dueDate = day10),
            payment(id = 3, customerId = 1, amountKurus = 10_000L, entryDate = day5),
        )

        val summary = DueDebtCalculator.evaluateForActiveCustomer(
            customerId = 1,
            entries = entries,
            todayUtcMidnightMillis = day6,
        )

        assertEquals(8_000L, summary.balanceKurus)
        assertEquals(max(0L, summary.balanceKurus), summary.totalUnpaidDebtKurus)
        assertFalse("Ödenmiş eski borç için bildirim çıkmamalıdır", summary.hasDueDebts)
    }

    @Test
    fun partialPaymentLeavesOldestOverdueDebtUnpaid_triggersNotificationAndMatchesBalance() {
        val entries = listOf(
            debt(id = 1, customerId = 1, amountKurus = 10_000L, entryDate = day1, dueDate = day3),
            debt(id = 2, customerId = 1, amountKurus = 5_000L, entryDate = day4, dueDate = day10),
            payment(id = 3, customerId = 1, amountKurus = 6_000L, entryDate = day5),
        )

        val summary = DueDebtCalculator.evaluateForActiveCustomer(
            customerId = 1,
            entries = entries,
            todayUtcMidnightMillis = day6,
        )

        assertEquals(9_000L, summary.balanceKurus)
        assertEquals(max(0L, summary.balanceKurus), summary.totalUnpaidDebtKurus)
        assertEquals(2, summary.unpaidDebts.size)
        assertEquals(4_000L, summary.unpaidDebts[0].unpaidAmountKurus)
        assertTrue(summary.unpaidDebts[0].isDueOrOverdue)
        assertEquals(5_000L, summary.unpaidDebts[1].unpaidAmountKurus)
        assertFalse(summary.unpaidDebts[1].isDueOrOverdue)
        assertTrue(summary.hasDueDebts)
    }

    @Test
    fun dueTodayIsIncluded_futureAndNoDueDateAreExcluded() {
        val dueTodaySummary = DueDebtCalculator.evaluateForActiveCustomer(
            customerId = 1,
            entries = listOf(debt(id = 1, customerId = 1, amountKurus = 2_000L, entryDate = day1, dueDate = day6)),
            todayUtcMidnightMillis = day6,
        )
        assertTrue("Vadesi tam bugün olan borç bildirimi tetiklemelidir", dueTodaySummary.hasDueDebts)
        assertEquals(max(0L, dueTodaySummary.balanceKurus), dueTodaySummary.totalUnpaidDebtKurus)

        val futureAndNoDueSummary = DueDebtCalculator.evaluateForActiveCustomer(
            customerId = 2,
            entries = listOf(
                debt(id = 1, customerId = 2, amountKurus = 3_000L, entryDate = day1, dueDate = null),
                debt(id = 2, customerId = 2, amountKurus = 4_000L, entryDate = day2, dueDate = day10),
            ),
            todayUtcMidnightMillis = day6,
        )
        assertFalse(futureAndNoDueSummary.hasDueDebts)
        assertEquals(max(0L, futureAndNoDueSummary.balanceKurus), futureAndNoDueSummary.totalUnpaidDebtKurus)
    }

    @Test
    fun reversedEntriesAndReversalsAreIgnored() {
        val overdueDebt = debt(id = 1, customerId = 1, amountKurus = 10_000L, entryDate = day1, dueDate = day2)
        val revDebt = reversal(id = 2, target = overdueDebt)

        val summaryReversedDebt = DueDebtCalculator.evaluateForActiveCustomer(
            customerId = 1,
            entries = listOf(overdueDebt, revDebt),
            todayUtcMidnightMillis = day6,
        )
        assertFalse(summaryReversedDebt.hasDueDebts)
        assertEquals(0L, summaryReversedDebt.totalUnpaidDebtKurus)
        assertEquals(max(0L, summaryReversedDebt.balanceKurus), summaryReversedDebt.totalUnpaidDebtKurus)

        // İptal edilmiş tahsilat borcu ödemiş sayılmaz!
        val debt2 = debt(id = 3, customerId = 1, amountKurus = 10_000L, entryDate = day1, dueDate = day2)
        val pay2 = payment(id = 4, customerId = 1, amountKurus = 10_000L, entryDate = day3)
        val revPay2 = reversal(id = 5, target = pay2)

        val summaryReversedPayment = DueDebtCalculator.evaluateForActiveCustomer(
            customerId = 1,
            entries = listOf(debt2, pay2, revPay2),
            todayUtcMidnightMillis = day6,
        )
        assertTrue(summaryReversedPayment.hasDueDebts)
        assertEquals(10_000L, summaryReversedPayment.totalUnpaidDebtKurus)
        assertEquals(max(0L, summaryReversedPayment.balanceKurus), summaryReversedPayment.totalUnpaidDebtKurus)

        // İptal edilmiş para iadesi kullanılabilir tahsilattan düşülmez!
        val debt3 = debt(id = 6, customerId = 1, amountKurus = 10_000L, entryDate = day1, dueDate = day2)
        val pay3 = payment(id = 7, customerId = 1, amountKurus = 15_000L, entryDate = day2)
        val refund3 = refund(id = 8, customerId = 1, amountKurus = 5_000L, entryDate = day3)
        val revRefund3 = reversal(id = 9, target = refund3)
        val overdue4 = debt(id = 10, customerId = 1, amountKurus = 4_000L, entryDate = day4, dueDate = day5)

        val summaryReversedRefund = DueDebtCalculator.evaluateForActiveCustomer(
            customerId = 1,
            entries = listOf(debt3, pay3, refund3, revRefund3, overdue4),
            todayUtcMidnightMillis = day6,
        )
        // Net tahsilat = 150 TL (iade iptal edildi); 100 TL + 40 TL borçların tamamı ödenmiş olur
        assertEquals(-1_000L, summaryReversedRefund.balanceKurus)
        assertEquals(0L, summaryReversedRefund.totalUnpaidDebtKurus)
        assertEquals(max(0L, summaryReversedRefund.balanceKurus), summaryReversedRefund.totalUnpaidDebtKurus)
        assertFalse(summaryReversedRefund.hasDueDebts)
    }

    @Test
    fun archivedCustomersAreExcludedAndCustomersAreIsolated() {
        val archivedCustomer = customer(id = 1, archived = true)
        val activeCustomerA = customer(id = 2, archived = false)
        val activeCustomerB = customer(id = 3, archived = false)

        val evaluation = DueDebtCalculator.evaluate(
            customers = listOf(archivedCustomer, activeCustomerA, activeCustomerB),
            entries = listOf(
                // Arşivli müşteride vadesi geçmiş kayıt olsa da sayılmaz
                debt(id = 1, customerId = 1, amountKurus = 5_000L, entryDate = day1, dueDate = day2),
                // A müşterisi fazla ödeme yapmış (-500 TL)
                payment(id = 2, customerId = 2, amountKurus = 50_000L, entryDate = day1),
                // B müşterisinde vadesi geçmiş 30 TL borç var; A'nın fazla ödemesi B'yi kapatmamalı
                debt(id = 3, customerId = 3, amountKurus = 3_000L, entryDate = day1, dueDate = day2),
            ),
            todayUtcMidnightMillis = day6,
        )

        assertEquals(2, evaluation.customerSummaries.size)
        assertTrue(evaluation.hasDueDebts)
        assertEquals(1, evaluation.dueCustomerCount)

        val onlyArchivedEval = DueDebtCalculator.evaluate(
            customers = listOf(archivedCustomer),
            entries = listOf(debt(id = 1, customerId = 1, amountKurus = 5_000L, entryDate = day1, dueDate = day2)),
            todayUtcMidnightMillis = day6,
        )
        assertFalse(onlyArchivedEval.hasDueDebts)
    }
}
