package com.yunusemredogan.veresiye.domain.logic

import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import java.util.Locale

enum class CustomerGroupValidationError {
    BLANK_NAME,
    NAME_TOO_LONG,
    DUPLICATE_NAME,
}

sealed interface CustomerGroupValidationResult {
    data class Valid(val normalizedName: String) : CustomerGroupValidationResult
    data class Invalid(val error: CustomerGroupValidationError) : CustomerGroupValidationResult
}

/**
 * Müşteri grubu adı doğrulayıcısı:
 * - Baş/son boşluklar kırpılır.
 * - Boş adlar ve 40 karakterden uzun adlar reddedilir.
 * - Tekrar eden adlar Türkçe locale (tr-TR) büyük/küçük harf duyarsız olarak reddedilir.
 */
object CustomerGroupValidator {

    const val MAX_NAME_LENGTH = 40
    private val TURKISH_LOCALE = Locale.forLanguageTag("tr-TR")

    fun normalizeForComparison(rawName: String): String =
        rawName.trim().lowercase(TURKISH_LOCALE)

    fun sanitizeForCsvImport(rawName: String?): String? {
        val trimmed = rawName?.trim() ?: return null
        if (trimmed.isEmpty()) return null
        return trimmed.take(MAX_NAME_LENGTH).trim().ifEmpty { null }
    }

    fun validate(
        rawName: String,
        existingGroups: List<CustomerGroup>,
        excludingGroupId: Long? = null,
    ): CustomerGroupValidationResult {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) {
            return CustomerGroupValidationResult.Invalid(CustomerGroupValidationError.BLANK_NAME)
        }
        if (trimmed.length > MAX_NAME_LENGTH) {
            return CustomerGroupValidationResult.Invalid(CustomerGroupValidationError.NAME_TOO_LONG)
        }
        val normalizedCandidate = normalizeForComparison(trimmed)
        val hasDuplicate = existingGroups.any { existing ->
            existing.id != excludingGroupId &&
                normalizeForComparison(existing.name) == normalizedCandidate
        }
        if (hasDuplicate) {
            return CustomerGroupValidationResult.Invalid(CustomerGroupValidationError.DUPLICATE_NAME)
        }
        return CustomerGroupValidationResult.Valid(trimmed)
    }

    fun sortGroupsTurkish(groups: List<CustomerGroup>): List<CustomerGroup> =
        groups.sortedWith(
            compareBy<CustomerGroup> { normalizeForComparison(it.name) }
                .thenBy { it.id },
        )
}
