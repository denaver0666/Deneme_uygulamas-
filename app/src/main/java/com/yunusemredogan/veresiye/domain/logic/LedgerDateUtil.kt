package com.yunusemredogan.veresiye.domain.logic

import java.util.Calendar
import java.util.TimeZone

enum class DateValidationError {
    ENTRY_DATE_IN_FUTURE,
    DUE_DATE_BEFORE_ENTRY_DATE,
}

sealed interface DateValidationResult {
    data object Valid : DateValidationResult
    data class Invalid(val error: DateValidationError) : DateValidationResult
}

/**
 * Saat dilimi kaynaklı 1 gün kayma hatalarını (Europe/Istanbul UTC+3 veya batı saat dilimleri)
 * kesin olarak önlemek için tüm takvim tarihlerini kanonik "seçilen yıl-ay-gün 00:00:00 UTC"
 * milisaniye değeri olarak işler. Material 3 DatePicker da aynı UTC gece yarısı standardını kullanır.
 */
object LedgerDateUtil {

    private val utcTimeZone: TimeZone = TimeZone.getTimeZone("UTC")

    fun toUtcMidnightMillis(year: Int, month1To12: Int, dayOfMonth: Int): Long {
        val utcCalendar = Calendar.getInstance(utcTimeZone).apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month1To12 - 1)
            set(Calendar.DAY_OF_MONTH, dayOfMonth)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return utcCalendar.timeInMillis
    }

    /**
     * Verilen anın (nowMillis) cihazın yerel saat dilimindeki (ör. Europe/Istanbul) takvim gününü
     * okur ve o takvim gününün kanonik UTC gece yarısı milisaniyesini döndürür.
     */
    fun todayUtcMidnightMillis(
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): Long {
        val localCalendar = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
        }
        return toUtcMidnightMillis(
            year = localCalendar.get(Calendar.YEAR),
            month1To12 = localCalendar.get(Calendar.MONTH) + 1,
            dayOfMonth = localCalendar.get(Calendar.DAY_OF_MONTH),
        )
    }

    /**
     * Material 3 DatePicker'dan dönen UTC milisaniyesini (yıl, ay, gün) değişmeden
     * tam 00:00:00.000 UTC değerine normalize eder.
     */
    fun normalizePickerUtcMillis(pickerUtcMillis: Long): Long {
        val utcCalendar = Calendar.getInstance(utcTimeZone).apply {
            timeInMillis = pickerUtcMillis
        }
        return toUtcMidnightMillis(
            year = utcCalendar.get(Calendar.YEAR),
            month1To12 = utcCalendar.get(Calendar.MONTH) + 1,
            dayOfMonth = utcCalendar.get(Calendar.DAY_OF_MONTH),
        )
    }

    /**
     * Kanonik UTC gece yarısı tarihini yerel saat diliminden bağımsız olarak "gg.aa.yyyy"
     * biçiminde döndürür; saat dilimi ne olursa olsun 1 gün kayma olmaz.
     */
    fun formatUtcDateTurkish(utcMidnightMillis: Long): String {
        val utcCalendar = Calendar.getInstance(utcTimeZone).apply {
            timeInMillis = utcMidnightMillis
        }
        val day = utcCalendar.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        val month = (utcCalendar.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        val year = utcCalendar.get(Calendar.YEAR).toString().padStart(4, '0')
        return "$day.$month.$year"
    }

    fun validateEntryAndDueDate(
        entryDateUtcMidnight: Long,
        dueDateUtcMidnight: Long?,
        todayUtcMidnight: Long,
    ): DateValidationResult {
        val normalizedEntry = normalizePickerUtcMillis(entryDateUtcMidnight)
        val normalizedToday = normalizePickerUtcMillis(todayUtcMidnight)

        if (normalizedEntry > normalizedToday) {
            return DateValidationResult.Invalid(DateValidationError.ENTRY_DATE_IN_FUTURE)
        }

        if (dueDateUtcMidnight != null) {
            val normalizedDue = normalizePickerUtcMillis(dueDateUtcMidnight)
            if (normalizedDue < normalizedEntry) {
                return DateValidationResult.Invalid(DateValidationError.DUE_DATE_BEFORE_ENTRY_DATE)
            }
        }

        return DateValidationResult.Valid
    }
}
