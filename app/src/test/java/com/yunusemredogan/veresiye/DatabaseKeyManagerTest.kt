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
    fun `clean first setup writes key atomically, marks completion, and returns same key on next open`() {
        val keyDir = tempFolder.newFolder("keys")
        val fixedKey = ByteArray(32) { (it + 1).toByte() }
        var dbExists = false

        val manager = DatabaseKeyManager(
            keyDirectory = keyDir,
            databaseFilesExist = { dbExists },
            cipher = FakeXorCipher(),
            randomBytesProvider = { fixedKey.copyOf() },
        )

        assertFalse(manager.isSetupCompleted())

        val first = manager.getOrCreateDatabaseKey()
        assertTrue(first is DatabaseKeyResult.Success)
        assertArrayEquals(fixedKey, (first as DatabaseKeyResult.Success).keyBytes)
        assertTrue(File(keyDir, DatabaseKeyManager.DEFAULT_KEY_FILE_NAME).exists())
        assertFalse(File(keyDir, "${DatabaseKeyManager.DEFAULT_KEY_FILE_NAME}.tmp").exists())
        assertFalse("Veritabanı doğrulanmadan kurulum tamamlandı işaretlenmemelidir", manager.isSetupCompleted())

        // Veritabanı artık oluşturuldu ve doğrulandı.
        dbExists = true
        assertTrue(manager.markSetupCompleted())
        assertTrue(manager.isSetupCompleted())
        assertTrue(File(keyDir, DatabaseKeyManager.DEFAULT_SETUP_MARKER_FILE_NAME).exists())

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
    fun `interrupted first setup after key written before setup completed continues with same key`() {
        val keyDir = tempFolder.newFolder("keys_partial")
        val firstKey = ByteArray(32) { (it + 11).toByte() }
        val secondGeneratedKey = ByteArray(32) { (it + 99).toByte() }
        var callCount = 0

        val manager = DatabaseKeyManager(
            keyDirectory = keyDir,
            databaseFilesExist = { false }, // DB oluşmadan ve kurulum tamamlanmadan kesildi
            cipher = FakeXorCipher(),
            randomBytesProvider = {
                callCount++
                if (callCount == 1) firstKey.copyOf() else secondGeneratedKey.copyOf()
            },
        )

        val first = manager.getOrCreateDatabaseKey()
        assertTrue(first is DatabaseKeyResult.Success)
        assertArrayEquals(firstKey, (first as DatabaseKeyResult.Success).keyBytes)
        assertFalse(manager.isSetupCompleted())

        // Uygulama DB dosyası henüz oluşmadan yeniden açıldığında aynı anahtarla devam etmeli.
        val resumed = manager.getOrCreateDatabaseKey()
        assertTrue(resumed is DatabaseKeyResult.Success)
        assertArrayEquals(firstKey, (resumed as DatabaseKeyResult.Success).keyBytes)
        assertEquals(1, callCount)
    }

    @Test
    fun `missing database after completed setup returns ERR_DB_MISSING and does not recreate`() {
        val keyDir = tempFolder.newFolder("keys_db_missing")
        val fixedKey = ByteArray(32) { (it + 3).toByte() }
        var dbExists = false
        var randomCalls = 0

        val manager = DatabaseKeyManager(
            keyDirectory = keyDir,
            databaseFilesExist = { dbExists },
            cipher = FakeXorCipher(),
            randomBytesProvider = {
                randomCalls++
                fixedKey.copyOf()
            },
        )

        // 1. Kurulumu tamamla
        assertTrue(manager.getOrCreateDatabaseKey() is DatabaseKeyResult.Success)
        dbExists = true
        assertTrue(manager.markSetupCompleted())

        // 2. Kurulum tamamlandıktan sonra veritabanı dosyası kaybolur
        dbExists = false
        val result = manager.getOrCreateDatabaseKey()
        assertEquals(DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_DB_MISSING), result)
        assertEquals("Yeni anahtar üretilmemelidir", 1, randomCalls)
        assertTrue("Mevcut anahtar dosyası korunmalıdır", File(keyDir, DatabaseKeyManager.DEFAULT_KEY_FILE_NAME).exists())
        assertTrue("Kurulum işareti korunmalıdır", manager.isSetupCompleted())
    }

    @Test
    fun `missing database and missing key after completed setup still returns ERR_DB_MISSING`() {
        val keyDir = tempFolder.newFolder("keys_db_and_key_missing")
        var randomCalled = false
        File(keyDir, DatabaseKeyManager.DEFAULT_SETUP_MARKER_FILE_NAME).writeBytes(byteArrayOf(1))

        val manager = DatabaseKeyManager(
            keyDirectory = keyDir,
            databaseFilesExist = { false },
            cipher = FakeXorCipher(),
            randomBytesProvider = {
                randomCalled = true
                ByteArray(32) { 1 }
            },
        )

        val result = manager.getOrCreateDatabaseKey()
        assertEquals(DatabaseKeyResult.Failure(DatabaseErrorCode.ERR_DB_MISSING), result)
        assertFalse("Kurulum işareti varken boş kurulum başlatılmamalıdır", randomCalled)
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
