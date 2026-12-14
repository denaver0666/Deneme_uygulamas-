package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.data.local.LedgerConverters
import com.yunusemredogan.veresiye.domain.logic.CustomerSearchFilter
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.PaymentMethod
import com.yunusemredogan.veresiye.domain.model.TaxNumberValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentMethodAndAccountTypeUnitTest {

    private val converters = LedgerConverters()

    @Test
    fun paymentMethod_roundTripSerialization_handlesAllValuesNullAndUnknown() {
        for (method in PaymentMethod.entries) {
            val serialized = converters.fromPaymentMethod(method)
            assertEquals(method.name, serialized)
            assertEquals(method, converters.toPaymentMethod(serialized))
        }
        assertNull(converters.fromPaymentMethod(null))
        assertNull(converters.toPaymentMethod(null))
        assertNull(converters.toPaymentMethod("   "))
        assertNull(converters.toPaymentMethod("UNKNOWN_METHOD"))
        assertEquals(PaymentMethod.BANK_TRANSFER, converters.toPaymentMethod(" bank_transfer "))
    }

    @Test
    fun accountType_roundTripSerialization_defaultsSafelyToIndividual() {
        for (type in AccountType.entries) {
            val serialized = converters.fromAccountType(type)
            assertEquals(type.name, serialized)
            assertEquals(type, converters.toAccountType(serialized))
        }
        assertEquals(AccountType.INDIVIDUAL, converters.toAccountType(null))
        assertEquals(AccountType.INDIVIDUAL, converters.toAccountType(""))
        assertEquals(AccountType.INDIVIDUAL, converters.toAccountType("INVALID"))
        assertEquals(AccountType.COMPANY, converters.toAccountType(" company "))
        assertNull(AccountType.fromStorageStrictOrNull("INVALID"))
        assertEquals(AccountType.COMPANY, AccountType.fromStorageStrictOrNull("COMPANY"))
    }

    @Test
    fun taxNumberValidator_sanitizesToMaxElevenDigits_andGivesNonBlockingLengthWarning() {
        assertEquals("1234567890", TaxNumberValidator.sanitizeDigits("123-456 78 90"))
        assertEquals("12345678901", TaxNumberValidator.sanitizeDigits("TR123456789019999"))
        assertEquals("", TaxNumberValidator.sanitizeDigits("abc-./"))

        // Boş alan, 10 hane (VKN) ve 11 hane (TCKN) uyarı vermez
        assertFalse(TaxNumberValidator.shouldShowLengthWarning(""))
        assertFalse(TaxNumberValidator.shouldShowLengthWarning("   "))
        assertFalse(TaxNumberValidator.shouldShowLengthWarning("1234567890"))
        assertFalse(TaxNumberValidator.shouldShowLengthWarning("12345678901"))

        // 1..9 hane arası yumuşak uyarı verir (kaydı engellemez)
        assertTrue(TaxNumberValidator.shouldShowLengthWarning("1"))
        assertTrue(TaxNumberValidator.shouldShowLengthWarning("12345"))
        assertTrue(TaxNumberValidator.shouldShowLengthWarning("123456789"))
    }

    @Test
    fun customerSearchFilter_matchesCompanyTitleWithTurkishCaseInsensitivity() {
        val companyCustomer = CustomerWithBalance(
            customer = Customer(
                id = 1L,
                name = "Ahmet Yılmaz",
                phone = "0532 111 22 33",
                isArchived = false,
                createdAtMillis = 1_000L,
                updatedAtMillis = 1_000L,
                accountType = AccountType.COMPANY,
                companyTitle = "İSTANBUL GIDA ŞİRKETİ LTD.",
                taxOffice = "Kadıköy",
                taxNumber = "1234567890",
            ),
            balanceKurus = 15_000L,
        )
        val individualCustomer = CustomerWithBalance(
            customer = Customer(
                id = 2L,
                name = "Mehmet Demir",
                phone = "0533 444 55 66",
                isArchived = false,
                createdAtMillis = 1_000L,
                updatedAtMillis = 1_000L,
                accountType = AccountType.INDIVIDUAL,
            ),
            balanceKurus = 5_000L,
        )

        val all = listOf(companyCustomer, individualCustomer)

        val byTitleLower = CustomerSearchFilter.filter(all, "istanbul gıda")
        assertEquals(listOf(companyCustomer), byTitleLower)

        val byTitleTurkishI = CustomerSearchFilter.filter(all, "şirketi")
        assertEquals(listOf(companyCustomer), byTitleTurkishI)

        val byName = CustomerSearchFilter.filter(all, "mehmet")
        assertEquals(listOf(individualCustomer), byName)

        // Vergi numarası arama üzerinden sızdırılmaz (yalnız ad, firma unvanı, telefon)
        val byTaxNumber = CustomerSearchFilter.filter(all, "1234567890")
        assertTrue(byTaxNumber.isEmpty())
    }
}
