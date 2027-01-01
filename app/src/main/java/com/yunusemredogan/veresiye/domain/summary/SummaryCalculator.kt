package com.yunusemredogan.veresiye.domain.summary

import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.logic.DueDebtCalculator
import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Özet sekmesi ve geciken borçlular listesi için saf Kotlin hesaplama motoru.
 * - Tüm parasal hesaplar yalnızca Long kuruş üzerinden yapılır (Double/Float yoktur).
 * - Arşivlenmiş müşteriler ve onların hareketleri TÜM hesaplardan dışlanır.
 * - Gün ve ay sınırları cihazın yerel saat dilimine (timeZone) göre kanonik UTC gününe çevrilir.
 * - Vadesi geçmiş borç dağıtımında mevcut DueDebtCalculator (net tahsilatlı FIFO: en eski borca önce) kullanılır.
 */
object SummaryCalculator {

    const val TOP_DEBTORS_LIMIT = 5
    private const val MILLIS_PER_DAY = 86_400_000L
    private val UTC_TIME_ZONE: TimeZone = TimeZone.getTimeZone("UTC")
    private val TURKISH_LOCALE: Locale = Locale.forLanguageTag("tr-TR")

    fun calculate(
        customers: List<Customer>,
        entries: List<LedgerEntry>,
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): LedgerSummarySnapshot {
        val todayUtcMidnight = LedgerDateUtil.todayUtcMidnightMillis(
            nowMillis = nowMillis,
            timeZone = timeZone,
        )
        val monthStartUtcMidnight = resolveMonthStartUtcMidnight(todayUtcMidnight)

        val activeCustomers = customers.filter { !it.isArchived }
        val activeCustomerById = activeCustomers.associateBy { it.id }

        if (activeCustomers.isEmpty()) {
            return LedgerSummarySnapshot(
                hasAnyActiveCustomers = false,
                hasAnyActiveEntries = false,
                todayUtcMidnightMillis = todayUtcMidnight,
            )
        }

        val activeEntries = entries.filter { activeCustomerById.containsKey(it.customerId) }
        val entriesByCustomerId = activeEntries.groupBy { it.customerId }
        val entriesById = activeEntries.associateBy { it.id }

        val activeCustomersWithBalance = activeCustomers.map { customer ->
            val balance = BalanceCalculator.calculateCustomerBalanceKurus(
                entriesByCustomerId[customer.id].orEmpty(),
            )
            CustomerWithBalance(
                customer = customer,
                balanceKurus = balance,
            )
        }

        val totalReceivableKurus = BalanceCalculator.calculateTotalReceivableKurus(activeCustomersWithBalance)
        val debtors = activeCustomersWithBalance.filter { it.balanceKurus > 0L }
        val topDebtors = debtors
            .sortedWith(
                compareByDescending<CustomerWithBalance> { it.balanceKurus }
                    .thenBy { it.customer.name.lowercase(TURKISH_LOCALE) }
                    .thenBy { it.customer.id },
            )
            .take(TOP_DEBTORS_LIMIT)

        // Vadesi geçmiş (en az 1 gün gecikmiş: dueDate < today) borçlar — mevcut DueDebtCalculator FIFO kuralıyla
        val dueEvaluation = DueDebtCalculator.evaluate(
            customers = activeCustomers,
            entries = activeEntries,
            todayUtcMidnightMillis = todayUtcMidnight,
        )
        val overdueItems = mutableListOf<OverdueCustomerItem>()
        var overdueTotalKurus = 0L

        for (summary in dueEvaluation.customerSummaries) {
            val customer = activeCustomerById[summary.customerId] ?: continue
            val strictlyOverdueDebts = summary.unpaidDebts.filter { unpaid ->
                val dueDate = unpaid.entry.dueDateMillis ?: return@filter false
                val normalizedDue = LedgerDateUtil.normalizePickerUtcMillis(dueDate)
                unpaid.unpaidAmountKurus > 0L && normalizedDue < todayUtcMidnight
            }
            if (strictlyOverdueDebts.isEmpty()) continue

            var customerOverdueTotal = 0L
            var oldestDueDate = Long.MAX_VALUE
            for (debt in strictlyOverdueDebts) {
                customerOverdueTotal = safeAdd(customerOverdueTotal, debt.unpaidAmountKurus)
                val normalizedDue = LedgerDateUtil.normalizePickerUtcMillis(debt.entry.dueDateMillis!!)
                if (normalizedDue < oldestDueDate) {
                    oldestDueDate = normalizedDue
                }
            }
            val maxDaysOverdue = calculateDaysOverdue(
                dueDateUtcMidnightMillis = oldestDueDate,
                todayUtcMidnightMillis = todayUtcMidnight,
            )
            if (maxDaysOverdue >= 1 && customerOverdueTotal > 0L) {
                overdueTotalKurus = safeAdd(overdueTotalKurus, customerOverdueTotal)
                overdueItems.add(
                    OverdueCustomerItem(
                        customer = customer,
                        overdueAmountKurus = customerOverdueTotal,
                        maxDaysOverdue = maxDaysOverdue,
                        overdueDebtCount = strictlyOverdueDebts.size,
                        oldestOverdueDueDateMillis = oldestDueDate,
                    ),
                )
            }
        }

        val sortedOverdue = overdueItems.sortedWith(
            compareByDescending<OverdueCustomerItem> { it.maxDaysOverdue }
                .thenByDescending { it.overdueAmountKurus }
                .thenBy { it.customer.name.lowercase(TURKISH_LOCALE) }
                .thenBy { it.customer.id },
        )

        // Bugünkü ve bu ayki net tahsilatlar (ödeme türü dağılımı + tahsilat ters kayıtları dahil)
        val todayAccumulator = CollectionAccumulator()
        val monthAccumulator = CollectionAccumulator()

        for (entry in activeEntries) {
            val normalizedEntryDate = LedgerDateUtil.normalizePickerUtcMillis(entry.entryDateMillis)
            val isToday = normalizedEntryDate == todayUtcMidnight
            val isThisMonth = normalizedEntryDate in monthStartUtcMidnight..todayUtcMidnight
            if (!isToday && !isThisMonth) continue

            val paymentDeltaAndMethod = extractCollectionDeltaAndMethod(entry, entriesById) ?: continue
            val (deltaKurus, method) = paymentDeltaAndMethod
            if (isToday) {
                todayAccumulator.add(deltaKurus, method)
            }
            if (isThisMonth) {
                monthAccumulator.add(deltaKurus, method)
            }
        }

        return LedgerSummarySnapshot(
            hasAnyActiveCustomers = true,
            hasAnyActiveEntries = activeEntries.isNotEmpty(),
            activeCustomerCount = activeCustomers.size,
            totalReceivableKurus = totalReceivableKurus,
            activeDebtorCount = debtors.size,
            overdueTotalKurus = overdueTotalKurus,
            overdueCustomerCount = sortedOverdue.size,
            overdueCustomers = sortedOverdue,
            todayCollections = todayAccumulator.toBreakdown(),
            thisMonthCollections = monthAccumulator.toBreakdown(),
            topDebtors = topDebtors,
            todayUtcMidnightMillis = todayUtcMidnight,
        )
    }

    fun calculateDaysOverdue(
        dueDateUtcMidnightMillis: Long,
        todayUtcMidnightMillis: Long,
    ): Int {
        val normalizedDue = LedgerDateUtil.normalizePickerUtcMillis(dueDateUtcMidnightMillis)
        val normalizedToday = LedgerDateUtil.normalizePickerUtcMillis(todayUtcMidnightMillis)
        if (normalizedToday <= normalizedDue) return 0
        return ((normalizedToday - normalizedDue) / MILLIS_PER_DAY).toInt()
    }

    private fun resolveMonthStartUtcMidnight(todayUtcMidnightMillis: Long): Long {
        val utcCalendar = Calendar.getInstance(UTC_TIME_ZONE).apply {
            timeInMillis = todayUtcMidnightMillis
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return LedgerDateUtil.normalizePickerUtcMillis(utcCalendar.timeInMillis)
    }

    /**
     * Bir hareketin tahsilat toplamına katkısını (pozitif tahsilat veya negatif tahsilat iptali)
     * ve ilgili ödeme türünü döndürür. Borç ve borç iptalleri için null döner.
     */
    private fun extractCollectionDeltaAndMethod(
        entry: LedgerEntry,
        entriesById: Map<Long, LedgerEntry>,
    ): Pair<Long, PaymentMethod?>? {
        return when (entry.entryType) {
            LedgerEntryType.PAYMENT -> {
                if (entry.signedAmountKurus == Long.MIN_VALUE) return null
                -entry.signedAmountKurus to entry.paymentMethod
            }

            LedgerEntryType.REVERSAL -> {
                val original = entry.reversesEntryId?.let { entriesById[it] }
                val reversesPayment = when {
                    original != null -> original.entryType == LedgerEntryType.PAYMENT
                    else -> entry.signedAmountKurus > 0L
                }
                if (!reversesPayment) {
                    null
                } else {
                    if (entry.signedAmountKurus == Long.MIN_VALUE) return null
                    val effectiveMethod = entry.paymentMethod ?: original?.paymentMethod
                    -entry.signedAmountKurus to effectiveMethod
                }
            }

            LedgerEntryType.DEBT -> null
        }
    }

    private class CollectionAccumulator {
        private var total: Long = 0L
        private var cash: Long = 0L
        private var card: Long = 0L
        private var bankTransfer: Long = 0L
        private var other: Long = 0L
        private var unspecified: Long = 0L

        fun add(deltaKurus: Long, method: PaymentMethod?) {
            total = safeAdd(total, deltaKurus)
            when (method) {
                PaymentMethod.CASH -> cash = safeAdd(cash, deltaKurus)
                PaymentMethod.CARD -> card = safeAdd(card, deltaKurus)
                PaymentMethod.BANK_TRANSFER -> bankTransfer = safeAdd(bankTransfer, deltaKurus)
                PaymentMethod.OTHER -> other = safeAdd(other, deltaKurus)
                null -> unspecified = safeAdd(unspecified, deltaKurus)
            }
        }

        fun toBreakdown(): CollectionBreakdown = CollectionBreakdown(
            totalKurus = total,
            cashKurus = cash,
            cardKurus = card,
            bankTransferKurus = bankTransfer,
            otherKurus = other,
            unspecifiedKurus = unspecified,
        )
    }

    private fun safeAdd(a: Long, b: Long): Long {
        val result = a + b
        if (((a xor result) and (b xor result)) < 0L) {
            throw ArithmeticException("Özet kuruş toplamı sınırını aştı.")
        }
        return result
    }
}
