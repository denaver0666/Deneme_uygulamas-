package com.yunusemredogan.veresiye.domain.logic

enum class MoneyParseError {
    EMPTY,
    NEGATIVE_NOT_ALLOWED,
    ZERO_NOT_ALLOWED,
    USE_COMMA_FOR_KURUS,
    TOO_MANY_FRACTION_DIGITS,
    INVALID_FORMAT,
    TOO_LARGE,
}

sealed interface MoneyParseResult {
    data class Valid(val kurus: Long) : MoneyParseResult
    data class Invalid(val error: MoneyParseError) : MoneyParseResult
}

/**
 * Türkçe para girişini ("125,50", "1.250,50", "125", "0,50") ondalıklı sayı (Double/Float)
 * kullanmadan doğrudan tam sayı kuruş (Long) değerine çevirir.
 */
object TurkishMoneyParser {

    // 999.999.999,99 ₺ — esnaf defteri için güvenli üst sınır (Long taşmasından çok uzak)
    const val MAX_AMOUNT_KURUS: Long = 99_999_999_999L
    private const val MAX_LIRA_PART: Long = MAX_AMOUNT_KURUS / 100L

    fun parseToKurus(rawInput: String): MoneyParseResult {
        val cleaned = rawInput
            .replace("₺", "")
            .replace("TL", "", ignoreCase = true)
            .trim()

        if (cleaned.isEmpty()) {
            return MoneyParseResult.Invalid(MoneyParseError.EMPTY)
        }

        if (cleaned.startsWith("-")) {
            return MoneyParseResult.Invalid(MoneyParseError.NEGATIVE_NOT_ALLOWED)
        }

        if (cleaned.startsWith("+")) {
            return MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT)
        }

        // Boşluk veya izin verilmeyen karakter kontrolü (yalnızca rakam, virgül ve binlik noktası)
        for (ch in cleaned) {
            if (ch !in '0'..'9' && ch != ',' && ch != '.') {
                return MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT)
            }
        }

        val commaCount = cleaned.count { it == ',' }
        if (commaCount > 1) {
            return MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT)
        }

        val parts = cleaned.split(',')
        val integerPartRaw = parts[0]
        val fractionPartRaw = if (parts.size == 2) parts[1] else ""

        if (integerPartRaw.isEmpty()) {
            return MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT)
        }

        if (fractionPartRaw.contains('.')) {
            return MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT)
        }

        if (parts.size == 2 && fractionPartRaw.isEmpty()) {
            return MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT)
        }

        if (fractionPartRaw.length > 2) {
            return MoneyParseResult.Invalid(MoneyParseError.TOO_MANY_FRACTION_DIGITS)
        }

        // Nokta yalnızca geçerli 3'lü binlik gruplarında kabul edilir (ör. "1.250" veya "1.250.000").
        // "12.50" veya "0.5" gibi kuruş ayırıcı niyetiyle yazılmış tek noktalar açıkça reddedilir.
        val integerDigits: String = if (integerPartRaw.contains('.')) {
            val dotGroups = integerPartRaw.split('.')
            if (dotGroups.any { it.isEmpty() }) {
                return MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT)
            }
            if (dotGroups.size == 2 && commaCount == 0 && dotGroups[1].length in 1..2) {
                return MoneyParseResult.Invalid(MoneyParseError.USE_COMMA_FOR_KURUS)
            }
            val firstGroup = dotGroups[0]
            if (firstGroup.length !in 1..3 || firstGroup.startsWith("0")) {
                return MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT)
            }
            for (i in 1 until dotGroups.size) {
                if (dotGroups[i].length != 3) {
                    return MoneyParseResult.Invalid(MoneyParseError.INVALID_FORMAT)
                }
            }
            dotGroups.joinToString(separator = "")
        } else {
            integerPartRaw
        }

        // Tam sayı lira kısmını taşma olmadan ayrıştır
        var liraValue = 0L
        for (ch in integerDigits) {
            val digit = ch - '0'
            if (liraValue > (MAX_LIRA_PART - digit) / 10L) {
                return MoneyParseResult.Invalid(MoneyParseError.TOO_LARGE)
            }
            liraValue = liraValue * 10L + digit
        }

        val kurusValue: Long = when (fractionPartRaw.length) {
            0 -> 0L
            1 -> (fractionPartRaw[0] - '0') * 10L
            2 -> (fractionPartRaw[0] - '0') * 10L + (fractionPartRaw[1] - '0')
            else -> return MoneyParseResult.Invalid(MoneyParseError.TOO_MANY_FRACTION_DIGITS)
        }

        val totalKurus = liraValue * 100L + kurusValue
        if (totalKurus == 0L) {
            return MoneyParseResult.Invalid(MoneyParseError.ZERO_NOT_ALLOWED)
        }
        if (totalKurus > MAX_AMOUNT_KURUS) {
            return MoneyParseResult.Invalid(MoneyParseError.TOO_LARGE)
        }

        return MoneyParseResult.Valid(totalKurus)
    }

    /**
     * Kuruş değerini düzenleme/düzeltme formunda gösterilecek Türkçe giriş metnine çevirir.
     * Örnek: 12550L -> "125,50", 5000L -> "50,00"
     */
    fun formatKurusForInput(positiveKurus: Long): String {
        val safe = if (positiveKurus < 0L) -positiveKurus else positiveKurus
        val lira = safe / 100L
        val kurus = safe % 100L
        return "$lira,${kurus.toString().padStart(2, '0')}"
    }
}
