package com.yunusemredogan.veresiye.domain.logic

import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import kotlin.math.abs

enum class ReversalEligibility {
    ELIGIBLE,
    CANNOT_REVERSE_REVERSAL,
    ALREADY_REVERSED,
}

object BalanceCalculator {

    /**
     * Müşteri bakiyesi daima tüm hesap hareketlerinin kuruş toplamından hesaplanır.
     * Pozitif: müşterinin borcu (esnafın alacağı).
     * Sıfır: hesap denk.
     * Negatif: müşterinin fazla ödemesi / alacağı.
     */
    fun calculateCustomerBalanceKurus(entries: List<LedgerEntry>): Long {
        var total = 0L
        for (entry in entries) {
            total = safeAdd(total, entry.signedAmountKurus)
        }
        return total
    }

    /**
     * Toplam alacak yalnızca aktif (arşivlenmemiş) müşterilerin pozitif borç bakiyelerinin toplamıdır.
     */
    fun calculateTotalReceivableKurus(customers: List<CustomerWithBalance>): Long {
        var total = 0L
        for (item in customers) {
            if (!item.customer.isArchived && item.balanceKurus > 0L) {
                total = safeAdd(total, item.balanceKurus)
            }
        }
        return total
    }

    fun normalizeCustomerName(rawName: String): String? {
        val trimmed = rawName.trim()
        return trimmed.ifEmpty { null }
    }

    fun normalizePhone(rawPhone: String?): String? {
        val trimmed = rawPhone?.trim()
        return if (trimmed.isNullOrEmpty()) null else trimmed
    }

    fun normalizeNote(rawNote: String?): String? {
        val trimmed = rawNote?.trim()
        return if (trimmed.isNullOrEmpty()) null else trimmed
    }

    fun isPositiveAmountKurus(amountKurus: Long): Boolean = amountKurus > 0L

    /**
     * Bakiyesi sıfır olmayan müşteri arşivlenemez; böylece alacak toplamdan sessizce kaybolmaz.
     */
    fun canArchiveCustomer(balanceKurus: Long): Boolean = balanceKurus == 0L

    fun checkReversalEligibility(
        targetEntry: LedgerEntry,
        alreadyReversedEntryIds: Set<Long>,
    ): ReversalEligibility {
        if (targetEntry.entryType == LedgerEntryType.REVERSAL) {
            return ReversalEligibility.CANNOT_REVERSE_REVERSAL
        }
        if (alreadyReversedEntryIds.contains(targetEntry.id)) {
            return ReversalEligibility.ALREADY_REVERSED
        }
        return ReversalEligibility.ELIGIBLE
    }

    fun computeSignedAmountKurus(
        entryType: LedgerEntryType,
        positiveAmountKurus: Long,
    ): Long {
        require(positiveAmountKurus > 0L) { "Tutar sıfırdan büyük olmalıdır." }
        return when (entryType) {
            LedgerEntryType.DEBT -> positiveAmountKurus
            LedgerEntryType.PAYMENT -> -positiveAmountKurus
            LedgerEntryType.REVERSAL ->
                throw IllegalArgumentException("İptal tutarı computeReversalAmountKurus ile hesaplanmalıdır.")
        }
    }

    fun computeReversalAmountKurus(originalSignedAmountKurus: Long): Long {
        require(originalSignedAmountKurus != 0L) { "Sıfır tutarlı kayıt iptal edilemez." }
        require(originalSignedAmountKurus != Long.MIN_VALUE) { "Geçersiz tutar sınırı." }
        return -originalSignedAmountKurus
    }

    /**
     * Ondalıklı sayı (Double/Float) kullanmadan kuruş değerini Türkçe TL biçimine çevirir.
     * Örnek: 12550L -> "125,50 ₺", -500L -> "-5,00 ₺"
     */
    fun formatKurusAsTurkishLira(kurus: Long): String {
        val isNegative = kurus < 0L
        val absKurus = if (kurus == Long.MIN_VALUE) Long.MAX_VALUE else abs(kurus)
        val liraPart = absKurus / 100L
        val kurusPart = absKurus % 100L

        val liraFormatted = formatThousandsTurkish(liraPart)
        val kurusFormatted = kurusPart.toString().padStart(2, '0')
        val prefix = if (isNegative) "-" else ""
        return "$prefix$liraFormatted,$kurusFormatted ₺"
    }

    private fun formatThousandsTurkish(value: Long): String {
        val digits = value.toString()
        if (digits.length <= 3) return digits
        val sb = StringBuilder(digits.length + digits.length / 3)
        val firstGroupLen = digits.length % 3
        var index = 0
        if (firstGroupLen > 0) {
            sb.append(digits, 0, firstGroupLen)
            index = firstGroupLen
        }
        while (index < digits.length) {
            if (sb.isNotEmpty()) sb.append('.')
            sb.append(digits, index, index + 3)
            index += 3
        }
        return sb.toString()
    }

    private fun safeAdd(a: Long, b: Long): Long {
        val result = a + b
        if (((a xor result) and (b xor result)) < 0L) {
            throw ArithmeticException("Kuruş toplamı sınırını aştı.")
        }
        return result
    }
}
