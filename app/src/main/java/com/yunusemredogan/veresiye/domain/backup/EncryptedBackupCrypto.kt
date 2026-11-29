package com.yunusemredogan.veresiye.domain.backup

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class ParsedBackupHeader(
    val formatVersion: Int,
    val iterations: Int,
    val salt: ByteArray,
    val nonce: ByteArray,
    val reserved: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ParsedBackupHeader) return false
        return formatVersion == other.formatVersion &&
            iterations == other.iterations &&
            salt.contentEquals(other.salt) &&
            nonce.contentEquals(other.nonce) &&
            reserved == other.reserved
    }

    override fun hashCode(): Int {
        var result = formatVersion
        result = 31 * result + iterations
        result = 31 * result + salt.contentHashCode()
        result = 31 * result + nonce.contentHashCode()
        result = 31 * result + reserved
        return result
    }
}

/**
 * Şifreli yedek dosya biçimi (Biçim Sürümü 1):
 * - Sabit 46 bayt başlık (tümü AES-256-GCM AAD olarak doğrulanır):
 *   [0..7]   Sihirli imza: "VRSYBKUP" (ASCII)
 *   [8..9]   Biçim sürümü: uint16 BE (1)
 *   [10..13] PBKDF2-HMAC-SHA256 tur sayısı: uint32 BE (sürüm 1 için TAM 600.000)
 *   [14..29] Rastgele salt: 16 bayt (her yedekte yeni)
 *   [30..41] Rastgele GCM nonce (IV): 12 bayt (her yedekte yeni)
 *   [42..45] Ayrılmış alan: 4 bayt (0)
 * - [46..son] AES-256-GCM şifreli UTF-8 JSON gövdesi + 16 bayt GCM doğrulama etiketi
 *
 * Üst boyut sınırı: 20 MB (20.971.520 bayt) — hem okuma hem yazma sırasında zorunlu tutulur.
 */
object EncryptedBackupCrypto {

    private val MAGIC_BYTES = "VRSYBKUP".toByteArray(StandardCharsets.US_ASCII)
    const val FORMAT_VERSION_1 = 1
    const val REQUIRED_ITERATIONS_V1 = 600_000
    const val MIN_PASSWORD_LENGTH = 8
    const val SALT_LENGTH_BYTES = 16
    const val NONCE_LENGTH_BYTES = 12
    const val HEADER_LENGTH_BYTES = 46
    const val GCM_TAG_LENGTH_BYTES = 16
    const val GCM_TAG_LENGTH_BITS = 128
    const val MIN_FILE_SIZE_BYTES = HEADER_LENGTH_BYTES + GCM_TAG_LENGTH_BYTES
    const val MAX_BACKUP_FILE_SIZE_BYTES = 20 * 1024 * 1024 // 20 MB

    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val STREAM_BUFFER_SIZE = 8 * 1024

    fun encryptBackup(
        payload: BackupPayload,
        passwordChars: CharArray,
        random: SecureRandom = SecureRandom(),
    ): BackupCryptoResult<ByteArray> {
        if (passwordChars.size < MIN_PASSWORD_LENGTH) {
            return BackupCryptoResult.Failure(BackupError.PasswordTooShort)
        }

        // Yazmadan önce yedeğin iç tutarlılığını doğrula
        when (val validated = BackupPayloadValidator.validate(payload)) {
            is BackupCryptoResult.Failure -> return validated
            is BackupCryptoResult.Success -> Unit
        }

        val jsonText = BackupJsonCodec.encode(payload)
        val plaintextBytes = jsonText.toByteArray(StandardCharsets.UTF_8)

        if (plaintextBytes.size.toLong() + HEADER_LENGTH_BYTES + GCM_TAG_LENGTH_BYTES > MAX_BACKUP_FILE_SIZE_BYTES) {
            plaintextBytes.fill(0)
            return BackupCryptoResult.Failure(BackupError.FileTooLarge)
        }

        val salt = ByteArray(SALT_LENGTH_BYTES).also { random.nextBytes(it) }
        val nonce = ByteArray(NONCE_LENGTH_BYTES).also { random.nextBytes(it) }
        val headerBytes = buildHeaderBytes(
            formatVersion = FORMAT_VERSION_1,
            iterations = REQUIRED_ITERATIONS_V1,
            salt = salt,
            nonce = nonce,
            reserved = 0,
        )

        var derivedKey: ByteArray? = null
        return try {
            derivedKey = Pbkdf2Sha256KeyDeriver.deriveKey(
                passwordChars = passwordChars,
                salt = salt,
                iterations = REQUIRED_ITERATIONS_V1,
                keyLengthBytes = 32,
            )
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(derivedKey, "AES"),
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, nonce),
            )
            cipher.updateAAD(headerBytes)
            val ciphertextWithTag = cipher.doFinal(plaintextBytes)

            val totalSize = headerBytes.size + ciphertextWithTag.size
            if (totalSize > MAX_BACKUP_FILE_SIZE_BYTES) {
                BackupCryptoResult.Failure(BackupError.FileTooLarge)
            } else {
                val output = ByteArray(totalSize)
                headerBytes.copyInto(output, destinationOffset = 0)
                ciphertextWithTag.copyInto(output, destinationOffset = headerBytes.size)
                BackupCryptoResult.Success(output)
            }
        } catch (_: Throwable) {
            BackupCryptoResult.Failure(BackupError.IoFailure)
        } finally {
            plaintextBytes.fill(0)
            derivedKey?.fill(0)
        }
    }

    /**
     * Anahtar türetmeden önce dosya boyutu, sihirli imza, sürüm numarası ve sürüm 1 için
     * tam 600.000 tur sayısını denetler.
     */
    fun parseAndValidateHeader(fileBytes: ByteArray): BackupCryptoResult<ParsedBackupHeader> {
        if (fileBytes.size > MAX_BACKUP_FILE_SIZE_BYTES) {
            return BackupCryptoResult.Failure(BackupError.FileTooLarge)
        }
        if (fileBytes.size < MIN_FILE_SIZE_BYTES) {
            return BackupCryptoResult.Failure(BackupError.TruncatedFile)
        }

        for (i in MAGIC_BYTES.indices) {
            if (fileBytes[i] != MAGIC_BYTES[i]) {
                return BackupCryptoResult.Failure(BackupError.InvalidMagic)
            }
        }

        val buffer = ByteBuffer.wrap(fileBytes, 8, HEADER_LENGTH_BYTES - 8).order(ByteOrder.BIG_ENDIAN)
        val version = buffer.short.toInt() and 0xFFFF
        val iterations = buffer.int
        val salt = ByteArray(SALT_LENGTH_BYTES).also { buffer.get(it) }
        val nonce = ByteArray(NONCE_LENGTH_BYTES).also { buffer.get(it) }
        val reserved = buffer.int

        if (version > FORMAT_VERSION_1) {
            return BackupCryptoResult.Failure(BackupError.UnsupportedFutureVersion(version))
        }
        if (version != FORMAT_VERSION_1) {
            return BackupCryptoResult.Failure(BackupError.InvalidHeader)
        }
        // Sürüm 1 için tur sayısı TAM 600.000 değilse anahtar türetmeden reddet!
        if (iterations != REQUIRED_ITERATIONS_V1) {
            return BackupCryptoResult.Failure(BackupError.InvalidIterations)
        }
        if (reserved != 0) {
            return BackupCryptoResult.Failure(BackupError.InvalidHeader)
        }

        return BackupCryptoResult.Success(
            ParsedBackupHeader(
                formatVersion = version,
                iterations = iterations,
                salt = salt,
                nonce = nonce,
                reserved = reserved,
            ),
        )
    }

    fun decryptAndValidateBackup(
        fileBytes: ByteArray,
        passwordChars: CharArray,
    ): BackupCryptoResult<ValidatedBackup> {
        val header = when (val headerResult = parseAndValidateHeader(fileBytes)) {
            is BackupCryptoResult.Failure -> return headerResult
            is BackupCryptoResult.Success -> headerResult.value
        }

        if (passwordChars.isEmpty()) {
            return BackupCryptoResult.Failure(BackupError.InvalidPasswordOrCorrupted)
        }

        val headerBytes = fileBytes.copyOfRange(0, HEADER_LENGTH_BYTES)
        var derivedKey: ByteArray? = null
        var plaintextBytes: ByteArray? = null

        return try {
            derivedKey = Pbkdf2Sha256KeyDeriver.deriveKey(
                passwordChars = passwordChars,
                salt = header.salt,
                iterations = header.iterations,
                keyLengthBytes = 32,
            )
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(derivedKey, "AES"),
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, header.nonce),
            )
            cipher.updateAAD(headerBytes)
            plaintextBytes = cipher.doFinal(
                fileBytes,
                HEADER_LENGTH_BYTES,
                fileBytes.size - HEADER_LENGTH_BYTES,
            )

            val jsonText = String(plaintextBytes, StandardCharsets.UTF_8)
            val decoded = when (val decodeResult = BackupJsonCodec.decode(jsonText)) {
                is BackupCryptoResult.Failure -> return decodeResult
                is BackupCryptoResult.Success -> decodeResult.value
            }
            BackupPayloadValidator.validate(decoded)
        } catch (_: AEADBadTagException) {
            BackupCryptoResult.Failure(BackupError.InvalidPasswordOrCorrupted)
        } catch (_: Throwable) {
            BackupCryptoResult.Failure(BackupError.InvalidPasswordOrCorrupted)
        } finally {
            derivedKey?.fill(0)
            plaintextBytes?.fill(0)
        }
    }

    /**
     * Akışlı (parçalı) güvenli okuma: dosya 20 MB sınırını aşarsa tamamını belleğe
     * almadan okumayı durdurur ve FileTooLarge döndürür.
     */
    fun readBoundedStream(
        inputStream: InputStream,
        maxBytes: Int = MAX_BACKUP_FILE_SIZE_BYTES,
    ): BackupCryptoResult<ByteArray> {
        return try {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(STREAM_BUFFER_SIZE)
            var total = 0L
            while (true) {
                val read = inputStream.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes.toLong()) {
                    return BackupCryptoResult.Failure(BackupError.FileTooLarge)
                }
                out.write(buffer, 0, read)
            }
            val bytes = out.toByteArray()
            if (bytes.size < MIN_FILE_SIZE_BYTES) {
                // Magic kontrolünü de dene: hiç geçerli değilse TruncatedFile veya InvalidMagic
                if (bytes.size >= MAGIC_BYTES.size) {
                    val hasMagic = MAGIC_BYTES.indices.all { bytes[it] == MAGIC_BYTES[it] }
                    if (!hasMagic) {
                        return BackupCryptoResult.Failure(BackupError.InvalidMagic)
                    }
                }
                return BackupCryptoResult.Failure(BackupError.TruncatedFile)
            }
            BackupCryptoResult.Success(bytes)
        } catch (_: Throwable) {
            BackupCryptoResult.Failure(BackupError.IoFailure)
        }
    }

    internal fun buildHeaderBytes(
        formatVersion: Int,
        iterations: Int,
        salt: ByteArray,
        nonce: ByteArray,
        reserved: Int,
    ): ByteArray {
        val header = ByteArray(HEADER_LENGTH_BYTES)
        MAGIC_BYTES.copyInto(header, destinationOffset = 0)
        val buffer = ByteBuffer.wrap(header, 8, HEADER_LENGTH_BYTES - 8).order(ByteOrder.BIG_ENDIAN)
        buffer.putShort(formatVersion.toShort())
        buffer.putInt(iterations)
        buffer.put(salt)
        buffer.put(nonce)
        buffer.putInt(reserved)
        return header
    }
}
