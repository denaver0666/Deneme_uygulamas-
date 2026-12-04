package com.yunusemredogan.veresiye

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.ui.customers.CustomerListCard
import com.yunusemredogan.veresiye.ui.theme.VeresiyeDefteriTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Müşteri ve Arşiv kartlarında 20+ harfli müşteri adlarının en fazla 2 satıra tam sığdığını,
 * aşırı uzun adların son çare 2. satır sonunda "..." ile sınırlandığını ve telefon /
 * "Telefon eklenmedi" yazılarının kesilmeden tam göründüğünü doğrular.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomerCardLayoutComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun narrowScreen_longNameFitsInTwoLines_andPhoneIsNotTruncated() {
        val longNameCustomer = CustomerWithBalance(
            customer = Customer(
                id = 1L,
                name = "Abdurrahman Yıldırımoğlu",
                phone = "+90 532 123 45 67",
                isArchived = false,
                createdAtMillis = 1L,
                updatedAtMillis = 1L,
            ),
            balanceKurus = 12_545_000L,
        )
        val archivedNoPhoneCustomer = CustomerWithBalance(
            customer = Customer(
                id = 2L,
                name = "Deneme Müşteri Arşiv Kaydı",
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
                name = "Çok Uzun Ünvanlı Ticaret Limited Şirketi Merkez Şube Toptan Gıda Pazarlama Müşterisi",
                phone = "0544 987 65 43",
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

        // 1. 24 harfli müşteri adı ve telefon numarası kesilmeden tam görünmeli
        val name1Node = composeRule.onNodeWithTag("customer_card_name_1", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("Abdurrahman Yıldırımoğlu")
        val name1Layout = name1Node.getTextLayoutResult()
        assertTrue("Müşteri adı en fazla 2 satırda görünmelidir", name1Layout.lineCount in 1..2)
        assertFalse("24 harfli müşteri adı 2 satıra tam sığmalıdır", name1Layout.hasVisualOverflow)

        val phone1Node = composeRule.onNodeWithTag("customer_card_phone_1", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("+90 532 123 45 67")
        assertFalse("Telefon numarası kesilmeden tam görünmelidir", phone1Node.getTextLayoutResult().hasVisualOverflow)

        // 2. Arşivli müşteride uzun ad ve "Telefon eklenmedi" yazısı kesilmemeli
        val name2Node = composeRule.onNodeWithTag("customer_card_name_2", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("Deneme Müşteri Arşiv Kaydı")
        val name2Layout = name2Node.getTextLayoutResult()
        assertTrue(name2Layout.lineCount in 1..2)
        assertFalse(name2Layout.hasVisualOverflow)

        val phone2Node = composeRule.onNodeWithTag("customer_card_phone_2", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("Telefon eklenmedi")
        assertFalse(
            "Telefon eklenmedi metni kesilmeden tam görünmelidir",
            phone2Node.getTextLayoutResult().hasVisualOverflow,
        )

        // 3. 2 satıra da sığmayacak kadar uzun ad son çare olarak 2. satırda ellipsis ile sınırlanmalı
        val name3Node = composeRule.onNodeWithTag("customer_card_name_3", useUnmergedTree = true)
            .assertIsDisplayed()
        val name3Layout = name3Node.getTextLayoutResult()
        assertEquals(2, name3Layout.lineCount)
        assertTrue(name3Layout.isLineEllipsized(1))
    }

    private fun SemanticsNodeInteraction.getTextLayoutResult(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val node = fetchSemanticsNode()
        val action = node.config[SemanticsActions.GetTextLayoutResult]
        action.action?.invoke(results)
        return results.first()
    }
}
