package com.yunusemredogan.veresiye.data.statement

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import com.yunusemredogan.veresiye.R
import com.yunusemredogan.veresiye.domain.statement.CustomerStatementData
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.TimeZone

sealed interface StatementActionResult {
    data object Success : StatementActionResult
    data class Error(@StringRes val messageRes: Int) : StatementActionResult
}

/**
 * Geçici PDF ekstre önbellek temizliği.
 * - Dosyalar yalnızca uygulama içi cacheDir/statements/ altında geçici olarak tutulur.
 * - Dosya adlarında müşteri adı veya kişisel veri yer almaz.
 */
object StatementCacheCleaner {

    const val STATEMENTS_DIR_NAME = "statements"

    fun getStatementsDir(context: Context): File =
        File(context.applicationContext.cacheDir, STATEMENTS_DIR_NAME)

    fun clearAll(context: Context) {
        try {
            val dir = getStatementsDir(context)
            if (!dir.exists()) return
            dir.listFiles()?.forEach { file ->
                try {
                    if (file.isFile) file.delete()
                } catch (_: Throwable) {
                    // Önbellek temizliği hiçbir zaman uygulamayı çökertmemelidir.
                }
            }
        } catch (_: Throwable) {
            // Sessiz koruma
        }
    }

    fun createFreshTempPdfFile(
        context: Context,
        customerId: Long,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): File {
        clearAll(context)
        val dir = getStatementsDir(context)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
        }
        val year = cal.get(Calendar.YEAR).toString().padStart(4, '0')
        val month = (cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        val day = cal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        return File(dir, "veresiye-ekstre-$year-$month-$day-$customerId.pdf")
    }
}

/**
 * Müşteri ekstresini yalnızca kullanıcı isteyince üretip Android paylaş menüsü (FileProvider + ACTION_SEND)
 * veya Android yazdırma servisi (PrintManager) üzerinden sunar.
 */
object StatementShareAndPrintManager {

    private const val PDF_MIME_TYPE = "application/pdf"

    fun shareStatementPdf(
        context: Context,
        statement: CustomerStatementData,
    ): StatementActionResult {
        var tempFile: File? = null
        return try {
            tempFile = StatementCacheCleaner.createFreshTempPdfFile(
                context = context,
                customerId = statement.customer.id,
            )
            FileOutputStream(tempFile).use { out ->
                StatementPdfGenerator.writePdfToStream(statement, out)
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                tempFile,
            )
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = PDF_MIME_TYPE
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.statement_share_subject))
                clipData = ClipData.newRawUri(
                    context.getString(R.string.statement_share_subject),
                    uri,
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(
                sendIntent,
                context.getString(R.string.statement_share_chooser_title),
            ).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            StatementActionResult.Success
        } catch (_: ActivityNotFoundException) {
            tempFile?.delete()
            StatementActionResult.Error(R.string.statement_error_no_share_app)
        } catch (_: Throwable) {
            tempFile?.delete()
            StatementActionResult.Error(R.string.statement_error_generate_failed)
        }
    }

    fun printStatementPdf(
        activityContext: Context,
        statement: CustomerStatementData,
    ): StatementActionResult {
        return try {
            val printManager = activityContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: return StatementActionResult.Error(R.string.statement_error_print_unavailable)
            val jobName = activityContext.getString(R.string.statement_print_job_name)
            val attributes = PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build()
            printManager.print(
                jobName,
                StatementPrintDocumentAdapter(
                    documentName = "veresiye-ekstre-${statement.customer.id}.pdf",
                    statement = statement,
                ),
                attributes,
            )
            StatementActionResult.Success
        } catch (_: Throwable) {
            StatementActionResult.Error(R.string.statement_error_print_failed)
        }
    }

    private class StatementPrintDocumentAdapter(
        private val documentName: String,
        private val statement: CustomerStatementData,
    ) : PrintDocumentAdapter() {

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?,
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder(documentName)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                .build()
            callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor?,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback,
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return
            }
            if (destination == null) {
                callback.onWriteFailed("Yazdırma hedefi açılamadı.")
                return
            }
            try {
                FileOutputStream(destination.fileDescriptor).use { out ->
                    StatementPdfGenerator.writePdfToStream(statement, out)
                }
                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                } else {
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                }
            } catch (_: Throwable) {
                callback.onWriteFailed("PDF yazdırma belgesi oluşturulamadı.")
            }
        }
    }
}
