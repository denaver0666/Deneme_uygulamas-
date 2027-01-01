package com.yunusemredogan.veresiye.domain.csv

import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.logic.CustomerGroupValidator
import com.yunusemredogan.veresiye.domain.logic.CustomerListRules
import com.yunusemredogan.veresiye.domain.logic.MoneyParseError
import com.yunusemredogan.veresiye.domain.logic.MoneyParseResult
import com.yunusemredogan.veresiye.domain.logic.TurkishMoneyParser
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.TaxNumberValidator
import java.util.Locale

sealed interface SignedBalanceParseResult {
    data class Valid(val signedKurus: Long) : SignedBalanceParseResult
    data class Invalid(val reason: CsvErrorReason) : SignedBalanceParseResult
}

/**
 * CSV içe aktarma sütun tahmini, sıkı devir tutarı ayrıştırma ve önizleme/çakışma analiz motoru.
 * - Yalnızca müşteri ve devir bakiyesi içindir; mevcut kayıtları asla değiştirmez.
 * - "12.50" gibi belirsiz tutarlar tahmin edilmez, hatalı satır sayılır.
 * - Aynı isimdeki kayıtlar (mevcut aktif/arşivli + dosya içi tekrarlar, Türkçe büyük/küçük harf duyarsız)
 *   varsayılan olarak atlanır; kullanıcı isterse eklenebilir.
 */
object CsvImportAnalyzer {

    const val DEVIR_NOTE: String = "Devir"

    private val TURKISH_LOCALE = Locale.forLanguageTag("tr-TR")

    private val NAME_HEADERS = setOf(
        "ad", "ad soyad", "adı", "adı soyadı", "isim", "müşteri", "müşteri adı",
        "musteri", "musteri adi", "name", "customer", "customer name", "ünvan", "unvan",
    )
    private val PHONE_HEADERS = setOf(
        "telefon", "tel", "telefon no", "telefon numarası", "cep", "cep telefonu",
        "gsm", "phone", "mobile", "numara",
    )
    private val BALANCE_HEADERS = setOf(
        "bakiye", "bakiye (tl)", "bakiye tl", "devir", "devir bakiyesi", "devir bakiye",
        "borç", "borc", "tutar", "tutar (tl)", "alacak", "balance", "amount",
    )
    private val ACCOUNT_TYPE_HEADERS = setOf(
        "hesap türü", "hesap turu", "tür", "tur", "account type",
    )
    private val COMPANY_TITLE_HEADERS = setOf(
        "firma unvanı", "firma unvani", "firma ünvanı", "şirket unvanı", "sirket unvani", "company title",
    )
    private val TAX_OFFICE_HEADERS = setOf(
        "vergi dairesi", "tax office",
    )
    private val TAX_NUMBER_HEADERS = setOf(
        "vergi no", "vergi numarası", "vergi numarasi", "vergi no / tc kimlik no", "vkn", "tckn", "tax number",
    )
    private val GROUP_HEADERS = setOf(
        "grup", "müşteri grubu", "musteri grubu", "group", "customer group",
    )

    // Uygulamanın kendi hareket listesi dışa aktarımını tanımlayan zorunlu başlık imzası
    private val LEDGER_EXPORT_REQUIRED_HEADERS = setOf(
        "kayıt no",
        "işlem türü",
        "tutar (tl)",
    )

    /**
     * Dosyanın ilk satırında "Kayıt No", "İşlem Türü" ve "Tutar (TL)" başlıkları birlikte
     * bulunuyorsa dosyayı hareket listesi sayar. "İlk satır başlık" anahtarından bağımsızdır.
     */
    fun isLedgerEntriesExportTable(table: CsvParsedTable): Boolean {
        val firstRow = table.rows.firstOrNull() ?: return false
        val normalizedHeaders = firstRow.map { normalizeHeader(it) }.toSet()
        return LEDGER_EXPORT_REQUIRED_HEADERS.all { it in normalizedHeaders }
    }

    fun guessInitialMapping(table: CsvParsedTable): CsvColumnMapping {
        val firstRow = table.rows.firstOrNull().orEmpty()
        val normalizedFirst = firstRow.map { normalizeHeader(it) }

        var matchedNameIdx: Int? = null
        var matchedPhoneIdx: Int? = null
        var matchedBalanceIdx: Int? = null
        var matchedAccountTypeIdx: Int? = null
        var matchedCompanyTitleIdx: Int? = null
        var matchedTaxOfficeIdx: Int? = null
        var matchedTaxNumberIdx: Int? = null
        var matchedGroupIdx: Int? = null

        normalizedFirst.forEachIndexed { index, header ->
            when {
                matchedNameIdx == null && header in NAME_HEADERS -> matchedNameIdx = index
                matchedPhoneIdx == null && header in PHONE_HEADERS -> matchedPhoneIdx = index
                matchedBalanceIdx == null && header in BALANCE_HEADERS -> matchedBalanceIdx = index
                matchedAccountTypeIdx == null && header in ACCOUNT_TYPE_HEADERS -> matchedAccountTypeIdx = index
                matchedCompanyTitleIdx == null && header in COMPANY_TITLE_HEADERS -> matchedCompanyTitleIdx = index
                matchedTaxOfficeIdx == null && header in TAX_OFFICE_HEADERS -> matchedTaxOfficeIdx = index
                matchedTaxNumberIdx == null && header in TAX_NUMBER_HEADERS -> matchedTaxNumberIdx = index
                matchedGroupIdx == null && header in GROUP_HEADERS -> matchedGroupIdx = index
            }
        }

        val hasHeaderRow = matchedNameIdx != null ||
            matchedPhoneIdx != null ||
            matchedBalanceIdx != null ||
            matchedAccountTypeIdx != null ||
            matchedCompanyTitleIdx != null ||
            matchedTaxOfficeIdx != null ||
            matchedTaxNumberIdx != null ||
            matchedGroupIdx != null
        val colCount = table.maxColumnCount.coerceAtLeast(1)

        val nameCol = matchedNameIdx ?: 0
        val phoneCol = matchedPhoneIdx ?: if (!hasHeaderRow && colCount >= 2 && nameCol != 1) 1 else null
        val balanceCol = matchedBalanceIdx ?: if (!hasHeaderRow && colCount >= 3 && nameCol != 2 && phoneCol != 2) 2 else null

        val usedIndices = setOfNotNull(nameCol, phoneCol, balanceCol)
        return CsvColumnMapping(
            nameColumnIndex = nameCol.coerceIn(0, colCount - 1),
            phoneColumnIndex = phoneCol?.takeIf { it in 0 until colCount && it != nameCol },
            balanceColumnIndex = balanceCol?.takeIf { it in 0 until colCount && it != nameCol && it != phoneCol },
            hasHeaderRow = hasHeaderRow,
            accountTypeColumnIndex = matchedAccountTypeIdx?.takeIf { it in 0 until colCount && it !in usedIndices },
            companyTitleColumnIndex = matchedCompanyTitleIdx?.takeIf { it in 0 until colCount && it !in usedIndices },
            taxOfficeColumnIndex = matchedTaxOfficeIdx?.takeIf { it in 0 until colCount && it !in usedIndices },
            taxNumberColumnIndex = matchedTaxNumberIdx?.takeIf { it in 0 until colCount && it !in usedIndices },
            groupColumnIndex = matchedGroupIdx?.takeIf { it in 0 until colCount && it !in usedIndices },
        )
    }

    /**
     * İşaretli Türkçe devir tutarını ayrıştırır:
     * - Boş / "0" / "0,00" / "-0,00" -> Valid(0L) (hareket açılmaz)
     * - Pozitif ("125,50", "1.250") -> Valid(+kurus) ("Devir" borç)
     * - Negatif ("-125,50", "-1.250") -> Valid(-kurus) ("Devir" tahsilat)
     * - Belirsiz ("12.50", "-12.50", "0.500", "+100") -> Invalid (tahmin edilmez)
     */
    fun parseSignedDevirBalanceKurus(raw: String?): SignedBalanceParseResult {
        if (raw == null) return SignedBalanceParseResult.Valid(0L)
        val cleaned = raw
            .replace("₺", "")
            .replace("TL", "", ignoreCase = true)
            .trim()
        if (cleaned.isEmpty()) {
            return SignedBalanceParseResult.Valid(0L)
        }

        val isNegative = cleaned.startsWith("-")
        val unsignedPart = if (isNegative) cleaned.substring(1) else cleaned
        // "- 100" veya "--100" veya "-" gibi bozuk biçimleri reddet
        if (unsignedPart.isEmpty() || unsignedPart[0].isWhitespace() || unsignedPart[0] == '-' || unsignedPart[0] == '+') {
            return SignedBalanceParseResult.Invalid(CsvErrorReason.INVALID_AMOUNT_FORMAT)
        }

        return when (val parsed = TurkishMoneyParser.parseToKurus(unsignedPart)) {
            is MoneyParseResult.Valid -> {
                val signed = if (isNegative) -parsed.kurus else parsed.kurus
                SignedBalanceParseResult.Valid(signed)
            }
            is MoneyParseResult.Invalid -> {
                when (parsed.error) {
                    MoneyParseError.ZERO_NOT_ALLOWED -> SignedBalanceParseResult.Valid(0L)
                    MoneyParseError.USE_COMMA_FOR_KURUS -> SignedBalanceParseResult.Invalid(CsvErrorReason.AMBIGUOUS_AMOUNT_USE_COMMA)
                    MoneyParseError.TOO_MANY_FRACTION_DIGITS -> SignedBalanceParseResult.Invalid(CsvErrorReason.AMOUNT_TOO_MANY_DECIMALS)
                    MoneyParseError.TOO_LARGE -> SignedBalanceParseResult.Invalid(CsvErrorReason.AMOUNT_TOO_LARGE)
                    MoneyParseError.EMPTY -> SignedBalanceParseResult.Valid(0L)
                    MoneyParseError.NEGATIVE_NOT_ALLOWED,
                    MoneyParseError.INVALID_FORMAT,
                    -> SignedBalanceParseResult.Invalid(CsvErrorReason.INVALID_AMOUNT_FORMAT)
                }
            }
        }
    }

    fun analyzeImport(
        table: CsvParsedTable,
        mapping: CsvColumnMapping,
        existingCustomers: List<Customer>,
        includeDuplicates: Boolean,
        maxDataRows: Int = CsvCodec.MAX_CSV_DATA_ROWS,
        existingGroups: List<CustomerGroup> = emptyList(),
    ): CsvResult<CsvImportPreview> {
        if (isLedgerEntriesExportTable(table)) {
            return CsvResult.Failure(CsvTransferError.LedgerEntriesFileNotAllowed)
        }
        val startIndex = if (mapping.hasHeaderRow) 1 else 0
        if (startIndex >= table.rows.size) {
            return CsvResult.Failure(CsvTransferError.EmptyFile)
        }

        val dataRowCount = table.rows.size - startIndex
        if (dataRowCount > maxDataRows) {
            return CsvResult.Failure(CsvTransferError.TooManyRows)
        }

        val existingNormalizedNames = existingCustomers
            .map { CustomerListRules.normalizeNameForDuplicateCheck(it.name) }
            .toSet()
        val seenInFileNormalizedNames = HashSet<String>()

        val toImport = ArrayList<CsvImportCandidate>()
        val skippedDuplicates = ArrayList<CsvSkippedRow>()
        val invalidRows = ArrayList<CsvInvalidRow>()

        for (rowIndex in startIndex until table.rows.size) {
            val row = table.rows[rowIndex]
            val lineNumber = table.rowStartLineNumbers.getOrElse(rowIndex) { rowIndex + 1 }

            if (mapping.nameColumnIndex !in row.indices) {
                invalidRows.add(
                    CsvInvalidRow(
                        sourceLineNumber = lineNumber,
                        rawName = null,
                        rawBalance = null,
                        reason = CsvErrorReason.MISSING_NAME_COLUMN,
                    ),
                )
                continue
            }

            // Formül korumasının eklediği baştaki tek tırnak yalnızca ardından = + - @ \t \r \n geliyorsa kaldırılır.
            val rawNameUnescaped = CsvCodec.unescapeImportedFormulaPrefix(row[mapping.nameColumnIndex])
            val cleanName = BalanceCalculator.normalizeCustomerName(rawNameUnescaped)
            if (cleanName == null) {
                invalidRows.add(
                    CsvInvalidRow(
                        sourceLineNumber = lineNumber,
                        rawName = row[mapping.nameColumnIndex],
                        rawBalance = mapping.balanceColumnIndex?.let { row.getOrNull(it) },
                        reason = CsvErrorReason.BLANK_NAME,
                    ),
                )
                continue
            }

            val rawPhoneUnescaped = mapping.phoneColumnIndex
                ?.let { row.getOrNull(it) }
                ?.let { CsvCodec.unescapeImportedFormulaPrefix(it) }
            val cleanPhone = BalanceCalculator.normalizePhone(rawPhoneUnescaped)

            val rawBalance = mapping.balanceColumnIndex?.let { row.getOrNull(it) }
            val parsedBalance = parseSignedDevirBalanceKurus(rawBalance)
            val balanceKurus = when (parsedBalance) {
                is SignedBalanceParseResult.Valid -> parsedBalance.signedKurus
                is SignedBalanceParseResult.Invalid -> {
                    invalidRows.add(
                        CsvInvalidRow(
                            sourceLineNumber = lineNumber,
                            rawName = cleanName,
                            rawBalance = rawBalance,
                            reason = parsedBalance.reason,
                        ),
                    )
                    continue
                }
            }

            val normalizedKey = CustomerListRules.normalizeNameForDuplicateCheck(cleanName)
            val matchesExisting = normalizedKey in existingNormalizedNames
            val matchesInFile = !seenInFileNormalizedNames.add(normalizedKey)

            if ((matchesExisting || matchesInFile) && !includeDuplicates) {
                val reason = if (matchesExisting) {
                    CsvSkippedReason.DUPLICATE_EXISTING_CUSTOMER
                } else {
                    CsvSkippedReason.DUPLICATE_IN_FILE
                }
                skippedDuplicates.add(
                    CsvSkippedRow(
                        sourceLineNumber = lineNumber,
                        rawName = cleanName,
                        reason = reason,
                    ),
                )
                continue
            }

            val rawAccountType = mapping.accountTypeColumnIndex
                ?.let { row.getOrNull(it) }
                ?.let { CsvCodec.unescapeImportedFormulaPrefix(it) }
                ?.trim()
                ?.lowercase(TURKISH_LOCALE)
            val parsedAccountType = when (rawAccountType) {
                "firma", "company", "şirket", "sirket", "kurumsal" -> AccountType.COMPANY
                else -> AccountType.INDIVIDUAL
            }
            val parsedCompanyTitle = if (parsedAccountType == AccountType.COMPANY) {
                mapping.companyTitleColumnIndex
                    ?.let { row.getOrNull(it) }
                    ?.let { CsvCodec.unescapeImportedFormulaPrefix(it) }
                    ?.trim()
                    ?.take(120)
                    ?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val parsedTaxOffice = if (parsedAccountType == AccountType.COMPANY) {
                mapping.taxOfficeColumnIndex
                    ?.let { row.getOrNull(it) }
                    ?.let { CsvCodec.unescapeImportedFormulaPrefix(it) }
                    ?.trim()
                    ?.take(80)
                    ?.takeIf { it.isNotEmpty() }
            } else {
                null
            }
            val parsedTaxNumber = if (parsedAccountType == AccountType.COMPANY) {
                mapping.taxNumberColumnIndex
                    ?.let { row.getOrNull(it) }
                    ?.let { CsvCodec.unescapeImportedFormulaPrefix(it) }
                    ?.let { TaxNumberValidator.sanitizeDigits(it) }
                    ?.takeIf { it.isNotEmpty() }
            } else {
                null
            }

            val parsedGroupName = mapping.groupColumnIndex
                ?.let { row.getOrNull(it) }
                ?.let { CsvCodec.unescapeImportedFormulaPrefix(it) }
                ?.let { CustomerGroupValidator.sanitizeForCsvImport(it) }

            toImport.add(
                CsvImportCandidate(
                    sourceLineNumber = lineNumber,
                    name = cleanName,
                    phone = cleanPhone,
                    balanceKurus = balanceKurus,
                    accountType = parsedAccountType,
                    companyTitle = parsedCompanyTitle,
                    taxOffice = parsedTaxOffice,
                    taxNumber = parsedTaxNumber,
                    groupName = parsedGroupName,
                ),
            )
        }

        val existingGroupKeys = existingGroups
            .map { CustomerGroupValidator.normalizeForComparison(it.name) }
            .toSet()
        val seenNewGroupKeys = HashSet<String>()
        val newGroupNamesToCreate = ArrayList<String>()

        var totalPositiveDebt = 0L
        var totalNegativeCredit = 0L
        for (candidate in toImport) {
            if (candidate.balanceKurus > 0L) {
                totalPositiveDebt += candidate.balanceKurus
            } else if (candidate.balanceKurus < 0L) {
                totalNegativeCredit += -candidate.balanceKurus
            }
            val groupName = candidate.groupName
            if (groupName != null) {
                val normalizedGroupKey = CustomerGroupValidator.normalizeForComparison(groupName)
                if (normalizedGroupKey !in existingGroupKeys && seenNewGroupKeys.add(normalizedGroupKey)) {
                    newGroupNamesToCreate.add(groupName)
                }
            }
        }

        return CsvResult.Success(
            CsvImportPreview(
                toImport = toImport,
                skippedDuplicates = skippedDuplicates,
                invalidRows = invalidRows,
                totalPositiveDebtKurus = totalPositiveDebt,
                totalNegativeCreditKurus = totalNegativeCredit,
                newGroupNamesToCreate = newGroupNamesToCreate,
            ),
        )
    }

    private fun normalizeHeader(raw: String): String {
        val unescaped = CsvCodec.unescapeImportedFormulaPrefix(raw)
        return unescaped
            .trim()
            .replace(Regex("\\s+"), " ")
            .lowercase(TURKISH_LOCALE)
    }
}
