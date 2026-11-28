package com.yunusemredogan.veresiye.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.yunusemredogan.veresiye.domain.model.DatabaseErrorCode
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface KeyCipher {
    @Throws(GeneralSecurityException::class)
    fun encrypt(plaintext: ByteArray): ByteArray

    @Throws(GeneralSecurityException::class)
    fun decrypt(wrappedBytes: ByteArray): ByteArray
}

sealed interface DatabaseKeyResult {
    data class Success(val keyBytes: ByteArray) : DatabaseKeyResult {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Success) return false
            return keyBytes.contentEquals(other.keyBytes)
        }

        override fun hashCode(): Int = keyBytes.contentHashCode()
    }

    data class Failure(val errorCode: DatabaseErrorCode) : DatabaseKeyResult
}

/**
 * Android Keystore içinde tutulan AES-256-GCM anahtarıyla rastgele veritabanı anahtarını sarar.
 * Hata durumunda mevcut anahtarı asla silmez veya üzerine yazmaz.
 */
class AndroidKeystoreAesGcmCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : KeyCipher {

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val secretKey = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext)

        val output = ByteArray(2 + iv.size + encrypted.size)
        output[0] = FORMAT_VERSION
        output[1] = iv.size.toByte()
        iv.copyInto(output, destinationOffset = 2)
        encrypted.copyInto(output, destinationOffset = 2 + iv.size)
        return output
    }

    override fun decrypt(wrappedBytes: ByteArray): ByteArray {
        if (wrappedBytes.size < 3 || wrappedBytes[0] != FORMAT_VERSION) {
            throw GeneralSecurityException("Desteklenmeyen sarılı anahtar biçimi.")
        }
        val ivLength = wrappedBytes[1].toInt() and 0xFF
        if (ivLength < 12 || wrappedBytes.size <= 2 + ivLength) {
            throw GeneralSecurityException("Geçersiz IV uzunluğu.")
        }

        val secretKey = getExistingSecretKey()
            ?: throw GeneralSecurityException("Keystore anahtarı bulunamadı.")

        val iv = wrappedBytes.copyOfRange(2, 2 + ivLength)
        val ciphertext = wrappedBytes.copyOfRange(2 + ivLength, wrappedBytes.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun getExistingSecretKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return keyStore.getKey(keyAlias, null) as? SecretKey
    }

    private fun getOrCreateSecretKey(): SecretKey {
        getExistingSecretKey()?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE,
        )
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        const val DEFAULT_KEY_ALIAS = "veresiye_defteri_db_wrapping_key_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val FORMAT_VERSION: Byte = 1
    }
}

/**
 * Veritabanı anahtarının güvenli yaşam döngüsünü yönetir:
 * 1. Veritabanı dosyası (veya -wal/-shm/-journal) varken anahtar dosyası yoksa ASLA yeni anahtar üretmez.
 * 2. İlk kurulumda anahtar önce .tmp dosyasına yazılıp diske sync edilir, sonra atomik taşınır.
 * 3. Anahtar yazıldıktan hemen sonra veritabanı oluşmadan kurulum kesilirse aynı geçerli anahtarla devam edilir.
 * 4. Anahtar bozuksa veya çözülemiyorsa hiçbir dosya silinmez; hata kodu döndürülür.
 */
class DatabaseKeyManager(
    private val keyDirectory: File,
    private val databaseFilesExist: () -> Boolean,
    private val cipher: KeyCipher,
    private val randomBytesProvider: (Int) -> ByteArray = { size ->
        ByteArray(size).also { SecureRandom().nextBytes(it) }
    },
    private val keyFileName: String = DEFAULT_KEY_FILE_NAME,
) {
    private val lock = Any()
    private val keyFile: File get() = File(keyDirectory, keyFileName)
    private val tempKeyFile: File get() = File(keyDirectory, "$keyFileName.tmp")

    fun getOrCreateDatabaseKey(): DatabaseKeyResult = synchronized(lock) {
        if (keyFile.exists()) {
            return readExistingKey()
        }

        // Kritik kural: Veritabanı dosyası varken anahtar yoksa yeni anahtar üretme, hata göster!
        if (databaseFilesExist()) {
            return DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_KEY_MISSING)
        }

        // Temiz ilk kurulum (veritabanı da asıl anahtar dosyası da yok).
        // Önceki yarıda kalmış bir geçici dosya varsa yalnızca .tmp dosyasını temizle.
        if (tempKeyFile.exists()) {
            tempKeyFile.delete()
        }

        return createAndPersistNewKey()
    }

    private fun readExistingKey(): DatabaseKeyResult {
        val wrappedBytes = try {
            keyFile.readBytes()
        } catch (_: IOException) {
            return DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_KEY_CORRUPT)
        }

        if (wrappedBytes.isEmpty()) {
            return DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_KEY_CORRUPT)
        }

        val rawKey = try {
            cipher.decrypt(wrappedBytes)
        } catch (_: GeneralSecurityException) {
            return DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_KEY_DECRYPT)
        } catch (_: RuntimeException) {
            return DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_KEYSTORE_UNAVAILABLE)
        }

        if (rawKey.size != KEY_SIZE_BYTES) {
            rawKey.fill(0)
            return DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_KEY_CORRUPT)
        }

        // Asıl anahtar dosyası geçerliyse eski bir yarım .tmp artığını sessizce temizleyebiliriz.
        if (tempKeyFile.exists()) {
            tempKeyFile.delete()
        }

        return DatabaseKeyResult.Success(rawKey)
    }

    private fun createAndPersistNewKey(): DatabaseKeyResult {
        val rawKey = randomBytesProvider(KEY_SIZE_BYTES)
        if (rawKey.size != KEY_SIZE_BYTES) {
            rawKey.fill(0)
            return DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_KEY_CORRUPT)
        }

        val wrappedBytes = try {
            cipher.encrypt(rawKey)
        } catch (_: GeneralSecurityException) {
            rawKey.fill(0)
            return DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_KEYSTORE_UNAVAILABLE)
        } catch (_: RuntimeException) {
            rawKey.fill(0)
            return DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_KEYSTORE_UNAVAILABLE)
        }

        try {
            if (!keyDirectory.exists() && !keyDirectory.mkdirs()) {
                rawKey.fill(0)
                return DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_KEYSTORE_UNAVAILABLE)
            }

            FileOutputStream(tempKeyFile).use { fos ->
                fos.write(wrappedBytes)
                fos.flush()
                fos.fd.sync()
            }

            if (!tempKeyFile.renameTo(keyFile)) {
                tempKeyFile.delete()
                rawKey.fill(0)
                return DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_KEYSTORE_UNAVAILABLE)
            }
        } catch (_: IOException) {
            tempKeyFile.delete()
            rawKey.fill(0)
            return DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_KEYSTORE_UNAVAILABLE)
        }

        return DatabaseKeyResult.Success(rawKey)
    }

    companion object {
        const val KEY_SIZE_BYTES = 32
        const val DEFAULT_KEY_FILE_NAME = "veresiye_db_key_v1.enc"
    }
}
