package com.yunusemredogan.veresiye.domain.summary

import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance

/**
 * Dönemsel (bugün veya bu ay) net tahsilat toplamı ve ödeme türü dağılımı.
 * Tüm tutarlar yalnızca tam sayı kuruş (Long) olarak tutulur.
 */
data class CollectionBreakdown(
    val totalKurus: Long = 0L,
    val cashKurus: Long = 0L,
    val cardKurus: Long = 0L,
    val bankTransferKurus: Long = 0L,
    val otherKurus: Long = 0L,
    val unspecifiedKurus: Long = 0L,
) {
    val hasAnyNonZero: Boolean
        get() = totalKurus != 0L ||
            cashKurus != 0L ||
            cardKurus != 0L ||
            bankTransferKurus != 0L ||
            otherKurus != 0L ||
            unspecifiedKurus != 0L
}

/**
 * Vadesi geçmiş (dueDate < today, en az 1 gün gecikmiş) borcu bulunan aktif müşteri özeti.
 */
data class OverdueCustomerItem(
    val customer: Customer,
    val overdueAmountKurus: Long,
    val maxDaysOverdue: Int,
    val overdueDebtCount: Int,
    val oldestOverdueDueDateMillis: Long,
)

/**
 * Özet sekmesinde gösterilen tüm anlık metrikler.
 * Arşivlenmiş müşteriler ve onların hareketleri hiçbir metriğe dahil edilmez.
 */
data class LedgerSummarySnapshot(
    val hasAnyActiveCustomers: Boolean = false,
    val hasAnyActiveEntries: Boolean = false,
    val activeCustomerCount: Int = 0,
    val totalReceivableKurus: Long = 0L,
    val activeDebtorCount: Int = 0,
    val overdueTotalKurus: Long = 0L,
    val overdueCustomerCount: Int = 0,
    val overdueCustomers: List<OverdueCustomerItem> = emptyList(),
    val todayCollections: CollectionBreakdown = CollectionBreakdown(),
    val thisMonthCollections: CollectionBreakdown = CollectionBreakdown(),
    val topDebtors: List<CustomerWithBalance> = emptyList(),
    val todayUtcMidnightMillis: Long = 0L,
)
