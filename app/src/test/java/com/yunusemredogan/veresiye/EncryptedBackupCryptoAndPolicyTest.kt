package com.yunusemredogan.veresiye

import androidx.lifecycle.SavedStateHandle
import com.yunusemredogan.veresiye.data.backup.BackupDestinationCheckResult
import com.yunusemredogan.veresiye.data.backup.BackupFileGateway
import com.yunusemredogan.veresiye.domain.backup.BackupCryptoResult
import com.yunusemredogan.veresiye.domain.backup.BackupError
import com.yunusemredogan.veresiye.domain.backup.BackupJsonCodec
import com.yunusemredogan.veresiye.domain.backup.BackupPayload
import com.yunusemredogan.veresiye.domain.backup.BackupPayloadValidator
import com.yunusemredogan.veresiye.domain.backup.BackupReminderPolicy
import com.yunusemredogan.veresiye.domain.backup.BackupSummary
import com.yunusemredogan.veresiye.domain.backup.EncryptedBackupCrypto
import com.yunusemredogan.veresiye.domain.backup.PayloadCorruptionReason
import com.yunusemredogan.veresiye.domain.backup.Pbkdf2Sha256KeyDeriver
import com.yunusemredogan.veresiye.domain.backup.ValidatedBackup
import com.yunusemredogan.veresiye.domain.logic.AppLockSessionController
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.repository.LedgerBackupStore
import com.yunusemredogan.veresiye.domain.repository.LedgerRecordCounts
import com.yunusemredogan.veresiye.ui.backup.BackupDialogStep
import com.yunusemredogan.veresiye.ui.backup.BackupRestoreViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

@OptIn(ExperimentalCoroutinesApi::class)
class EncryptedBackupCryptoAndPolicyTest {

    private fun samplePayload(): BackupPayload {
        val customers = listOf(
            Customer(
                id = 1L,
                name = "Ahmet \"Bakkal\" Yılmaz",
                phone = "0532 111 22 33",
                isArchived = false,
                createdAtMillis = 1_700_000_000_000L,
                updatedAtMillis = 1_700_000_100_000L,
            ),
            Customer(
                id = 2L,
                name = "Şükran Öztürk (Arşiv)",
                phone = null,
                isArchived = true,
                createdAtMillis = 1_700_000_050_000L,
                updatedAtMillis = 1_700_000_200_000L,
            ),
        )
        val entries = listOf(
            LedgerEntry(
                id = 10L,
                customerId = 1L,
                entryType = LedgerEntryType.DEBT,
                signedAmountKurus = 25_050L,
                entryDateMillis = 1_700_000_000_000L,
                dueDateMillis = 1_700_500_000_000L,
                note = "Un, şeker\n2. satır \"özel\" \\ fiş 🧾",
                reversesEntryId = null,
                createdAtMillis = 1_700_000_000_100L,
            ),
            LedgerEntry(
                id = 11L,
                customerId = 1L,
                entryType = LedgerEntryType.PAYMENT,
                signedAmountKurus = -10_000L,
                entryDateMillis = 1_700_000_100_000L,
                dueDateMillis = null,
                note = "Nakit tahsilat ✅",
                reversesEntryId = null,
                createdAtMillis = 1_700_000_100_100L,
            ),
            LedgerEntry(
                id = 12L,
                customerId = 1L,
                entryType = LedgerEntryType.REVERSAL,
                signedAmountKurus = 10_000L,
                entryDateMillis = 1_700_000_200_000L,
                dueDateMillis = null,
                note = "Yanlış tahsilat iptali",
                reversesEntryId = 11L,
                createdAtMillis = 1_700_000_200_100L,
            ),
            LedgerEntry(
                id = 13L,
                customerId = 2L,
                entryType = LedgerEntryType.DEBT,
                signedAmountKurus = 5_000L,
                entryDateMillis = 1_700_000_060_000L,
                dueDateMillis = null,
                note = "Eski kayıt",
                reversesEntryId = null,
                createdAtMillis = 1_700_000_060_100L,
            ),
            LedgerEntry(
                id = 14L,
                customerId = 2L,
                entryType = LedgerEntryType.PAYMENT,
                signedAmountKurus = -5_000L,
                entryDateMillis = 1_700_000_070_000L,
                dueDateMillis = null,
                note = null,
                reversesEntryId = null,
                createdAtMillis = 1_700_000_070_100L,
            ),
        )
        return BackupPayload(
            backupFormatVersion = 1,
            schemaVersion = 1,
            exportedAtMillis = 1_700_100_000_000L,
            appVersionName = "1.0",
            customers = customers,
            ledgerEntries = entries,
        )
    }

    @Test
    fun pbkdf2Sha256_matchesRfcVectorsAndNativeParityWithTurkishUtf8() {
        // RFC 7914 / NIST PBKDF2-HMAC-SHA256 bilinen test vektörü:
        // password="password", salt="salt", c=1, dkLen=32
        val expectedIter1 = hexToBytes(
            "120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b",
        )
        val actualIter1 = Pbkdf2Sha256KeyDeriver.deriveKeyPureHmacSha256(
            passwordChars = "password".toCharArray(),
            salt = "salt".toByteArray(StandardCharsets.UTF_8),
            iterations = 1,
            keyLengthBytes = 32,
        )
        assertArrayEquals(expectedIter1, actualIter1)

        // c=2 vektörü
        val expectedIter2 = hexToBytes(
            "ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43",
        )
        val actualIter2 = Pbkdf2Sha256KeyDeriver.deriveKeyPureHmacSha256(
            passwordChars = "password".toCharArray(),
            salt = "salt".toByteArray(StandardCharsets.UTF_8),
            iterations = 2,
            keyLengthBytes = 32,
        )
        assertArrayEquals(expectedIter2, actualIter2)

        // Türkçe UTF-8 karakterli şifre ile platform PBKDF2 ve Android 7 saf HMAC yedek uygulaması birebir eşleşmeli
        val turkishPassword = "Şifreğüöçİı123!".toCharArray()
        val salt = "1234567890abcdef".toByteArray(StandardCharsets.UTF_8)
        val pureKey = Pbkdf2Sha256KeyDeriver.deriveKeyPureHmacSha256(
            passwordChars = turkishPassword,
            salt = salt,
            iterations = 100,
            keyLengthBytes = 32,
        )
        val platformKey = Pbkdf2Sha256KeyDeriver.deriveKeyPlatformOrNull(
            passwordChars = turkishPassword,
            salt = salt,
            iterations = 100,
            keyLengthBytes = 32,
        )
        if (platformKey != null) {
            assertArrayEquals(
                "Android 7 (saf HMAC) ve API 26+ (platform) anahtar türetimi Türkçe karakterlerle birebir aynı olmalıdır",
                pureKey,
                platformKey,
            )
        }
    }

    @Test
    fun backupJsonCodec_preservesQuotesBackslashesNewlinesEmojisAndTurkishCharacters() {
        val trickyName = "İsmail \"Usta\" \\ Çelik\nŞube 2\tĞÜŞİÖÇğüşiöç 🏪"
        val trickyNote = "1. Satır: \"Un & Şeker\"\r\n2. Satır: C:\\kasa\\fiş\t💰✅🇹🇷\nAlt satır sonu"
        val payload = BackupPayload(
            backupFormatVersion = 1,
            schemaVersion = 1,
            exportedAtMillis = 1_750_000_000_999L,
            appVersionName = "1.0-tr",
            customers = listOf(
                Customer(
                    id = 42L,
                    name = trickyName,
                    phone = "+90 (532) \"000\" \\ 11-22",
                    isArchived = false,
                    createdAtMillis = 1_700_000_000_001L,
                    updatedAtMillis = 1_700_000_000_002L,
                ),
            ),
            ledgerEntries = listOf(
                LedgerEntry(
                    id = 99L,
                    customerId = 42L,
                    entryType = LedgerEntryType.DEBT,
                    signedAmountKurus = 987_654_321L,
                    entryDateMillis = 1_700_000_000_000L,
                    dueDateMillis = 1_701_000_000_000L,
                    note = trickyNote,
                    reversesEntryId = null,
                    createdAtMillis = 1_700_000_000_050L,
                ),
            ),
        )

        val encoded = BackupJsonCodec.encode(payload)
        val decoded = BackupJsonCodec.decode(encoded)
        assertTrue("JSON çözümleme başarılı olmalı: $decoded", decoded is BackupCryptoResult.Success)
        val restored = (decoded as BackupCryptoResult.Success).value

        assertEquals(payload, restored)
        assertEquals(trickyName, restored.customers.single().name)
        assertEquals(trickyNote, restored.ledgerEntries.single().note)
    }

    @Test
    fun encryptedBackup_roundTripsAndUsesUniqueRandomSaltAndNonce() {
        val payload = samplePayload()
        val password = "GüçlüŞifre2026!".toCharArray()

        val firstEncrypt = EncryptedBackupCrypto.encryptBackup(payload, password.copyOf())
        val secondEncrypt = EncryptedBackupCrypto.encryptBackup(payload, password.copyOf())
        assertTrue(firstEncrypt is BackupCryptoResult.Success)
        assertTrue(secondEncrypt is BackupCryptoResult.Success)

        val bytes1 = (firstEncrypt as BackupCryptoResult.Success).value
        val bytes2 = (secondEncrypt as BackupCryptoResult.Success).value

        val header1 = (EncryptedBackupCrypto.parseAndValidateHeader(bytes1) as BackupCryptoResult.Success).value
        val header2 = (EncryptedBackupCrypto.parseAndValidateHeader(bytes2) as BackupCryptoResult.Success).value
        assertEquals(1, header1.formatVersion)
        assertEquals(600_000, header1.iterations)
        assertFalse("Her yedekte salt farklı olmalıdır", header1.salt.contentEquals(header2.salt))
        assertFalse("Her yedekte nonce farklı olmalıdır", header1.nonce.contentEquals(header2.nonce))
        assertFalse("Şifreli çıktı her yedekte farklı olmalıdır", bytes1.contentEquals(bytes2))

        val decrypted = EncryptedBackupCrypto.decryptAndValidateBackup(bytes1, password.copyOf())
        assertTrue("Doğru şifreyle çözümleme başarılı olmalıdır: $decrypted", decrypted is BackupCryptoResult.Success)
        val validated = (decrypted as BackupCryptoResult.Success).value
        assertEquals(payload, validated.payload)
        assertEquals(2, validated.summary.totalCustomerCount)
        assertEquals(1, validated.summary.archivedCustomerCount)
        assertEquals(5, validated.summary.entryCount)
        assertEquals(25_050L, validated.summary.totalReceivableKurus)
    }

    @Test
    fun encryptedBackup_rejectsWrongPasswordTamperedHeaderCiphertextTruncatedAndFutureVersion() {
        val payload = samplePayload()
        val encrypted = (
            EncryptedBackupCrypto.encryptBackup(payload, "DogruSifre123".toCharArray())
                as BackupCryptoResult.Success
            ).value

        // 1. Yanlış şifre
        val wrongPass = EncryptedBackupCrypto.decryptAndValidateBackup(
            encrypted,
            "YanlisSifre999".toCharArray(),
        )
        assertEquals(BackupCryptoResult.Failure(BackupError.InvalidPasswordOrCorrupted), wrongPass)

        // 2. Şifreli gövdede 1 bit bozulma
        val tamperedBody = encrypted.copyOf()
        tamperedBody[tamperedBody.lastIndex] = (tamperedBody[tamperedBody.lastIndex].toInt() xor 0x01).toByte()
        assertEquals(
            BackupCryptoResult.Failure(BackupError.InvalidPasswordOrCorrupted),
            EncryptedBackupCrypto.decryptAndValidateBackup(tamperedBody, "DogruSifre123".toCharArray()),
        )

        // 3. Başlıkta (salt) 1 bit oynama -> GCM AAD doğrulaması reddetmeli
        val tamperedHeader = encrypted.copyOf()
        tamperedHeader[15] = (tamperedHeader[15].toInt() xor 0xFF).toByte()
        assertEquals(
            BackupCryptoResult.Failure(BackupError.InvalidPasswordOrCorrupted),
            EncryptedBackupCrypto.decryptAndValidateBackup(tamperedHeader, "DogruSifre123".toCharArray()),
        )

        // 4. Yarım kalmış dosya
        val truncated = encrypted.copyOfRange(0, 30)
        assertEquals(
            BackupCryptoResult.Failure(BackupError.TruncatedFile),
            EncryptedBackupCrypto.decryptAndValidateBackup(truncated, "DogruSifre123".toCharArray()),
        )

        // 5. Daha yeni biçim sürümü (v2)
        val futureVersion = encrypted.copyOf()
        ByteBuffer.wrap(futureVersion, 8, 2).order(ByteOrder.BIG_ENDIAN).putShort(2)
        assertEquals(
            BackupCryptoResult.Failure(BackupError.UnsupportedFutureVersion(2)),
            EncryptedBackupCrypto.decryptAndValidateBackup(futureVersion, "DogruSifre123".toCharArray()),
        )

        // 6. Geçersiz sihirli imza
        val wrongMagic = encrypted.copyOf()
        wrongMagic[0] = 'X'.code.toByte()
        assertEquals(
            BackupCryptoResult.Failure(BackupError.InvalidMagic),
            EncryptedBackupCrypto.decryptAndValidateBackup(wrongMagic, "DogruSifre123".toCharArray()),
        )
    }

    @Test
    fun encryptedBackup_rejectsNonExactIterationsBeforeKeyDerivation() {
        val headerWithWrongLowIter = EncryptedBackupCrypto.buildHeaderBytes(
            formatVersion = 1,
            iterations = 100_000,
            salt = ByteArray(16) { 1 },
            nonce = ByteArray(12) { 2 },
            reserved = 0,
        ) + ByteArray(32) { 3 }

        val headerWithHugeIter = EncryptedBackupCrypto.buildHeaderBytes(
            formatVersion = 1,
            iterations = 999_999_999,
            salt = ByteArray(16) { 1 },
            nonce = ByteArray(12) { 2 },
            reserved = 0,
        ) + ByteArray(32) { 3 }

        val startNanos = System.nanoTime()
        val lowResult = EncryptedBackupCrypto.decryptAndValidateBackup(
            headerWithWrongLowIter,
            "Sifre12345".toCharArray(),
        )
        val hugeResult = EncryptedBackupCrypto.decryptAndValidateBackup(
            headerWithHugeIter,
            "Sifre12345".toCharArray(),
        )
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L

        assertEquals(BackupCryptoResult.Failure(BackupError.InvalidIterations), lowResult)
        assertEquals(BackupCryptoResult.Failure(BackupError.InvalidIterations), hugeResult)
        assertTrue(
            "600.000 dışındaki tur sayısı anahtar türetmeden anında reddedilmelidir (geçen: ${elapsedMs}ms)",
            elapsedMs < 500L,
        )
    }

    @Test
    fun readBoundedStream_rejectsOversizedStreamWithoutLoadingAllBytes() {
        val oversized = ByteArray(1025) { 7 }
        val result = EncryptedBackupCrypto.readBoundedStream(
            inputStream = ByteArrayInputStream(oversized),
            maxBytes = 1024,
        )
        assertEquals(BackupCryptoResult.Failure(BackupError.FileTooLarge), result)
    }

    @Test
    fun backupPayloadValidator_enforcesAllStrictReversalIntegrityRules() {
        val base = samplePayload()
        assertTrue(BackupPayloadValidator.validate(base) is BackupCryptoResult.Success)

        // Kural 1: İptal kaydı farklı müşteriye ait -> RED
        val wrongCustomerReversal = base.copy(
            ledgerEntries = base.ledgerEntries.map {
                if (it.id == 12L) it.copy(customerId = 2L) else it
            },
        )
        assertEquals(
            BackupCryptoResult.Failure(
                BackupError.CorruptedPayload(PayloadCorruptionReason.REVERSAL_CUSTOMER_MISMATCH),
            ),
            BackupPayloadValidator.validate(wrongCustomerReversal),
        )

        // Kural 2: İptal tutarı asıl kaydın tam tersi değil -> RED
        val wrongAmountReversal = base.copy(
            ledgerEntries = base.ledgerEntries.map {
                if (it.id == 12L) it.copy(signedAmountKurus = 9_999L) else it
            },
        )
        assertEquals(
            BackupCryptoResult.Failure(
                BackupError.CorruptedPayload(PayloadCorruptionReason.REVERSAL_AMOUNT_MISMATCH),
            ),
            BackupPayloadValidator.validate(wrongAmountReversal),
        )

        // Kural 3: Aynı kayıt ikinci kez iptal edilmiş -> RED
        val duplicateReversal = base.copy(
            ledgerEntries = base.ledgerEntries + LedgerEntry(
                id = 99L,
                customerId = 1L,
                entryType = LedgerEntryType.REVERSAL,
                signedAmountKurus = 10_000L,
                entryDateMillis = 1_700_000_300_000L,
                dueDateMillis = null,
                note = "Çift iptal",
                reversesEntryId = 11L,
                createdAtMillis = 1_700_000_300_100L,
            ),
        )
        assertEquals(
            BackupCryptoResult.Failure(
                BackupError.CorruptedPayload(PayloadCorruptionReason.DUPLICATE_REVERSAL_TARGET),
            ),
            BackupPayloadValidator.validate(duplicateReversal),
        )

        // Kural 4: İptalin iptali (REVERSAL -> REVERSAL) -> RED
        val reversalOfReversal = base.copy(
            ledgerEntries = base.ledgerEntries + LedgerEntry(
                id = 100L,
                customerId = 1L,
                entryType = LedgerEntryType.REVERSAL,
                signedAmountKurus = -10_000L,
                entryDateMillis = 1_700_000_400_000L,
                dueDateMillis = null,
                note = "İptalin iptali",
                reversesEntryId = 12L,
                createdAtMillis = 1_700_000_400_100L,
            ),
        )
        assertEquals(
            BackupCryptoResult.Failure(
                BackupError.CorruptedPayload(PayloadCorruptionReason.REVERSAL_OF_REVERSAL),
            ),
            BackupPayloadValidator.validate(reversalOfReversal),
        )

        // Ek kural: İptal olmayan kayıtta reversesEntryId doluysa -> RED
        val nonReversalWithTarget = base.copy(
            ledgerEntries = base.ledgerEntries.map {
                if (it.id == 10L) it.copy(reversesEntryId = 11L) else it
            },
        )
        assertEquals(
            BackupCryptoResult.Failure(
                BackupError.CorruptedPayload(PayloadCorruptionReason.NON_REVERSAL_HAS_REVERSAL_TARGET),
            ),
            BackupPayloadValidator.validate(nonReversalWithTarget),
        )
    }

    @Test
    fun backupReminderPolicy_remindsOnlyWhenRecordsExistAndOverSevenDaysElapsed() {
        val dayMs = 24L * 60L * 60L * 1000L
        val t0 = 1_700_000_000_000L

        // Kayıt yoksa hatırlatma yok
        assertFalse(
            BackupReminderPolicy.shouldRemindBackup(
                hasAnyRecords = false,
                earliestCustomerCreatedAtMillis = null,
                lastBackupAtMillis = null,
                nowMillis = t0 + 30 * dayMs,
            ),
        )

        // Hiç yedek alınmamış, ilk müşteri 7 gün önce -> henüz hatırlatma yok (tam 7 gün)
        assertFalse(
            BackupReminderPolicy.shouldRemindBackup(
                hasAnyRecords = true,
                earliestCustomerCreatedAtMillis = t0,
                lastBackupAtMillis = null,
                nowMillis = t0 + 7 * dayMs,
            ),
        )

        // Hiç yedek alınmamış, ilk müşteri 7 gün + 1 ms önce -> HATIRLAT
        assertTrue(
            BackupReminderPolicy.shouldRemindBackup(
                hasAnyRecords = true,
                earliestCustomerCreatedAtMillis = t0,
                lastBackupAtMillis = null,
                nowMillis = t0 + 7 * dayMs + 1L,
            ),
        )

        // Son yedek 3 gün önce -> hatırlatma yok
        assertFalse(
            BackupReminderPolicy.shouldRemindBackup(
                hasAnyRecords = true,
                earliestCustomerCreatedAtMillis = t0 - 30 * dayMs,
                lastBackupAtMillis = t0,
                nowMillis = t0 + 3 * dayMs,
            ),
        )

        // Son yedek 8 gün önce -> HATIRLAT
        assertTrue(
            BackupReminderPolicy.shouldRemindBackup(
                hasAnyRecords = true,
                earliestCustomerCreatedAtMillis = t0 - 30 * dayMs,
                lastBackupAtMillis = t0,
                nowMillis = t0 + 8 * dayMs,
            ),
        )
    }

    @Test
    fun backupRestoreViewModel_restoresUriAndStepAfterProcessDeathWithoutStoringPassword() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val fakeGateway = FakeBackupFileGateway(
                checkResult = BackupDestinationCheckResult.ConfirmedEmpty,
                deleteResult = true,
            )
            val savedState = SavedStateHandle()
            val vm1 = BackupRestoreViewModel(
                savedStateHandle = savedState,
                fileGateway = fakeGateway,
                ioDispatcher = dispatcher,
            )

            vm1.onBackupDestinationSelected("content://com.android.providers/document/42")
            advanceUntilIdle()
            vm1.onBackupPasswordChange("CokGizliSifre99")
            vm1.onBackupConfirmPasswordChange("CokGizliSifre99")

            // SavedStateHandle şifreyi ASLA içermemelidir
            for (key in savedState.keys()) {
                val value = savedState.get<Any?>(key)?.toString().orEmpty()
                assertFalse(
                    "SavedStateHandle hiçbir anahtarda yedek şifresini saklamamalıdır",
                    value.contains("CokGizliSifre99"),
                )
            }

            // Süreç sonlanması simülasyonu: aynı SavedStateHandle ile yeni ViewModel
            val vm2 = BackupRestoreViewModel(
                savedStateHandle = savedState,
                fileGateway = fakeGateway,
                ioDispatcher = dispatcher,
            )
            val restoredStep = vm2.uiState.value.step
            assertTrue(restoredStep is BackupDialogStep.BackupEnterPassword)
            val backupStep = restoredStep as BackupDialogStep.BackupEnterPassword
            assertEquals("content://com.android.providers/document/42", backupStep.targetUri)
            assertTrue(backupStep.verifiedEmptyForDeletion)
            assertEquals("", backupStep.password)
            assertEquals("", backupStep.confirmPassword)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun backupRestoreViewModel_deletesPartialFileOnCancelOrFailureAndWarnsIfDeleteFails() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val gatewayDeleteSucceeds = FakeBackupFileGateway(
                checkResult = BackupDestinationCheckResult.ConfirmedEmpty,
                deleteResult = true,
            )
            val vm1 = BackupRestoreViewModel(
                savedStateHandle = SavedStateHandle(),
                fileGateway = gatewayDeleteSucceeds,
                ioDispatcher = dispatcher,
            )
            vm1.onBackupDestinationSelected("content://doc/cancel-ok")
            advanceUntilIdle()
            vm1.cancelBackupPasswordDialog()
            advanceUntilIdle()
            assertEquals(listOf("content://doc/cancel-ok"), gatewayDeleteSucceeds.deletedUris)
            assertFalse(vm1.uiState.value.showCleanupWarningDialog)

            // Silme başarısız olursa "bu dosya geçerli yedek değil" uyarısı açılmalı
            val gatewayDeleteFails = FakeBackupFileGateway(
                checkResult = BackupDestinationCheckResult.ConfirmedEmpty,
                deleteResult = false,
                writeResult = BackupCryptoResult.Failure(BackupError.ReadBackMismatch),
            )
            val vm2 = BackupRestoreViewModel(
                savedStateHandle = SavedStateHandle(),
                fileGateway = gatewayDeleteFails,
                ioDispatcher = dispatcher,
            )
            vm2.onBackupDestinationSelected("content://doc/fail-keep")
            advanceUntilIdle()
            vm2.onBackupPasswordChange("Sifre12345")
            vm2.onBackupConfirmPasswordChange("Sifre12345")
            vm2.submitEncryptedBackup(
                backupStore = FakeLedgerBackupStore(samplePayload()),
                onBackupRecorded = {},
            )
            advanceUntilIdle()
            assertEquals(listOf("content://doc/fail-keep"), gatewayDeleteFails.deletedUris)
            assertTrue(
                "Yarım dosya silinemezse geçersiz dosya uyarısı gösterilmelidir",
                vm2.uiState.value.showCleanupWarningDialog,
            )
            assertEquals(BackupDialogStep.Idle, vm2.uiState.value.step)
            assertNull(vm2.uiState.value.busyPhase)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun backupRestoreViewModel_rejectsNonEmptyOrUnverifiableDestinationWithoutWritingOrDeleting() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            // 1. Dolu (var olan) dosya seçilince yazılmamalı ve ASLA silinmemeli
            val nonEmptyGateway = FakeBackupFileGateway(
                checkResult = BackupDestinationCheckResult.NonEmptyExistingFile,
                deleteResult = true,
            )
            val vmNonEmpty = BackupRestoreViewModel(
                savedStateHandle = SavedStateHandle(),
                fileGateway = nonEmptyGateway,
                ioDispatcher = dispatcher,
            )
            vmNonEmpty.onBackupDestinationSelected("content://doc/existing-non-empty")
            advanceUntilIdle()
            assertEquals(BackupDialogStep.Idle, vmNonEmpty.uiState.value.step)
            assertEquals(
                R.string.error_backup_existing_file_not_empty,
                vmNonEmpty.uiState.value.destinationRejectedMessageRes,
            )
            assertEquals(0, nonEmptyGateway.writeCallCount)
            assertTrue("Dolu dosya ASLA silinmemelidir", nonEmptyGateway.deletedUris.isEmpty())

            // 2. Boşluğu doğrulanamayan dosya seçilince yazılmamalı ve ASLA silinmemeli
            val unverifiableGateway = FakeBackupFileGateway(
                checkResult = BackupDestinationCheckResult.Unverifiable,
                deleteResult = true,
            )
            val vmUnverifiable = BackupRestoreViewModel(
                savedStateHandle = SavedStateHandle(),
                fileGateway = unverifiableGateway,
                ioDispatcher = dispatcher,
            )
            vmUnverifiable.onBackupDestinationSelected("content://doc/unreadable")
            advanceUntilIdle()
            assertEquals(BackupDialogStep.Idle, vmUnverifiable.uiState.value.step)
            assertEquals(
                R.string.error_backup_destination_unverifiable,
                vmUnverifiable.uiState.value.destinationRejectedMessageRes,
            )
            assertEquals(0, unverifiableGateway.writeCallCount)
            assertTrue("Doğrulanamayan dosya ASLA silinmemelidir", unverifiableGateway.deletedUris.isEmpty())

            // 3. Başlangıçta boşluğu doğrulanmamış (process death sonrası verifiedEmpty=false) dosya iptal edilince silinmemeli
            val unverifiedSavedState = SavedStateHandle(
                mapOf(
                    BackupRestoreViewModel.KEY_PENDING_URI to "content://doc/unknown-after-kill",
                    BackupRestoreViewModel.KEY_WORKFLOW_STEP to BackupRestoreViewModel.STEP_TAG_BACKUP_PASSWORD,
                ),
            )
            val guardedGateway = FakeBackupFileGateway(
                checkResult = BackupDestinationCheckResult.ConfirmedEmpty,
                deleteResult = true,
            )
            val vmGuarded = BackupRestoreViewModel(
                savedStateHandle = unverifiedSavedState,
                fileGateway = guardedGateway,
                ioDispatcher = dispatcher,
            )
            vmGuarded.cancelBackupPasswordDialog()
            advanceUntilIdle()
            assertTrue(
                "İşlem başında boşluğu doğrulanmamış dosya iptalde ASLA silinmemelidir",
                guardedGateway.deletedUris.isEmpty(),
            )

            // 4. Yazma anında dosya dolu çıktıysa (ExistingFileNotEmpty) ASLA silinmemeli ve uyarı gösterilmeli
            val raceGateway = FakeBackupFileGateway(
                checkResult = BackupDestinationCheckResult.ConfirmedEmpty,
                deleteResult = true,
                writeResult = BackupCryptoResult.Failure(BackupError.ExistingFileNotEmpty),
            )
            val vmRace = BackupRestoreViewModel(
                savedStateHandle = SavedStateHandle(),
                fileGateway = raceGateway,
                ioDispatcher = dispatcher,
            )
            vmRace.onBackupDestinationSelected("content://doc/race-filled")
            advanceUntilIdle()
            vmRace.onBackupPasswordChange("Sifre12345")
            vmRace.onBackupConfirmPasswordChange("Sifre12345")
            vmRace.submitEncryptedBackup(
                backupStore = FakeLedgerBackupStore(samplePayload()),
                onBackupRecorded = {},
            )
            advanceUntilIdle()
            assertEquals(BackupDialogStep.Idle, vmRace.uiState.value.step)
            assertEquals(
                R.string.error_backup_existing_file_not_empty,
                vmRace.uiState.value.destinationRejectedMessageRes,
            )
            assertTrue(
                "Yazma anında dolu olduğu anlaşılan dosya ASLA silinmemelidir",
                raceGateway.deletedUris.isEmpty(),
            )
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun backupRestoreViewModel_abortsRestoreWhenGetCurrentRecordCountsFails() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val payload = samplePayload()
            val validated = (BackupPayloadValidator.validate(payload) as BackupCryptoResult.Success).value
            val gateway = FakeBackupFileGateway(
                checkResult = BackupDestinationCheckResult.ConfirmedEmpty,
                deleteResult = true,
                readResult = BackupCryptoResult.Success(validated),
            )
            val failingStore = FakeLedgerBackupStore(
                payload = payload,
                failGetRecordCounts = true,
            )
            val vm = BackupRestoreViewModel(
                savedStateHandle = SavedStateHandle(),
                fileGateway = gateway,
                ioDispatcher = dispatcher,
            )

            vm.onRestoreSourceSelected("content://doc/valid-backup.veresiye")
            vm.onRestorePasswordChange("DogruSifre123")
            vm.submitRestoreDecryptAndInspect(backupStore = failingStore)
            advanceUntilIdle()

            // Kayıt sayısı okunamadığı için özet veya yazma adımına GEÇİLMEMELİ, hata gösterilmelidir
            val step = vm.uiState.value.step
            assertTrue("Hata sonrası şifre adımında kalıp geri yükleme durdurulmalıdır: $step", step is BackupDialogStep.RestoreEnterPassword)
            assertEquals(
                R.string.error_backup_record_counts_failed,
                (step as BackupDialogStep.RestoreEnterPassword).errorRes,
            )
            assertEquals("Mevcut kayıt sayısı okunamayınca veritabanına ASLA yazılmamalıdır", 0, failingStore.replaceCallCount)
            assertNull(vm.uiState.value.busyPhase)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun appLockSession_backgroundingDuringSettingsAuthPromptStillEnforces60SecondRule() {
        var now = 50_000L
        val controller = AppLockSessionController(clockMillisProvider = { now })
        controller.onPreferencesLoaded(lockEnabled = true)
        controller.onUnlockSucceeded()
        assertFalse(controller.isLocked)

        // Ayarlar'da kilit doğrulama penceresi açıkken kullanıcı ana ekrana döner (arka plana alır)
        // Artık isSettingsAuthInProgress istisnası olmadığı için zaman damgası kaydedilir.
        controller.onAppBackgrounded(isChangingConfigurations = false)
        now += 61_000L

        assertTrue(
            "Ayarlar doğrulama penceresindeyken >60 sn arka planda kalınırsa dönüşte kilit sormalıdır",
            controller.onAppForegrounded(),
        )
        assertTrue(controller.isLocked)
        assertNotEquals(0L, now)
    }

    private fun hexToBytes(hex: String): ByteArray {
        val len = hex.length / 2
        return ByteArray(len) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    private class FakeBackupFileGateway(
        private val checkResult: BackupDestinationCheckResult,
        private val deleteResult: Boolean,
        private val writeResult: BackupCryptoResult<BackupSummary> = BackupCryptoResult.Success(
            BackupSummary(0L, 0, 0, 0, 0L),
        ),
        private val readResult: BackupCryptoResult<ValidatedBackup> =
            BackupCryptoResult.Failure(BackupError.IoFailure),
    ) : BackupFileGateway {
        val deletedUris = mutableListOf<String>()
        var writeCallCount: Int = 0

        override fun checkDestinationIsEmpty(uriString: String): BackupDestinationCheckResult = checkResult

        override fun writeAndVerifyEncryptedBackup(
            uriString: String,
            payload: BackupPayload,
            passwordChars: CharArray,
        ): BackupCryptoResult<BackupSummary> {
            writeCallCount++
            return writeResult
        }

        override fun readAndValidateBackup(
            uriString: String,
            passwordChars: CharArray,
        ): BackupCryptoResult<ValidatedBackup> = readResult

        override fun deleteDocumentSafe(uriString: String): Boolean {
            deletedUris.add(uriString)
            return deleteResult
        }
    }

    private class FakeLedgerBackupStore(
        private val payload: BackupPayload,
        private val failGetRecordCounts: Boolean = false,
    ) : LedgerBackupStore {
        var replaceCallCount: Int = 0

        override suspend fun exportBackupSnapshot(
            exportedAtMillis: Long,
            appVersionName: String,
        ): BackupPayload = payload

        override suspend fun getCurrentRecordCounts(): LedgerRecordCounts {
            if (failGetRecordCounts) {
                throw IllegalStateException("Simüle edilmiş kayıt sayısı okuma hatası")
            }
            return LedgerRecordCounts(payload.customers.size, payload.ledgerEntries.size)
        }

        override suspend fun replaceAllDataFromBackup(payload: BackupPayload) {
            replaceCallCount++
        }
    }
}
