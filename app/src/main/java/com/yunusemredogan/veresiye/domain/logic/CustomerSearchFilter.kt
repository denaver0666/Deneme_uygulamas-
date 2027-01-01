package com.yunusemredogan.veresiye.domain.logic

import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import java.util.Locale

object CustomerSearchFilter {

    private val turkishLocale = Locale("tr", "TR")

    fun filter(
        customers: List<CustomerWithBalance>,
        rawQuery: String,
        groupNamesById: Map<Long, String> = emptyMap(),
    ): List<CustomerWithBalance> {
        val query = rawQuery.trim()
        if (query.isEmpty()) return customers

        val lowerQuery = query.lowercase(turkishLocale)
        val digitsQuery = if (isPhoneLikeQuery(query)) extractDigits(query) else ""

        return customers.filter { item ->
            val nameMatch = item.customer.name.lowercase(turkishLocale).contains(lowerQuery)
            val companyMatch = item.customer.companyTitle
                ?.lowercase(turkishLocale)
                ?.contains(lowerQuery) == true
            val groupMatch = item.customer.groupId
                ?.let { groupNamesById[it] }
                ?.lowercase(turkishLocale)
                ?.contains(lowerQuery) == true
            val phoneMatch = if (item.customer.phone != null) {
                val rawPhoneMatch = item.customer.phone.lowercase(turkishLocale).contains(lowerQuery)
                val digitPhoneMatch = digitsQuery.isNotEmpty() &&
                    extractDigits(item.customer.phone).contains(digitsQuery)
                rawPhoneMatch || digitPhoneMatch
            } else {
                false
            }
            nameMatch || companyMatch || groupMatch || phoneMatch
        }
    }

    private fun isPhoneLikeQuery(query: String): Boolean {
        var hasDigit = false
        for (ch in query) {
            when {
                ch in '0'..'9' -> hasDigit = true
                ch == ' ' || ch == '\u00A0' || ch == '+' || ch == '-' || ch == '(' || ch == ')' -> Unit
                else -> return false
            }
        }
        return hasDigit
    }

    private fun extractDigits(text: String): String = buildString(text.length) {
        for (ch in text) {
            if (ch in '0'..'9') append(ch)
        }
    }
}
