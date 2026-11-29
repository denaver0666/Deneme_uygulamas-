package com.yunusemredogan.veresiye.domain.backup

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.NoSuchAlgorithmException
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.experimental.xor

/**
 * Standart RFC 2898 PBKDF2-HMAC-SHA256 anahtar türetme motoru.
 *
 * Android 7 (minSdk 24 / API 24-25) uyumluluğu:
 * Android'de SecretKeyFactory("PBKDF2WithHmacSHA256") yalnızca API 26+ (Android 8+) ile
 * eklenmiştir. API 24-25 cihazlarda (veya UTF-8 uyumluluğu doğrulanamayan herhangi bir
 * sağlayıcıda) tüm Android sürümlerinde yerleşik olan Mac("HmacSHA256") tabanlı
 * RFC 2898 PBKDF2-HMAC-SHA256 uygulamasına otomatik geçilir.
 * Her iki yol Türkçe UTF-8 karakterler dahil baytı baytına birebir aynı anahtarı üretir.
 */
object Pbkdf2Sha256KeyDeriver {

    private const val ALGORITHM_PLATFORM = "PBKDF2WithHmacSHA256"
    private const val ALGORITHM_HMAC = "HmacSHA256"
    private const val HMAC_SHA256_LENGTH_BYTES = 32

    @Volatile
    private var platformUtf8Compatible: Boolean? = null

    fun deriveKey(
        passwordChars: CharArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int = 32,
    ): ByteArray {
        require(iterations > 0) { "Tur sayısı pozitif olmalıdır." }
        require(keyLengthBytes > 0) { "Anahtar uzunluğu pozitif olmalıdır." }

        if (isPlatformUtf8Compatible()) {
            deriveKeyPlatformOrNull(passwordChars, salt, iterations, keyLengthBytes)?.let { return it }
        }
        return deriveKeyPureHmacSha256(passwordChars, salt, iterations, keyLengthBytes)
    }

    /**
     * API 26+ cihazlarda yerleşik SecretKeyFactory("PBKDF2WithHmacSHA256") kullanır;
     * API 24-25 cihazlarda NoSuchAlgorithmException yakalanıp null döner.
     */
    internal fun deriveKeyPlatformOrNull(
        passwordChars: CharArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int = 32,
    ): ByteArray? {
        val spec = PBEKeySpec(passwordChars, salt, iterations, keyLengthBytes * 8)
        return try {
            val factory = SecretKeyFactory.getInstance(ALGORITHM_PLATFORM)
            factory.generateSecret(spec).encoded
        } catch (_: NoSuchAlgorithmException) {
            null
        } catch (_: Throwable) {
            null
        } finally {
            spec.clearPassword()
        }
    }

    /**
     * Android API 1+ üzerinde yerleşik Mac("HmacSHA256") kullanan saf RFC 2898 PBKDF2-HMAC-SHA256.
     * Şifre karakterlerini açıkça UTF-8 baytlarına çevirir ve işlem bitiminde sıfırlar.
     */
    internal fun deriveKeyPureHmacSha256(
        passwordChars: CharArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int = 32,
    ): ByteArray {
        val passwordBytes = charsToUtf8Bytes(passwordChars)
        val blockCount = (keyLengthBytes + HMAC_SHA256_LENGTH_BYTES - 1) / HMAC_SHA256_LENGTH_BYTES
        val derived = ByteArray(blockCount * HMAC_SHA256_LENGTH_BYTES)
        val saltPlusIndex = ByteArray(salt.size + 4)
        salt.copyInto(saltPlusIndex)

        val mac = Mac.getInstance(ALGORITHM_HMAC)
        val keySpec = SecretKeySpec(passwordBytes, ALGORITHM_HMAC)
        try {
            mac.init(keySpec)
            val uBlock = ByteArray(HMAC_SHA256_LENGTH_BYTES)
            val tBlock = ByteArray(HMAC_SHA256_LENGTH_BYTES)

            for (blockIndex in 1..blockCount) {
                saltPlusIndex[salt.size] = (blockIndex ushr 24).toByte()
                saltPlusIndex[salt.size + 1] = (blockIndex ushr 16).toByte()
                saltPlusIndex[salt.size + 2] = (blockIndex ushr 8).toByte()
                saltPlusIndex[salt.size + 3] = blockIndex.toByte()

                // U_1 = PRF(Password, Salt || INT_32_BE(i))
                mac.update(saltPlusIndex)
                mac.doFinal(uBlock, 0)
                uBlock.copyInto(tBlock)

                // U_2 .. U_c
                for (iter in 2..iterations) {
                    mac.update(uBlock)
                    mac.doFinal(uBlock, 0)
                    for (j in 0 until HMAC_SHA256_LENGTH_BYTES) {
                        tBlock[j] = tBlock[j] xor uBlock[j]
                    }
                }

                tBlock.copyInto(derived, destinationOffset = (blockIndex - 1) * HMAC_SHA256_LENGTH_BYTES)
            }
            uBlock.fill(0)
            tBlock.fill(0)

            return if (derived.size == keyLengthBytes) {
                derived
            } else {
                val truncated = derived.copyOf(keyLengthBytes)
                derived.fill(0)
                truncated
            }
        } finally {
            passwordBytes.fill(0)
            saltPlusIndex.fill(0)
        }
    }

    private fun isPlatformUtf8Compatible(): Boolean {
        platformUtf8Compatible?.let { return it }
        val probePassword = charArrayOf('Ş', 'ğ', 'İ', '1', 'a')
        val probeSalt = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val compatible = try {
            val platform = deriveKeyPlatformOrNull(probePassword, probeSalt, iterations = 1, keyLengthBytes = 32)
            if (platform == null) {
                false
            } else {
                val pure = deriveKeyPureHmacSha256(probePassword, probeSalt, iterations = 1, keyLengthBytes = 32)
                val matches = platform.contentEquals(pure)
                platform.fill(0)
                pure.fill(0)
                matches
            }
        } finally {
            probePassword.fill('\u0000')
        }
        platformUtf8Compatible = compatible
        return compatible
    }

    private fun charsToUtf8Bytes(chars: CharArray): ByteArray {
        val byteBuffer: ByteBuffer = StandardCharsets.UTF_8.encode(CharBuffer.wrap(chars))
        val out = ByteArray(byteBuffer.remaining())
        byteBuffer.get(out)
        if (byteBuffer.hasArray()) {
            byteBuffer.array().fill(0)
        }
        return out
    }
}
