package com.yunusemredogan.veresiye.domain.statement

import com.yunusemredogan.veresiye.domain.model.Customer

enum class StatementPeriodType {
    ALL,
    THIS_MONTH,
    LAST_3_MONTHS,
    CUSTOM_RANGE,
}

data class StatementDateRange(
    val startUtcMidnightMillis: Long?,
    val endUtcMidnightMillis: Long?,
)

data class StatementLine(
    val entryId: Long,
    val dateUtcMidnightMillis: Long,
    val description: String,
    val paymentMethodLabel: String,
    val debtKurus: Long?,
    val paymentKurus: Long?,
    val runningBalanceKurus: Long,
    val isReversal: Boolean,
)

data class CustomerStatementData(
    val businessName: String?,
    val customer: Customer,
    val periodType: StatementPeriodType,
    val periodLabel: String,
    val generatedAtUtcMidnightMillis: Long,
    val hasOpeningBalanceRow: Boolean,
    val openingBalanceKurus: Long,
    val lines: List<StatementLine>,
    val periodTotalDebtKurus: Long,
    val periodTotalPaymentKurus: Long,
    val closingBalanceKurus: Long,
    val disclaimerText: String = STATEMENT_DISCLAIMER_TEXT,
)

data class StatementPageSlice(
    val pageIndex: Int,
    val totalPages: Int,
    val includeHeaderAndCustomerInfo: Boolean,
    val includeOpeningBalanceRow: Boolean,
    val lines: List<StatementLine>,
    val includeSummaryTotals: Boolean,
    val disclaimerText: String,
)

const val STATEMENT_DISCLAIMER_TEXT: String =
    "Bu belge bilgi amaçlıdır; fatura, irsaliye veya resmi belge yerine geçmez."
