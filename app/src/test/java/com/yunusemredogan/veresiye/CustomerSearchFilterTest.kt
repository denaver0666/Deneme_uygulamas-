package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.domain.logic.CustomerSearchFilter
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import org.junit.Assert.assertEquals
import org.junit.Test

class CustomerSearchFilterTest {

    private val sampleCustomers = listOf(
        CustomerWithBalance(
            customer = Customer(1L, "İsmail Işık", "0532 123 45 67", false, 1L, 1L),
            balanceKurus = 15_000L,
        ),
        CustomerWithBalance(
            customer = Customer(2L, "Şakir Özdemir", "0544-987-65-43", false, 1L, 1L),
            balanceKurus = 0L,
        ),
        CustomerWithBalance(
            customer = Customer(3L, "Mehmet Kaya", null, false, 1L, 1L),
            balanceKurus = 2_500L,
        ),
    )

    @Test
    fun `matches Turkish characters case insensitively`() {
        val byLowerI = CustomerSearchFilter.filter(sampleCustomers, "ismail")
        assertEquals(listOf(1L), byLowerI.map { it.customer.id })

        val byUpperDotlessI = CustomerSearchFilter.filter(sampleCustomers, "IŞIK")
        assertEquals(listOf(1L), byUpperDotlessI.map { it.customer.id })

        val byTurkishS = CustomerSearchFilter.filter(sampleCustomers, "şakir")
        assertEquals(listOf(2L), byTurkishS.map { it.customer.id })
    }

    @Test
    fun `matches phone numbers ignoring spaces and dashes`() {
        val matched = CustomerSearchFilter.filter(sampleCustomers, "0532123")
        assertEquals(listOf(1L), matched.map { it.customer.id })

        val matchedDashed = CustomerSearchFilter.filter(sampleCustomers, "5449876543")
        assertEquals(listOf(2L), matchedDashed.map { it.customer.id })
    }

    @Test
    fun `blank query returns all customers unchanged`() {
        assertEquals(sampleCustomers, CustomerSearchFilter.filter(sampleCustomers, "   "))
    }
}
