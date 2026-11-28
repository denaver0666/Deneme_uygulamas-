package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.logic.ReversalEligibility
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BalanceCalculatorTest {

    @Test
    fun `customer balance computes exact kurus from debt and payment entries`() {
        val entries = listOf(
            sampleEntry(id = 1, type = LedgerEntryType.DEBT, signedKurus = 12_550L),
            sampleEntry(id = 2, type = LedgerEntryType.DEBT, signedKurus = 7_450L),
            sampleEntry(id = 3, type = LedgerEntryType.PAYMENT, signedKurus = -5_000L),
        )
        assertEquals(15_000L, BalanceCalculator.calculateCustomerBalanceKurus(entries))
    }

    @Test
    fun `reversal cancels original entry effect without deleting history`() {
        val debt = sampleEntry(id = 10, type = LedgerEntryType.DEBT, signedKurus = 25_075L)
        val reversal = sampleEntry(
            id = 11,
            type = LedgerEntryType.REVERSAL,
            signedKurus = BalanceCalculator.computeReversalAmountKurus(debt.signedAmountKurus),
            reversesEntryId = debt.id,
        )
        assertEquals(-25_075L, reversal.signedAmountKurus)
        assertEquals(0L, BalanceCalculator.calculateCustomerBalanceKurus(listOf(debt, reversal)))
    }

    @Test
    fun `correction computes net balance across original, reversal, and new entry`() {
        val wrongDebt = sampleEntry(id = 1, type = LedgerEntryType.DEBT, signedKurus = 15_000L)
        val reversal = sampleEntry(
            id = 2,
            type = LedgerEntryType.REVERSAL,
            signedKurus = BalanceCalculator.computeReversalAmountKurus(wrongDebt.signedAmountKurus),
            reversesEntryId = wrongDebt.id,
        )
        val correctedDebt = sampleEntry(id = 3, type = LedgerEntryType.DEBT, signedKurus = 10_550L)

        assertEquals(
            10_550L,
            BalanceCalculator.calculateCustomerBalanceKurus(listOf(wrongDebt, reversal, correctedDebt)),
        )
    }

    @Test
    fun `reversal entry cannot be reversed again`() {
        val reversal = sampleEntry(
            id = 20,
            type = LedgerEntryType.REVERSAL,
            signedKurus = -10_000L,
            reversesEntryId = 19L,
        )
        assertEquals(
            ReversalEligibility.CANNOT_REVERSE_REVERSAL,
            BalanceCalculator.checkReversalEligibility(reversal, emptySet()),
        )
    }

    @Test
    fun `same entry cannot be reversed twice`() {
        val debt = sampleEntry(id = 5, type = LedgerEntryType.DEBT, signedKurus = 8_000L)
        assertEquals(
            ReversalEligibility.ELIGIBLE,
            BalanceCalculator.checkReversalEligibility(debt, emptySet()),
        )
        assertEquals(
            ReversalEligibility.ALREADY_REVERSED,
            BalanceCalculator.checkReversalEligibility(debt, setOf(5L)),
        )
    }

    @Test
    fun `only zero balance customer can be archived`() {
        assertTrue(BalanceCalculator.canArchiveCustomer(0L))
        assertFalse(BalanceCalculator.canArchiveCustomer(1L))
        assertFalse(BalanceCalculator.canArchiveCustomer(-1L))
        assertFalse(BalanceCalculator.canArchiveCustomer(50_000L))
    }

    @Test
    fun `total receivable sums only positive balances of active customers`() {
        val list = listOf(
            CustomerWithBalance(sampleCustomer(id = 1, archived = false), balanceKurus = 12_500L),
            CustomerWithBalance(sampleCustomer(id = 2, archived = false), balanceKurus = -3_000L),
            CustomerWithBalance(sampleCustomer(id = 3, archived = false), balanceKurus = 7_500L),
            CustomerWithBalance(sampleCustomer(id = 4, archived = true), balanceKurus = 99_900L),
        )
        assertEquals(20_000L, BalanceCalculator.calculateTotalReceivableKurus(list))
    }

    @Test
    fun `customer name validation and turkish lira formatting work without floats`() {
        assertNull(BalanceCalculator.normalizeCustomerName("   "))
        assertEquals("Ahmet Yılmaz", BalanceCalculator.normalizeCustomerName("  Ahmet Yılmaz  "))
        assertNull(BalanceCalculator.normalizePhone("   "))
        assertEquals("0555 123 45 67", BalanceCalculator.normalizePhone(" 0555 123 45 67 "))

        assertEquals("0,00 ₺", BalanceCalculator.formatKurusAsTurkishLira(0L))
        assertEquals("0,05 ₺", BalanceCalculator.formatKurusAsTurkishLira(5L))
        assertEquals("125,50 ₺", BalanceCalculator.formatKurusAsTurkishLira(12_550L))
        assertEquals("1.234.567,89 ₺", BalanceCalculator.formatKurusAsTurkishLira(123_456_789L))
        assertEquals("-45,00 ₺", BalanceCalculator.formatKurusAsTurkishLira(-4_500L))
    }

    private fun sampleCustomer(id: Long, archived: Boolean): Customer = Customer(
        id = id,
        name = "Müşteri $id",
        phone = null,
        isArchived = archived,
        createdAtMillis = 1_000L,
        updatedAtMillis = 1_000L,
    )

    private fun sampleEntry(
        id: Long,
        type: LedgerEntryType,
        signedKurus: Long,
        reversesEntryId: Long? = null,
    ): LedgerEntry = LedgerEntry(
        id = id,
        customerId = 1L,
        entryType = type,
        signedAmountKurus = signedKurus,
        entryDateMillis = 1_000L,
        dueDateMillis = null,
        note = null,
        reversesEntryId = reversesEntryId,
        createdAtMillis = 1_000L,
    )
}
