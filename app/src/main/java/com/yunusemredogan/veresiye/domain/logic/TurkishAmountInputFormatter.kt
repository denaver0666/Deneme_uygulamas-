package com.yunusemredogan.veresiye.domain.logic

/**
 * Canlı tutar biçimlendirme çıktısı.
 * [text] Türk usulü binlik noktalı ve en fazla 2 kuruş haneli metin,
 * [cursorOffset] ise [text] içindeki güncel imleç konumudur.
 */
data class FormattedAmountInput(
    val text: String,
    val cursorOffset: Int,
)

/**
 * Saf Kotlin Türk lirası canlı tutar giriş biçimlendiricisi.
 *
 * Kurallar:
 * - Binlik ayırıcı nokta (`.`), ondalık ayırıcı virgül (`,`), en fazla 2 ondalık basamak.
 * - Taşma koruması: en fazla 9 tam sayı basamağı (`999.999.999,99` — `TurkishMoneyParser.MAX_AMOUNT_KURUS` ile uyumlu).
 * - Baştaki gereksiz sıfırlar sadeleştirilir (`"00"` -> `"0"`, `"05"` -> `"5"`), ancak `"0"`, `"0,"`, `"0,5"` korunur.
 * - Klavyeden `.` yazımı: metinde henüz `,` yoksa ve `.` tek karakter olarak imlecin sonunda yazıldıysa
 *   sessizce silinmez; ondalık ayırıcı (`,`) olarak yorumlanır (`"12."` -> `"12,"`, ardından `"5"` -> `"12,5"`).
 * - Yapıştırma / toplu giriş: metinde `,` yoksa noktalar yalnızca ilk grup 1–3 rakam ve sonraki her grup tam 3 rakam
 *   olduğunda binlik ayırıcı sayılır (`"1.234.567"` -> `"1.234.567"`). Aksi halde son nokta ondalık virgül olur
 *   (`"12.5"` -> `"12,5"`, `"1.234.50"` -> `"1.234,50"`).
 * - Backspace ile binlik nokta silindiğinde noktanın hemen solundaki rakam da silinir; imleç nokta üzerinde takılmaz.
 * - `Long` kuruş dönüşümü yine mevcut [TurkishMoneyParser.parseToKurus] üzerinden yapılır.
 */
object TurkishAmountInputFormatter {

    const val MAX_INTEGER_DIGITS = 9
    const val MAX_DECIMAL_DIGITS = 2

    fun format(rawInput: String): String {
        if (rawInput.isEmpty()) return ""
        return formatPasteOrStandalone(rawInput, rawInput.length).text
    }

    fun formatWithCursor(
        previousText: String,
        previousCursor: Int,
        newText: String,
        newCursor: Int,
    ): FormattedAmountInput {
        val safePrevCursor = previousCursor.coerceIn(0, previousText.length)
        val safeNewCursor = newCursor.coerceIn(0, newText.length)

        if (newText.isEmpty()) {
            return FormattedAmountInput(text = "", cursorOffset = 0)
        }

        val edit = computeEditDiff(previousText, newText)
        val inserted = edit.inserted
        val deleted = edit.deleted
        val prefixLen = edit.prefixLen
        val suffixLen = edit.suffixLen

        // 1) Kullanıcı klavyeden tek `.` yazdı (imleç metnin sonunda ve henüz virgül yok):
        //    sessizce silme; ondalık ayırıcı `,` olarak yorumla.
        val remainingBeforeInsert = previousText.substring(0, prefixLen)
        if (inserted == "." && suffixLen == 0) {
            if (!remainingBeforeInsert.contains(',')) {
                val convertedText = newText.substring(0, prefixLen) + ","
                return formatStrippingAllDots(
                    sourceText = convertedText,
                    cursorOffset = convertedText.length,
                )
            } else {
                // Zaten virgül varken eklenen nokta yoksayılır
                val withoutDot = newText.removeRange(prefixLen, prefixLen + 1)
                return formatStrippingAllDots(
                    sourceText = withoutDot,
                    cursorOffset = (safeNewCursor - 1).coerceIn(0, withoutDot.length),
                )
            }
        }

        // 2) Kullanıcı Backspace ile mevcut binlik `.` ayıracını sildi:
        //    imlecin takılmaması için noktanın hemen solundaki rakamı da sil.
        if (inserted.isEmpty() && deleted == "." && prefixLen > 0) {
            val leftChar = newText[prefixLen - 1]
            if (leftChar.isDigit()) {
                val adjustedText = newText.removeRange(prefixLen - 1, prefixLen)
                val adjustedCursor = (safeNewCursor - 1).coerceIn(0, adjustedText.length)
                return formatStrippingAllDots(
                    sourceText = adjustedText,
                    cursorOffset = adjustedCursor,
                )
            }
        }

        // 3) Yeni eklenen metinde hiç `.` yoksa (rakam/virgül yazımı veya silme):
        //    metindeki tüm `.` karakterleri önceki biçimlendirmeden kalan binlik ayırıcılardır.
        if (!inserted.contains('.')) {
            return formatStrippingAllDots(
                sourceText = newText,
                cursorOffset = safeNewCursor,
            )
        }

        // 4) Yapıştırma veya birden fazla karakterle `.` içeren giriş (ya da metin ortasına `.` ekleme):
        //    nokta yalnızca her nokta grubu tam 3 rakam ise binlik sayılır.
        //    Not: Eğer kullanıcı metnin ortasına tek `.` bastıysa ve metinde zaten `,` yoksa,
        //    yapıştırma kuralına göre 3 basamaklı binlik grubu bozulmuyorsa binlik kalır;
        //    yapıştırma örneği "12.5" -> "12,5", "1.234.567" -> "1.234.567", "1.234,50" -> "1.234,50".
        return formatPasteOrStandalone(
            rawInput = newText,
            cursorOffset = safeNewCursor,
        )
    }

    private fun formatPasteOrStandalone(
        rawInput: String,
        cursorOffset: Int,
    ): FormattedAmountInput {
        val safeCursor = cursorOffset.coerceIn(0, rawInput.length)

        // Metinde zaten virgül varsa tüm noktalar binlik ayırıcıdır.
        if (rawInput.contains(',')) {
            return formatStrippingAllDots(rawInput, safeCursor)
        }

        // Yalnızca rakam ve noktalardan oluşan yapıyı incele
        val digitsAndDots = buildString(rawInput.length) {
            for (ch in rawInput) {
                if (ch.isDigit() || ch == '.') append(ch)
            }
        }

        if (!digitsAndDots.contains('.')) {
            return formatStrippingAllDots(rawInput, safeCursor)
        }

        if (isStrictlyValidThousandsGrouping(digitsAndDots)) {
            return formatStrippingAllDots(rawInput, safeCursor)
        }

        // Her nokta grubu tam 3 rakam değilse: son nokta ondalık ayırıcı (`,`),
        // varsa önceki noktalar binlik ayırıcı olarak soyulur.
        val lastDotIndex = rawInput.lastIndexOf('.')
        val converted = buildString(rawInput.length) {
            rawInput.forEachIndexed { idx, ch ->
                if (idx == lastDotIndex) {
                    append(',')
                } else {
                    append(ch)
                }
            }
        }
        return formatStrippingAllDots(converted, safeCursor)
    }

    /**
     * Bir noktalı sayı dizgisinin kesin Türk binlik gruplaması olup olmadığını denetler.
     * Geçerli örnekler: `"1.234"`, `"12.345"`, `"123.456"`, `"1.234.567"`.
     * Geçersiz örnekler: `"12.5"`, `"12.50"`, `"12."`, `".5"`, `"1234.567"`, `"1.234.50"`, `"1..234"`.
     */
    private fun isStrictlyValidThousandsGrouping(digitsAndDots: String): Boolean {
        val parts = digitsAndDots.split('.')
        if (parts.size < 2) return false
        val first = parts[0]
        if (first.isEmpty() || first.length > 3 || !first.all { it.isDigit() }) return false
        for (i in 1 until parts.size) {
            val group = parts[i]
            if (group.length != 3 || !group.all { it.isDigit() }) return false
        }
        return true
    }

    /**
     * Metindeki tüm `.` karakterlerini binlik ayırıcı olarak soyar, yalnızca rakamları ve ilk `,`
     * karakterini koruyarak Türk usulü binlik noktalı metin + kesin imleç konumu üretir.
     */
    private fun formatStrippingAllDots(
        sourceText: String,
        cursorOffset: Int,
    ): FormattedAmountInput {
        val safeCursor = cursorOffset.coerceIn(0, sourceText.length)

        val rawIntBuilder = StringBuilder()
        val rawDecBuilder = StringBuilder()
        var hasComma = false
        var intDigitsBeforeCursor = 0
        var decDigitsBeforeCursor = 0
        var cursorAfterComma = false

        for (i in sourceText.indices) {
            val ch = sourceText[i]
            val isBeforeCursor = i < safeCursor
            when {
                ch.isDigit() -> {
                    if (!hasComma) {
                        rawIntBuilder.append(ch)
                        if (isBeforeCursor) intDigitsBeforeCursor++
                    } else {
                        rawDecBuilder.append(ch)
                        if (isBeforeCursor) decDigitsBeforeCursor++
                    }
                }
                ch == ',' && !hasComma -> {
                    hasComma = true
                    if (isBeforeCursor) cursorAfterComma = true
                }
                // `.`, boşluk, para simgesi, harf, fazla virgül yoksayılır
            }
        }

        val rawInt = rawIntBuilder.toString()
        val rawDec = rawDecBuilder.toString()

        if (rawInt.isEmpty() && !hasComma) {
            return FormattedAmountInput(text = "", cursorOffset = 0)
        }

        // Baştaki gereksiz sıfırları normalize et ve taşma sınırına (9 basamak) kırp
        val normalizedInt: String
        val adjustedIntDigitsBeforeCursor: Int
        if (rawInt.isEmpty()) {
            // Virgülle başlayan giriş (",5" -> "0,5" veya "," -> "0,")
            normalizedInt = "0"
            adjustedIntDigitsBeforeCursor = if (cursorAfterComma) 1 else 1
        } else {
            var leadingZerosRemoved = 0
            while (
                leadingZerosRemoved < rawInt.length - 1 &&
                rawInt[leadingZerosRemoved] == '0'
            ) {
                leadingZerosRemoved++
            }
            val stripped = rawInt.substring(leadingZerosRemoved)
            normalizedInt = stripped.take(MAX_INTEGER_DIGITS)
            adjustedIntDigitsBeforeCursor = (intDigitsBeforeCursor - leadingZerosRemoved)
                .coerceIn(0, normalizedInt.length)
        }

        val normalizedDec = rawDec.take(MAX_DECIMAL_DIGITS)
        val adjustedDecDigitsBeforeCursor = decDigitsBeforeCursor.coerceIn(0, normalizedDec.length)

        val groupedInt = insertThousandsDots(normalizedInt)
        val formattedText = if (hasComma) {
            "$groupedInt,$normalizedDec"
        } else {
            groupedInt
        }

        val mappedCursor = if (hasComma && cursorAfterComma) {
            groupedInt.length + 1 + adjustedDecDigitsBeforeCursor
        } else {
            mapIntDigitIndexToGroupedCursor(groupedInt, adjustedIntDigitsBeforeCursor)
        }

        return FormattedAmountInput(
            text = formattedText,
            cursorOffset = mappedCursor.coerceIn(0, formattedText.length),
        )
    }

    private fun insertThousandsDots(digits: String): String {
        if (digits.length <= 3) return digits
        val result = StringBuilder(digits.length + (digits.length - 1) / 3)
        val firstGroupLen = digits.length % 3
        var idx = 0
        if (firstGroupLen > 0) {
            result.append(digits, 0, firstGroupLen)
            idx = firstGroupLen
            if (idx < digits.length) result.append('.')
        }
        while (idx < digits.length) {
            val end = (idx + 3).coerceAtMost(digits.length)
            result.append(digits, idx, end)
            idx = end
            if (idx < digits.length) result.append('.')
        }
        return result.toString()
    }

    private fun mapIntDigitIndexToGroupedCursor(
        groupedInt: String,
        digitsBeforeCursor: Int,
    ): Int {
        if (digitsBeforeCursor <= 0) return 0
        var seenDigits = 0
        for (i in groupedInt.indices) {
            if (groupedInt[i].isDigit()) {
                seenDigits++
                if (seenDigits == digitsBeforeCursor) {
                    return i + 1
                }
            }
        }
        return groupedInt.length
    }

    private data class EditDiff(
        val prefixLen: Int,
        val suffixLen: Int,
        val deleted: String,
        val inserted: String,
    )

    private fun computeEditDiff(previous: String, current: String): EditDiff {
        val minLen = minOf(previous.length, current.length)
        var prefixLen = 0
        while (prefixLen < minLen && previous[prefixLen] == current[prefixLen]) {
            prefixLen++
        }
        var suffixLen = 0
        val maxSuffix = minLen - prefixLen
        while (
            suffixLen < maxSuffix &&
            previous[previous.length - 1 - suffixLen] == current[current.length - 1 - suffixLen]
        ) {
            suffixLen++
        }
        val deleted = previous.substring(prefixLen, previous.length - suffixLen)
        val inserted = current.substring(prefixLen, current.length - suffixLen)
        return EditDiff(
            prefixLen = prefixLen,
            suffixLen = suffixLen,
            deleted = deleted,
            inserted = inserted,
        )
    }
}
