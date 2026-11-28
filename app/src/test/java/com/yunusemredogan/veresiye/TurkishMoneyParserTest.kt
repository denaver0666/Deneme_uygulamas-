package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.domain.logic.MoneyParseError
import com.yunusemredogan.veresiye.domain.logic.MoneyParseResult
import com.yunusemredogan.veresiye.domain.logic.TurkishMoneyParser
import org.junit.Assert.assertEquals
import org.junit.Test

class TurkishMoneyParserTest {

    @Test
    fun `parses valid Turkish currency formats into exact Long kurus`() {
        assertEquals(MoneyParseResult.Valid(12_550L), TurkishMoneyParser.parseToKurus("125,50"))
        assertEquals(MoneyParseResult.Valid(12_500L), TurkishMoneyParser.parseToKurus("125"))
        assertEquals(MoneyParseResult.Valid(50L), TurkishMoneyParser.parseToKurus("0,50"))
        assertEquals(MoneyParseResult.Valid(12_550L), TurkishMoneyParser.parseToKurus("125,5"))
        assertEquals(MoneyParseResult.Valid(125_050L), TurkishMoneyParser.parseToKurus("1.250,50"))
        assertEquals(MoneyParseResult.Valid(125_000L), TurkishMoneyParser.parseToKurus("1.250"))
        assertEquals(MoneyParseResult.Valid(100_000_000L), TurkishMoneyParser.parseToKurus("1.000.000"))
        assertEquals(MoneyParseResult.Valid(12_550L), TurkishMoneyParser.parseToKurus("  125,50 ₺  "))
        assertEquals(MoneyParseResult.Valid(12_550L), TurkishMoneyParser.parseToKurus("125,50 TL"))
        assertEquals(MoneyParseResult.Valid(1L), TurkishMoneyParser.parseToKurus("0,01"))
        assertEquals(
            MoneyParseResult.Valid(TurkishMoneyParser.MAX_AMOUNT_KURUS),
            TurkishMoneyParser.parseToKurus("999.999.999,99"),
        )
    }

    @Test
    fun `rejects empty zero negative and invalid formats`() {
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.EMPTY), TurkishMoneyParser.parseToKurus(""))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.EMPTY), TurkishMoneyParser.parseToKurus("   "))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.ZERO_NOT_ALLOWED), TurkishMoneyParser.parseToKurus("0"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.ZERO_NOT_ALLOWED), TurkishMoneyParser.parseToKurus("0,00"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.ZERO_NOT_ALLOWED), TurkishMoneyParser.parseToKurus("0,0"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.NEGATIVE_NOT_ALLOWED), TurkishMoneyParser.parseToKurus("-10,50"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT), TurkishMoneyParser.parseToKurus("+10,50"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT), TurkishMoneyParser.parseToKurus("12,"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT), TurkishMoneyParser.parseToKurus(",50"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT), TurkishMoneyParser.parseToKurus("12,5,0"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT), TurkishMoneyParser.parseToKurus("abc"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT), TurkishMoneyParser.parseToKurus("12 50"))
        assertEquals(MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT), TurkishMoneyParser.parseToKurus("1..250"))
    }

    @Test
    fun `rejects dot used as decimal separator and more than two fraction digits`() {
        assertEquals(
            MoneyParseResult.Invalid(MoneyParseError.USE_COMMA_FOR_KURUS),
            TurkishMoneyParser.parseToKurus("12.50"),
        )
        assertEquals(
            MoneyParseResult.Invalid(MoneyParseError.USE_COMMA_FOR_KURUS),
            TurkishMoneyParser.parseToKurus("0.5"),
        )
        assertEquals(
            MoneyParseResult.Invalid(MoneyParseError.TOO_MANY_FRACTION_DIGITS),
            TurkishMoneyParser.parseToKurus("12,345"),
        )
    }

    @Test
    fun `rejects amounts exceeding safe upper bound without Long overflow`() {
        assertEquals(
            MoneyParseResult.Invalid(MoneyParseError.TOO_LARGE),
            TurkishMoneyParser.parseToKurus("1.000.000.000,00"),
        )
        assertEquals(
            MoneyParseResult.Invalid(MoneyParseError.TOO_LARGE),
            TurkishMoneyParser.parseToKurus("99999999999999999999999999999"),
        )
    }

    @Test
    fun `rejects leading zero thousands groups such as 0 dot 500 while keeping 0 comma 50 valid`() {
        assertEquals(
            MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT),
            TurkishMoneyParser.parseToKurus("0.500"),
        )
        assertEquals(
            MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT),
            TurkishMoneyParser.parseToKurus("00.500"),
        )
        assertEquals(
            MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT),
            TurkishMoneyParser.parseToKurus("000.500"),
        )
        assertEquals(
            MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT),
            TurkishMoneyParser.parseToKurus("0.000,50"),
        )
        assertEquals(MoneyParseResult.Valid(50L), TurkishMoneyParser.parseToKurus("0,50"))
        assertEquals(MoneyParseResult.Valid(150_000L), TurkishMoneyParser.parseToKurus("1.500,00"))
    }

    @Test
    fun `formats positive kurus cleanly for Turkish input fields`() {
        assertEquals("125,50", TurkishMoneyParser.formatKurusForInput(12_550L))
        assertEquals("50,00", TurkishMoneyParser.formatKurusForInput(5_000L))
        assertEquals("0,05", TurkishMoneyParser.formatKurusForInput(5L))
    }
}
