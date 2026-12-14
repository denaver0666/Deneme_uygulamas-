package com.yunusemredogan.veresiye.domain.statement

import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import com.yunusemredogan.veresiye.domain.logic.RefundEntryRules
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod
import java.util.Calendar
import java.util.TimeZone

/**
 * Müşteri hesap ekstresi dönem filtresi, devir bakiyesi, yürüyen bakiye ve sayfalama hesaplayıcısı.
 * Tüm tutarlar yalnızca tam sayı kuruş (Long) ile hesaplanır.
 */
object StatementCalculator {

    private val utcTimeZone: TimeZone = TimeZone.getTimeZone("UTC")

    fun resolveDateRange(
        periodType: StatementPeriodType,
        todayUtcMidnightMillis: Long,
        customStartUtcMidnightMillis: Long? = null,
        customEndUtcMidnightMillis: Long? = null,
    ): StatementDateRange {
        val normalizedToday = LedgerDateUtil.normalizePickerUtcMillis(todayUtcMidnightMillis)
        return when (periodType) {
            StatementPeriodType.ALL -> StatementDateRange(
                startUtcMidnightMillis = null,
                endUtcMidnightMillis = null,
            )

            StatementPeriodType.THIS_MONTH -> {
                val cal = Calendar.getInstance(utcTimeZone).apply {
                    timeInMillis = normalizedToday
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                StatementDateRange(
                    startUtcMidnightMillis = LedgerDateUtil.normalizePickerUtcMillis(cal.timeInMillis),
                    endUtcMidnightMillis = normalizedToday,
                )
            }

            StatementPeriodType.LAST_3_MONTHS -> {
                val cal = Calendar.getInstance(utcTimeZone).apply {
                    timeInMillis = normalizedToday
                    add(Calendar.MONTH, -3)
                }
                StatementDateRange(
                    startUtcMidnightMillis = LedgerDateUtil.normalizePickerUtcMillis(cal.timeInMillis),
                    endUtcMidnightMillis = normalizedToday,
                )
            }

            StatementPeriodType.CUSTOM_RANGE -> {
                val rawStart = customStartUtcMidnightMillis?.let { LedgerDateUtil.normalizePickerUtcMillis(it) }
                val rawEnd = customEndUtcMidnightMillis?.let { LedgerDateUtil.normalizePickerUtcMillis(it) }
                if (rawStart != null && rawEnd != null && rawStart > rawEnd) {
                    StatementDateRange(startUtcMidnightMillis = rawEnd, endUtcMidnightMillis = rawStart)
                } else {
                    StatementDateRange(startUtcMidnightMillis = rawStart, endUtcMidnightMillis = rawEnd)
                }
            }
        }
    }

    fun formatPeriodLabel(
        periodType: StatementPeriodType,
        range: StatementDateRange,
    ): String {
        val startText = range.startUtcMidnightMillis?.let { LedgerDateUtil.formatUtcDateTurkish(it) }
        val endText = range.endUtcMidnightMillis?.let { LedgerDateUtil.formatUtcDateTurkish(it) }
        return when (periodType) {
            StatementPeriodType.ALL -> "Tüm Kayıtlar"
            StatementPeriodType.THIS_MONTH ->
                if (startText != null && endText != null) "Bu Ay ($startText - $endText)" else "Bu Ay"

            StatementPeriodType.LAST_3_MONTHS ->
                if (startText != null && endText != null) "Son 3 Ay ($startText - $endText)" else "Son 3 Ay"

            StatementPeriodType.CUSTOM_RANGE -> when {
                startText != null && endText != null -> "$startText - $endText"
                startText != null -> "$startText ve sonrası"
                endText != null -> "$endText ve öncesi"
                else -> "Tüm Kayıtlar"
            }
        }
    }

    fun calculateStatement(
        customer: Customer,
        entries: List<LedgerEntry>,
        periodType: StatementPeriodType,
        generatedAtUtcMidnightMillis: Long,
        businessName: String? = null,
        customStartUtcMidnightMillis: Long? = null,
        customEndUtcMidnightMillis: Long? = null,
    ): CustomerStatementData {
        val range = resolveDateRange(
            periodType = periodType,
            todayUtcMidnightMillis = generatedAtUtcMidnightMillis,
            customStartUtcMidnightMillis = customStartUtcMidnightMillis,
            customEndUtcMidnightMillis = customEndUtcMidnightMillis,
        )
        val sortedEntries = entries.sortedWith(
            compareBy<LedgerEntry> { it.entryDateMillis }
                .thenBy { it.createdAtMillis }
                .thenBy { it.id },
        )
        val entriesById = sortedEntries.associateBy { it.id }

        var openingBalanceKurus = 0L
        var hasEntriesBeforeStart = false
        val inRangeEntries = ArrayList<LedgerEntry>(sortedEntries.size)

        for (entry in sortedEntries) {
            val entryDate = LedgerDateUtil.normalizePickerUtcMillis(entry.entryDateMillis)
            val beforeStart = range.startUtcMidnightMillis != null && entryDate < range.startUtcMidnightMillis
            val afterEnd = range.endUtcMidnightMillis != null && entryDate > range.endUtcMidnightMillis
            when {
                beforeStart -> {
                    hasEntriesBeforeStart = true
                    openingBalanceKurus += entry.signedAmountKurus
                }

                afterEnd -> Unit
                else -> inRangeEntries.add(entry)
            }
        }

        var runningBalance = openingBalanceKurus
        var periodTotalDebt = 0L
        var periodTotalPayment = 0L

        val lines = inRangeEntries.map { entry ->
            runningBalance += entry.signedAmountKurus
            val originalEntry = entry.reversesEntryId?.let { entriesById[it] }

            val debtKurus: Long?
            val paymentKurus: Long?
            when (entry.entryType) {
                LedgerEntryType.DEBT -> {
                    debtKurus = entry.signedAmountKurus
                    paymentKurus = null
                    periodTotalDebt += debtKurus
                }

                LedgerEntryType.PAYMENT -> {
                    debtKurus = null
                    paymentKurus = -entry.signedAmountKurus
                    periodTotalPayment += paymentKurus
                }

                LedgerEntryType.REVERSAL -> {
                    val reversesPayment = when {
                        originalEntry != null -> originalEntry.entryType == LedgerEntryType.PAYMENT
                        else -> entry.signedAmountKurus > 0L
                    }
                    if (reversesPayment) {
                        debtKurus = null
                        paymentKurus = -entry.signedAmountKurus
                        periodTotalPayment += paymentKurus
                    } else {
                        debtKurus = entry.signedAmountKurus
                        paymentKurus = null
                        periodTotalDebt += debtKurus
                    }
                }
            }

            StatementLine(
                entryId = entry.id,
                dateUtcMidnightMillis = LedgerDateUtil.normalizePickerUtcMillis(entry.entryDateMillis),
                description = buildLineDescription(entry, originalEntry),
                paymentMethodLabel = buildPaymentMethodLabel(entry, originalEntry),
                debtKurus = debtKurus,
                paymentKurus = paymentKurus,
                runningBalanceKurus = runningBalance,
                isReversal = entry.entryType == LedgerEntryType.REVERSAL,
            )
        }

        val cleanBusinessName = businessName?.trim()?.takeIf { it.isNotEmpty() }
        val showOpeningRow = range.startUtcMidnightMillis != null &&
            (hasEntriesBeforeStart || openingBalanceKurus != 0L)

        return CustomerStatementData(
            businessName = cleanBusinessName,
            customer = customer,
            periodType = periodType,
            periodLabel = formatPeriodLabel(periodType, range),
            generatedAtUtcMidnightMillis = LedgerDateUtil.normalizePickerUtcMillis(generatedAtUtcMidnightMillis),
            hasOpeningBalanceRow = showOpeningRow,
            openingBalanceKurus = openingBalanceKurus,
            lines = lines,
            periodTotalDebtKurus = periodTotalDebt,
            periodTotalPaymentKurus = periodTotalPayment,
            closingBalanceKurus = runningBalance,
            disclaimerText = STATEMENT_DISCLAIMER_TEXT,
        )
    }

    /**
     * Satırları çok sayfalı PDF üretimi için sayfa dilimlerine böler.
     * Her sayfada zorunlu yasal alt bilgi ve son sayfada toplam özet bloğu garanti edilir.
     */
    fun paginate(
        statement: CustomerStatementData,
        firstPageRowCapacity: Int,
        subsequentPageRowCapacity: Int,
        summaryRowEquivalent: Int = 3,
    ): List<StatementPageSlice> {
        val safeFirstCapacity = firstPageRowCapacity.coerceAtLeast(1)
        val safeNextCapacity = subsequentPageRowCapacity.coerceAtLeast(1)
        val safeSummaryCost = summaryRowEquivalent.coerceAtLeast(1)

        data class RawPage(
            val isFirst: Boolean,
            val includeOpening: Boolean,
            val lines: List<StatementLine>,
            var includeSummary: Boolean,
        )

        val pages = mutableListOf<RawPage>()
        var cursor = 0
        val totalLines = statement.lines.size
        var openingPlaced = !statement.hasOpeningBalanceRow

        if (totalLines == 0) {
            pages.add(
                RawPage(
                    isFirst = true,
                    includeOpening = statement.hasOpeningBalanceRow,
                    lines = emptyList(),
                    includeSummary = true,
                ),
            )
        } else {
            while (cursor < totalLines) {
                val isFirst = pages.isEmpty()
                val capacity = if (isFirst) safeFirstCapacity else safeNextCapacity
                val includeOpening = !openingPlaced
                val openingCost = if (includeOpening) 1 else 0
                val maxLinesForPage = (capacity - openingCost).coerceAtLeast(1)
                val end = (cursor + maxLinesForPage).coerceAtMost(totalLines)
                val pageLines = statement.lines.subList(cursor, end)
                cursor = end
                openingPlaced = true

                val usedRows = openingCost + pageLines.size
                val isLastDataPage = cursor >= totalLines
                val summaryFitsHere = isLastDataPage && (usedRows + safeSummaryCost <= capacity)

                pages.add(
                    RawPage(
                        isFirst = isFirst,
                        includeOpening = includeOpening,
                        lines = pageLines,
                        includeSummary = summaryFitsHere,
                    ),
                )

                if (isLastDataPage && !summaryFitsHere) {
                    pages.add(
                        RawPage(
                            isFirst = false,
                            includeOpening = false,
                            lines = emptyList(),
                            includeSummary = true,
                        ),
                    )
                }
            }
        }

        val totalPages = pages.size
        return pages.mapIndexed { index, raw ->
            StatementPageSlice(
                pageIndex = index + 1,
                totalPages = totalPages,
                includeHeaderAndCustomerInfo = raw.isFirst,
                includeOpeningBalanceRow = raw.includeOpening,
                lines = raw.lines,
                includeSummaryTotals = raw.includeSummary,
                disclaimerText = statement.disclaimerText,
            )
        }
    }

    fun formatPaymentMethodTurkish(method: PaymentMethod?): String = when (method) {
        PaymentMethod.CASH -> "Nakit"
        PaymentMethod.CARD -> "Kart"
        PaymentMethod.BANK_TRANSFER -> "Havale/EFT"
        PaymentMethod.OTHER -> "Diğer"
        null -> "Belirtilmedi"
    }

    private fun buildLineDescription(
        entry: LedgerEntry,
        originalEntry: LedgerEntry?,
    ): String {
        val cleanNote = entry.note?.trim().orEmpty()
        return when {
            entry.entryType == LedgerEntryType.REVERSAL -> {
                val baseLabel = when {
                    originalEntry != null && RefundEntryRules.isRefundEntry(originalEntry.entryType, originalEntry.note) ->
                        "[İptal] Para iadesi iptali"
                    originalEntry?.entryType == LedgerEntryType.PAYMENT ->
                        "[İptal] Tahsilat iptali"
                    originalEntry?.entryType == LedgerEntryType.DEBT ->
                        "[İptal] Borç iptali"
                    else -> "[İptal] Ters kayıt"
                }
                if (cleanNote.isNotEmpty()) "$baseLabel — $cleanNote" else baseLabel
            }

            RefundEntryRules.isRefundEntry(entry.entryType, entry.note) -> {
                if (cleanNote.isNotEmpty()) cleanNote else "Para iadesi"
            }

            entry.entryType == LedgerEntryType.DEBT -> {
                if (cleanNote.isNotEmpty()) cleanNote else "Veresiye borç"
            }

            else -> {
                if (cleanNote.isNotEmpty()) cleanNote else "Tahsilat"
            }
        }
    }

    private fun buildPaymentMethodLabel(
        entry: LedgerEntry,
        originalEntry: LedgerEntry?,
    ): String {
        return when (entry.entryType) {
            LedgerEntryType.PAYMENT -> formatPaymentMethodTurkish(entry.paymentMethod)
            LedgerEntryType.REVERSAL -> {
                val effectiveMethod = entry.paymentMethod ?: originalEntry?.paymentMethod
                if (originalEntry?.entryType == LedgerEntryType.PAYMENT || effectiveMethod != null) {
                    formatPaymentMethodTurkish(effectiveMethod)
                } else {
                    "—"
                }
            }

            LedgerEntryType.DEBT -> "—"
        }
    }
}
