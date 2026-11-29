package com.yunusemredogan.veresiye.domain.csv

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Türkçe Excel uyumlu RFC 4180 CSV kodlayıcı ve ayrıştırıcı.
 * - Dışa aktarma: UTF-8 BOM, noktalı virgül (;), virgüllü ondalık, CRLF, formül enjeksiyonu koruması.
 * - İçe aktarma: UTF-8 (BOM'lu/BOM'suz) ve Windows-1254 algılama; ';', ',' ve TAB ayraç algılama;
 *   tırnaklı ve çok satırlı alan desteği; 5 MB ve 5.000 veri satırı üst sınırı.
 */
object CsvCodec {

    const val MAX_CSV_FILE_SIZE_BYTES: Int = 5 * 1024 * 1024 // 5 MB
    const val MAX_CSV_DATA_ROWS: Int = 5_000
    const val CRLF: String = "\r\n"

    val UTF8_BOM: ByteArray = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
    private val WINDOWS_1254: Charset = Charset.forName("windows-1254")
    private const val STREAM_BUFFER_SIZE: Int = 8 * 1024

    /**
     * Excel ve benzeri tablo uygulamalarında formül/komut tetikleyebilecek başlangıç karakterleri.
     */
    fun isFormulaTriggerChar(ch: Char): Boolean {
        return ch == '=' || ch == '+' || ch == '-' || ch == '@' || ch == '\t' || ch == '\r' || ch == '\n'
    }

    /**
     * Dışa aktarmada metin alanlarını formül enjeksiyonuna karşı etkisizleştirir.
     * Değer =, +, -, @, sekme veya satır başı ile başlıyorsa (veya başta boşluklar olup ilk anlamlı
     * karakter bunlardan biriyse) başına tek tırnak (') ekler.
     */
    fun neutralizeTextForExport(value: String): String {
        if (value.isEmpty()) return ""
        val first = value[0]
        if (isFormulaTriggerChar(first)) {
            return "'$value"
        }
        val afterLeadingSpaces = value.trimStart(' ')
        if (afterLeadingSpaces.isNotEmpty() && isFormulaTriggerChar(afterLeadingSpaces[0])) {
            return "'$value"
        }
        return value
    }

    /**
     * İçe aktarmada formül korumasının eklediği baştaki tek tırnağı YALNIZCA ardından
     * =, +, -, @, sekme (\t) veya satır başı (\r, \n) geliyorsa kaldırır.
     * Diğer baştaki tek tırnaklar (ör. "'Ali", "'O'Connor") adın parçası olarak korunur.
     */
    fun unescapeImportedFormulaPrefix(value: String): String {
        if (value.length >= 2 && value[0] == '\'' && isFormulaTriggerChar(value[1])) {
            return value.substring(1)
        }
        return value
    }

    /**
     * Metin hücresini formül koruması ve RFC 4180 tırnak kaçışı ile biçimlendirir.
     */
    fun formatTextCell(value: String?, delimiter: Char = CsvDelimiter.SEMICOLON.char): String {
        val safe = neutralizeTextForExport(value.orEmpty())
        return quoteIfNeeded(safe, delimiter)
    }

    /**
     * Sayı sütunu hücresi (bakiye, tutar, kayıt no): formül ön eki ASLA eklenmez,
     * böylece eksi tutarlar (-125,50) Excel'de doğrudan sayı olarak kalır.
     */
    fun formatNumericCell(value: String, delimiter: Char = CsvDelimiter.SEMICOLON.char): String {
        return quoteIfNeeded(value, delimiter)
    }

    fun quoteIfNeeded(raw: String, delimiter: Char = CsvDelimiter.SEMICOLON.char): String {
        val needsQuoting = raw.any { ch ->
            ch == delimiter || ch == '"' || ch == '\r' || ch == '\n'
        }
        if (!needsQuoting) return raw
        val escaped = raw.replace("\"", "\"\"")
        return "\"$escaped\""
    }

    /**
     * Kuruş değerini Türkçe Excel'in doğrudan sayı olarak okuyacağı biçime çevirir:
     * binlik noktası olmadan, virgüllü 2 ondalık (ör. 12550 -> "125,50", -5000 -> "-50,00").
     */
    fun formatKurusAsTurkishCsvDecimal(signedKurus: Long): String {
        val isNegative = signedKurus < 0L
        val unsignedText = if (signedKurus == Long.MIN_VALUE) {
            "92233720368547758,08"
        } else {
            val absVal = if (isNegative) -signedKurus else signedKurus
            val lira = absVal / 100L
            val kurus = absVal % 100L
            "$lira,${kurus.toString().padStart(2, '0')}"
        }
        return if (isNegative) "-$unsignedText" else unsignedText
    }

    fun encodeUtf8WithBom(text: String): ByteArray {
        val body = text.toByteArray(StandardCharsets.UTF_8)
        val out = ByteArray(UTF8_BOM.size + body.size)
        UTF8_BOM.copyInto(out, destinationOffset = 0)
        body.copyInto(out, destinationOffset = UTF8_BOM.size)
        return out
    }

    fun decodeBytes(rawBytes: ByteArray): Pair<CsvEncoding, String> {
        val hasUtf8Bom = rawBytes.size >= 3 &&
            rawBytes[0] == UTF8_BOM[0] &&
            rawBytes[1] == UTF8_BOM[1] &&
            rawBytes[2] == UTF8_BOM[2]

        if (hasUtf8Bom) {
            val decoded = tryDecodeStrictUtf8(rawBytes, offset = 3)
            if (decoded != null) {
                return CsvEncoding.UTF_8_BOM to decoded
            }
        } else {
            val decoded = tryDecodeStrictUtf8(rawBytes, offset = 0)
            if (decoded != null) {
                return CsvEncoding.UTF_8 to decoded
            }
        }
        return CsvEncoding.WINDOWS_1254 to String(rawBytes, WINDOWS_1254)
    }

    private fun tryDecodeStrictUtf8(bytes: ByteArray, offset: Int): String? {
        return try {
            val decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
        } catch (_: CharacterCodingException) {
            null
        }
    }

    /**
     * İlk en fazla 10 mantıksal satırı inceleyerek tırnak dışındaki ayraçlardan
     * (;, , veya TAB) en tutarlı olanını otomatik seçer.
     */
    fun detectDelimiter(text: String): CsvDelimiter {
        val sampleLines = extractSampleOutsideQuoteSegments(text, maxLines = 10)
        if (sampleLines.isEmpty()) return CsvDelimiter.SEMICOLON

        val candidates = listOf(CsvDelimiter.SEMICOLON, CsvDelimiter.TAB, CsvDelimiter.COMMA)
        var bestDelimiter = CsvDelimiter.SEMICOLON
        var bestScore = -1

        for (candidate in candidates) {
            val counts = sampleLines.map { line -> countCharOutsideQuotes(line, candidate.char) }
            val nonZeroLines = counts.filter { it > 0 }
            if (nonZeroLines.isEmpty()) continue

            val firstCount = counts.first()
            val consistentLines = counts.count { it == firstCount && it > 0 }
            val totalHits = nonZeroLines.sum()
            val score = (consistentLines * 1_000) + totalHits + if (candidate == CsvDelimiter.SEMICOLON) 1 else 0
            if (score > bestScore) {
                bestScore = score
                bestDelimiter = candidate
            }
        }
        return bestDelimiter
    }

    private fun extractSampleOutsideQuoteSegments(text: String, maxLines: Int): List<String> {
        val result = ArrayList<String>(maxLines)
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length && result.size < maxLines) {
            val ch = text[i]
            if (inQuotes) {
                current.append(ch)
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        current.append('"')
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                }
            } else {
                when (ch) {
                    '"' -> {
                        inQuotes = true
                        current.append(ch)
                    }
                    '\r', '\n' -> {
                        if (current.isNotBlank()) {
                            result.add(current.toString())
                        }
                        current.setLength(0)
                        if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') {
                            i++
                        }
                    }
                    else -> current.append(ch)
                }
            }
            i++
        }
        if (result.size < maxLines && current.isNotBlank()) {
            result.add(current.toString())
        }
        return result
    }

    private fun countCharOutsideQuotes(line: String, target: Char): Int {
        var count = 0
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < line.length && line[i + 1] == '"') {
                        i += 2
                        continue
                    } else {
                        inQuotes = false
                    }
                }
            } else {
                if (ch == '"') {
                    inQuotes = true
                } else if (ch == target) {
                    count++
                }
            }
            i++
        }
        return count
    }

    /**
     * Akışlı sınırlı okuma: 5 MB sınırını aşan CSV dosyaları belleğe alınmadan reddedilir.
     */
    fun readBoundedCsvStream(
        inputStream: InputStream,
        maxBytes: Int = MAX_CSV_FILE_SIZE_BYTES,
    ): CsvResult<ByteArray> {
        return try {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(STREAM_BUFFER_SIZE)
            var total = 0L
            while (true) {
                val read = inputStream.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes.toLong()) {
                    return CsvResult.Failure(CsvTransferError.FileTooLarge)
                }
                out.write(buffer, 0, read)
            }
            val bytes = out.toByteArray()
            if (bytes.isEmpty()) {
                return CsvResult.Failure(CsvTransferError.EmptyFile)
            }
            CsvResult.Success(bytes)
        } catch (_: Throwable) {
            CsvResult.Failure(CsvTransferError.IoFailure)
        }
    }

    /**
     * RFC 4180 tam uyumlu CSV ayrıştırıcı.
     * - Tırnaklı alan içinde ayraç, çift tırnak ("") ve satır sonu (\n, \r\n) destekler.
     * - Her mantıksal satırın dosyadaki 1-tabanlı fiziksel satır numarasını korur.
     * - En fazla maxDataRows + 1 satıra kadar (başlık + 5.000 veri satırı) izin verir; aşarsa TooManyRows döner.
     */
    fun parseCsvBytes(
        rawBytes: ByteArray,
        maxDataRows: Int = MAX_CSV_DATA_ROWS,
        forcedDelimiter: CsvDelimiter? = null,
    ): CsvResult<CsvParsedTable> {
        if (rawBytes.isEmpty()) {
            return CsvResult.Failure(CsvTransferError.EmptyFile)
        }
        if (rawBytes.size > MAX_CSV_FILE_SIZE_BYTES) {
            return CsvResult.Failure(CsvTransferError.FileTooLarge)
        }

        val (encoding, text) = decodeBytes(rawBytes)
        if (text.isBlank()) {
            return CsvResult.Failure(CsvTransferError.EmptyFile)
        }

        val delimiter = forcedDelimiter ?: detectDelimiter(text)
        val rows = ArrayList<List<String>>()
        val startLines = ArrayList<Int>()
        val maxAllowedPhysicalLogicalRows = maxDataRows + 1

        var currentRow = ArrayList<String>()
        val currentField = StringBuilder()
        var inQuotes = false
        var fieldStartedWithQuote = false
        var physicalLine = 1
        var rowStartLine = 1
        var rowHasContent = false
        var i = 0

        fun finishRow() {
            currentRow.add(currentField.toString())
            currentField.setLength(0)
            val isAllEmpty = currentRow.all { it.isEmpty() }
            if (!isAllEmpty) {
                rows.add(currentRow)
                startLines.add(rowStartLine)
            }
            currentRow = ArrayList()
            rowHasContent = false
            fieldStartedWithQuote = false
        }

        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                when (ch) {
                    '"' -> {
                        if (i + 1 < text.length && text[i + 1] == '"') {
                            currentField.append('"')
                            i += 2
                            continue
                        } else {
                            inQuotes = false
                            // Kapanan tırnaktan sonra yalnızca ayraç, satır sonu veya EOF gelebilir
                            val next = if (i + 1 < text.length) text[i + 1] else null
                            if (next != null && next != delimiter.char && next != '\r' && next != '\n') {
                                return CsvResult.Failure(CsvTransferError.MalformedCsv)
                            }
                        }
                    }
                    '\r' -> {
                        currentField.append('\r')
                        if (i + 1 < text.length && text[i + 1] == '\n') {
                            currentField.append('\n')
                            i++
                        }
                        physicalLine++
                    }
                    '\n' -> {
                        currentField.append('\n')
                        physicalLine++
                    }
                    else -> currentField.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> {
                        if (currentField.isEmpty() && !fieldStartedWithQuote) {
                            if (!rowHasContent) {
                                rowStartLine = physicalLine
                                rowHasContent = true
                            }
                            inQuotes = true
                            fieldStartedWithQuote = true
                        } else {
                            return CsvResult.Failure(CsvTransferError.MalformedCsv)
                        }
                    }
                    delimiter.char -> {
                        if (!rowHasContent) {
                            rowStartLine = physicalLine
                            rowHasContent = true
                        }
                        currentRow.add(currentField.toString())
                        currentField.setLength(0)
                        fieldStartedWithQuote = false
                    }
                    '\r', '\n' -> {
                        if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') {
                            i++
                        }
                        if (rowHasContent || currentField.isNotEmpty() || currentRow.isNotEmpty()) {
                            finishRow()
                            if (rows.size > maxAllowedPhysicalLogicalRows) {
                                return CsvResult.Failure(CsvTransferError.TooManyRows)
                            }
                        }
                        physicalLine++
                        rowStartLine = physicalLine
                    }
                    else -> {
                        if (!rowHasContent) {
                            rowStartLine = physicalLine
                            rowHasContent = true
                        }
                        currentField.append(ch)
                    }
                }
            }
            i++
        }

        if (inQuotes) {
            return CsvResult.Failure(CsvTransferError.MalformedCsv)
        }

        if (rowHasContent || currentField.isNotEmpty() || currentRow.isNotEmpty()) {
            finishRow()
            if (rows.size > maxAllowedPhysicalLogicalRows) {
                return CsvResult.Failure(CsvTransferError.TooManyRows)
            }
        }

        if (rows.isEmpty()) {
            return CsvResult.Failure(CsvTransferError.EmptyFile)
        }

        return CsvResult.Success(
            CsvParsedTable(
                encoding = encoding,
                delimiter = delimiter,
                rows = rows,
                rowStartLineNumbers = startLines,
            ),
        )
    }
}
