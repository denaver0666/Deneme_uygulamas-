package com.yunusemredogan.veresiye.domain.csv

import com.yunusemredogan.veresiye.domain.logic.CustomerListRules
import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import com.yunusemredogan.veresiye.domain.logic.RefundEntryRules
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod

/**
 * Türkçe Excel uyumlu (UTF-8 BOM, ';' ayraçlı, virgüllü ondalık, CRLF) CSV dışa aktarıcı.
 * - Metin alanları formül enjeksiyonuna karşı etkisizleştirilir.
 * - Sayı sütunları (bakiye, tutar, kayıt no) doğrudan sayı olarak bırakılır.
 * - Vergi no / TC kimlik no düz metin olarak dışa aktarılır.
 */
object CsvExporter {

    private const val SEP = ";"

    fun exportCustomersCsv(
        customersWithBalance: List<CustomerWithBalance>,
        groupNamesById: Map<Long, String> = emptyMap(),
    ): ByteArray {
        val active = CustomerListRules.sortCustomers(
            customersWithBalance.filter { !it.customer.isArchived },
        )
        val archived = CustomerListRules.sortCustomers(
            customersWithBalance.filter { it.customer.isArchived },
        )
        val ordered = active + archived

        val sb = StringBuilder()
        sb.append("Ad Soyad;Telefon;Bakiye (TL);Durum;Hesap Türü;Firma Unvanı;Vergi Dairesi;Vergi No;Grup")
        sb.append(CsvCodec.CRLF)

        for (item in ordered) {
            val customer = item.customer
            val accountTypeLabel = when (customer.accountType) {
                AccountType.INDIVIDUAL -> "Şahıs"
                AccountType.COMPANY -> "Firma"
            }
            val groupName = customer.groupId?.let { groupNamesById[it] }
            sb.append(CsvCodec.formatTextCell(customer.name))
            sb.append(SEP)
            sb.append(CsvCodec.formatTextCell(customer.phone))
            sb.append(SEP)
            // Sayı sütunu: eksi tutarlar sayı olarak kalır
            sb.append(CsvCodec.formatNumericCell(CsvCodec.formatKurusAsTurkishCsvDecimal(item.balanceKurus)))
            sb.append(SEP)
            sb.append(CsvCodec.formatTextCell(if (customer.isArchived) "Arşivli" else "Aktif"))
            sb.append(SEP)
            sb.append(CsvCodec.formatTextCell(accountTypeLabel))
            sb.append(SEP)
            sb.append(CsvCodec.formatTextCell(customer.companyTitle))
            sb.append(SEP)
            sb.append(CsvCodec.formatTextCell(customer.taxOffice))
            sb.append(SEP)
            sb.append(CsvCodec.formatTextCell(customer.taxNumber))
            sb.append(SEP)
            sb.append(CsvCodec.formatTextCell(groupName))
            sb.append(CsvCodec.CRLF)
        }
        return CsvCodec.encodeUtf8WithBom(sb.toString())
    }

    fun exportLedgerEntriesCsv(
        customers: List<Customer>,
        entries: List<LedgerEntry>,
    ): ByteArray {
        val customersById = customers.associateBy { it.id }
        val orderedEntries = entries.sortedWith(
            compareBy<LedgerEntry> { it.entryDateMillis }
                .thenBy { it.createdAtMillis }
                .thenBy { it.id },
        )

        val sb = StringBuilder()
        sb.append("Kayıt No;Müşteri Adı;Müşteri Durumu;İşlem Türü;Tutar (TL);İşlem Tarihi;Vade Tarihi;Açıklama;İptal Edilen Kayıt No;Ödeme Türü")
        sb.append(CsvCodec.CRLF)

        for (entry in orderedEntries) {
            val customer = customersById[entry.customerId]
            val customerName = customer?.name ?: "#${entry.customerId}"
            val customerStatus = when {
                customer == null -> ""
                customer.isArchived -> "Arşivli"
                else -> "Aktif"
            }
            val typeLabel = when {
                RefundEntryRules.isRefundEntry(entry.entryType, entry.note) -> "Para İadesi"
                entry.entryType == LedgerEntryType.DEBT -> "Borç"
                entry.entryType == LedgerEntryType.PAYMENT -> "Tahsilat"
                else -> "İptal Kaydı"
            }
            val entryDateText = LedgerDateUtil.formatUtcDateTurkish(entry.entryDateMillis)
            val dueDateText = entry.dueDateMillis?.let { LedgerDateUtil.formatUtcDateTurkish(it) }.orEmpty()
            val reversesText = entry.reversesEntryId?.toString().orEmpty()
            val paymentMethodLabel = formatPaymentMethodLabel(entry.paymentMethod)

            sb.append(CsvCodec.formatNumericCell(entry.id.toString()))
            sb.append(SEP)
            sb.append(CsvCodec.formatTextCell(customerName))
            sb.append(SEP)
            sb.append(CsvCodec.formatTextCell(customerStatus))
            sb.append(SEP)
            sb.append(CsvCodec.formatTextCell(typeLabel))
            sb.append(SEP)
            // Sayı sütunu: eksi tutarlar (tahsilat / negatif iptal) sayı olarak kalır
            sb.append(CsvCodec.formatNumericCell(CsvCodec.formatKurusAsTurkishCsvDecimal(entry.signedAmountKurus)))
            sb.append(SEP)
            sb.append(CsvCodec.formatTextCell(entryDateText))
            sb.append(SEP)
            sb.append(CsvCodec.formatTextCell(dueDateText))
            sb.append(SEP)
            sb.append(CsvCodec.formatTextCell(entry.note))
            sb.append(SEP)
            sb.append(CsvCodec.formatNumericCell(reversesText))
            sb.append(SEP)
            sb.append(CsvCodec.formatTextCell(paymentMethodLabel))
            sb.append(CsvCodec.CRLF)
        }
        return CsvCodec.encodeUtf8WithBom(sb.toString())
    }

    /**
     * Kullanıcının Türkçe Excel'de açıp kolayca doldurabileceği boş müşteri ve devir şablonu.
     */
    fun exportImportTemplateCsv(): ByteArray {
        return CsvCodec.encodeUtf8WithBom("Ad Soyad;Telefon;Bakiye (TL)${CsvCodec.CRLF}")
    }

    private fun formatPaymentMethodLabel(method: PaymentMethod?): String = when (method) {
        PaymentMethod.CASH -> "Nakit"
        PaymentMethod.CARD -> "Kart"
        PaymentMethod.BANK_TRANSFER -> "Havale/EFT"
        PaymentMethod.OTHER -> "Diğer"
        null -> ""
    }
}
