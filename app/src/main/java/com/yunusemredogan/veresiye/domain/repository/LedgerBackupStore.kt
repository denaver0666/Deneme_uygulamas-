package com.yunusemredogan.veresiye.domain.repository

import com.yunusemredogan.veresiye.domain.backup.BackupPayload

data class LedgerRecordCounts(
    val customerCount: Int,
    val entryCount: Int,
) {
    val hasAnyRecords: Boolean
        get() = customerCount > 0 || entryCount > 0
}

/**
 * Yalnızca şifreli mantıksal yedekleme ve atomik geri yükleme akışının kullandığı depo arayüzü.
 * Normal defter akışı (LedgerRepository) silme işlemlerine erişemez.
 */
interface LedgerBackupStore {
    suspend fun exportBackupSnapshot(
        exportedAtMillis: Long,
        appVersionName: String,
    ): BackupPayload

    suspend fun getCurrentRecordCounts(): LedgerRecordCounts

    suspend fun replaceAllDataFromBackup(payload: BackupPayload)
}
