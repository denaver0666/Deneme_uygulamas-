package com.yunusemredogan.veresiye.data.statement

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.statement.CustomerStatementData
import com.yunusemredogan.veresiye.domain.statement.StatementCalculator
import com.yunusemredogan.veresiye.domain.statement.StatementLine
import java.io.OutputStream

/**
 * Android'in yerleşik [PdfDocument] sınıfı ile çok sayfalı, Türkçe uyumlu A4 müşteri hesap ekstresi üretir.
 * Harici PDF kütüphanesi veya ağ bağlantısı kullanmaz; tüm tutarlar Long kuruş üzerinden biçimlendirilir.
 */
object StatementPdfGenerator {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN_H = 32f
    private const val MARGIN_TOP = 32f
    private const val FOOTER_Y = 812f
    private const val FOOTER_LINE_Y = 796f
    private const val CONTENT_BOTTOM_LIMIT = 786f

    private const val ROW_HEIGHT = 24f
    private const val TABLE_HEADER_HEIGHT = 22f
    private const val SUMMARY_BLOCK_HEIGHT = 68f

    // Sütun genişlikleri toplamı: 58 + 165 + 68 + 78 + 78 + 84 = 531 pt (595 - 64)
    private const val COL_DATE_W = 58f
    private const val COL_DESC_W = 165f
    private const val COL_METHOD_W = 68f
    private const val COL_DEBT_W = 78f
    private const val COL_PAY_W = 78f
    private const val COL_BAL_W = 84f

    private val COLOR_PRIMARY = Color.rgb(20, 62, 108)
    private val COLOR_TEXT_PRIMARY = Color.rgb(26, 28, 30)
    private val COLOR_TEXT_SECONDARY = Color.rgb(88, 96, 105)
    private val COLOR_BORDER = Color.rgb(208, 215, 222)
    private val COLOR_HEADER_BG = Color.rgb(236, 242, 248)
    private val COLOR_STRIPE_BG = Color.rgb(248, 250, 252)
    private val COLOR_REVERSAL_TEXT = Color.rgb(146, 64, 14)

    fun writePdfToStream(
        statement: CustomerStatementData,
        outputStream: OutputStream,
    ) {
        val document = PdfDocument()
        try {
            val firstPageHeaderHeight = estimateFirstPageHeaderHeight(statement)
            val firstPageTableTop = MARGIN_TOP + firstPageHeaderHeight + TABLE_HEADER_HEIGHT
            val firstPageCapacity = ((CONTENT_BOTTOM_LIMIT - firstPageTableTop) / ROW_HEIGHT)
                .toInt()
                .coerceAtLeast(4)

            val nextPageTableTop = MARGIN_TOP + 26f + TABLE_HEADER_HEIGHT
            val nextPageCapacity = ((CONTENT_BOTTOM_LIMIT - nextPageTableTop) / ROW_HEIGHT)
                .toInt()
                .coerceAtLeast(10)

            val summaryRows = ((SUMMARY_BLOCK_HEIGHT + 12f) / ROW_HEIGHT).toInt().coerceAtLeast(3)
            val slices = StatementCalculator.paginate(
                statement = statement,
                firstPageRowCapacity = firstPageCapacity,
                subsequentPageRowCapacity = nextPageCapacity,
                summaryRowEquivalent = summaryRows,
            )

            val paints = createPaints()

            for (slice in slices) {
                val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, slice.pageIndex).create()
                val page = document.startPage(pageInfo)
                val canvas = page.canvas

                var y = MARGIN_TOP
                if (slice.includeHeaderAndCustomerInfo) {
                    y = drawFirstPageHeader(canvas, statement, paints, y)
                } else {
                    y = drawContinuationHeader(canvas, statement, paints, y)
                }

                if (slice.includeOpeningBalanceRow || slice.lines.isNotEmpty() || statement.lines.isEmpty()) {
                    y = drawTableHeader(canvas, paints, y)
                }

                var rowCounter = 0
                if (slice.includeOpeningBalanceRow) {
                    y = drawOpeningBalanceRow(canvas, statement.openingBalanceKurus, paints, y)
                    rowCounter++
                }

                if (slice.lines.isEmpty() && slice.includeHeaderAndCustomerInfo && statement.lines.isEmpty()) {
                    y = drawEmptyRowsNotice(canvas, paints, y)
                } else {
                    for (line in slice.lines) {
                        y = drawStatementRow(canvas, line, rowCounter % 2 == 1, paints, y)
                        rowCounter++
                    }
                }

                if (slice.includeSummaryTotals) {
                    drawSummaryBlock(canvas, statement, paints, y + 10f)
                }

                drawPageFooter(canvas, slice.disclaimerText, slice.pageIndex, slice.totalPages, paints)
                document.finishPage(page)
            }

            document.writeTo(outputStream)
            outputStream.flush()
        } finally {
            document.close()
        }
    }

    private fun estimateFirstPageHeaderHeight(statement: CustomerStatementData): Float {
        var height = 0f
        if (!statement.businessName.isNullOrBlank()) {
            height += 18f
        }
        height += 26f // Başlık + çizgi
        var leftLines = 2 // Müşteri adı + Hesap türü
        if (!statement.customer.companyTitle.isNullOrBlank()) leftLines++
        if (!statement.customer.taxOffice.isNullOrBlank() || !statement.customer.taxNumber.isNullOrBlank()) leftLines++
        if (!statement.customer.phone.isNullOrBlank()) leftLines++
        val boxLines = maxOf(leftLines, 3)
        height += 16f + boxLines * 14f + 12f
        return height
    }

    private fun drawFirstPageHeader(
        canvas: Canvas,
        statement: CustomerStatementData,
        paints: StatementPaints,
        startY: Float,
    ): Float {
        var y = startY
        val contentRight = PAGE_WIDTH - MARGIN_H

        if (!statement.businessName.isNullOrBlank()) {
            canvas.drawText(
                ellipsizeText(statement.businessName, paints.businessName, contentRight - MARGIN_H),
                MARGIN_H,
                y + 12f,
                paints.businessName,
            )
            y += 18f
        }

        canvas.drawText("MÜŞTERİ HESAP EKSTRESİ", MARGIN_H, y + 14f, paints.title)
        val createdDateText = "Tarih: ${LedgerDateUtil.formatUtcDateTurkish(statement.generatedAtUtcMidnightMillis)}"
        canvas.drawText(createdDateText, contentRight, y + 14f, paints.metaRight)
        y += 22f

        canvas.drawLine(MARGIN_H, y, contentRight, y, paints.accentLine)
        y += 10f

        val customer = statement.customer
        val leftEntries = buildList {
            add("Müşteri: ${customer.name}")
            val accountLabel = if (customer.accountType == AccountType.COMPANY) "Firma" else "Şahıs"
            add("Hesap Türü: $accountLabel")
            if (!customer.companyTitle.isNullOrBlank()) {
                add("Firma Unvanı: ${customer.companyTitle}")
            }
            val taxParts = buildList {
                if (!customer.taxOffice.isNullOrBlank()) add("V.D.: ${customer.taxOffice}")
                if (!customer.taxNumber.isNullOrBlank()) add("Vergi/TC No: ${customer.taxNumber}")
            }
            if (taxParts.isNotEmpty()) {
                add(taxParts.joinToString("  •  "))
            }
            if (!customer.phone.isNullOrBlank()) {
                add("Telefon: ${customer.phone}")
            }
        }

        val closingText = BalanceCalculator.formatKurusAsTurkishLira(statement.closingBalanceKurus)
        val closingStatus = when {
            statement.closingBalanceKurus > 0L -> "Borç"
            statement.closingBalanceKurus < 0L -> "Alacak"
            else -> "Denk"
        }
        val rightEntries = listOf(
            "Dönem: ${statement.periodLabel}",
            "Hareket Sayısı: ${statement.lines.size}",
            "Kapanış Bakiye: $closingText ($closingStatus)",
        )

        val lineCount = maxOf(leftEntries.size, rightEntries.size)
        val boxHeight = 14f + lineCount * 14f
        val boxRect = RectF(MARGIN_H, y, contentRight, y + boxHeight)
        canvas.drawRoundRect(boxRect, 4f, 4f, paints.stripeFill)
        canvas.drawRoundRect(boxRect, 4f, 4f, paints.borderStroke)

        val leftMaxWidth = 310f
        val rightMaxWidth = contentRight - MARGIN_H - leftMaxWidth - 20f
        var lineY = y + 16f
        for (i in 0 until lineCount) {
            if (i < leftEntries.size) {
                val paint = if (i == 0) paints.bodyBold else paints.body
                canvas.drawText(
                    ellipsizeText(leftEntries[i], paint, leftMaxWidth),
                    MARGIN_H + 8f,
                    lineY,
                    paint,
                )
            }
            if (i < rightEntries.size) {
                val paint = if (i == rightEntries.lastIndex) paints.bodyBoldRight else paints.metaRight
                canvas.drawText(
                    ellipsizeText(rightEntries[i], paint, rightMaxWidth),
                    contentRight - 8f,
                    lineY,
                    paint,
                )
            }
            lineY += 14f
        }

        return y + boxHeight + 10f
    }

    private fun drawContinuationHeader(
        canvas: Canvas,
        statement: CustomerStatementData,
        paints: StatementPaints,
        startY: Float,
    ): Float {
        val contentRight = PAGE_WIDTH - MARGIN_H
        val leftText = "${statement.customer.name} — Müşteri Hesap Ekstresi (Devam)"
        canvas.drawText(
            ellipsizeText(leftText, paints.bodyBold, 360f),
            MARGIN_H,
            startY + 12f,
            paints.bodyBold,
        )
        canvas.drawText(
            ellipsizeText(statement.periodLabel, paints.metaRight, 160f),
            contentRight,
            startY + 12f,
            paints.metaRight,
        )
        val lineY = startY + 18f
        canvas.drawLine(MARGIN_H, lineY, contentRight, lineY, paints.borderStroke)
        return lineY + 8f
    }

    private fun drawTableHeader(
        canvas: Canvas,
        paints: StatementPaints,
        startY: Float,
    ): Float {
        val contentRight = PAGE_WIDTH - MARGIN_H
        val bottomY = startY + TABLE_HEADER_HEIGHT
        canvas.drawRect(MARGIN_H, startY, contentRight, bottomY, paints.headerFill)
        canvas.drawLine(MARGIN_H, startY, contentRight, startY, paints.borderStroke)
        canvas.drawLine(MARGIN_H, bottomY, contentRight, bottomY, paints.borderStroke)

        val textY = startY + 14.5f
        val xDate = MARGIN_H + 4f
        val xDesc = MARGIN_H + COL_DATE_W + 4f
        val xMethod = MARGIN_H + COL_DATE_W + COL_DESC_W + 4f
        val xDebtRight = MARGIN_H + COL_DATE_W + COL_DESC_W + COL_METHOD_W + COL_DEBT_W - 4f
        val xPayRight = xDebtRight + COL_PAY_W
        val xBalRight = contentRight - 4f

        canvas.drawText("Tarih", xDate, textY, paints.tableHeader)
        canvas.drawText("Açıklama", xDesc, textY, paints.tableHeader)
        canvas.drawText("Ödeme Türü", xMethod, textY, paints.tableHeader)
        canvas.drawText("Borç", xDebtRight, textY, paints.tableHeaderRight)
        canvas.drawText("Tahsilat", xPayRight, textY, paints.tableHeaderRight)
        canvas.drawText("Bakiye", xBalRight, textY, paints.tableHeaderRight)

        return bottomY
    }

    private fun drawOpeningBalanceRow(
        canvas: Canvas,
        openingBalanceKurus: Long,
        paints: StatementPaints,
        startY: Float,
    ): Float {
        val contentRight = PAGE_WIDTH - MARGIN_H
        val bottomY = startY + ROW_HEIGHT
        canvas.drawRect(MARGIN_H, startY, contentRight, bottomY, paints.stripeFill)
        canvas.drawLine(MARGIN_H, bottomY, contentRight, bottomY, paints.borderStroke)

        val textY = startY + 15f
        val xDesc = MARGIN_H + COL_DATE_W + 4f
        val xBalRight = contentRight - 4f
        canvas.drawText("—", MARGIN_H + 4f, textY, paints.bodyBold)
        canvas.drawText("Önceki dönemden devir bakiyesi", xDesc, textY, paints.bodyBold)
        canvas.drawText(
            BalanceCalculator.formatKurusAsTurkishLira(openingBalanceKurus),
            xBalRight,
            textY,
            paints.bodyBoldRight,
        )
        return bottomY
    }

    private fun drawEmptyRowsNotice(
        canvas: Canvas,
        paints: StatementPaints,
        startY: Float,
    ): Float {
        val contentRight = PAGE_WIDTH - MARGIN_H
        val bottomY = startY + ROW_HEIGHT + 4f
        canvas.drawText(
            "Seçilen dönemde hesap hareketi bulunmamaktadır.",
            MARGIN_H + 6f,
            startY + 17f,
            paints.meta,
        )
        canvas.drawLine(MARGIN_H, bottomY, contentRight, bottomY, paints.borderStroke)
        return bottomY
    }

    private fun drawStatementRow(
        canvas: Canvas,
        line: StatementLine,
        shaded: Boolean,
        paints: StatementPaints,
        startY: Float,
    ): Float {
        val contentRight = PAGE_WIDTH - MARGIN_H
        val bottomY = startY + ROW_HEIGHT
        if (shaded) {
            canvas.drawRect(MARGIN_H, startY, contentRight, bottomY, paints.stripeFill)
        }
        canvas.drawLine(MARGIN_H, bottomY, contentRight, bottomY, paints.rowDivider)

        val cellPaint = if (line.isReversal) paints.reversalBody else paints.body
        val cellPaintRight = if (line.isReversal) paints.reversalBodyRight else paints.bodyRight

        val xDate = MARGIN_H + 4f
        val xDesc = MARGIN_H + COL_DATE_W + 4f
        val xMethod = MARGIN_H + COL_DATE_W + COL_DESC_W + 4f
        val xDebtRight = MARGIN_H + COL_DATE_W + COL_DESC_W + COL_METHOD_W + COL_DEBT_W - 4f
        val xPayRight = xDebtRight + COL_PAY_W
        val xBalRight = contentRight - 4f

        val textY = startY + 15f
        canvas.drawText(LedgerDateUtil.formatUtcDateTurkish(line.dateUtcMidnightMillis), xDate, textY, cellPaint)

        val descLines = wrapToMaxTwoLines(line.description, cellPaint, COL_DESC_W - 8f)
        if (descLines.size == 1) {
            canvas.drawText(descLines[0], xDesc, textY, cellPaint)
        } else {
            canvas.drawText(descLines[0], xDesc, startY + 10.5f, cellPaint)
            canvas.drawText(descLines[1], xDesc, startY + 20f, cellPaint)
        }

        canvas.drawText(
            ellipsizeText(line.paymentMethodLabel, cellPaint, COL_METHOD_W - 6f),
            xMethod,
            textY,
            cellPaint,
        )

        val debtText = line.debtKurus?.let { BalanceCalculator.formatKurusAsTurkishLira(it) } ?: "—"
        val payText = line.paymentKurus?.let { BalanceCalculator.formatKurusAsTurkishLira(it) } ?: "—"
        val balText = BalanceCalculator.formatKurusAsTurkishLira(line.runningBalanceKurus)

        canvas.drawText(debtText, xDebtRight, textY, cellPaintRight)
        canvas.drawText(payText, xPayRight, textY, cellPaintRight)
        canvas.drawText(balText, xBalRight, textY, paints.bodyBoldRight)

        return bottomY
    }

    private fun drawSummaryBlock(
        canvas: Canvas,
        statement: CustomerStatementData,
        paints: StatementPaints,
        startY: Float,
    ) {
        val contentRight = PAGE_WIDTH - MARGIN_H
        val boxLeft = contentRight - 248f
        val boxBottom = startY + SUMMARY_BLOCK_HEIGHT
        val rect = RectF(boxLeft, startY, contentRight, boxBottom)
        canvas.drawRoundRect(rect, 4f, 4f, paints.headerFill)
        canvas.drawRoundRect(rect, 4f, 4f, paints.borderStroke)

        val labelX = boxLeft + 10f
        val valueX = contentRight - 10f

        var y = startY + 18f
        canvas.drawText("Dönem Toplam Borç:", labelX, y, paints.body)
        canvas.drawText(
            BalanceCalculator.formatKurusAsTurkishLira(statement.periodTotalDebtKurus),
            valueX,
            y,
            paints.bodyRight,
        )

        y += 16f
        canvas.drawText("Dönem Toplam Tahsilat:", labelX, y, paints.body)
        canvas.drawText(
            BalanceCalculator.formatKurusAsTurkishLira(statement.periodTotalPaymentKurus),
            valueX,
            y,
            paints.bodyRight,
        )

        y += 7f
        canvas.drawLine(labelX, y, valueX, y, paints.borderStroke)
        y += 16f
        canvas.drawText("Kapanış Bakiyesi:", labelX, y, paints.bodyBold)
        canvas.drawText(
            BalanceCalculator.formatKurusAsTurkishLira(statement.closingBalanceKurus),
            valueX,
            y,
            paints.bodyBoldRight,
        )
    }

    private fun drawPageFooter(
        canvas: Canvas,
        disclaimerText: String,
        pageIndex: Int,
        totalPages: Int,
        paints: StatementPaints,
    ) {
        val contentRight = PAGE_WIDTH - MARGIN_H
        canvas.drawLine(MARGIN_H, FOOTER_LINE_Y, contentRight, FOOTER_LINE_Y, paints.borderStroke)
        canvas.drawText(
            ellipsizeText(disclaimerText, paints.footer, contentRight - MARGIN_H - 72f),
            MARGIN_H,
            FOOTER_Y,
            paints.footer,
        )
        canvas.drawText(
            "Sayfa $pageIndex / $totalPages",
            contentRight,
            FOOTER_Y,
            paints.footerRight,
        )
    }

    private fun wrapToMaxTwoLines(text: String, paint: Paint, maxWidth: Float): List<String> {
        val clean = text.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return listOf("")
        if (paint.measureText(clean) <= maxWidth) return listOf(clean)

        val breakCount = paint.breakText(clean, true, maxWidth, null)
        if (breakCount <= 0 || breakCount >= clean.length) {
            return listOf(ellipsizeText(clean, paint, maxWidth))
        }
        val lastSpace = clean.lastIndexOf(' ', startIndex = breakCount.coerceAtMost(clean.lastIndex))
        val splitIndex = if (lastSpace > 4) lastSpace else breakCount
        val firstLine = clean.substring(0, splitIndex).trimEnd()
        val remainder = clean.substring(splitIndex).trimStart()
        return listOf(firstLine, ellipsizeText(remainder, paint, maxWidth))
    }

    private fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        val available = (maxWidth - paint.measureText(ellipsis)).coerceAtLeast(0f)
        val count = paint.breakText(text, true, available, null)
        return if (count <= 0) ellipsis else text.substring(0, count).trimEnd() + ellipsis
    }

    private class StatementPaints(
        val businessName: Paint,
        val title: Paint,
        val tableHeader: Paint,
        val tableHeaderRight: Paint,
        val body: Paint,
        val bodyRight: Paint,
        val bodyBold: Paint,
        val bodyBoldRight: Paint,
        val reversalBody: Paint,
        val reversalBodyRight: Paint,
        val meta: Paint,
        val metaRight: Paint,
        val footer: Paint,
        val footerRight: Paint,
        val accentLine: Paint,
        val borderStroke: Paint,
        val rowDivider: Paint,
        val headerFill: Paint,
        val stripeFill: Paint,
    )

    private fun createPaints(): StatementPaints {
        val regularTypeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        val boldTypeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)

        fun textPaint(
            size: Float,
            color: Int,
            typeface: Typeface = regularTypeface,
            align: Paint.Align = Paint.Align.LEFT,
        ) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            this.typeface = typeface
            textAlign = align
        }

        return StatementPaints(
            businessName = textPaint(11f, COLOR_PRIMARY, boldTypeface),
            title = textPaint(14f, COLOR_TEXT_PRIMARY, boldTypeface),
            tableHeader = textPaint(8.5f, COLOR_PRIMARY, boldTypeface),
            tableHeaderRight = textPaint(8.5f, COLOR_PRIMARY, boldTypeface, Paint.Align.RIGHT),
            body = textPaint(8.5f, COLOR_TEXT_PRIMARY, regularTypeface),
            bodyRight = textPaint(8.5f, COLOR_TEXT_PRIMARY, regularTypeface, Paint.Align.RIGHT),
            bodyBold = textPaint(8.5f, COLOR_TEXT_PRIMARY, boldTypeface),
            bodyBoldRight = textPaint(8.5f, COLOR_TEXT_PRIMARY, boldTypeface, Paint.Align.RIGHT),
            reversalBody = textPaint(8.5f, COLOR_REVERSAL_TEXT, regularTypeface),
            reversalBodyRight = textPaint(8.5f, COLOR_REVERSAL_TEXT, regularTypeface, Paint.Align.RIGHT),
            meta = textPaint(8.5f, COLOR_TEXT_SECONDARY, regularTypeface),
            metaRight = textPaint(8.5f, COLOR_TEXT_SECONDARY, regularTypeface, Paint.Align.RIGHT),
            footer = textPaint(7.5f, COLOR_TEXT_SECONDARY, regularTypeface),
            footerRight = textPaint(7.5f, COLOR_TEXT_SECONDARY, boldTypeface, Paint.Align.RIGHT),
            accentLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_PRIMARY
                strokeWidth = 1.5f
                style = Paint.Style.STROKE
            },
            borderStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_BORDER
                strokeWidth = 0.75f
                style = Paint.Style.STROKE
            },
            rowDivider = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(228, 232, 236)
                strokeWidth = 0.5f
                style = Paint.Style.STROKE
            },
            headerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_HEADER_BG
                style = Paint.Style.FILL
            },
            stripeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_STRIPE_BG
                style = Paint.Style.FILL
            },
        )
    }
}
