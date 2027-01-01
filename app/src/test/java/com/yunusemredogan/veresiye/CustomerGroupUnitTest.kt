package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.domain.csv.CsvCodec
import com.yunusemredogan.veresiye.domain.csv.CsvExporter
import com.yunusemredogan.veresiye.domain.csv.CsvImportAnalyzer
import com.yunusemredogan.veresiye.domain.csv.CsvResult
import com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidationError
import com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidationResult
import com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidator
import com.yunusemredogan.veresiye.domain.logic.CustomerSearchFilter
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class CustomerGroupUnitTest {

    @Test
    fun validator_enforcesBlankMaxLengthAndTurkishCaseInsensitiveUniqueness() {
        val existing = listOf(
            CustomerGroup(id = 1L, name = "İstanbul Toptan", createdAtMillis = 1_000L),
            CustomerGroup(id = 2L, name = "Perakende", createdAtMillis = 2_000L),
        )

        assertEquals(
            CustomerGroupValidationResult.Invalid(CustomerGroupValidationError.BLANK_NAME),
            CustomerGroupValidator.validate("   ", existing),
        )

        val tooLong = "A".repeat(CustomerGroupValidator.MAX_NAME_LENGTH + 1)
        assertEquals(
            CustomerGroupValidationResult.Invalid(CustomerGroupValidationError.NAME_TOO_LONG),
            CustomerGroupValidator.validate(tooLong, existing),
        )

        val exact40 = "B".repeat(CustomerGroupValidator.MAX_NAME_LENGTH)
        assertEquals(
            CustomerGroupValidationResult.Valid(exact40),
            CustomerGroupValidator.validate("  $exact40  ", existing),
        )

        // Türkçe büyük/küçük harf duyarsız çakışma ("İSTANBUL TOPTAN" == "istanbul toptan")
        assertEquals(
            CustomerGroupValidationResult.Invalid(CustomerGroupValidationError.DUPLICATE_NAME),
            CustomerGroupValidator.validate("  istanbul toptan ", existing),
        )
        assertEquals(
            CustomerGroupValidationResult.Invalid(CustomerGroupValidationError.DUPLICATE_NAME),
            CustomerGroupValidator.validate("İSTANBUL TOPTAN", existing),
        )

        // Aynı grubun kendi adını düzenlerken (excludingGroupId = 1L) izin verilir
        assertEquals(
            CustomerGroupValidationResult.Valid("İSTANBUL TOPTAN"),
            CustomerGroupValidator.validate("İSTANBUL TOPTAN", existing, excludingGroupId = 1L),
        )

        // CSV sanitize kırpar ve 40 karaktere indirger
        assertNull(CustomerGroupValidator.sanitizeForCsvImport("   "))
        assertEquals(
            "A".repeat(40),
            CustomerGroupValidator.sanitizeForCsvImport("  ${"A".repeat(55)}  "),
        )
    }

    @Test
    fun customerSearchFilter_matchesGroupNameWithTurkishCaseInsensitivity() {
        val groups = mapOf(
            1L to "İnşaat Toptan",
            2L to "Mahalle Esnafı",
        )
        val c1 = CustomerWithBalance(
            customer = Customer(1L, "Mehmet Kaya", null, false, 1L, 1L, groupId = 1L),
            balanceKurus = 10_000L,
        )
        val c2 = CustomerWithBalance(
            customer = Customer(2L, "Ayşe Demir", null, false, 1L, 1L, groupId = 2L),
            balanceKurus = 5_000L,
        )
        val c3 = CustomerWithBalance(
            customer = Customer(3L, "Ali Veli", null, false, 1L, 1L, groupId = null),
            balanceKurus = 0L,
        )

        val all = listOf(c1, c2, c3)
        assertEquals(listOf(c1), CustomerSearchFilter.filter(all, "inşaat", groupNamesById = groups))
        assertEquals(listOf(c1), CustomerSearchFilter.filter(all, "İNŞAAT", groupNamesById = groups))
        assertEquals(listOf(c2), CustomerSearchFilter.filter(all, "esnafı", groupNamesById = groups))
        assertEquals(all, CustomerSearchFilter.filter(all, "   ", groupNamesById = groups))
    }

    @Test
    fun csvExportAndImportPreview_roundTripsGroupColumn_andCountsNewGroupsWithoutMutatingExistingList() {
        val existingGroups = listOf(
            CustomerGroup(id = 10L, name = "İstanbul Toptan", createdAtMillis = 1_000L),
        )
        val customers = listOf(
            CustomerWithBalance(
                customer = Customer(1L, "Ahmet Yılmaz", "0532 111 22 33", false, 1L, 1L, groupId = 10L),
                balanceKurus = 12_500L,
            ),
            CustomerWithBalance(
                customer = Customer(2L, "Fatma Çelik", null, false, 1L, 1L, groupId = 20L),
                balanceKurus = 0L,
            ),
            CustomerWithBalance(
                customer = Customer(3L, "Hasan Ak", null, false, 1L, 1L, groupId = null),
                balanceKurus = 5_000L,
            ),
        )
        val exportGroupMap = mapOf(
            10L to "İstanbul Toptan",
            20L to "Şarküteri",
        )

        val exportedBytes = CsvExporter.exportCustomersCsv(customers, groupNamesById = exportGroupMap)
        val parsed = (CsvCodec.parseCsvBytes(exportedBytes) as CsvResult.Success).value
        val mapping = CsvImportAnalyzer.guessInitialMapping(parsed)
        assertEquals(8, mapping.groupColumnIndex)

        // Önizlemede "İstanbul Toptan" zaten mevcut olduğu için yalnızca "Şarküteri" yeni grup sayılmalı
        val preview = (
            CsvImportAnalyzer.analyzeImport(
                table = parsed,
                mapping = mapping,
                existingCustomers = emptyList(),
                includeDuplicates = false,
                existingGroups = existingGroups,
            ) as CsvResult.Success
        ).value

        assertEquals(3, preview.importableCount)
        assertEquals(1, preview.newGroupCount)
        assertEquals(listOf("Şarküteri"), preview.newGroupNamesToCreate)
        val importedByName = preview.toImport.associateBy { it.name }
        assertEquals("İstanbul Toptan", importedByName["Ahmet Yılmaz"]?.groupName)
        assertEquals("Şarküteri", importedByName["Fatma Çelik"]?.groupName)
        assertNull(importedByName["Hasan Ak"]?.groupName)

        // Aynı yeni grup adı CSV içinde farklı büyük/küçük harfle 2 kez geçse bile 1 yeni grup sayılmalı
        val duplicateGroupCsv = """
            Ad Soyad;Telefon;Bakiye (TL);Grup
            Ali Bir;;10,00;istanbul toptan
            Veli İki;;20,00;Fırın Bayileri
            Can Üç;;30,00;FIRIN BAYİLERİ
            Ece Dört;;0;Kırtasiye
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val dupTable = (CsvCodec.parseCsvBytes(duplicateGroupCsv) as CsvResult.Success).value
        val dupMapping = CsvImportAnalyzer.guessInitialMapping(dupTable)
        val dupPreview = (
            CsvImportAnalyzer.analyzeImport(
                table = dupTable,
                mapping = dupMapping,
                existingCustomers = emptyList(),
                includeDuplicates = false,
                existingGroups = existingGroups,
            ) as CsvResult.Success
        ).value

        assertEquals(4, dupPreview.importableCount)
        assertEquals(2, dupPreview.newGroupCount)
        assertEquals(listOf("Fırın Bayileri", "Kırtasiye"), dupPreview.newGroupNamesToCreate)
    }
}
