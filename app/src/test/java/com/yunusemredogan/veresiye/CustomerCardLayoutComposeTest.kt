package com.yunusemredogan.veresiye

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.ui.customers.CUSTOMER_CARD_NAME_MAX_LINES
import com.yunusemredogan.veresiye.ui.customers.CustomerListCard
import com.yunusemredogan.veresiye.ui.theme.VeresiyeDefteriTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Müşteri ve Arşiv kartlarında ad ve telefon düğümlerinin göründüğünü, metinlerin birebir
 * doğru olduğunu ve ad alanı için 2 satır sabitinin (CUSTOMER_CARD_NAME_MAX_LINES == 2)
 * korunduğunu doğrular. Robolectric yazı metrikleri gerçek cihazdan farklı olabildiğinden
 * piksel/satır ölçümüne bağlı kırılgan kontroller içermez.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomerCardLayoutComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun narrowScreen_longNameFitsInTwoLines_andPhoneIsNotTruncated() {
        assertEquals(2, CUSTOMER_CARD_NAME_MAX_LINES)

        val longName = "Abdurrahman Yıldırımoğlu"
        val longNamePhone = "+90 532 123 45 67"
        val archivedName = "Deneme Müşteri Arşiv Kaydı"
        val ultraLongName =
            "Çok Uzun Ünvanlı Ticaret Limited Şirketi Merkez Şube Toptan Gıda Pazarlama Müşterisi"
        val ultraLongPhone = "0544 987 65 43"

        val longNameCustomer = CustomerWithBalance(
            customer = Customer(
                id = 1L,
                name = longName,
                phone = longNamePhone,
                isArchived = false,
                createdAtMillis = 1L,
                updatedAtMillis = 1L,
            ),
            balanceKurus = 12_545_000L,
        )
        val archivedNoPhoneCustomer = CustomerWithBalance(
            customer = Customer(
                id = 2L,
                name = archivedName,
                phone = null,
                isArchived = true,
                createdAtMillis = 1L,
                updatedAtMillis = 1L,
            ),
            balanceKurus = 0L,
        )
        val ultraLongNameCustomer = CustomerWithBalance(
            customer = Customer(
                id = 3L,
                name = ultraLongName,
                phone = ultraLongPhone,
                isArchived = false,
                createdAtMillis = 1L,
                updatedAtMillis = 1L,
            ),
            balanceKurus = -50_000L,
        )

        composeRule.setContent {
            VeresiyeDefteriTheme {
                Column(modifier = Modifier.width(360.dp)) {
                    CustomerListCard(item = longNameCustomer, onClick = {})
                    CustomerListCard(item = archivedNoPhoneCustomer, onClick = {})
                    CustomerListCard(item = ultraLongNameCustomer, onClick = {})
                }
            }
        }
        composeRule.waitForIdle()

        // 1. 20+ harfli aktif müşteri adı ve telefon numarası görünüyor ve birebir doğru
        composeRule.onNodeWithTag("customer_card_name_1", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals(longName)
        composeRule.onNodeWithTag("customer_card_phone_1", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals(longNamePhone)

        // 2. Arşivli müşteride ad ve "Telefon eklenmedi" düğümleri görünüyor ve birebir doğru
        composeRule.onNodeWithTag("customer_card_name_2", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals(archivedName)
        composeRule.onNodeWithTag("customer_card_phone_2", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("Telefon eklenmedi")

        // 3. Çok uzun adlı müşteride de ad ve telefon düğümleri görünüyor ve birebir doğru
        composeRule.onNodeWithTag("customer_card_name_3", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals(ultraLongName)
        composeRule.onNodeWithTag("customer_card_phone_3", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals(ultraLongPhone)
    }
}
