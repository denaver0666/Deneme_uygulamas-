package com.yunusemredogan.veresiye

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.yunusemredogan.veresiye.domain.model.ArchiveCustomerResult
import com.yunusemredogan.veresiye.domain.model.CappedPaymentResult
import com.yunusemredogan.veresiye.domain.model.CorrectionResult
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.EntryMutationResult
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.UnarchiveCustomerResult
import com.yunusemredogan.veresiye.domain.repository.LedgerRepository
import com.yunusemredogan.veresiye.ui.app.VeresiyeLockContainer
import com.yunusemredogan.veresiye.ui.app.VeresiyeNavGraph
import com.yunusemredogan.veresiye.ui.lock.AppLockAndSettingsUiState
import com.yunusemredogan.veresiye.ui.theme.VeresiyeDefteriTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Hakkında sekmesinden Gizlilik Politikası ve Kullanım Koşulları tam ekran sayfalarının
 * açıldığını, başlık/ilk madde/Son güncelleme sürüm satırının göründüğünü, geri düğmesiyle
 * önceki ekrana dönüldüğünü ve kilitliyken kilit katmanının arkasında kaldığını doğrular.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LegalDocumentNavigationComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun aboutTab_opensBothLegalScreens_showsTitleAndFirstItem_andNavigatesBack() {
        var lockState by mutableStateOf(
            AppLockAndSettingsUiState(
                isSettingsLoaded = true,
                appLockEnabled = true,
                isLocked = false,
                isDeviceSecure = true,
            ),
        )

        composeRule.setContent {
            VeresiyeDefteriTheme {
                VeresiyeLockContainer(
                    lockUiState = lockState,
                    onRequestUnlock = {},
                    onOpenDeviceSecuritySettings = {},
                    onDisableLockAsRecovery = {},
                ) {
                    VeresiyeNavGraph(
                        repository = EmptyFakeLedgerRepository(),
                        settingsUiState = lockState,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Üst menüden Hakkında sayfasına geç ve tıklanmayan iletişim satırını doğrula
        composeRule.onNodeWithTag("main_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawer_item_about").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("about_tab_content").assertIsDisplayed()

        composeRule.onNodeWithTag("about_tab_content")
            .performScrollToNode(hasTestTag("about_contact_text"))
        composeRule.onNodeWithTag("about_contact_text")
            .assertIsDisplayed()
            .assertTextContains("İletişim: yunusemredogan494@gmail.com")
            .assert(hasClickAction().not())

        // 2. Gizlilik Politikası sayfasını aç, başlık + ilk madde + Son güncelleme sürümünü doğrula
        composeRule.onNodeWithTag("about_tab_content")
            .performScrollToNode(hasTestTag("about_privacy_policy_button"))
        composeRule.onNodeWithTag("about_privacy_policy_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("privacy_policy_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("legal_document_title")
            .assertIsDisplayed()
            .assertTextContains("Gizlilik Politikası")
        composeRule.onNodeWithTag("legal_document_body")
            .assertIsDisplayed()
            .assertTextContains("1. Veri toplamıyoruz.", substring = true)

        composeRule.onNodeWithTag("legal_document_scroll")
            .performScrollToNode(hasTestTag("legal_last_updated_text"))
        composeRule.onNodeWithTag("legal_last_updated_text")
            .assertIsDisplayed()
            .assertTextContains("Son güncelleme", substring = true)
            .assertTextContains(BuildConfig.VERSION_NAME, substring = true)

        // Kilit açıldığında gizlilik sayfası kilit katmanının arkasında kalmalı
        composeRule.runOnIdle {
            lockState = lockState.copy(isLocked = true)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_lock_screen").assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodesWithTag("privacy_policy_screen")
                .fetchSemanticsNodes()
                .isEmpty(),
        )

        // Kilit tekrar açılınca sayfa geri gelmeli ve geri düğmesi Hakkında sekmesine dönmeli
        composeRule.runOnIdle {
            lockState = lockState.copy(isLocked = false)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("privacy_policy_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("legal_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("about_tab_content").assertIsDisplayed()

        // 3. Kullanım Koşulları sayfasını aç, başlık + ilk madde + Son güncelleme sürümünü doğrula
        composeRule.onNodeWithTag("about_tab_content")
            .performScrollToNode(hasTestTag("about_terms_of_use_button"))
        composeRule.onNodeWithTag("about_terms_of_use_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("terms_of_use_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("legal_document_title")
            .assertIsDisplayed()
            .assertTextContains("Kullanım Koşulları")
        composeRule.onNodeWithTag("legal_document_body")
            .assertIsDisplayed()
            .assertTextContains(
                "1. Uygulama, kayıtlarınızı tutmanıza yardımcı bir defterdir; resmî muhasebe, fatura veya vergi belgesi yerine geçmez.",
                substring = true,
            )

        composeRule.onNodeWithTag("legal_document_scroll")
            .performScrollToNode(hasTestTag("legal_last_updated_text"))
        composeRule.onNodeWithTag("legal_last_updated_text")
            .assertIsDisplayed()
            .assertTextContains("Son güncelleme", substring = true)
            .assertTextContains(BuildConfig.VERSION_NAME, substring = true)

        // Geri düğmesi önceki ekrana (Hakkında sayfasına) dönmeli
        composeRule.onNodeWithTag("legal_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("about_tab_content").assertIsDisplayed()

        // 4. Hakkında'dan ana ekrana dön ve yan menüden doğrudan Gizlilik & Kullanım Koşulları açılışını doğrula
        composeRule.onNodeWithTag("about_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_list_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("main_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawer_item_privacy_policy").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("privacy_policy_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("legal_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_list_screen").assertIsDisplayed()

        composeRule.onNodeWithTag("main_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawer_item_terms_of_use").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("terms_of_use_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("legal_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("customer_list_screen").assertIsDisplayed()
    }

    private class EmptyFakeLedgerRepository : LedgerRepository {
        override fun observeCustomersWithBalance(includeArchived: Boolean): Flow<List<CustomerWithBalance>> =
            flowOf(emptyList())

        override fun observeCustomer(customerId: Long): Flow<Customer?> = flowOf(null)

        override fun observeCustomerEntries(customerId: Long): Flow<List<LedgerEntry>> =
            flowOf(emptyList())

        override fun observeActiveTotalReceivableKurus(): Flow<Long> = flowOf(0L)

        override fun observeActiveCustomerEntries(): Flow<List<LedgerEntry>> = flowOf(emptyList())

        override fun observeGroups(): Flow<List<com.yunusemredogan.veresiye.domain.model.CustomerGroup>> =
            flowOf(emptyList())

        override suspend fun getCustomerBalanceKurus(customerId: Long): Long = 0L

        override suspend fun addGroup(
            name: String,
            nowMillis: Long,
        ): com.yunusemredogan.veresiye.domain.model.GroupMutationResult = error("Kullanılmıyor")

        override suspend fun renameGroup(
            groupId: Long,
            newName: String,
        ): com.yunusemredogan.veresiye.domain.model.GroupMutationResult = error("Kullanılmıyor")

        override suspend fun deleteGroup(
            groupId: Long,
        ): com.yunusemredogan.veresiye.domain.model.DeleteGroupResult = error("Kullanılmıyor")

        override suspend fun addCustomer(
            name: String,
            phone: String?,
            nowMillis: Long,
            accountType: com.yunusemredogan.veresiye.domain.model.AccountType,
            companyTitle: String?,
            taxOffice: String?,
            taxNumber: String?,
            groupId: Long?,
        ): CustomerMutationResult = error("Kullanılmıyor")

        override suspend fun updateCustomer(
            customerId: Long,
            name: String,
            phone: String?,
            nowMillis: Long,
            accountType: com.yunusemredogan.veresiye.domain.model.AccountType,
            companyTitle: String?,
            taxOffice: String?,
            taxNumber: String?,
            groupId: Long?,
        ): CustomerMutationResult = error("Kullanılmıyor")

        override suspend fun archiveCustomer(
            customerId: Long,
            nowMillis: Long,
        ): ArchiveCustomerResult = error("Kullanılmıyor")

        override suspend fun unarchiveCustomer(
            customerId: Long,
            nowMillis: Long,
        ): UnarchiveCustomerResult = error("Kullanılmıyor")

        override suspend fun addDebt(
            customerId: Long,
            amountKurus: Long,
            entryDateMillis: Long,
            dueDateMillis: Long?,
            note: String?,
            nowMillis: Long,
        ): EntryMutationResult = error("Kullanılmıyor")

        override suspend fun addPayment(
            customerId: Long,
            amountKurus: Long,
            entryDateMillis: Long,
            note: String?,
            nowMillis: Long,
            paymentMethod: com.yunusemredogan.veresiye.domain.model.PaymentMethod?,
        ): EntryMutationResult = error("Kullanılmıyor")

        override suspend fun addPaymentCappedToCurrentDebt(
            customerId: Long,
            tenderedAmountKurus: Long,
            entryDateMillis: Long,
            note: String?,
            nowMillis: Long,
            paymentMethod: com.yunusemredogan.veresiye.domain.model.PaymentMethod?,
        ): CappedPaymentResult = error("Kullanılmıyor")

        override suspend fun addRefund(
            customerId: Long,
            amountKurus: Long,
            entryDateMillis: Long,
            note: String?,
            nowMillis: Long,
        ): EntryMutationResult = error("Kullanılmıyor")

        override suspend fun reverseEntry(
            entryId: Long,
            reasonNote: String?,
            nowMillis: Long,
        ): EntryMutationResult = error("Kullanılmıyor")

        override suspend fun correctEntry(
            originalEntryId: Long,
            newEntryType: LedgerEntryType,
            newAmountKurus: Long,
            newEntryDateMillis: Long,
            newDueDateMillis: Long?,
            newNote: String?,
            reversalNote: String?,
            nowMillis: Long,
            newPaymentMethod: com.yunusemredogan.veresiye.domain.model.PaymentMethod?,
        ): CorrectionResult = error("Kullanılmıyor")
    }
}
