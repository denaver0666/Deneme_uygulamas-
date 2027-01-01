package com.yunusemredogan.veresiye.data.local

import android.content.Context
import androidx.room.Room
import com.yunusemredogan.veresiye.data.security.AndroidKeystoreAesGcmCipher
import com.yunusemredogan.veresiye.data.security.DatabaseKeyManager
import com.yunusemredogan.veresiye.data.security.DatabaseKeyResult
import com.yunusemredogan.veresiye.domain.model.DatabaseErrorCode
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File

sealed interface DatabaseOpenResult {
    data class Opened(
        val database: VeresiyeDatabase,
        val cipherVersion: String,
    ) : DatabaseOpenResult

    data class Failed(
        val errorCode: DatabaseErrorCode,
    ) : DatabaseOpenResult
}

/**
 * Room + SQLCipher + Android Keystore bağlantısını tek noktadan güvenle açar.
 *
 * Güvenlik ilkeleri:
 * - fallbackToDestructiveMigration ASLA kullanılmaz.
 * - Anahtar veya veritabanı açılamazsa mevcut dosyalar ASLA silinmez veya sıfırlanmaz.
 * - Kişisel veri, tutar veya anahtar loglara yazılmaz.
 */
object VeresiyeDatabaseProvider {

    private val lock = Any()

    @Volatile
    private var cachedDatabase: VeresiyeDatabase? = null

    @Volatile
    private var cachedCipherVersion: String? = null

    fun openEncryptedDatabase(
        context: Context,
        databaseName: String = VeresiyeDatabase.DATABASE_NAME,
        keyManager: DatabaseKeyManager? = null,
    ): DatabaseOpenResult = synchronized(lock) {
        val existingDb = cachedDatabase
        val existingVersion = cachedCipherVersion
        if (existingDb != null && existingDb.isOpen && existingVersion != null && databaseName == VeresiyeDatabase.DATABASE_NAME) {
            return DatabaseOpenResult.Opened(existingDb, existingVersion)
        }

        val appContext = context.applicationContext
        if (!loadSqlCipherLibrary()) {
            return DatabaseOpenResult.Failed(DatabaseErrorCode.ERR_SQLCIPHER_LOAD)
        }

        val resolvedKeyManager = keyManager ?: DatabaseKeyManager(
            keyDirectory = appContext.noBackupFilesDir,
            databaseFilesExist = { hasAnyDatabaseFiles(appContext, databaseName) },
            cipher = AndroidKeystoreAesGcmCipher(),
        )

        val keyBytes = when (val keyResult = resolvedKeyManager.getOrCreateDatabaseKey()) {
            is DatabaseKeyResult.Success -> keyResult.keyBytes
            is DatabaseKeyResult.Failure -> return DatabaseOpenResult.Failed(keyResult.errorCode)
        }

        val result = openWithRawPassphrase(
            context = appContext,
            databaseName = databaseName,
            passphraseBytes = keyBytes,
        )

        if (result is DatabaseOpenResult.Opened) {
            resolvedKeyManager.markSetupCompleted()
            if (databaseName == VeresiyeDatabase.DATABASE_NAME) {
                cachedDatabase = result.database
                cachedCipherVersion = result.cipherVersion
            }
        }
        return result
    }

    /**
     * Arka plan görevi (WorkManager) için salt-mevcut şifreli veritabanı açılışı.
     * Kurulum tamamlanmamışsa, veritabanı veya anahtar dosyası yoksa ya da açılamazsa
     * ASLA yeni anahtar/veritabanı oluşturmaz ve hiçbir dosyayı silmez; sessizce null döner.
     */
    fun openExistingEncryptedDatabaseOnly(
        context: Context,
        databaseName: String = VeresiyeDatabase.DATABASE_NAME,
        keyManager: DatabaseKeyManager? = null,
    ): VeresiyeDatabase? = synchronized(lock) {
        val existingDb = cachedDatabase
        if (existingDb != null && existingDb.isOpen && databaseName == VeresiyeDatabase.DATABASE_NAME) {
            return existingDb
        }

        val appContext = context.applicationContext
        val dbFile = appContext.getDatabasePath(databaseName)
        if (!dbFile.exists() || !hasAnyDatabaseFiles(appContext, databaseName)) {
            return null
        }
        if (!loadSqlCipherLibrary()) {
            return null
        }

        val resolvedKeyManager = keyManager ?: DatabaseKeyManager(
            keyDirectory = appContext.noBackupFilesDir,
            databaseFilesExist = { hasAnyDatabaseFiles(appContext, databaseName) },
            cipher = AndroidKeystoreAesGcmCipher(),
        )

        val keyBytes = when (val keyResult = resolvedKeyManager.readExistingDatabaseKeyOnly()) {
            is DatabaseKeyResult.Success -> keyResult.keyBytes
            is DatabaseKeyResult.Failure -> return null
        }

        if (!dbFile.exists()) {
            keyBytes.fill(0)
            return null
        }

        return when (val result = openWithRawPassphrase(appContext, databaseName, keyBytes)) {
            is DatabaseOpenResult.Opened -> {
                if (databaseName == VeresiyeDatabase.DATABASE_NAME) {
                    cachedDatabase = result.database
                    cachedCipherVersion = result.cipherVersion
                }
                result.database
            }
            is DatabaseOpenResult.Failed -> null
        }
    }

    /**
     * Doğrudan ham parola ile veritabanı açar (yalnızca dahili sağlayıcı ve cihaz testleri için).
     * Hata halinde hiçbir veritabanı dosyasını silmez.
     */
    internal fun openWithRawPassphrase(
        context: Context,
        databaseName: String,
        passphraseBytes: ByteArray,
    ): DatabaseOpenResult {
        if (!loadSqlCipherLibrary()) {
            passphraseBytes.fill(0)
            return DatabaseOpenResult.Failed(DatabaseErrorCode.ERR_SQLCIPHER_LOAD)
        }

        val factoryKeyCopy = passphraseBytes.copyOf()
        passphraseBytes.fill(0)

        var database: VeresiyeDatabase? = null
        return try {
            val factory = SupportOpenHelperFactory(factoryKeyCopy)
            database = Room.databaseBuilder(
                context.applicationContext,
                VeresiyeDatabase::class.java,
                databaseName,
            )
                .openHelperFactory(factory)
                .addMigrations(
                    VeresiyeDatabase.MIGRATION_1_2,
                    VeresiyeDatabase.MIGRATION_2_3,
                )
                .build()

            // Veritabanını hemen açarak şifre çözme ve şema bütünlüğünü başlangıçta doğrula.
            val writableDb = database.openHelper.writableDatabase
            val cipherVersion = writableDb.query("PRAGMA cipher_version").use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else ""
            }
            if (cipherVersion.isBlank()) {
                database.close()
                return DatabaseOpenResult.Failed(DatabaseErrorCode.ERR_DB_OPEN)
            }

            // Tablo erişimini hafif bir sorguyla doğrula.
            writableDb.query("SELECT COUNT(*) FROM customers").use { cursor ->
                if (!cursor.moveToFirst()) {
                    database.close()
                    return DatabaseOpenResult.Failed(DatabaseErrorCode.ERR_DB_OPEN)
                }
            }

            DatabaseOpenResult.Opened(
                database = database,
                cipherVersion = cipherVersion,
            )
        } catch (_: Throwable) {
            try {
                database?.close()
            } catch (_: Throwable) {
                // Kapatma hatası yutulur; mevcut veritabanı dosyasına dokunulmaz.
            }
            DatabaseOpenResult.Failed(DatabaseErrorCode.ERR_DB_OPEN)
        }
    }

    fun hasAnyDatabaseFiles(context: Context, databaseName: String): Boolean {
        val dbFile = context.getDatabasePath(databaseName)
        val companionPaths = listOf(
            dbFile,
            File("${dbFile.path}-wal"),
            File("${dbFile.path}-shm"),
            File("${dbFile.path}-journal"),
        )
        return companionPaths.any { it.exists() }
    }

    internal fun clearCachedInstanceForTesting() = synchronized(lock) {
        try {
            cachedDatabase?.close()
        } catch (_: Throwable) {
            // Test temizliği
        }
        cachedDatabase = null
        cachedCipherVersion = null
    }

    private fun loadSqlCipherLibrary(): Boolean {
        return try {
            System.loadLibrary("sqlcipher")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }
}
