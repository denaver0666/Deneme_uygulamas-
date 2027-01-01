package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.domain.backup.BackupCryptoResult
import com.yunusemredogan.veresiye.domain.backup.BackupError
import com.yunusemredogan.veresiye.domain.backup.BackupJsonCodec
import com.yunusemredogan.veresiye.domain.backup.BackupPayload
import com.yunusemredogan.veresiye.domain.backup.BackupPayloadValidator
import com.yunusemredogan.veresiye.domain.backup.EncryptedBackupCrypto
import com.yunusemredogan.veresiye.domain.csv.CsvCodec
import com.yunusemredogan.veresiye.domain.csv.CsvExporter
import com.yunusemredogan.veresiye.domain.csv.CsvImportAnalyzer
import com.yunusemredogan.veresiye.domain.csv.CsvResult
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupAndCsvV2CompatibilityUnitTest {

    @Test
    fun backupJsonCodec_decodesLegacyV1PayloadWithoutNewFields_andValidatorAcceptsSchema1And2() {
        val legacyV1Json = """
            {
              "backupFormatVersion": 1,
              "schemaVersion": 1,
              "exportedAtMillis": 1700000000000,
              "appVersionName": "1.0.3",
              "customers": [
                {
                  "id": 1,
                  "name": "Ahmet Bakkal",
                  "phone": "0532 111 22 33",
                  "isArchived": false,
                  "createdAtMillis": 1700000000000,
                  "updatedAtMillis": 1700000000000
                }
              ],
              "ledgerEntries": [
                {
                  "id": 10,
                  "customerId": 1,
                  "entryType": "DEBT",
                  "signedAmountKurus": 50000,
                  "entryDateMillis": 1700000000000,
                  "dueDateMillis": null,
                  "note": "Eski borç",
                  "reversesEntryId": null,
                  "createdAtMillis": 1700000000000
                },
                {
                  "id": 11,
                  "customerId": 1,
                  "entryType": "PAYMENT",
                  "signedAmountKurus": -20000,
                  "entryDateMillis": 1700000000000,
                  "dueDateMillis": null,
                  "note": "Eski ödeme",
                  "reversesEntryId": null,
                  "createdAtMillis": 1700000000000
                }
              ]
            }
        """.trimIndent()

        val decodedResult = BackupJsonCodec.decode(legacyV1Json)
        assertTrue("Eski v1 yedek JSON çözülebilmelidir: $decodedResult", decodedResult is BackupCryptoResult.Success)
        val payload = (decodedResult as BackupCryptoResult.Success).value

        assertEquals(1, payload.schemaVersion)
        assertEquals(1, payload.customers.size)
        assertEquals(AccountType.INDIVIDUAL, payload.customers[0].accountType)
        assertNull(payload.customers[0].companyTitle)
        assertNull(payload.customers[0].taxOffice)
        assertNull(payload.customers[0].taxNumber)

        assertEquals(2, payload.ledgerEntries.size)
        assertNull(payload.ledgerEntries[0].paymentMethod)
        assertNull(payload.ledgerEntries[1].paymentMethod)

        val validatedV1 = BackupPayloadValidator.validate(payload)
        assertTrue("v1 yedek doğrulamadan geçmelidir: $validatedV1", validatedV1 is BackupCryptoResult.Success)
        assertTrue("Eski v1 yedekte gruplar boş gelmelidir", payload.customerGroups.isEmpty())
        assertNull("Eski v1 yedekte müşteri groupId null gelmelidir", payload.customers[0].groupId)

        val validatedV2 = BackupPayloadValidator.validate(payload.copy(schemaVersion = 2))
        assertTrue("v2 yedek doğrulamadan geçmelidir: $validatedV2", validatedV2 is BackupCryptoResult.Success)

        val validatedV3 = BackupPayloadValidator.validate(payload.copy(schemaVersion = 3))
        assertTrue("v3 yedek doğrulamadan geçmelidir: $validatedV3", validatedV3 is BackupCryptoResult.Success)

        val unsupportedSchema4 = BackupPayloadValidator.validate(payload.copy(schemaVersion = 4))
        assertEquals(
            "schemaVersion >= 4 gelecek sürüm olarak reddedilmelidir",
            BackupCryptoResult.Failure(BackupError.UnsupportedFutureVersion(4)),
            unsupportedSchema4,
        )
    }

    @Test
    fun encryptedBackupV3_roundTripPreservesCustomerGroupsAndGroupIds_andRejectsMissingGroupReference() {
        val group = CustomerGroup(id = 7L, name = "Toptan Müşteriler", createdAtMillis = 1_700_000_000_000L)
        val groupedCustomer = Customer(
            id = 1L,
            name = "Kemal Usta",
            phone = "0532 000 11 22",
            isArchived = false,
            createdAtMillis = 1_700_000_000_000L,
            updatedAtMillis = 1_700_000_000_000L,
            groupId = 7L,
        )
        val ungroupedCustomer = Customer(
            id = 2L,
            name = "Ayşe Hanım",
            phone = null,
            isArchived = false,
            createdAtMillis = 1_700_000_000_000L,
            updatedAtMillis = 1_700_000_000_000L,
            groupId = null,
        )
        val payload = BackupPayload(
            backupFormatVersion = 1,
            schemaVersion = 3,
            exportedAtMillis = 1_700_000_005_000L,
            appVersionName = "1.2.0",
            customerGroups = listOf(group),
            customers = listOf(groupedCustomer, ungroupedCustomer),
            ledgerEntries = emptyList(),
        )

        val encrypted = EncryptedBackupCrypto.encryptBackup(payload, "SifreV3Test!".toCharArray())
        assertTrue(encrypted is BackupCryptoResult.Success)
        val decrypted = EncryptedBackupCrypto.decryptAndValidateBackup(
            (encrypted as BackupCryptoResult.Success).value,
            "SifreV3Test!".toCharArray(),
        )
        assertTrue(decrypted is BackupCryptoResult.Success)
        val restored = (decrypted as BackupCryptoResult.Success).value.payload
        assertEquals(payload, restored)
        assertEquals(listOf(group), restored.customerGroups)
        assertEquals(7L, restored.customers[0].groupId)
        assertNull(restored.customers[1].groupId)

        // Var olmayan gruba referans veren bozuk yedek reddedilmelidir
        val brokenRef = payload.copy(
            customers = listOf(groupedCustomer.copy(groupId = 999L)),
        )
        assertTrue(BackupPayloadValidator.validate(brokenRef) is BackupCryptoResult.Failure)
    }

    @Test
    fun encryptedBackupV2_roundTripPreservesCompanyFieldsAndPaymentMethodsIncludingReversal() {
        val company = Customer(
            id = 1L,
            name = "Mehmet Yılmaz",
            phone = "0533 000 11 22",
            isArchived = false,
            createdAtMillis = 1_700_000_000_000L,
            updatedAtMillis = 1_700_000_000_000L,
            accountType = AccountType.COMPANY,
            companyTitle = "Yılmaz Gıda Ltd. Şti.",
            taxOffice = "Kadıköy",
            taxNumber = "1234567890",
        )
        val payment = LedgerEntry(
            id = 2L,
            customerId = 1L,
            entryType = LedgerEntryType.PAYMENT,
            signedAmountKurus = -15_000L,
            entryDateMillis = 1_700_000_000_000L,
            dueDateMillis = null,
            note = "POS tahsilatı",
            reversesEntryId = null,
            createdAtMillis = 1_700_000_000_000L,
            paymentMethod = PaymentMethod.CARD,
        )
        val reversal = LedgerEntry(
            id = 3L,
            customerId = 1L,
            entryType = LedgerEntryType.REVERSAL,
            signedAmountKurus = 15_000L,
            entryDateMillis = 1_700_000_000_000L,
            dueDateMillis = null,
            note = "Hatalı çekim",
            reversesEntryId = 2L,
            createdAtMillis = 1_700_000_001_000L,
            paymentMethod = PaymentMethod.CARD,
        )
        val payload = BackupPayload(
            backupFormatVersion = 1,
            schemaVersion = 2,
            exportedAtMillis = 1_700_000_002_000L,
            appVersionName = "1.1.0",
            customers = listOf(company),
            ledgerEntries = listOf(payment, reversal),
        )

        val encrypted = EncryptedBackupCrypto.encryptBackup(payload, "TestSifre123!".toCharArray())
        assertTrue(encrypted is BackupCryptoResult.Success)
        val bytes = (encrypted as BackupCryptoResult.Success).value

        val decrypted = EncryptedBackupCrypto.decryptAndValidateBackup(bytes, "TestSifre123!".toCharArray())
        assertTrue(decrypted is BackupCryptoResult.Success)
        val restored = (decrypted as BackupCryptoResult.Success).value.payload

        assertEquals(payload, restored)
        assertEquals(AccountType.COMPANY, restored.customers.first().accountType)
        assertEquals("Yılmaz Gıda Ltd. Şti.", restored.customers.first().companyTitle)
        assertEquals("Kadıköy", restored.customers.first().taxOffice)
        assertEquals("1234567890", restored.customers.first().taxNumber)
        assertEquals(PaymentMethod.CARD, restored.ledgerEntries[0].paymentMethod)
        assertEquals(PaymentMethod.CARD, restored.ledgerEntries[1].paymentMethod)
    }

    @Test
    fun csvExportAndImport_supportsLegacy3ColumnFilesAndRoundTripsNewCompanyAndPaymentMethodColumns() {
        // 1. Eski 3 sütunlu CSV dosyası hatasız içe aktarılır ve Şahıs olarak açılır
        val legacyCsv = "Ad Soyad;Telefon;Bakiye (TL)\r\nAli Veli;0532 111 22 33;125,50\r\n"
        val legacyParsed = CsvCodec.parseCsvBytes(legacyCsv.toByteArray(Charsets.UTF_8))
        assertTrue(legacyParsed is CsvResult.Success)
        val legacyTable = (legacyParsed as CsvResult.Success).value
        val legacyMapping = CsvImportAnalyzer.guessInitialMapping(legacyTable)
        val legacyPreview = CsvImportAnalyzer.analyzeImport(
            table = legacyTable,
            mapping = legacyMapping,
            existingCustomers = emptyList(),
            includeDuplicates = false,
        )
        assertTrue(legacyPreview is CsvResult.Success)
        val legacyCandidate = (legacyPreview as CsvResult.Success).value.toImport.single()
        assertEquals("Ali Veli", legacyCandidate.name)
        assertEquals(12_550L, legacyCandidate.balanceKurus)
        assertEquals(AccountType.INDIVIDUAL, legacyCandidate.accountType)
        assertNull(legacyCandidate.companyTitle)
        assertNull(legacyCandidate.taxOffice)
        assertNull(legacyCandidate.taxNumber)

        // 2. Yeni 8 sütunlu müşteri CSV'si dışa aktarılır ve tekrar içe aktarılınca firma alanlarını korur
        val companyCustomer = Customer(
            id = 1L,
            name = "Ayşe Demir",
            phone = "0535 222 33 44",
            isArchived = false,
            createdAtMillis = 1_000L,
            updatedAtMillis = 1_000L,
            accountType = AccountType.COMPANY,
            companyTitle = "Demir Tekstil Ltd.",
            taxOffice = "Şişli",
            taxNumber = "9876543210",
        )
        val exportedCustomersBytes = CsvExporter.exportCustomersCsv(
            listOf(CustomerWithBalance(companyCustomer, 25_000L)),
        )
        val exportedTableResult = CsvCodec.parseCsvBytes(exportedCustomersBytes)
        assertTrue(exportedTableResult is CsvResult.Success)
        val exportedTable = (exportedTableResult as CsvResult.Success).value
        val newMapping = CsvImportAnalyzer.guessInitialMapping(exportedTable)
        val reimportPreview = CsvImportAnalyzer.analyzeImport(
            table = exportedTable,
            mapping = newMapping,
            existingCustomers = emptyList(),
            includeDuplicates = false,
        )
        assertTrue(reimportPreview is CsvResult.Success)
        val reimported = (reimportPreview as CsvResult.Success).value.toImport.single()
        assertEquals(AccountType.COMPANY, reimported.accountType)
        assertEquals("Demir Tekstil Ltd.", reimported.companyTitle)
        assertEquals("Şişli", reimported.taxOffice)
        assertEquals("9876543210", reimported.taxNumber)

        // 3. Hareket CSV'sinde Ödeme Türü sütunu son sütun olarak yer alır
        val entries = listOf(
            LedgerEntry(
                id = 1L,
                customerId = 1L,
                entryType = LedgerEntryType.DEBT,
                signedAmountKurus = 25_000L,
                entryDateMillis = 1_700_000_000_000L,
                dueDateMillis = null,
                note = "Kumaş",
                reversesEntryId = null,
                createdAtMillis = 1_000L,
                paymentMethod = null,
            ),
            LedgerEntry(
                id = 2L,
                customerId = 1L,
                entryType = LedgerEntryType.PAYMENT,
                signedAmountKurus = -10_000L,
                entryDateMillis = 1_700_000_000_000L,
                dueDateMillis = null,
                note = "EFT ödemesi",
                reversesEntryId = null,
                createdAtMillis = 2_000L,
                paymentMethod = PaymentMethod.BANK_TRANSFER,
            ),
        )
        val entriesCsvText = String(CsvExporter.exportLedgerEntriesCsv(listOf(companyCustomer), entries), Charsets.UTF_8)
            .removePrefix("\uFEFF")
        val lines = entriesCsvText.split("\r\n").filter { it.isNotEmpty() }
        assertEquals(
            "Kayıt No;Müşteri Adı;Müşteri Durumu;İşlem Türü;Tutar (TL);İşlem Tarihi;Vade Tarihi;Açıklama;İptal Edilen Kayıt No;Ödeme Türü",
            lines[0],
        )
        assertTrue(lines[1].endsWith(";"))
        assertTrue(lines[2].endsWith(";Havale/EFT"))
    }
}
