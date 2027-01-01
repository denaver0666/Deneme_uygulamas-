package com.yunusemredogan.veresiye.domain.repository

import com.yunusemredogan.veresiye.domain.csv.CsvImportCandidate
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.LedgerEntry

data class CsvExportSnapshot(
    val customers: List<Customer>,
    val customersWithBalance: List<CustomerWithBalance>,
    val entries: List<LedgerEntry>,
    val groups: List<CustomerGroup> = emptyList(),
)

/**
 * CSV dışa aktarma (tüm aktif/arşivli müşteri ve hareket anlık görüntüsü)
 * ve yalnızca ekleme yapan atomik müşteri + devir bakiyesi içe aktarma arayüzü.
 * LedgerRepository'den ayrı tutulur; mevcut depoları ve testleri etkilemez.
 */
interface LedgerCsvStore {

    suspend fun readExportSnapshot(): CsvExportSnapshot

    suspend fun getAllCustomersForDuplicateCheck(): List<Customer>

    suspend fun getAllGroupsForCsv(): List<CustomerGroup>

    suspend fun getCurrentRecordCountsForCsv(): LedgerRecordCounts

    suspend fun importCsvCustomersAtomic(
        candidates: List<CsvImportCandidate>,
        entryDateUtcMidnightMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): Int
}
