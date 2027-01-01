package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod
import com.yunusemredogan.veresiye.domain.summary.SummaryCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class SummaryCalculatorUnitTest {

    private val istanbulTz = TimeZone.getTimeZone("Europe/Istanbul")

    @Test
    fun emptyActiveCustomers_returnsEmptyZeroSnapshot() {
        val archivedOnly = listOf(
            customer(id = 1L, name = "Arşivli Müşteri", isArchived = true),
        )
        val archivedEntries = listOf(
            debt(id = 1L, customerId = 1L, amountKurus = 50_000L, entryDate = day(2026, 6, 15), dueDate = day(2026, 6, 1)),
            payment(id = 2L, customerId = 1L, amountKurus = 10_000L, entryDate = day(2026, 6, 15), method = PaymentMethod.CASH),
        )

        val snapshot = SummaryCalculator.calculate(
            customers = archivedOnly,
            entries = archivedEntries,
            nowMillis = day(2026, 6, 15) + 10 * 3_600_000L,
            timeZone = istanbulTz,
        )

        assertFalse(snapshot.hasAnyActiveCustomers)
        assertFalse(snapshot.hasAnyActiveEntries)
        assertEquals(0L, snapshot.totalReceivableKurus)
        assertEquals(0, snapshot.activeDebtorCount)
        assertEquals(0L, snapshot.overdueTotalKurus)
        assertEquals(0, snapshot.overdueCustomerCount)
        assertTrue(snapshot.overdueCustomers.isEmpty())
        assertEquals(0L, snapshot.todayCollections.totalKurus)
        assertEquals(0L, snapshot.thisMonthCollections.totalKurus)
        assertTrue(snapshot.topDebtors.isEmpty())
    }

    @Test
    fun archivedCustomersAndEntries_areExcludedFromAllMetrics() {
        val today = day(2026, 6, 15)
        val customers = listOf(
            customer(id = 1L, name = "Aktif Ali", isArchived = false),
            customer(id = 2L, name = "Arşivli Veli", isArchived = true),
        )
        val entries = listOf(
            debt(id = 1L, customerId = 1L, amountKurus = 30_000L, entryDate = day(2026, 6, 1), dueDate = day(2026, 6, 10)),
            payment(id = 2L, customerId = 1L, amountKurus = 5_000L, entryDate = today, method = PaymentMethod.CASH),
            // Arşivli müşteri verileri hiçbir metriğe dahil olmamalı
            debt(id = 3L, customerId = 2L, amountKurus = 999_000L, entryDate = day(2026, 5, 1), dueDate = day(2026, 5, 5)),
            payment(id = 4L, customerId = 2L, amountKurus = 40_000L, entryDate = today, method = PaymentMethod.CARD),
        )

        val snapshot = SummaryCalculator.calculate(
            customers = customers,
            entries = entries,
            nowMillis = today + 9 * 3_600_000L,
            timeZone = istanbulTz,
        )

        assertTrue(snapshot.hasAnyActiveCustomers)
        assertTrue(snapshot.hasAnyActiveEntries)
        assertEquals(1, snapshot.activeCustomerCount)
        assertEquals(25_000L, snapshot.totalReceivableKurus)
        assertEquals(1, snapshot.activeDebtorCount)
        assertEquals(25_000L, snapshot.overdueTotalKurus)
        assertEquals(1, snapshot.overdueCustomerCount)
        assertEquals(5_000L, snapshot.todayCollections.totalKurus)
        assertEquals(5_000L, snapshot.todayCollections.cashKurus)
        assertEquals(0L, snapshot.todayCollections.cardKurus)
        assertEquals(listOf(1L), snapshot.topDebtors.map { it.customer.id })
    }

    @Test
    fun overdueCalculation_strictlyExcludesDueToday_usesFifo_andSortsByDaysDescAmountDescNameAsc() {
        val today = day(2026, 6, 20)
        val customers = listOf(
            customer(id = 1L, name = "Bugün Vadesi Dolan"),
            customer(id = 2L, name = "Zeynep Eski"),
            customer(id = 3L, name = "Ahmet EşitGün ÇokBorç"),
            customer(id = 4L, name = "Bora EşitGün AzBorç"),
            customer(id = 5L, name = "Çetin EşitGün EşitBorç"),
            customer(id = 6L, name = "Fifo Ödenmiş"),
        )
        val entries = listOf(
            // 1: Bugün vadesi dolan -> gecikmiş DEĞİL (daysOverdue == 0)
            debt(id = 1L, customerId = 1L, amountKurus = 10_000L, entryDate = day(2026, 6, 1), dueDate = today),
            // 2: 10 gün gecikmiş (10 Haziran), 50 TL
            debt(id = 2L, customerId = 2L, amountKurus = 5_000L, entryDate = day(2026, 6, 1), dueDate = day(2026, 6, 10)),
            // 3: 5 gün gecikmiş (15 Haziran), 80 TL
            debt(id = 3L, customerId = 3L, amountKurus = 8_000L, entryDate = day(2026, 6, 1), dueDate = day(2026, 6, 15)),
            // 4: 5 gün gecikmiş (15 Haziran), 30 TL
            debt(id = 4L, customerId = 4L, amountKurus = 3_000L, entryDate = day(2026, 6, 1), dueDate = day(2026, 6, 15)),
            // 5: 5 gün gecikmiş (15 Haziran), 30 TL (Bora < Çetin Türkçe sıralama)
            debt(id = 5L, customerId = 5L, amountKurus = 3_000L, entryDate = day(2026, 6, 1), dueDate = day(2026, 6, 15)),
            // 6: Eski borç (100 TL, 1 Haziran vade) + yeni borç (40 TL, 18 Haziran vade) - 110 TL ödeme
            // FIFO: 100 TL eski borç tamamen kapanır, 10 TL yeni borçtan düşer -> 30 TL, 2 gün gecikmiş kalır
            debt(id = 6L, customerId = 6L, amountKurus = 10_000L, entryDate = day(2026, 5, 20), dueDate = day(2026, 6, 1)),
            debt(id = 7L, customerId = 6L, amountKurus = 4_000L, entryDate = day(2026, 6, 5), dueDate = day(2026, 6, 18)),
            payment(id = 8L, customerId = 6L, amountKurus = 11_000L, entryDate = day(2026, 6, 10), method = PaymentMethod.CASH),
        )

        val snapshot = SummaryCalculator.calculate(
            customers = customers,
            entries = entries,
            nowMillis = today + 10 * 3_600_000L,
            timeZone = istanbulTz,
        )

        assertEquals(5, snapshot.overdueCustomerCount)
        assertEquals(listOf(2L, 3L, 4L, 5L, 6L), snapshot.overdueCustomers.map { it.customer.id })

        // Zeynep: 10 gün, 50 TL
        assertEquals(10, snapshot.overdueCustomers[0].maxDaysOverdue)
        assertEquals(5_000L, snapshot.overdueCustomers[0].overdueAmountKurus)

        // Fifo Ödenmiş: 2 gün, 30 TL
        val fifoItem = snapshot.overdueCustomers.last()
        assertEquals(6L, fifoItem.customer.id)
        assertEquals(2, fifoItem.maxDaysOverdue)
        assertEquals(3_000L, fifoItem.overdueAmountKurus)
        assertEquals(1, fifoItem.overdueDebtCount)

        // Toplam geciken: 50 + 80 + 30 + 30 + 30 = 220 TL
        assertEquals(22_000L, snapshot.overdueTotalKurus)
    }

    @Test
    fun collectionsBreakdown_handlesAllFiveBucketsReversalsMonthAndTimeZoneBoundaries() {
        // UTC 2026-06-14 22:30 -> Europe/Istanbul (UTC+3) tarihinde 2026-06-15 01:30'dur!
        val nowMillisUtcNightIstanbulNextDay = day(2026, 6, 14) + 22 * 3_600_000L + 30 * 60_000L
        val istanbulToday = day(2026, 6, 15)
        val earlierThisMonth = day(2026, 6, 2)
        val previousMonth = day(2026, 5, 31)

        val customers = listOf(customer(id = 1L, name = "Esnaf Müşteri"))
        val entries = listOf(
            // Önceki ay tahsilatı -> ne bugün ne bu ay
            payment(id = 1L, customerId = 1L, amountKurus = 50_000L, entryDate = previousMonth, method = PaymentMethod.CASH),
            // Bu ay önceki gün: Havale/EFT 200 TL + Belirtilmedi (eski kayıt) 30 TL
            payment(id = 2L, customerId = 1L, amountKurus = 20_000L, entryDate = earlierThisMonth, method = PaymentMethod.BANK_TRANSFER),
            payment(id = 3L, customerId = 1L, amountKurus = 3_000L, entryDate = earlierThisMonth, method = null),
            // Bugün (İstanbul 15 Haziran): Nakit 100 TL, Kart 75 TL, Diğer 25 TL
            payment(id = 4L, customerId = 1L, amountKurus = 10_000L, entryDate = istanbulToday, method = PaymentMethod.CASH),
            payment(id = 5L, customerId = 1L, amountKurus = 7_500L, entryDate = istanbulToday, method = PaymentMethod.CARD),
            payment(id = 6L, customerId = 1L, amountKurus = 2_500L, entryDate = istanbulToday, method = PaymentMethod.OTHER),
            // Bugünkü Kart 75 TL tahsilatının iptali (ters kayıt) -> net Kart = 0, toplam 75 TL düşer
            reversal(
                id = 7L,
                customerId = 1L,
                reversesEntryId = 5L,
                signedAmountKurus = 7_500L,
                entryDate = istanbulToday,
                method = PaymentMethod.CARD,
            ),
            // Borç ve borç iptali tahsilatlara HİÇ yansımamalı
            debt(id = 8L, customerId = 1L, amountKurus = 40_000L, entryDate = istanbulToday),
            reversal(
                id = 9L,
                customerId = 1L,
                reversesEntryId = 8L,
                signedAmountKurus = -40_000L,
                entryDate = istanbulToday,
                method = null,
            ),
        )

        val snapshot = SummaryCalculator.calculate(
            customers = customers,
            entries = entries,
            nowMillis = nowMillisUtcNightIstanbulNextDay,
            timeZone = istanbulTz,
        )

        assertEquals(istanbulToday, snapshot.todayUtcMidnightMillis)

        // Bugünkü net tahsilat: Nakit 100 + Kart (75 - 75 = 0) + Diğer 25 = 125 TL
        assertEquals(12_500L, snapshot.todayCollections.totalKurus)
        assertEquals(10_000L, snapshot.todayCollections.cashKurus)
        assertEquals(0L, snapshot.todayCollections.cardKurus)
        assertEquals(0L, snapshot.todayCollections.bankTransferKurus)
        assertEquals(2_500L, snapshot.todayCollections.otherKurus)
        assertEquals(0L, snapshot.todayCollections.unspecifiedKurus)

        // Bu ayki net tahsilat: Bugün (125) + 2 Haziran (200 Havale + 30 Belirtilmedi) = 355 TL
        assertEquals(35_500L, snapshot.thisMonthCollections.totalKurus)
        assertEquals(10_000L, snapshot.thisMonthCollections.cashKurus)
        assertEquals(0L, snapshot.thisMonthCollections.cardKurus)
        assertEquals(20_000L, snapshot.thisMonthCollections.bankTransferKurus)
        assertEquals(2_500L, snapshot.thisMonthCollections.otherKurus)
        assertEquals(3_000L, snapshot.thisMonthCollections.unspecifiedKurus)
    }

    @Test
    fun topDebtors_limitsToFive_excludesZeroAndCreditCustomers_andSortsHighestFirst() {
        val today = day(2026, 6, 15)
        val customers = (1L..8L).map { idx -> customer(id = idx, name = "Müşteri $idx") }
        val entries = listOf(
            debt(1L, 1L, 10_000L, today),
            debt(2L, 2L, 50_000L, today),
            debt(3L, 3L, 30_000L, today),
            debt(4L, 4L, 70_000L, today),
            debt(5L, 5L, 20_000L, today),
            debt(6L, 6L, 60_000L, today),
            // 7: bakiye 0
            debt(7L, 7L, 5_000L, today),
            payment(8L, 7L, 5_000L, today, PaymentMethod.CASH),
            // 8: alacaklı (-15 TL)
            payment(9L, 8L, 1_500L, today, PaymentMethod.CASH),
        )

        val snapshot = SummaryCalculator.calculate(
            customers = customers,
            entries = entries,
            nowMillis = today + 10 * 3_600_000L,
            timeZone = istanbulTz,
        )

        assertEquals(6, snapshot.activeDebtorCount)
        assertEquals(240_000L, snapshot.totalReceivableKurus)
        assertEquals(5, snapshot.topDebtors.size)
        assertEquals(listOf(4L, 6L, 2L, 3L, 5L), snapshot.topDebtors.map { it.customer.id })
    }

    private fun day(year: Int, month: Int, dayOfMonth: Int): Long =
        LedgerDateUtil.toUtcMidnightMillis(year, month, dayOfMonth)

    private fun customer(id: Long, name: String, isArchived: Boolean = false): Customer = Customer(
        id = id,
        name = name,
        phone = null,
        isArchived = isArchived,
        createdAtMillis = 1_000L,
        updatedAtMillis = 1_000L,
    )

    private fun debt(
        id: Long,
        customerId: Long,
        amountKurus: Long,
        entryDate: Long,
        dueDate: Long? = null,
    ): LedgerEntry = LedgerEntry(
        id = id,
        customerId = customerId,
        entryType = LedgerEntryType.DEBT,
        signedAmountKurus = amountKurus,
        entryDateMillis = entryDate,
        dueDateMillis = dueDate,
        note = null,
        reversesEntryId = null,
        createdAtMillis = id * 1_000L,
        paymentMethod = null,
    )

    private fun payment(
        id: Long,
        customerId: Long,
        amountKurus: Long,
        entryDate: Long,
        method: PaymentMethod?,
    ): LedgerEntry = LedgerEntry(
        id = id,
        customerId = customerId,
        entryType = LedgerEntryType.PAYMENT,
        signedAmountKurus = -amountKurus,
        entryDateMillis = entryDate,
        dueDateMillis = null,
        note = null,
        reversesEntryId = null,
        createdAtMillis = id * 1_000L,
        paymentMethod = method,
    )

    private fun reversal(
        id: Long,
        customerId: Long,
        reversesEntryId: Long,
        signedAmountKurus: Long,
        entryDate: Long,
        method: PaymentMethod?,
    ): LedgerEntry = LedgerEntry(
        id = id,
        customerId = customerId,
        entryType = LedgerEntryType.REVERSAL,
        signedAmountKurus = signedAmountKurus,
        entryDateMillis = entryDate,
        dueDateMillis = null,
        note = "İptal",
        reversesEntryId = reversesEntryId,
        createdAtMillis = id * 1_000L,
        paymentMethod = method,
    )
}
