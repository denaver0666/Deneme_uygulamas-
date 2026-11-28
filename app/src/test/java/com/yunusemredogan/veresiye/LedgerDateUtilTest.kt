package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.domain.logic.DateValidationError
import com.yunusemredogan.veresiye.domain.logic.DateValidationResult
import com.yunusemredogan.veresiye.domain.logic.LedgerDateUtil
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class LedgerDateUtilTest {

    @Test
    fun `selected calendar date never shifts by a day across Europe Istanbul and other timezones`() {
        val originalDefault = TimeZone.getDefault()
        try {
            val selectedPickerUtc = LedgerDateUtil.toUtcMidnightMillis(2026, 5, 15)
            val zones = listOf(
                "Europe/Istanbul",
                "UTC",
                "America/Los_Angeles",
                "America/New_York",
                "Asia/Tokyo",
                "Pacific/Kiritimati",
                "Pacific/Pago_Pago",
            )

            for (zoneId in zones) {
                TimeZone.setDefault(TimeZone.getTimeZone(zoneId))
                val normalized = LedgerDateUtil.normalizePickerUtcMillis(selectedPickerUtc)
                assertEquals(
                    "Tarih $zoneId saat diliminde kaymamalı",
                    selectedPickerUtc,
                    normalized,
                )
                assertEquals(
                    "Biçimlenen tarih $zoneId saat diliminde aynı kalmalı",
                    "15.05.2026",
                    LedgerDateUtil.formatUtcDateTurkish(normalized),
                )
            }
        } finally {
            TimeZone.setDefault(originalDefault)
        }
    }

    @Test
    fun `todayUtcMidnightMillis uses Istanbul local date even right after midnight when UTC is still previous day`() {
        val istanbul = TimeZone.getTimeZone("Europe/Istanbul")
        // 15 Mayıs 2026 saat 00:30 Istanbul (UTC+3) == 14 Mayıs 2026 saat 21:30 UTC
        val istanbulAfterMidnight = Calendar.getInstance(istanbul).apply {
            clear()
            set(2026, Calendar.MAY, 15, 0, 30, 0)
        }.timeInMillis

        val todayInIstanbul = LedgerDateUtil.todayUtcMidnightMillis(
            nowMillis = istanbulAfterMidnight,
            timeZone = istanbul,
        )
        assertEquals(LedgerDateUtil.toUtcMidnightMillis(2026, 5, 15), todayInIstanbul)
        assertEquals("15.05.2026", LedgerDateUtil.formatUtcDateTurkish(todayInIstanbul))

        // Aynı anda UTC saat diliminde takvim günü 14 Mayıs 2026'dır
        val todayInUtc = LedgerDateUtil.todayUtcMidnightMillis(
            nowMillis = istanbulAfterMidnight,
            timeZone = TimeZone.getTimeZone("UTC"),
        )
        assertEquals(LedgerDateUtil.toUtcMidnightMillis(2026, 5, 14), todayInUtc)
    }

    @Test
    fun `todayUtcMidnightMillis uses western local date late at night when UTC is already next day`() {
        val losAngeles = TimeZone.getTimeZone("America/Los_Angeles")
        // 15 Mayıs 2026 22:30 PDT (UTC-7) == 16 Mayıs 2026 05:30 UTC
        val laLateNight = Calendar.getInstance(losAngeles).apply {
            clear()
            set(2026, Calendar.MAY, 15, 22, 30, 0)
        }.timeInMillis

        val todayInLa = LedgerDateUtil.todayUtcMidnightMillis(
            nowMillis = laLateNight,
            timeZone = losAngeles,
        )
        assertEquals(LedgerDateUtil.toUtcMidnightMillis(2026, 5, 15), todayInLa)
        assertEquals("15.05.2026", LedgerDateUtil.formatUtcDateTurkish(todayInLa))
    }

    @Test
    fun `rejects future entry date and due date earlier than entry date`() {
        val today = LedgerDateUtil.toUtcMidnightMillis(2026, 5, 15)
        val yesterday = LedgerDateUtil.toUtcMidnightMillis(2026, 5, 14)
        val tomorrow = LedgerDateUtil.toUtcMidnightMillis(2026, 5, 16)
        val nextWeek = LedgerDateUtil.toUtcMidnightMillis(2026, 5, 22)

        // Gelecek işlem tarihi reddedilir
        assertEquals(
            DateValidationResult.Invalid(DateValidationError.ENTRY_DATE_IN_FUTURE),
            LedgerDateUtil.validateEntryAndDueDate(
                entryDateUtcMidnight = tomorrow,
                dueDateUtcMidnight = null,
                todayUtcMidnight = today,
            ),
        )

        // Vade tarihi işlem tarihinden önceyse reddedilir
        assertEquals(
            DateValidationResult.Invalid(DateValidationError.DUE_DATE_BEFORE_ENTRY_DATE),
            LedgerDateUtil.validateEntryAndDueDate(
                entryDateUtcMidnight = today,
                dueDateUtcMidnight = yesterday,
                todayUtcMidnight = today,
            ),
        )

        // Bugünün işlem tarihi ve aynı gün vade kabul edilir
        assertEquals(
            DateValidationResult.Valid,
            LedgerDateUtil.validateEntryAndDueDate(
                entryDateUtcMidnight = today,
                dueDateUtcMidnight = today,
                todayUtcMidnight = today,
            ),
        )

        // Geçmiş işlem tarihi ve ileri vade kabul edilir
        assertEquals(
            DateValidationResult.Valid,
            LedgerDateUtil.validateEntryAndDueDate(
                entryDateUtcMidnight = yesterday,
                dueDateUtcMidnight = nextWeek,
                todayUtcMidnight = today,
            ),
        )
    }
}
