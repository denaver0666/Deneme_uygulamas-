package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod
import com.yunusemredogan.veresiye.domain.statement.STATEMENT_DISCLAIMER_TEXT
import com.yunusemredogan.veresiye.domain.statement.StatementCalculator
import com.yunusemredogan.veresiye.domain.statement.StatementPeriodType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class StatementCalculatorUnitTest {

    private fun utcDate(year: Int, month1Based: Int, day: Int): Long {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month1Based - 1, day, 0, 0, 0)
        }
        return cal.timeInMillis
    }

    private val sampleCompany = Customer(
        id = 10L,
        name = "Ali Kaya",
        phone = "0532 000 11 22",
        isArchived = false,
        createdAtMillis = 1_000L,
        updatedAtMillis = 1_000L,
        accountType = AccountType.COMPANY,
        companyTitle = "Kaya İnşaat Malzemeleri A.Ş.",
        taxOffice = "Beşiktaş",
        taxNumber = "1234567890",
    )

    @Test
    fun calculateStatement_runningBalanceAndReversalsAndLegacyNullPaymentMethod() {
        val entries = listOf(
            LedgerEntry(
                id = 1L,
                customerId = 10L,
                entryType = LedgerEntryType.DEBT,
                signedAmountKurus = 100_000L, // +1.000,00 TL
                entryDateMillis = utcDate(2026, 3, 1),
                dueDateMillis = null,
                note = "Çimento",
                reversesEntryId = null,
                createdAtMillis = 100L,
                paymentMethod = null,
            ),
            LedgerEntry(
                id = 2L,
                customerId = 10L,
                entryType = LedgerEntryType.PAYMENT,
                signedAmountKurus = -40_000L, // -400,00 TL (eski sürüm kaydı: paymentMethod = null)
                entryDateMillis = utcDate(2026, 3, 5),
                dueDateMillis = null,
                note = "Eski ödeme",
                reversesEntryId = null,
                createdAtMillis = 200L,
                paymentMethod = null,
            ),
            LedgerEntry(
                id = 3L,
                customerId = 10L,
                entryType = LedgerEntryType.PAYMENT,
                signedAmountKurus = -25_000L, // -250,00 TL
                entryDateMillis = utcDate(2026, 3, 10),
                dueDateMillis = null,
                note = "Kart tahsilatı",
                reversesEntryId = null,
                createdAtMillis = 300L,
                paymentMethod = PaymentMethod.CARD,
            ),
            LedgerEntry(
                id = 4L,
                customerId = 10L,
                entryType = LedgerEntryType.REVERSAL,
                signedAmountKurus = 25_000L, // Kart tahsilatının iptali
                entryDateMillis = utcDate(2026, 3, 11),
                dueDateMillis = null,
                note = "Hatalı pos çekimi",
                reversesEntryId = 3L,
                createdAtMillis = 400L,
                paymentMethod = PaymentMethod.CARD,
            ),
            LedgerEntry(
                id = 5L,
                customerId = 10L,
                entryType = LedgerEntryType.DEBT,
                signedAmountKurus = 15_050L, // +150,50 TL
                entryDateMillis = utcDate(2026, 3, 12),
                dueDateMillis = null,
                note = "Kireç",
                reversesEntryId = null,
                createdAtMillis = 500L,
                paymentMethod = null,
            ),
            LedgerEntry(
                id = 6L,
                customerId = 10L,
                entryType = LedgerEntryType.REVERSAL,
                signedAmountKurus = -15_050L, // Borç iptali
                entryDateMillis = utcDate(2026, 3, 13),
                dueDateMillis = null,
                note = "İade ürün",
                reversesEntryId = 5L,
                createdAtMillis = 600L,
                paymentMethod = null,
            ),
        )

        val statement = StatementCalculator.calculateStatement(
            customer = sampleCompany,
            entries = entries,
            periodType = StatementPeriodType.ALL,
            generatedAtUtcMidnightMillis = utcDate(2026, 3, 20),
            businessName = "  Doğan Ticaret  ",
        )

        assertEquals("Doğan Ticaret", statement.businessName)
        assertFalse(statement.hasOpeningBalanceRow)
        assertEquals(0L, statement.openingBalanceKurus)
        assertEquals(6, statement.lines.size)

        // Satır 1: Borç 100_000 -> bakiye 100_000, ödeme türü "—"
        assertEquals(100_000L, statement.lines[0].debtKurus)
        assertNull(statement.lines[0].paymentKurus)
        assertEquals(100_000L, statement.lines[0].runningBalanceKurus)
        assertEquals("—", statement.lines[0].paymentMethodLabel)
        assertFalse(statement.lines[0].isReversal)

        // Satır 2: Eski tahsilat (null ödeme türü) -> "Belirtilmedi", bakiye 60_000
        assertNull(statement.lines[1].debtKurus)
        assertEquals(40_000L, statement.lines[1].paymentKurus)
        assertEquals(60_000L, statement.lines[1].runningBalanceKurus)
        assertEquals("Belirtilmedi", statement.lines[1].paymentMethodLabel)

        // Satır 3: Kart tahsilatı -> "Kart", bakiye 35_000
        assertEquals(25_000L, statement.lines[2].paymentKurus)
        assertEquals(35_000L, statement.lines[2].runningBalanceKurus)
        assertEquals("Kart", statement.lines[2].paymentMethodLabel)

        // Satır 4: Tahsilat iptali -> paymentKurus -25_000, ödeme türü "Kart" korunur, [İptal] öneki
        assertNull(statement.lines[3].debtKurus)
        assertEquals(-25_000L, statement.lines[3].paymentKurus)
        assertEquals(60_000L, statement.lines[3].runningBalanceKurus)
        assertEquals("Kart", statement.lines[3].paymentMethodLabel)
        assertTrue(statement.lines[3].isReversal)
        assertTrue(statement.lines[3].description.startsWith("[İptal] Tahsilat iptali"))

        // Satır 5 & 6: Borç ve borç iptali -> toplam net borç 100_000, kapanış 60_000
        assertEquals(75_050L, statement.lines[4].runningBalanceKurus)
        assertEquals(-15_050L, statement.lines[5].debtKurus)
        assertEquals(60_000L, statement.lines[5].runningBalanceKurus)
        assertTrue(statement.lines[5].isReversal)
        assertTrue(statement.lines[5].description.startsWith("[İptal] Borç iptali"))

        assertEquals(100_000L, statement.periodTotalDebtKurus)
        assertEquals(40_000L, statement.periodTotalPaymentKurus)
        assertEquals(60_000L, statement.closingBalanceKurus)
        assertEquals(STATEMENT_DISCLAIMER_TEXT, statement.disclaimerText)
    }

    @Test
    fun calculateStatement_periodFilter_computesOpeningCarryOverBalanceAccurately() {
        val entries = listOf(
            LedgerEntry(
                id = 1L,
                customerId = 10L,
                entryType = LedgerEntryType.DEBT,
                signedAmountKurus = 50_000L,
                entryDateMillis = utcDate(2026, 2, 10),
                dueDateMillis = null,
                note = "Şubat borcu",
                reversesEntryId = null,
                createdAtMillis = 100L,
            ),
            LedgerEntry(
                id = 2L,
                customerId = 10L,
                entryType = LedgerEntryType.PAYMENT,
                signedAmountKurus = -20_000L,
                entryDateMillis = utcDate(2026, 2, 20),
                dueDateMillis = null,
                note = "Şubat tahsilatı",
                reversesEntryId = null,
                createdAtMillis = 200L,
                paymentMethod = PaymentMethod.CASH,
            ),
            LedgerEntry(
                id = 3L,
                customerId = 10L,
                entryType = LedgerEntryType.DEBT,
                signedAmountKurus = 10_000L,
                entryDateMillis = utcDate(2026, 3, 5),
                dueDateMillis = null,
                note = "Mart borcu",
                reversesEntryId = null,
                createdAtMillis = 300L,
            ),
            LedgerEntry(
                id = 4L,
                customerId = 10L,
                entryType = LedgerEntryType.PAYMENT,
                signedAmountKurus = -5_000L,
                entryDateMillis = utcDate(2026, 3, 18),
                dueDateMillis = null,
                note = "Mart tahsilatı",
                reversesEntryId = null,
                createdAtMillis = 400L,
                paymentMethod = PaymentMethod.BANK_TRANSFER,
            ),
        )

        val statement = StatementCalculator.calculateStatement(
            customer = sampleCompany,
            entries = entries,
            periodType = StatementPeriodType.THIS_MONTH,
            generatedAtUtcMidnightMillis = utcDate(2026, 3, 25),
        )

        assertTrue(statement.hasOpeningBalanceRow)
        assertEquals(30_000L, statement.openingBalanceKurus)
        assertEquals(2, statement.lines.size)
        assertEquals(40_000L, statement.lines[0].runningBalanceKurus)
        assertEquals(35_000L, statement.lines[1].runningBalanceKurus)
        assertEquals("Havale/EFT", statement.lines[1].paymentMethodLabel)
        assertEquals(10_000L, statement.periodTotalDebtKurus)
        assertEquals(5_000L, statement.periodTotalPaymentKurus)
        assertEquals(35_000L, statement.closingBalanceKurus)
    }

    @Test
    fun paginate_multiPageLongStatement_preservesAllLinesAndDisclaimerOnEveryPage() {
        val entries = (1L..60L).map { idx ->
            LedgerEntry(
                id = idx,
                customerId = 10L,
                entryType = if (idx % 2L == 1L) LedgerEntryType.DEBT else LedgerEntryType.PAYMENT,
                signedAmountKurus = if (idx % 2L == 1L) 10_000L else -4_000L,
                entryDateMillis = utcDate(2026, 3, 1) + idx * 86_400_000L,
                dueDateMillis = null,
                note = "Hareket #$idx",
                reversesEntryId = null,
                createdAtMillis = idx * 1_000L,
                paymentMethod = if (idx % 2L == 0L) PaymentMethod.CASH else null,
            )
        }
        val statement = StatementCalculator.calculateStatement(
            customer = sampleCompany,
            entries = entries,
            periodType = StatementPeriodType.ALL,
            generatedAtUtcMidnightMillis = utcDate(2026, 5, 10),
        )

        val pages = StatementCalculator.paginate(
            statement = statement,
            firstPageRowCapacity = 18,
            subsequentPageRowCapacity = 24,
            summaryRowEquivalent = 3,
        )

        assertTrue("60 hareket birden fazla sayfaya bölünmelidir", pages.size >= 3)
        assertEquals(60, pages.sumOf { it.lines.size })
        assertTrue(pages.first().includeHeaderAndCustomerInfo)
        assertTrue(pages.drop(1).none { it.includeHeaderAndCustomerInfo })
        assertEquals(1, pages.count { it.includeSummaryTotals })
        assertTrue(pages.last().includeSummaryTotals)
        pages.forEachIndexed { idx, slice ->
            assertEquals(idx + 1, slice.pageIndex)
            assertEquals(pages.size, slice.totalPages)
            assertEquals(STATEMENT_DISCLAIMER_TEXT, slice.disclaimerText)
        }
    }

    @Test
    fun paginate_whenLastDataPageIsFull_placesSummaryOnOverflowPageCleanly() {
        val entries = (1L..10L).map { idx ->
            LedgerEntry(
                id = idx,
                customerId = 10L,
                entryType = LedgerEntryType.DEBT,
                signedAmountKurus = 1_000L,
                entryDateMillis = utcDate(2026, 3, idx.toInt()),
                dueDateMillis = null,
                note = "Borç $idx",
                reversesEntryId = null,
                createdAtMillis = idx * 100L,
            )
        }
        val statement = StatementCalculator.calculateStatement(
            customer = sampleCompany,
            entries = entries,
            periodType = StatementPeriodType.ALL,
            generatedAtUtcMidnightMillis = utcDate(2026, 3, 20),
        )

        // İlk sayfa kapasitesi tam 10 satır -> özet bloğu için 2. sayfa açılmalı
        val pages = StatementCalculator.paginate(
            statement = statement,
            firstPageRowCapacity = 10,
            subsequentPageRowCapacity = 15,
            summaryRowEquivalent = 3,
        )

        assertEquals(2, pages.size)
        assertEquals(10, pages[0].lines.size)
        assertFalse(pages[0].includeSummaryTotals)
        assertTrue(pages[1].lines.isEmpty())
        assertTrue(pages[1].includeSummaryTotals)
        assertEquals(STATEMENT_DISCLAIMER_TEXT, pages[1].disclaimerText)
    }
}
