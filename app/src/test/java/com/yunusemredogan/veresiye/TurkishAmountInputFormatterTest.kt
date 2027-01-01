package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.domain.logic.BalanceCalculator
import com.yunusemredogan.veresiye.domain.logic.MoneyParseResult
import com.yunusemredogan.veresiye.domain.logic.TurkishAmountInputFormatter
import com.yunusemredogan.veresiye.domain.logic.TurkishMoneyParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TurkishAmountInputFormatterTest {

    @Test
    fun `formats integer digits with Turkish thousands dots`() {
        assertEquals("", TurkishAmountInputFormatter.format(""))
        assertEquals("1", TurkishAmountInputFormatter.format("1"))
        assertEquals("12", TurkishAmountInputFormatter.format("12"))
        assertEquals("123", TurkishAmountInputFormatter.format("123"))
        assertEquals("1.234", TurkishAmountInputFormatter.format("1234"))
        assertEquals("1.234.567", TurkishAmountInputFormatter.format("1234567"))
        assertEquals("1.440.000", TurkishAmountInputFormatter.format("1440000"))
    }

    @Test
    fun `formats decimals with comma and truncates beyond two decimal digits`() {
        assertEquals("1.234,5", TurkishAmountInputFormatter.format("1234,5"))
        assertEquals("1.234,56", TurkishAmountInputFormatter.format("1234,567"))
        assertEquals("1.234,50", TurkishAmountInputFormatter.format("1234,50,99"))
        assertEquals("0,5", TurkishAmountInputFormatter.format(",5"))
        assertEquals("0,", TurkishAmountInputFormatter.format(","))
    }

    @Test
    fun `paste rules treat dots as thousands only when every dot group has three digits`() {
        assertEquals("1.234.567", TurkishAmountInputFormatter.format("1.234.567"))
        assertEquals("1.234", TurkishAmountInputFormatter.format("1.234"))
        assertEquals("12.345", TurkishAmountInputFormatter.format("12.345"))
        assertEquals("1.234,50", TurkishAmountInputFormatter.format("1.234,50"))
        assertEquals("2.500,5", TurkishAmountInputFormatter.format("  2.500,5 ₺ "))

        // 3 rakam olmayan nokta grubu -> ondalık virgül olarak yorumlanır
        assertEquals("12,5", TurkishAmountInputFormatter.format("12.5"))
        assertEquals("12,50", TurkishAmountInputFormatter.format("12.50"))
        assertEquals("1.234,50", TurkishAmountInputFormatter.format("1.234.50"))
        assertEquals("0,5", TurkishAmountInputFormatter.format(".5"))
    }

    @Test
    fun `typing 12 dot 5 yields 12_50 TL and never 125 TL`() {
        // 1) Klavyeden tek tek yazım: "1" -> "12" -> "12." -> "12," -> "12,5"
        val step1 = TurkishAmountInputFormatter.formatWithCursor("", 0, "1", 1)
        assertEquals("1", step1.text)
        assertEquals(1, step1.cursorOffset)

        val step2 = TurkishAmountInputFormatter.formatWithCursor(step1.text, step1.cursorOffset, "12", 2)
        assertEquals("12", step2.text)
        assertEquals(2, step2.cursorOffset)

        val step3 = TurkishAmountInputFormatter.formatWithCursor(step2.text, step2.cursorOffset, "12.", 3)
        assertEquals("12,", step3.text)
        assertEquals(3, step3.cursorOffset)

        val step4 = TurkishAmountInputFormatter.formatWithCursor(step3.text, step3.cursorOffset, "12,5", 4)
        assertEquals("12,5", step4.text)
        assertEquals(4, step4.cursorOffset)

        val parsedFromKeyboard = TurkishMoneyParser.parseToKurus(step4.text)
        assertEquals(MoneyParseResult.Valid(1_250L), parsedFromKeyboard)
        assertNotEquals(MoneyParseResult.Valid(12_500L), parsedFromKeyboard)
        assertEquals("12,50 ₺", BalanceCalculator.formatKurusAsTurkishLira(1_250L))

        // 2) Yapıştırma: "12.5" -> "12,5" -> 12,50 ₺ (125 ₺ ÇIKMAZ)
        val pasted = TurkishAmountInputFormatter.formatWithCursor("", 0, "12.5", 4)
        assertEquals("12,5", pasted.text)
        val parsedFromPaste = TurkishMoneyParser.parseToKurus(pasted.text)
        assertEquals(MoneyParseResult.Valid(1_250L), parsedFromPaste)
        assertNotEquals(MoneyParseResult.Valid(12_500L), parsedFromPaste)
    }

    @Test
    fun `keyboard dot at end of thousands formatted number converts to decimal comma`() {
        val step = TurkishAmountInputFormatter.formatWithCursor("1.234", 5, "1.234.", 6)
        assertEquals("1.234,", step.text)
        assertEquals(6, step.cursorOffset)

        val afterDigit = TurkishAmountInputFormatter.formatWithCursor(step.text, step.cursorOffset, "1.234,5", 7)
        assertEquals("1.234,5", afterDigit.text)
        assertEquals(7, afterDigit.cursorOffset)
        assertEquals(MoneyParseResult.Valid(123_450L), TurkishMoneyParser.parseToKurus(afterDigit.text))

        // Zaten virgül varken klavyeden basılan nokta yoksayılır
        val ignoredDot = TurkishAmountInputFormatter.formatWithCursor("12,5", 4, "12,5.", 5)
        assertEquals("12,5", ignoredDot.text)
        assertEquals(4, ignoredDot.cursorOffset)
    }

    @Test
    fun `normalizes leading zeros and prevents integer overflow beyond max amount`() {
        assertEquals("0", TurkishAmountInputFormatter.format("0"))
        assertEquals("0", TurkishAmountInputFormatter.format("00"))
        assertEquals("0", TurkishAmountInputFormatter.format("000"))
        assertEquals("5", TurkishAmountInputFormatter.format("05"))
        assertEquals("123", TurkishAmountInputFormatter.format("00123"))
        assertEquals("0,5", TurkishAmountInputFormatter.format("0,5"))
        assertEquals("0,05", TurkishAmountInputFormatter.format("00,05"))

        // En fazla 9 tam sayı basamağı (999.999.999,99 ₺) -> TurkishMoneyParser taşmaz
        val capped = TurkishAmountInputFormatter.format("999999999999,99")
        assertEquals("999.999.999,99", capped)
        val parsed = TurkishMoneyParser.parseToKurus(capped)
        assertTrue(parsed is MoneyParseResult.Valid)
        assertEquals(TurkishMoneyParser.MAX_AMOUNT_KURUS, (parsed as MoneyParseResult.Valid).kurus)
    }

    @Test
    fun `cursor stays accurate during middle edits and backspace never gets stuck on dot`() {
        // Sona basamak ekleme: "123" + "4" -> "1.234", imleç sonda (5)
        val appendDotCross = TurkishAmountInputFormatter.formatWithCursor("123", 3, "1234", 4)
        assertEquals("1.234", appendDotCross.text)
        assertEquals(5, appendDotCross.cursorOffset)

        // Başa basamak ekleme: "123.456" önüne "9" -> "9.123.456", mevcut nokta virgüle dönmemeli!
        val prepend = TurkishAmountInputFormatter.formatWithCursor("123.456", 0, "9123.456", 1)
        assertEquals("9.123.456", prepend.text)
        assertEquals(1, prepend.cursorOffset)

        // Sondan rakam silme: "1.234" -> "1.23" -> "123", mevcut nokta virgüle dönmemeli!
        val deleteLast = TurkishAmountInputFormatter.formatWithCursor("1.234", 5, "1.23", 4)
        assertEquals("123", deleteLast.text)
        assertEquals(3, deleteLast.cursorOffset)

        // Noktanın hemen sağından Backspace: "1.234" (imleç 2) -> sistem "1234" (imleç 1) verir
        // Noktanın solundaki '1' de silinir -> "234", imleç 0
        val backspaceAfterDot = TurkishAmountInputFormatter.formatWithCursor("1.234", 2, "1234", 1)
        assertEquals("234", backspaceAfterDot.text)
        assertEquals(0, backspaceAfterDot.cursorOffset)

        // Büyük sayıda ikinci noktanın hemen sağından Backspace: "1.234.567" (imleç 6) -> "123.567", imleç 3
        val backspaceSecondDot = TurkishAmountInputFormatter.formatWithCursor("1.234.567", 6, "1.234567", 5)
        assertEquals("123.567", backspaceSecondDot.text)
        assertEquals(3, backspaceSecondDot.cursorOffset)
    }

    @Test
    fun `formatted outputs round trip cleanly through TurkishMoneyParser`() {
        val cases = listOf(
            "1" to 100L,
            "12" to 1_200L,
            "123" to 12_300L,
            "1234" to 123_400L,
            "1234567" to 123_456_700L,
            "1234,5" to 123_450L,
            "1234,567" to 123_456L,
            "1.234,50" to 123_450L,
            "1.234.567" to 123_456_700L,
            "12.5" to 1_250L,
        )
        cases.forEach { (raw, expectedKurus) ->
            val formatted = TurkishAmountInputFormatter.format(raw)
            val parsed = TurkishMoneyParser.parseToKurus(formatted)
            assertEquals("Failed for raw=$raw formatted=$formatted", MoneyParseResult.Valid(expectedKurus), parsed)
        }
    }
}
