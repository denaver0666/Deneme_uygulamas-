package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.data.security.DatabaseKeyManager
import com.yunusemredogan.veresiye.data.security.DatabaseKeyResult
import com.yunusemredogan.veresiye.data.security.KeyCipher
import com.yunusemredogan.veresiye.domain.model.DatabaseErrorCode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.GeneralSecurityException

class DatabaseKeyManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeXorCipher(
        private val mask: Byte = 0x5A,
        var failDecrypt: Boolean = false,
        var failEncrypt: Boolean = false,
    ) : KeyCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray {
            if (failEncrypt) throw GeneralSecurityException("Encrypt failed")
            return ByteArray(plaintext.size) { index ->
                (plaintext[index].toInt() xor mask.toInt()).toByte()
            }
        }

        override fun decrypt(wrappedBytes: ByteArray): ByteArray {
            if (failDecrypt) throw GeneralSecurityException("Decrypt failed")
            return ByteArray(wrappedBytes.size) { index ->
                (wrappedBytes[index].toInt() xor mask.toInt()).toByte()
            }
        }
    }

    @Test
    fun `clean first setup writes key atomically and returns same key on next open`() {
        val keyDir = tempFolder.newFolder("keys")
        val fixedKey = ByteArray(32) { (it + 1).toByte() }
        var dbExists = false

        val manager = DatabaseKeyManager(
            keyDirectory = keyDir,
            databaseFilesExist = { dbExists },
            cipher = FakeXorCipher(),
            randomBytesProvider = { fixedKey.copyOf() },
        )

        val first = manager.getOrCreateDatabaseKey()
        assertTrue(first is DatabaseKeyResult.Success)
        assertArrayEquals(fixedKey, (first as DatabaseKeyResult.Success).keyBytes)
        assertTrue(File(keyDir, DatabaseKeyManager.DEFAULT_KEY_FILE_NAME).exists())
        assertFalse(File(keyDir, "${DatabaseKeyManager.DEFAULT_KEY_FILE_NAME}.tmp").exists())

        // Veritabanı artık oluşturuldu; sonraki açılışta aynı anahtar dönmeli.
        dbExists = true
        val second = manager.getOrCreateDatabaseKey()
        assertTrue(second is DatabaseKeyResult.Success)
        assertArrayEquals(fixedKey, (second as DatabaseKeyResult.Success).keyBytes)
    }

    @Test
    fun `interrupted setup with leftover tmp file and no db recovers cleanly`() {
        val keyDir = tempFolder.newFolder("keys_tmp")
        val tmpFile = File(keyDir, "${DatabaseKeyManager.DEFAULT_KEY_FILE_NAME}.tmp")
        tmpFile.writeBytes(byteArrayOf(1, 2, 3))

        val fixedKey = ByteArray(32) { (it + 7).toByte() }
        val manager = DatabaseKeyManager(
            keyDirectory = keyDir,
            databaseFilesExist = { false },
            cipher = FakeXorCipher(),
            randomBytesProvider = { fixedKey.copyOf() },
        )

        val result = manager.getOrCreateDatabaseKey()
        assertTrue(result is DatabaseKeyResult.Success)
        assertArrayEquals(fixedKey, (result as DatabaseKeyResult.Success).keyBytes)
        assertFalse(tmpFile.exists())
        assertTrue(File(keyDir, DatabaseKeyManager.DEFAULT_KEY_FILE_NAME).exists())
    }

    @Test
    fun `interrupted setup after key written before db creation reuses existing key`() {
        val keyDir = tempFolder.newFolder("keys_partial")
        val firstKey = ByteArray(32) { (it + 11).toByte() }
        val secondGeneratedKey = ByteArray(32) { (it + 99).toByte() }
        var callCount = 0

        val manager = DatabaseKeyManager(
            keyDirectory = keyDir,
            databaseFilesExist = { false }, // DB oluşmadan kesildi
            cipher = FakeXorCipher(),
            randomBytesProvider = {
                callCount++
                if (callCount == 1) firstKey.copyOf() else secondGeneratedKey.copyOf()
            },
        )

        val first = manager.getOrCreateDatabaseKey()
        assertTrue(first is DatabaseKeyResult.Success)
        assertArrayEquals(firstKey, (first as DatabaseKeyResult.Success).keyBytes)

        // Uygulama DB dosyası henüz oluşmadan yeniden açıldığında yeni anahtar üretmemeli.
        val resumed = manager.getOrCreateDatabaseKey()
        assertTrue(resumed is DatabaseKeyResult.Success)
        assertArrayEquals(firstKey, (resumed as DatabaseKeyResult.Success).keyBytes)
        assertEquals(1, callCount)
    }

    @Test
    fun `existing db with missing key file returns ERR_KEY_MISSING and never generates new key`() {
        val keyDir = tempFolder.newFolder("keys_missing")
        var randomCalled = false

        val manager = DatabaseKeyManager(
            keyDirectory = keyDir,
            databaseFilesExist = { true }, // DB dosyası veya -wal/-shm mevcut
            cipher = FakeXorCipher(),
            randomBytesProvider = {
                randomCalled = true
                ByteArray(32) { 1 }
            },
        )

        val result = manager.getOrCreateDatabaseKey()
        assertEquals(DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_KEY_MISSING), result)
        assertFalse("Veritabanı varken yeni anahtar üretilmemelidir", randomCalled)
        assertFalse(File(keyDir, DatabaseKeyManager.DEFAULT_KEY_FILE_NAME).exists())
    }

    @Test
    fun `undecryptable or corrupt key file returns error and does not delete key file`() {
        val keyDir = tempFolder.newFolder("keys_corrupt")
        val keyFile = File(keyDir, DatabaseKeyManager.DEFAULT_KEY_FILE_NAME)
        val originalWrapped = byteArrayOf(10, 20, 30, 40)
        keyFile.writeBytes(originalWrapped)

        val cipher = FakeXorCipher(failDecrypt = true)
        val manager = DatabaseKeyManager(
            keyDirectory = keyDir,
            databaseFilesExist = { true },
            cipher = cipher,
        )

        val result = manager.getOrCreateDatabaseKey()
        assertEquals(DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_KEY_DECRYPT), result)
        assertTrue("Anahtar dosyası hata durumunda silinmemelidir", keyFile.exists())
        assertArrayEquals(originalWrapped, keyFile.readBytes())
    }
}
