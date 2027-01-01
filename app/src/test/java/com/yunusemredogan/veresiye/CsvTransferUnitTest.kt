package com.yunusemredogan.veresiye

import androidx.lifecycle.SavedStateHandle
import com.yunusemredogan.veresiye.data.backup.BackupDestinationCheckResult
import com.yunusemredogan.veresiye.data.csv.CsvFileGateway
import com.yunusemredogan.veresiye.domain.csv.CsvCodec
import com.yunusemredogan.veresiye.domain.csv.CsvColumnMapping
import com.yunusemredogan.veresiye.domain.csv.CsvDelimiter
import com.yunusemredogan.veresiye.domain.csv.CsvEncoding
import com.yunusemredogan.veresiye.domain.csv.CsvErrorReason
import com.yunusemredogan.veresiye.domain.csv.CsvExportType
import com.yunusemredogan.veresiye.domain.csv.CsvExporter
import com.yunusemredogan.veresiye.domain.csv.CsvImportAnalyzer
import com.yunusemredogan.veresiye.domain.csv.CsvImportCandidate
import com.yunusemredogan.veresiye.domain.csv.CsvResult
import com.yunusemredogan.veresiye.domain.csv.CsvSkippedReason
import com.yunusemredogan.veresiye.domain.csv.CsvTransferError
import com.yunusemredogan.veresiye.domain.csv.SignedBalanceParseResult
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.repository.CsvExportSnapshot
import com.yunusemredogan.veresiye.domain.repository.LedgerCsvStore
import com.yunusemredogan.veresiye.domain.repository.LedgerRecordCounts
import com.yunusemredogan.veresiye.ui.csv.CsvDialogStep
import com.yunusemredogan.veresiye.ui.csv.CsvTransferViewModel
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

@OptIn(ExperimentalCoroutinesApi::class)
class CsvTransferUnitTest {

    @Test
    fun exportCustomersCsv_writesUtf8BomSemicolonCommaDecimalsAndFormulaProtection() {
        val customers = listOf(
            CustomerWithBalance(
                customer = Customer(
                    id = 1L,
                    name = "Şükran Öztürk",
                    phone = "+90 532 123 45 67",
                    isArchived = false,
                    createdAtMillis = 100L,
                    updatedAtMillis = 100L,
                ),
                balanceKurus = 125_50L,
            ),
            CustomerWithBalance(
                customer = Customer(
                    id = 2L,
                    name = "=CMD('calc')",
                    phone = "0533 000 11 22",
                    isArchived = false,
                    createdAtMillis = 100L,
                    updatedAtMillis = 100L,
                ),
                balanceKurus = -50_25L,
            ),
            CustomerWithBalance(
                customer = Customer(
                    id = 3L,
                    name = "Arşivli Müşteri",
                    phone = null,
                    isArchived = true,
                    createdAtMillis = 100L,
                    updatedAtMillis = 100L,
                ),
                balanceKurus = 0L,
            ),
        )

        val bytes = CsvExporter.exportCustomersCsv(customers)
        // UTF-8 BOM kontrolü
        assertArrayEquals(
            CsvCodec.UTF8_BOM,
            bytes.copyOfRange(0, 3),
        )

        val text = String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        assertTrue(text.startsWith("Ad Soyad;Telefon;Bakiye (TL);Durum;Hesap Türü;Firma Unvanı;Vergi Dairesi;Vergi No;Grup\r\n"))
        // +90 ile başlayan telefon metin alanı olduğu için tek tırnakla korunur
        assertTrue(text.contains("Şükran Öztürk;'+90 532 123 45 67;125,50;Aktif;Şahıs;;;;\r\n"))
        // = ile başlayan müşteri adı formül enjeksiyonuna karşı korunur, ancak eksi bakiye sayı olarak kalır!
        assertTrue(text.contains("'=CMD('calc');0533 000 11 22;-50,25;Aktif;Şahıs;;;;\r\n"))
        // Arşivli müşteri durumu doğru yazılır
        assertTrue(text.contains("Arşivli Müşteri;;0,00;Arşivli;Şahıs;;;;\r\n"))
    }

    @Test
    fun formulaInjectionNeutralization_coversAllTriggerCharsAndLeadingSpaces_whileNumbersStayNumeric() {
        assertEquals("'=SUM(A1)", CsvCodec.neutralizeTextForExport("=SUM(A1)"))
        assertEquals("'+90532", CsvCodec.neutralizeTextForExport("+90532"))
        assertEquals("'-100", CsvCodec.neutralizeTextForExport("-100"))
        assertEquals("'@user", CsvCodec.neutralizeTextForExport("@user"))
        assertEquals("'\tsekme", CsvCodec.neutralizeTextForExport("\tsekme"))
        assertEquals("'\rsatir", CsvCodec.neutralizeTextForExport("\rsatir"))
        assertEquals("'\nsatir", CsvCodec.neutralizeTextForExport("\nsatir"))
        assertEquals("'  =gizli", CsvCodec.neutralizeTextForExport("  =gizli"))
        assertEquals("Ahmet Yılmaz", CsvCodec.neutralizeTextForExport("Ahmet Yılmaz"))

        // Sayı sütunu asla tek tırnak almaz
        assertEquals("-125,50", CsvCodec.formatNumericCell("-125,50"))
        assertEquals("-0,05", CsvCodec.formatKurusAsTurkishCsvDecimal(-5L))
    }

    @Test
    fun unescapeImportedFormulaPrefix_stripsQuoteOnlyBeforeFormulaTriggerChars_andPreservesNormalApostrophes() {
        // Kaldırılması gerekenler (formül korumasının eklediği baştaki ')
        assertEquals("+90 532 123 45 67", CsvCodec.unescapeImportedFormulaPrefix("'+90 532 123 45 67"))
        assertEquals("=CMD()", CsvCodec.unescapeImportedFormulaPrefix("'=CMD()"))
        assertEquals("-Deneme", CsvCodec.unescapeImportedFormulaPrefix("'-Deneme"))
        assertEquals("@hesap", CsvCodec.unescapeImportedFormulaPrefix("'@hesap"))
        assertEquals("\tsekme", CsvCodec.unescapeImportedFormulaPrefix("'\tsekme"))
        assertEquals("\rsatir", CsvCodec.unescapeImportedFormulaPrefix("'\rsatir"))
        assertEquals("\nsatir", CsvCodec.unescapeImportedFormulaPrefix("'\nsatir"))

        // Korunması gerekenler (adın parçası olan diğer baştaki tek tırnaklar)
        assertEquals("'Ali", CsvCodec.unescapeImportedFormulaPrefix("'Ali"))
        assertEquals("'O'Connor", CsvCodec.unescapeImportedFormulaPrefix("'O'Connor"))
        assertEquals("'123", CsvCodec.unescapeImportedFormulaPrefix("'123"))
        assertEquals("''çift", CsvCodec.unescapeImportedFormulaPrefix("''çift"))
        assertEquals("'", CsvCodec.unescapeImportedFormulaPrefix("'"))
        assertEquals("Ahmet'in Yeri", CsvCodec.unescapeImportedFormulaPrefix("Ahmet'in Yeri"))
    }

    @Test
    fun exportCustomersCsv_importedIntoEmptyLedger_preservesNamesPhonesAndBalancesExactly() {
        val original = listOf(
            CustomerWithBalance(
                customer = Customer(1L, "Ahmet \"Bakkal\" Yılmaz", "+90 532 123 45 67", false, 1L, 1L),
                balanceKurus = 154_75L,
            ),
            CustomerWithBalance(
                customer = Customer(2L, "'Ali O'Connor", "+90 555 987 65 43", false, 1L, 1L),
                balanceKurus = -42_50L,
            ),
            CustomerWithBalance(
                customer = Customer(3L, "Şükrü Çiçek; A.Ş.", "0212 444 00 00", false, 1L, 1L),
                balanceKurus = 0L,
            ),
            CustomerWithBalance(
                customer = Customer(4L, "@Özel Müşteri", null, false, 1L, 1L),
                balanceKurus = 1_250_00L,
            ),
        )

        val exportedBytes = CsvExporter.exportCustomersCsv(original)
        val parsed = CsvCodec.parseCsvBytes(exportedBytes)
        assertTrue(parsed is CsvResult.Success)
        val table = (parsed as CsvResult.Success).value
        assertEquals(CsvEncoding.UTF_8_BOM, table.encoding)
        assertEquals(CsvDelimiter.SEMICOLON, table.delimiter)

        val mapping = CsvImportAnalyzer.guessInitialMapping(table)
        assertTrue(mapping.hasHeaderRow)
        assertEquals(0, mapping.nameColumnIndex)
        assertEquals(1, mapping.phoneColumnIndex)
        assertEquals(2, mapping.balanceColumnIndex)

        val previewResult = CsvImportAnalyzer.analyzeImport(
            table = table,
            mapping = mapping,
            existingCustomers = emptyList(),
            includeDuplicates = false,
        )
        assertTrue(previewResult is CsvResult.Success)
        val preview = (previewResult as CsvResult.Success).value
        assertEquals(4, preview.importableCount)
        assertEquals(0, preview.skippedCount)
        assertEquals(0, preview.invalidCount)

        val importedByName = preview.toImport.associateBy { it.name }
        assertEquals(original.size, importedByName.size)
        for (item in original) {
            val imported = importedByName[item.customer.name]
            assertNotNull("Müşteri birebir eşleşmeli: ${item.customer.name}", imported)
            assertEquals(item.customer.phone, imported!!.phone)
            assertEquals(item.balanceKurus, imported.balanceKurus)
        }
    }

    @Test
    fun exportLedgerEntriesCsv_includesAllEntriesArchivedCustomersRefundsAndReversals() {
        val customers = listOf(
            Customer(1L, "Ayşe Demir", null, false, 1L, 1L),
            Customer(2L, "Veli Kaya", null, true, 1L, 1L),
        )
        val entries = listOf(
            LedgerEntry(
                id = 10L,
                customerId = 1L,
                entryType = LedgerEntryType.DEBT,
                signedAmountKurus = 200_00L,
                entryDateMillis = 1_700_000_000_000L,
                dueDateMillis = 1_700_604_800_000L,
                note = "=Un; şeker\n2. satır",
                reversesEntryId = null,
                createdAtMillis = 10L,
            ),
            LedgerEntry(
                id = 11L,
                customerId = 1L,
                entryType = LedgerEntryType.PAYMENT,
                signedAmountKurus = -250_00L,
                entryDateMillis = 1_700_086_400_000L,
                dueDateMillis = null,
                note = "Nakit",
                reversesEntryId = null,
                createdAtMillis = 20L,
            ),
            LedgerEntry(
                id = 12L,
                customerId = 1L,
                entryType = LedgerEntryType.DEBT,
                signedAmountKurus = 50_00L,
                entryDateMillis = 1_700_172_800_000L,
                dueDateMillis = null,
                note = "Para iadesi",
                reversesEntryId = null,
                createdAtMillis = 30L,
            ),
            LedgerEntry(
                id = 13L,
                customerId = 2L,
                entryType = LedgerEntryType.REVERSAL,
                signedAmountKurus = -10_00L,
                entryDateMillis = 1_700_259_200_000L,
                dueDateMillis = null,
                note = "Düzeltme iptali",
                reversesEntryId = 5L,
                createdAtMillis = 40L,
            ),
        )

        val bytes = CsvExporter.exportLedgerEntriesCsv(customers, entries)
        val parsed = (CsvCodec.parseCsvBytes(bytes) as CsvResult.Success).value
        assertEquals(5, parsed.rows.size) // başlık + 4 hareket

        // Çok satırlı ve ';' içeren not tırnaklı RFC 4180 olarak eksiksiz çözülmeli
        val firstDataRow = parsed.rows[1]
        assertEquals("10", firstDataRow[0])
        assertEquals("Ayşe Demir", firstDataRow[1])
        assertEquals("Aktif", firstDataRow[2])
        assertEquals("Borç", firstDataRow[3])
        assertEquals("200,00", firstDataRow[4])
        assertEquals("'=Un; şeker\n2. satır", firstDataRow[7])

        // Tahsilat negatif sayı olarak kalmalı
        assertEquals("-250,00", parsed.rows[2][4])
        // Para iadesi ayrı etiketlenmeli
        assertEquals("Para İadesi", parsed.rows[3][3])
        // Arşivli müşteri iptal kaydı ve referans numarası yer almalı
        assertEquals("Arşivli", parsed.rows[4][2])
        assertEquals("İptal Kaydı", parsed.rows[4][3])
        assertEquals("-10,00", parsed.rows[4][4])
        assertEquals("5", parsed.rows[4][8])
    }

    @Test
    fun parseCsvBytes_supportsWindows1254CommaTabQuotedAndMultilineFields() {
        val win1254 = Charset.forName("windows-1254")
        val rawText = "Ad Soyad,Telefon,Bakiye\r\n\"İbrahim, Şahin\",0532 111 22 33,\"125,50\"\r\n\"Gülşah\nÖztürk\",0533 222 33 44,\"-40,00\"\r\n"
        val bytes = rawText.toByteArray(win1254)

        val result = CsvCodec.parseCsvBytes(bytes)
        assertTrue(result is CsvResult.Success)
        val table = (result as CsvResult.Success).value
        assertEquals(CsvEncoding.WINDOWS_1254, table.encoding)
        assertEquals(CsvDelimiter.COMMA, table.delimiter)
        assertEquals(3, table.rows.size)
        assertEquals("İbrahim, Şahin", table.rows[1][0])
        assertEquals("125,50", table.rows[1][2])
        assertEquals("Gülşah\nÖztürk", table.rows[2][0])
        assertEquals(listOf(1, 2, 3), table.rowStartLineNumbers)

        // Sekme (TAB) ayracı
        val tabBytes = "Ad\tTelefon\tBakiye\nÇağrı\t0500\t10,00\n".toByteArray(StandardCharsets.UTF_8)
        val tabTable = (CsvCodec.parseCsvBytes(tabBytes) as CsvResult.Success).value
        assertEquals(CsvEncoding.UTF_8, tabTable.encoding)
        assertEquals(CsvDelimiter.TAB, tabTable.delimiter)
        assertEquals("Çağrı", tabTable.rows[1][0])
    }

    @Test
    fun parseSignedDevirBalanceKurus_rejectsAmbiguousAmountsAndHandlesZeroPositiveNegative() {
        // Geçerliler
        assertEquals(SignedBalanceParseResult.Valid(0L), CsvImportAnalyzer.parseSignedDevirBalanceKurus(null))
        assertEquals(SignedBalanceParseResult.Valid(0L), CsvImportAnalyzer.parseSignedDevirBalanceKurus(""))
        assertEquals(SignedBalanceParseResult.Valid(0L), CsvImportAnalyzer.parseSignedDevirBalanceKurus("0"))
        assertEquals(SignedBalanceParseResult.Valid(0L), CsvImportAnalyzer.parseSignedDevirBalanceKurus("0,00"))
        assertEquals(SignedBalanceParseResult.Valid(0L), CsvImportAnalyzer.parseSignedDevirBalanceKurus("-0,00"))
        assertEquals(SignedBalanceParseResult.Valid(125_50L), CsvImportAnalyzer.parseSignedDevirBalanceKurus("125,50"))
        assertEquals(SignedBalanceParseResult.Valid(1_250_00L), CsvImportAnalyzer.parseSignedDevirBalanceKurus("1.250,00 TL"))
        assertEquals(SignedBalanceParseResult.Valid(-125_50L), CsvImportAnalyzer.parseSignedDevirBalanceKurus("-125,50"))
        assertEquals(SignedBalanceParseResult.Valid(-1_250_00L), CsvImportAnalyzer.parseSignedDevirBalanceKurus("-1.250 ₺"))

        // Belirsiz / hatalılar ASLA tahmin edilmemeli
        assertEquals(
            SignedBalanceParseResult.Invalid(CsvErrorReason.AMBIGUOUS_AMOUNT_USE_COMMA),
            CsvImportAnalyzer.parseSignedDevirBalanceKurus("12.50"),
        )
        assertEquals(
            SignedBalanceParseResult.Invalid(CsvErrorReason.AMBIGUOUS_AMOUNT_USE_COMMA),
            CsvImportAnalyzer.parseSignedDevirBalanceKurus("-12.50"),
        )
        assertEquals(
            SignedBalanceParseResult.Invalid(CsvErrorReason.AMBIGUOUS_AMOUNT_USE_COMMA),
            CsvImportAnalyzer.parseSignedDevirBalanceKurus("0.5"),
        )
        assertEquals(
            SignedBalanceParseResult.Invalid(CsvErrorReason.INVALID_AMOUNT_FORMAT),
            CsvImportAnalyzer.parseSignedDevirBalanceKurus("0.500"),
        )
        assertEquals(
            SignedBalanceParseResult.Invalid(CsvErrorReason.AMOUNT_TOO_MANY_DECIMALS),
            CsvImportAnalyzer.parseSignedDevirBalanceKurus("12,555"),
        )
        assertEquals(
            SignedBalanceParseResult.Invalid(CsvErrorReason.INVALID_AMOUNT_FORMAT),
            CsvImportAnalyzer.parseSignedDevirBalanceKurus("+100"),
        )
        assertEquals(
            SignedBalanceParseResult.Invalid(CsvErrorReason.INVALID_AMOUNT_FORMAT),
            CsvImportAnalyzer.parseSignedDevirBalanceKurus("- 50"),
        )
        assertEquals(
            SignedBalanceParseResult.Invalid(CsvErrorReason.INVALID_AMOUNT_FORMAT),
            CsvImportAnalyzer.parseSignedDevirBalanceKurus("abc"),
        )
    }

    @Test
    fun analyzeImport_skipsExistingActiveArchivedAndInFileDuplicatesByDefault_andAllowsToggle() {
        val csv = """
            Ad Soyad;Telefon;Bakiye (TL)
            İsmail Kaya;0532 111 11 11;100,00
            ARŞİVLİ VELİ;0532 222 22 22;50,00
            Yeni Müşteri;0532 333 33 33;-25,00
            yeni müşteri;0532 444 44 44;10,00
            Hatalı Tutar;0532 555 55 55;12.50
            ;0532 666 66 66;0
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val table = (CsvCodec.parseCsvBytes(csv) as CsvResult.Success).value
        val mapping = CsvImportAnalyzer.guessInitialMapping(table)
        val existing = listOf(
            Customer(1L, "ismail kaya", null, isArchived = false, 1L, 1L),
            Customer(2L, "Arşivli Veli", null, isArchived = true, 1L, 1L),
        )

        // Varsayılan: aynı isimdekiler atlanır
        val skippedPreview = (
            CsvImportAnalyzer.analyzeImport(
                table = table,
                mapping = mapping,
                existingCustomers = existing,
                includeDuplicates = false,
            ) as CsvResult.Success
        ).value

        assertEquals(1, skippedPreview.importableCount)
        assertEquals("Yeni Müşteri", skippedPreview.toImport.single().name)
        assertEquals(-25_00L, skippedPreview.toImport.single().balanceKurus)
        assertEquals(0L, skippedPreview.totalPositiveDebtKurus)
        assertEquals(25_00L, skippedPreview.totalNegativeCreditKurus)

        assertEquals(3, skippedPreview.skippedCount)
        assertEquals(2, skippedPreview.skippedDuplicates[0].sourceLineNumber)
        assertEquals(CsvSkippedReason.DUPLICATE_EXISTING_CUSTOMER, skippedPreview.skippedDuplicates[0].reason)
        assertEquals(3, skippedPreview.skippedDuplicates[1].sourceLineNumber)
        assertEquals(CsvSkippedReason.DUPLICATE_EXISTING_CUSTOMER, skippedPreview.skippedDuplicates[1].reason)
        assertEquals(5, skippedPreview.skippedDuplicates[2].sourceLineNumber)
        assertEquals(CsvSkippedReason.DUPLICATE_IN_FILE, skippedPreview.skippedDuplicates[2].reason)

        assertEquals(2, skippedPreview.invalidCount)
        assertEquals(6, skippedPreview.invalidRows[0].sourceLineNumber)
        assertEquals(CsvErrorReason.AMBIGUOUS_AMOUNT_USE_COMMA, skippedPreview.invalidRows[0].reason)
        assertEquals(7, skippedPreview.invalidRows[1].sourceLineNumber)
        assertEquals(CsvErrorReason.BLANK_NAME, skippedPreview.invalidRows[1].reason)

        // Kullanıcı "Aynı isimdekileri de ekle" açarsa 4 geçerli satırın tamamı eklenir, hatalılar yine reddedilir
        val includedPreview = (
            CsvImportAnalyzer.analyzeImport(
                table = table,
                mapping = mapping,
                existingCustomers = existing,
                includeDuplicates = true,
            ) as CsvResult.Success
        ).value

        assertEquals(4, includedPreview.importableCount)
        assertEquals(0, includedPreview.skippedCount)
        assertEquals(2, includedPreview.invalidCount)
        assertEquals(160_00L, includedPreview.totalPositiveDebtKurus)
        assertEquals(25_00L, includedPreview.totalNegativeCreditKurus)
    }

    @Test
    fun limits_rejectsOver5MbFileAndOver5000DataRows() {
        // 5 MB + 1 bayt akıştan reddedilmeli
        val overLimit = ByteArray(CsvCodec.MAX_CSV_FILE_SIZE_BYTES + 1) { 'a'.code.toByte() }
        val streamResult = CsvCodec.readBoundedCsvStream(ByteArrayInputStream(overLimit))
        assertEquals(CsvResult.Failure(CsvTransferError.FileTooLarge), streamResult)

        // 5.000 veri satırı + 1 başlık satırı -> kabul edilmeli
        val okBuilder = StringBuilder("Ad;Telefon;Bakiye\n")
        for (i in 1..CsvCodec.MAX_CSV_DATA_ROWS) {
            okBuilder.append("Musteri ").append(i).append(";;0\n")
        }
        val okParsed = CsvCodec.parseCsvBytes(okBuilder.toString().toByteArray(StandardCharsets.UTF_8))
        assertTrue(okParsed is CsvResult.Success)
        val okTable = (okParsed as CsvResult.Success).value
        val okPreview = CsvImportAnalyzer.analyzeImport(
            table = okTable,
            mapping = CsvColumnMapping(0, 1, 2, hasHeaderRow = true),
            existingCustomers = emptyList(),
            includeDuplicates = false,
        )
        assertTrue(okPreview is CsvResult.Success)
        assertEquals(CsvCodec.MAX_CSV_DATA_ROWS, (okPreview as CsvResult.Success).value.importableCount)

        // Başlık satırı kapalıysa 5.001 veri satırı reddedilmeli
        val noHeaderPreview = CsvImportAnalyzer.analyzeImport(
            table = okTable,
            mapping = CsvColumnMapping(0, 1, 2, hasHeaderRow = false),
            existingCustomers = emptyList(),
            includeDuplicates = false,
        )
        assertEquals(CsvResult.Failure(CsvTransferError.TooManyRows), noHeaderPreview)

        // 5.001 veri satırı + başlık -> parse aşamasında reddedilmeli
        okBuilder.append("Musteri 5001;;0\n")
        val tooManyParsed = CsvCodec.parseCsvBytes(okBuilder.toString().toByteArray(StandardCharsets.UTF_8))
        assertEquals(CsvResult.Failure(CsvTransferError.TooManyRows), tooManyParsed)
    }

    @Test
    fun viewModel_nonEmptyOrUnverifiableExportFile_isNeverWrittenAndNeverDeleted() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val fakeGateway = FakeCsvFileGateway(
                destinationCheck = BackupDestinationCheckResult.NonEmptyExistingFile,
            )
            val vm = CsvTransferViewModel(
                savedStateHandle = SavedStateHandle(),
                fileGateway = fakeGateway,
                ioDispatcher = dispatcher,
            )

            vm.prepareExportPicker(CsvExportType.CUSTOMERS)
            vm.onExportDestinationSelected("content://existing/file.csv")
            advanceUntilIdle()

            assertEquals(R.string.error_backup_existing_file_not_empty, vm.uiState.value.destinationRejectedMessageRes)
            assertEquals(CsvDialogStep.Idle, vm.uiState.value.step)
            assertEquals(0, fakeGateway.writeCalls)
            assertEquals(0, fakeGateway.deleteCalls)

            // Boyut doğrulanamayan dosya da asla yazılmaz ve silinmez
            fakeGateway.destinationCheck = BackupDestinationCheckResult.Unverifiable
            vm.prepareExportPicker(CsvExportType.LEDGER_ENTRIES)
            vm.onExportDestinationSelected("content://unknown/file.csv")
            advanceUntilIdle()

            assertEquals(R.string.error_backup_destination_unverifiable, vm.uiState.value.destinationRejectedMessageRes)
            assertEquals(0, fakeGateway.writeCalls)
            assertEquals(0, fakeGateway.deleteCalls)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun viewModel_processDeathRestoresExportAndImportStateSafely() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val savedState = SavedStateHandle()
            val fakeGateway = FakeCsvFileGateway(
                destinationCheck = BackupDestinationCheckResult.ConfirmedEmpty,
            )
            val fakeStore = FakeLedgerCsvStore()

            // Süreç yeniden başlatmadan önce dosya seçildi ve boşluğu doğrulandı
            val vm1 = CsvTransferViewModel(
                savedStateHandle = savedState,
                fileGateway = fakeGateway,
                ioDispatcher = dispatcher,
            )
            vm1.prepareExportPicker(CsvExportType.CUSTOMERS)
            vm1.onExportDestinationSelected("content://new/empty.csv")
            advanceUntilIdle()
            assertTrue(vm1.uiState.value.step is CsvDialogStep.PendingExportExecution)

            // Yeni ViewModel aynı SavedStateHandle ile oluşturulduğunda adımı geri yükler ve tamamlar
            val vm2 = CsvTransferViewModel(
                savedStateHandle = savedState,
                fileGateway = fakeGateway,
                ioDispatcher = dispatcher,
            )
            assertTrue(vm2.uiState.value.step is CsvDialogStep.PendingExportExecution)
            vm2.continuePendingWorkflowIfNeeded(fakeStore)
            advanceUntilIdle()

            assertEquals(1, fakeGateway.writeCalls)
            assertEquals(CsvDialogStep.Idle, vm2.uiState.value.step)
            assertEquals(R.string.msg_csv_export_customers_success, vm2.uiState.value.statusMessage?.messageRes)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun viewModel_dbReadFailureDuringImport_abortsWithoutDefaultingToZero() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val fakeGateway = FakeCsvFileGateway(
                readResult = CsvResult.Success("Ad;Telefon;Bakiye\nAli;0532;10,00".toByteArray()),
            )
            val failingStore = FakeLedgerCsvStore(
                failCountRead = true,
                failDuplicateRead = true,
            )
            val vm = CsvTransferViewModel(
                savedStateHandle = SavedStateHandle(),
                fileGateway = fakeGateway,
                ioDispatcher = dispatcher,
            )

            // 1. İçe aktarma başlangıcında kayıt sayısı okunamazsa ASLA 0 kabul edilmez
            vm.requestImportStart(failingStore)
            advanceUntilIdle()
            assertEquals(CsvDialogStep.Idle, vm.uiState.value.step)
            assertEquals(R.string.error_csv_db_read_failed, vm.uiState.value.errorDialogMessageRes)

            // 2. Kaynak dosya seçildikten sonra mevcut müşteri listesi okunamazsa durdurulur
            vm.dismissErrorDialog()
            vm.onImportSourceSelected("content://pick/customers.csv")
            vm.continuePendingWorkflowIfNeeded(failingStore)
            advanceUntilIdle()
            assertEquals(CsvDialogStep.Idle, vm.uiState.value.step)
            assertEquals(R.string.error_csv_db_read_failed, vm.uiState.value.errorDialogMessageRes)
            assertEquals(0, failingStore.importCalls)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun viewModel_exportWriteFailureOnVerifiedEmptyFile_cleansUpOrShowsCleanupWarning() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val fakeGateway = FakeCsvFileGateway(
                destinationCheck = BackupDestinationCheckResult.ConfirmedEmpty,
                writeResult = CsvResult.Failure(CsvTransferError.IoFailure),
                deleteSucceeds = false,
            )
            val vm = CsvTransferViewModel(
                savedStateHandle = SavedStateHandle(),
                fileGateway = fakeGateway,
                ioDispatcher = dispatcher,
            )

            vm.prepareExportPicker(CsvExportType.CUSTOMERS)
            vm.onExportDestinationSelected("content://new/empty.csv")
            advanceUntilIdle()
            vm.continuePendingWorkflowIfNeeded(FakeLedgerCsvStore())
            advanceUntilIdle()

            assertEquals(1, fakeGateway.deleteCalls)
            assertTrue(vm.uiState.value.showCleanupWarningDialog)
            assertEquals(R.string.error_csv_io_failure, vm.uiState.value.errorDialogMessageRes)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun ledgerEntriesExportCsv_isRejectedBeforeMapping_whileCustomersAndTemplateAreAccepted() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val customers = listOf(
                Customer(1L, "Ahmet Yılmaz", "+90 532 111 22 33", false, 1L, 1L),
            )
            val entries = listOf(
                LedgerEntry(
                    id = 10L,
                    customerId = 1L,
                    entryType = LedgerEntryType.DEBT,
                    signedAmountKurus = 150_00L,
                    entryDateMillis = 1_700_000_000_000L,
                    dueDateMillis = null,
                    note = "Un",
                    reversesEntryId = null,
                    createdAtMillis = 10L,
                ),
            )
            val ledgerCsvBytes = CsvExporter.exportLedgerEntriesCsv(customers, entries)
            val customersCsvBytes = CsvExporter.exportCustomersCsv(
                listOf(CustomerWithBalance(customers.single(), 150_00L)),
            )
            val templateCsvBytes = CsvExporter.exportImportTemplateCsv()

            // 1. Domain katmanı: hareket CSV'si hem hasHeaderRow=true hem hasHeaderRow=false için reddedilmeli
            val ledgerTable = (CsvCodec.parseCsvBytes(ledgerCsvBytes) as CsvResult.Success).value
            assertTrue(CsvImportAnalyzer.isLedgerEntriesExportTable(ledgerTable))
            assertEquals(
                CsvResult.Failure(CsvTransferError.LedgerEntriesFileNotAllowed),
                CsvImportAnalyzer.analyzeImport(
                    table = ledgerTable,
                    mapping = CsvColumnMapping(1, null, 4, hasHeaderRow = true),
                    existingCustomers = emptyList(),
                    includeDuplicates = false,
                ),
            )
            assertEquals(
                CsvResult.Failure(CsvTransferError.LedgerEntriesFileNotAllowed),
                CsvImportAnalyzer.analyzeImport(
                    table = ledgerTable,
                    mapping = CsvColumnMapping(1, null, 4, hasHeaderRow = false),
                    existingCustomers = emptyList(),
                    includeDuplicates = false,
                ),
            )

            // 2. ViewModel akışı: hareket CSV'si sütun eşleştirmeye geçmeden durdurulmalı
            val fakeStore = FakeLedgerCsvStore()
            val ledgerVm = CsvTransferViewModel(
                savedStateHandle = SavedStateHandle(),
                fileGateway = FakeCsvFileGateway(readResult = CsvResult.Success(ledgerCsvBytes)),
                ioDispatcher = dispatcher,
            )
            ledgerVm.onImportSourceSelected("content://pick/veresiye-hareketler.csv")
            ledgerVm.continuePendingWorkflowIfNeeded(fakeStore)
            advanceUntilIdle()

            assertEquals(CsvDialogStep.Idle, ledgerVm.uiState.value.step)
            assertEquals(
                R.string.error_csv_ledger_entries_not_allowed,
                ledgerVm.uiState.value.errorDialogMessageRes,
            )
            assertEquals(0, fakeStore.importCalls)

            // 3. Müşteri listesi CSV'si kabul edilip sütun eşleştirme adımına geçmeli
            val customersTable = (CsvCodec.parseCsvBytes(customersCsvBytes) as CsvResult.Success).value
            assertFalse(CsvImportAnalyzer.isLedgerEntriesExportTable(customersTable))
            val customersVm = CsvTransferViewModel(
                savedStateHandle = SavedStateHandle(),
                fileGateway = FakeCsvFileGateway(readResult = CsvResult.Success(customersCsvBytes)),
                ioDispatcher = dispatcher,
            )
            customersVm.onImportSourceSelected("content://pick/veresiye-musteriler.csv")
            customersVm.continuePendingWorkflowIfNeeded(fakeStore)
            advanceUntilIdle()

            assertTrue(customersVm.uiState.value.step is CsvDialogStep.ImportColumnMapping)
            assertNull(customersVm.uiState.value.errorDialogMessageRes)

            // 4. Örnek boş şablon CSV'si kabul edilip sütun eşleştirme adımına geçmeli
            val templateTable = (CsvCodec.parseCsvBytes(templateCsvBytes) as CsvResult.Success).value
            assertFalse(CsvImportAnalyzer.isLedgerEntriesExportTable(templateTable))
            val templateVm = CsvTransferViewModel(
                savedStateHandle = SavedStateHandle(),
                fileGateway = FakeCsvFileGateway(readResult = CsvResult.Success(templateCsvBytes)),
                ioDispatcher = dispatcher,
            )
            templateVm.onImportSourceSelected("content://pick/veresiye-ornek-sablon.csv")
            templateVm.continuePendingWorkflowIfNeeded(fakeStore)
            advanceUntilIdle()

            assertTrue(templateVm.uiState.value.step is CsvDialogStep.ImportColumnMapping)
            assertNull(templateVm.uiState.value.errorDialogMessageRes)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakeCsvFileGateway(
        var destinationCheck: BackupDestinationCheckResult = BackupDestinationCheckResult.ConfirmedEmpty,
        var writeResult: CsvResult<Unit> = CsvResult.Success(Unit),
        var readResult: CsvResult<ByteArray> = CsvResult.Failure(CsvTransferError.EmptyFile),
        var deleteSucceeds: Boolean = true,
    ) : CsvFileGateway {
        var writeCalls = 0
        var deleteCalls = 0
        var lastWrittenBytes: ByteArray? = null

        override fun checkDestinationIsEmpty(uriString: String): BackupDestinationCheckResult = destinationCheck

        override fun writeCsvBytes(uriString: String, bytes: ByteArray): CsvResult<Unit> {
            writeCalls++
            lastWrittenBytes = bytes
            return writeResult
        }

        override fun readBoundedCsvBytes(uriString: String): CsvResult<ByteArray> = readResult

        override fun deleteDocumentSafe(uriString: String): Boolean {
            deleteCalls++
            return deleteSucceeds
        }
    }

    private class FakeLedgerCsvStore(
        private val failCountRead: Boolean = false,
        private val failDuplicateRead: Boolean = false,
    ) : LedgerCsvStore {
        var importCalls = 0

        override suspend fun readExportSnapshot(): CsvExportSnapshot {
            return CsvExportSnapshot(
                customers = emptyList(),
                customersWithBalance = emptyList(),
                entries = emptyList(),
            )
        }

        override suspend fun getAllCustomersForDuplicateCheck(): List<Customer> {
            if (failDuplicateRead) throw IllegalStateException("DB read failed")
            return emptyList()
        }

        override suspend fun getAllGroupsForCsv(): List<CustomerGroup> = emptyList()

        override suspend fun getCurrentRecordCountsForCsv(): LedgerRecordCounts {
            if (failCountRead) throw IllegalStateException("DB count failed")
            return LedgerRecordCounts(customerCount = 2, entryCount = 5)
        }

        override suspend fun importCsvCustomersAtomic(
            candidates: List<CsvImportCandidate>,
            entryDateUtcMidnightMillis: Long,
            nowMillis: Long,
        ): Int {
            importCalls++
            return candidates.size
        }
    }
}
