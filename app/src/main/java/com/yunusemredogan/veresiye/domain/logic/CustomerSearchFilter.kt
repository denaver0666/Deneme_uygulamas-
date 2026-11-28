package com.yunusemredogan.veresiye.domain.logic

import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import java.util.Locale

object CustomerSearchFilter {

    private val turkishLocale = Locale("tr", "TR")

    fun filter(
        customers: List<CustomerWithBalance>,
        rawQuery: String,
    ): List<CustomerWithBalance> {
        val query = rawQuery.trim()
        if (query.isEmpty()) return customers

        val lowerQuery = query.lowercase(turkishLocale)
        val digitsQuery = extractDigits(query)

        return customers.filter { item ->
            val nameMatch = item.customer.name.lowercase(turkishLocale).contains(lowerQuery)
            val phoneMatch = if (item.customer.phone != null) {
                val rawPhoneMatch = item.customer.phone.lowercase(turkishLocale).contains(lowerQuery)
                val digitPhoneMatch = digitsQuery.isNotEmpty() &&
                    extractDigits(item.customer.phone).contains(digitsQuery)
                rawPhoneMatch || digitPhoneMatch
            } else {
                false
            }
            nameMatch || phoneMatch
        }
    }

    private fun extractDigits(text: String): String = buildString(text.length) {
        for (ch in text) {
            if (ch in '0'..'9') append(ch)
        }
    }
}
