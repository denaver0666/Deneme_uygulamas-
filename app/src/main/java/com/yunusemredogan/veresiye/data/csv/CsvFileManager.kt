package com.yunusemredogan.veresiye.data.csv

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.yunusemredogan.veresiye.data.backup.BackupDestinationCheckResult
import com.yunusemredogan.veresiye.domain.csv.CsvCodec
import com.yunusemredogan.veresiye.domain.csv.CsvResult
import com.yunusemredogan.veresiye.domain.csv.CsvTransferError
import com.yunusemredogan.veresiye.domain.logic.runCatchingSafe
import java.io.FileOutputStream

/**
 * Android Depolama Erişim Çerçevesi (SAF) üzerinden depolama izni gerektirmeden
 * CSV dışa aktarma ve içe aktarma dosya işlemlerini yönetir.
 * - Dolu veya boşluğu doğrulanamayan hedef dosyalara ASLA yazmaz ve bunları ASLA silmez.
 * - 5 MB sınırını aşan dosyaları belleğe almadan reddeder.
 */
interface CsvFileGateway {
    fun checkDestinationIsEmpty(uriString: String): BackupDestinationCheckResult

    fun writeCsvBytes(
        uriString: String,
        bytes: ByteArray,
    ): CsvResult<Unit>

    fun readBoundedCsvBytes(uriString: String): CsvResult<ByteArray>

    fun deleteDocumentSafe(uriString: String): Boolean
}

class CsvFileManager(
    private val context: Context,
) : CsvFileGateway {

    override fun checkDestinationIsEmpty(uriString: String): BackupDestinationCheckResult {
        val uri = parseUriOrNull(uriString) ?: return BackupDestinationCheckResult.Unverifiable

        val declaredSize = queryDeclaredFileSizeOrNull(uri)
        if (declaredSize != null && declaredSize > 0L) {
            return BackupDestinationCheckResult.NonEmptyExistingFile
        }

        return try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return BackupDestinationCheckResult.Unverifiable
            stream.use { input ->
                val firstByte = input.read()
                if (firstByte == -1) {
                    BackupDestinationCheckResult.ConfirmedEmpty
                } else {
                    BackupDestinationCheckResult.NonEmptyExistingFile
                }
            }
        } catch (_: Throwable) {
            BackupDestinationCheckResult.Unverifiable
        }
    }

    override fun writeCsvBytes(
        uriString: String,
        bytes: ByteArray,
    ): CsvResult<Unit> {
        // Yazmadan hemen önce de hedefin hâlâ boş olduğunu yeniden doğrula; dolu veya belirsiz dosyaya ASLA yazma.
        when (checkDestinationIsEmpty(uriString)) {
            BackupDestinationCheckResult.ConfirmedEmpty -> Unit
            BackupDestinationCheckResult.NonEmptyExistingFile -> {
                return CsvResult.Failure(CsvTransferError.ExistingFileNotEmpty)
            }
            BackupDestinationCheckResult.Unverifiable -> {
                return CsvResult.Failure(CsvTransferError.DestinationUnverifiable)
            }
        }

        val uri = parseUriOrNull(uriString)
            ?: return CsvResult.Failure(CsvTransferError.IoFailure)

        val writeOk = runCatchingSafe {
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: context.contentResolver.openOutputStream(uri, "w")
                ?: return CsvResult.Failure(CsvTransferError.IoFailure)
            stream.use { out ->
                out.write(bytes)
                out.flush()
                if (out is FileOutputStream) {
                    runCatchingSafe { out.fd.sync() }
                }
            }
        }
        return if (writeOk.isSuccess) {
            CsvResult.Success(Unit)
        } else {
            CsvResult.Failure(CsvTransferError.IoFailure)
        }
    }

    override fun readBoundedCsvBytes(uriString: String): CsvResult<ByteArray> {
        val uri = parseUriOrNull(uriString)
            ?: return CsvResult.Failure(CsvTransferError.IoFailure)

        val declaredSize = queryDeclaredFileSizeOrNull(uri)
        if (declaredSize != null && declaredSize > CsvCodec.MAX_CSV_FILE_SIZE_BYTES.toLong()) {
            return CsvResult.Failure(CsvTransferError.FileTooLarge)
        }

        return try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return CsvResult.Failure(CsvTransferError.IoFailure)
            stream.use { input ->
                CsvCodec.readBoundedCsvStream(
                    inputStream = input,
                    maxBytes = CsvCodec.MAX_CSV_FILE_SIZE_BYTES,
                )
            }
        } catch (_: Throwable) {
            CsvResult.Failure(CsvTransferError.IoFailure)
        }
    }

    override fun deleteDocumentSafe(uriString: String): Boolean {
        val uri = parseUriOrNull(uriString) ?: return false
        return runCatchingSafe {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        }.getOrDefault(false)
    }

    private fun queryDeclaredFileSizeOrNull(uri: Uri): Long? {
        return runCatchingSafe {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0 && cursor.moveToFirst() && !cursor.isNull(sizeIndex)) {
                    cursor.getLong(sizeIndex)
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    private fun parseUriOrNull(uriString: String): Uri? {
        if (uriString.isBlank()) return null
        return runCatchingSafe { Uri.parse(uriString) }.getOrNull()
    }
}
