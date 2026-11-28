package com.yunusemredogan.veresiye.domain.logic

import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import kotlinx.coroutines.CancellationException
import java.text.Collator
import java.util.Locale

/**
 * Müşteri listesi sıralama ve aynı isim kontrolü kuralları.
 * Türkçe alfabetik sıralama ve büyük/küçük harf duyarsız eşleştirme (İ/i, I/ı, Ş/ş) uygular.
 */
object CustomerListRules {

    private val turkishLocale = Locale("tr", "TR")
    private val whitespaceRegex = Regex("\\s+")

    /**
     * Borçlu müşteriler (bakiye > 0) en yüksek borçtan başlayarak en üstte yer alır.
     * Borcu eşit olanlar ile borçlu olmayan diğer müşteriler (bakiye <= 0)
     * Türkçe alfabetik isme göre sıralanır.
     */
    fun sortCustomers(customers: List<CustomerWithBalance>): List<CustomerWithBalance> {
        val collator = Collator.getInstance(turkishLocale).apply {
            strength = Collator.SECONDARY
        }
        return customers.sortedWith { a, b ->
            val aHasDebt = a.balanceKurus > 0L
            val bHasDebt = b.balanceKurus > 0L

            when {
                aHasDebt && !bHasDebt -> -1
                !aHasDebt && bHasDebt -> 1
                aHasDebt && bHasDebt -> {
                    val debtDesc = b.balanceKurus.compareTo(a.balanceKurus)
                    if (debtDesc != 0) {
                        debtDesc
                    } else {
                        compareNamesTurkish(collator, a.customer, b.customer)
                    }
                }
                else -> compareNamesTurkish(collator, a.customer, b.customer)
            }
        }
    }

    private fun compareNamesTurkish(
        collator: Collator,
        first: Customer,
        second: Customer,
    ): Int {
        val byName = collator.compare(first.name.trim(), second.name.trim())
        if (byName != 0) return byName
        return first.id.compareTo(second.id)
    }

    fun normalizeNameForDuplicateCheck(rawName: String): String {
        return rawName
            .trim()
            .replace(whitespaceRegex, " ")
            .lowercase(turkishLocale)
    }

    /**
     * Arşivli müşteriler dahil tüm listede Türkçe büyük/küçük harf duyarsız aynı isimdeki
     * müşterileri bulur. Düzenleme sırasında müşterinin kendi kimliği dışarıda tutulur.
     */
    fun findDuplicateNameMatches(
        allCustomers: List<Customer>,
        candidateName: String,
        excludeCustomerId: Long? = null,
    ): List<Customer> {
        val normalizedCandidate = normalizeNameForDuplicateCheck(candidateName)
        if (normalizedCandidate.isEmpty()) return emptyList()

        return allCustomers.filter { customer ->
            customer.id != excludeCustomerId &&
                normalizeNameForDuplicateCheck(customer.name) == normalizedCandidate
        }
    }
}

/**
 * Veritabanı şemasını değiştirmeden para iadesi kayıtlarını mevcut DEBT türü ve
 * "Para iadesi" notuyla yöneten kurallar.
 */
object RefundEntryRules {

    const val REFUND_NOTE_PREFIX = "Para iadesi"

    fun buildRefundNote(extraNote: String?): String {
        val cleaned = extraNote?.trim().orEmpty()
        return if (cleaned.isEmpty()) {
            REFUND_NOTE_PREFIX
        } else {
            "$REFUND_NOTE_PREFIX - $cleaned"
        }
    }

    fun isRefundEntry(entryType: LedgerEntryType, note: String?): Boolean {
        if (entryType != LedgerEntryType.DEBT) return false
        val trimmed = note?.trim() ?: return false
        return trimmed == REFUND_NOTE_PREFIX || trimmed.startsWith("$REFUND_NOTE_PREFIX - ")
    }

    fun isRefundEntry(entry: LedgerEntry): Boolean = isRefundEntry(entry.entryType, entry.note)
}

/**
 * Coroutine iptalini bozmadan beklenmedik veritabanı/çalışma hatalarını güvenli yakalar.
 */
internal inline fun <T> runCatchingSafe(block: () -> T): Result<T> {
    return try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Result.failure(t)
    }
}
