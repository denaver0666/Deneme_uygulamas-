package com.yunusemredogan.veresiye.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.yunusemredogan.veresiye.domain.backup.BackupCryptoResult
import com.yunusemredogan.veresiye.domain.backup.BackupError
import com.yunusemredogan.veresiye.domain.backup.BackupPayload
import com.yunusemredogan.veresiye.domain.backup.BackupSummary
import com.yunusemredogan.veresiye.domain.backup.EncryptedBackupCrypto
import com.yunusemredogan.veresiye.domain.backup.ValidatedBackup
import com.yunusemredogan.veresiye.domain.logic.runCatchingSafe
import java.io.FileOutputStream

/**
 * Android Depolama Erişim Çerçevesi (SAF) üzerinden depolama izni gerektirmeden
 * şifreli yedek dosyası yazar, yazdıktan sonra geri okuyup çözer/doğrular ve
 * iptal/hata durumunda yarım kalan dosyayı güvenli biçimde temizler.
 */
interface BackupFileGateway {
    fun writeAndVerifyEncryptedBackup(
        uriString: String,
        payload: BackupPayload,
        passwordChars: CharArray,
    ): BackupCryptoResult<BackupSummary>

    fun readAndValidateBackup(
        uriString: String,
        passwordChars: CharArray,
    ): BackupCryptoResult<ValidatedBackup>

    fun deleteDocumentSafe(uriString: String): Boolean
}

class BackupFileManager(
    private val context: Context,
) : BackupFileGateway {

    override fun writeAndVerifyEncryptedBackup(
        uriString: String,
        payload: BackupPayload,
        passwordChars: CharArray,
    ): BackupCryptoResult<BackupSummary> {
        val uri = parseUriOrNull(uriString)
            ?: return BackupCryptoResult.Failure(BackupError.IoFailure)

        val encryptedBytes = when (
            val encryptResult = EncryptedBackupCrypto.encryptBackup(
                payload = payload,
                passwordChars = passwordChars,
            )
        ) {
            is BackupCryptoResult.Failure -> return encryptResult
            is BackupCryptoResult.Success -> encryptResult.value
        }

        val writeOk = runCatchingSafe {
            // "wt" bazı sağlayıcılarda desteklenmeyebilir; önce "wt", olmazsa "w" ile dene.
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: context.contentResolver.openOutputStream(uri, "w")
                ?: return BackupCryptoResult.Failure(BackupError.IoFailure)
            stream.use { out ->
                out.write(encryptedBytes)
                out.flush()
                if (out is FileOutputStream) {
                    runCatchingSafe { out.fd.sync() }
                }
            }
        }
        if (writeOk.isFailure) {
            encryptedBytes.fill(0)
            return BackupCryptoResult.Failure(BackupError.IoFailure)
        }

        // Dosya yazıldıktan sonra geri okunur, şifresi çözülür ve tüm kayıtlarla birebir karşılaştırılır.
        val readBackBytes = when (val readResult = readBoundedBackupBytes(uri)) {
            is BackupCryptoResult.Failure -> {
                encryptedBytes.fill(0)
                return BackupCryptoResult.Failure(BackupError.ReadBackMismatch)
            }
            is BackupCryptoResult.Success -> readResult.value
        }

        val exactByteMatch = readBackBytes.contentEquals(encryptedBytes)
        encryptedBytes.fill(0)
        if (!exactByteMatch) {
            readBackBytes.fill(0)
            return BackupCryptoResult.Failure(BackupError.ReadBackMismatch)
        }

        val decrypted = try {
            EncryptedBackupCrypto.decryptAndValidateBackup(
                fileBytes = readBackBytes,
                passwordChars = passwordChars,
            )
        } finally {
            readBackBytes.fill(0)
        }

        return when (decrypted) {
            is BackupCryptoResult.Failure -> BackupCryptoResult.Failure(BackupError.ReadBackMismatch)
            is BackupCryptoResult.Success -> {
                if (decrypted.value.payload != payload) {
                    BackupCryptoResult.Failure(BackupError.ReadBackMismatch)
                } else {
                    BackupCryptoResult.Success(decrypted.value.summary)
                }
            }
        }
    }

    override fun readAndValidateBackup(
        uriString: String,
        passwordChars: CharArray,
    ): BackupCryptoResult<ValidatedBackup> {
        val uri = parseUriOrNull(uriString)
            ?: return BackupCryptoResult.Failure(BackupError.IoFailure)

        val fileBytes = when (val readResult = readBoundedBackupBytes(uri)) {
            is BackupCryptoResult.Failure -> return readResult
            is BackupCryptoResult.Success -> readResult.value
        }

        return try {
            EncryptedBackupCrypto.decryptAndValidateBackup(
                fileBytes = fileBytes,
                passwordChars = passwordChars,
            )
        } finally {
            fileBytes.fill(0)
        }
    }

    override fun deleteDocumentSafe(uriString: String): Boolean {
        val uri = parseUriOrNull(uriString) ?: return false
        return runCatchingSafe {
            DocumentsContract.deleteDocument(context.contentResolver, uri)
        }.getOrDefault(false)
    }

    private fun readBoundedBackupBytes(uri: Uri): BackupCryptoResult<ByteArray> {
        // Önce sağlayıcıdan dosya boyutunu sorgula; 20 MB üstünü belleğe hiç almadan reddet.
        val declaredSize = queryDeclaredFileSizeOrNull(uri)
        if (declaredSize != null && declaredSize > EncryptedBackupCrypto.MAX_BACKUP_FILE_SIZE_BYTES.toLong()) {
            return BackupCryptoResult.Failure(BackupError.FileTooLarge)
        }

        return try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return BackupCryptoResult.Failure(BackupError.IoFailure)
            stream.use { input ->
                EncryptedBackupCrypto.readBoundedStream(
                    inputStream = input,
                    maxBytes = EncryptedBackupCrypto.MAX_BACKUP_FILE_SIZE_BYTES,
                )
            }
        } catch (_: Throwable) {
            BackupCryptoResult.Failure(BackupError.IoFailure)
        }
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
