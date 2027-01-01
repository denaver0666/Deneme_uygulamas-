package com.yunusemredogan.veresiye

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.yunusemredogan.veresiye.domain.model.AccountType
import com.yunusemredogan.veresiye.domain.model.ArchiveCustomerResult
import com.yunusemredogan.veresiye.domain.model.CappedPaymentResult
import com.yunusemredogan.veresiye.domain.model.CorrectionResult
import com.yunusemredogan.veresiye.domain.model.Customer
import com.yunusemredogan.veresiye.domain.model.CustomerGroup
import com.yunusemredogan.veresiye.domain.model.CustomerMutationResult
import com.yunusemredogan.veresiye.domain.model.CustomerWithBalance
import com.yunusemredogan.veresiye.domain.model.DeleteGroupResult
import com.yunusemredogan.veresiye.domain.model.EntryMutationResult
import com.yunusemredogan.veresiye.domain.model.GroupMutationResult
import com.yunusemredogan.veresiye.domain.model.LedgerEntry
import com.yunusemredogan.veresiye.domain.model.LedgerEntryType
import com.yunusemredogan.veresiye.domain.model.PaymentMethod
import com.yunusemredogan.veresiye.domain.model.UnarchiveCustomerResult
import com.yunusemredogan.veresiye.domain.repository.LedgerRepository
import com.yunusemredogan.veresiye.ui.app.VeresiyeLockContainer
import com.yunusemredogan.veresiye.ui.app.VeresiyeNavGraph
import com.yunusemredogan.veresiye.ui.backup.BackupDialogStep
import com.yunusemredogan.veresiye.ui.backup.BackupRestoreDialogs
import com.yunusemredogan.veresiye.ui.backup.BackupRestoreUiState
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
 * 1.2.2 karma menü düzenini doğrular:
 * - Alt çubukta yalnızca 3 sekme (Özet, Müşteriler, Arşiv) bulunur ve açılış Müşteriler'dir.
 * - Üst çubuk sol üst Menü düğmesi yan çekmeceyi açar (Ayarlar, Hakkında, Gizlilik, Kullanım Koşulları).
 * - Ayarlar ayrı rotada açılır, Activity-düzeyi yedek diyalogu görünür ve geri dönüşte durum korunur.
 * - Uygulama kilitlendiğinde açık yan menü ve içerik tamamen gizlenir; kilit açılınca menü kapalıdır.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainNavigationDrawerComposeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bottomBar_hasOnlyThreeTabs_andStartsOnCustomersTab() {
        composeRule.setContent {
            VeresiyeDefteriTheme {
                VeresiyeNavGraph(
                    repository = EmptyFakeLedgerRepository(),
                    settingsUiState = AppLockAndSettingsUiState(isSettingsLoaded = true),
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_item_summary").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_item_customers").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_item_archive").assertIsDisplayed()

        assertTrue(composeRule.onAllNodesWithTag("nav_item_settings").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("nav_item_about").fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithTag("main_top_bar_title").assertTextEquals("Müşteriler")
        composeRule.onNodeWithTag("add_customer_fab").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_item_summary").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("main_top_bar_title").assertTextEquals("Özet")
        assertTrue(composeRule.onAllNodesWithTag("add_customer_fab").fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithTag("nav_item_archive").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("main_top_bar_title").assertTextEquals("Arşiv")
    }

    @Test
    fun menuDrawer_opensSettingsRoute_keepsActivityScopedDialogsVisible_andReturnsToActiveTab() {
        var backupState by mutableStateOf(BackupRestoreUiState())

        composeRule.setContent {
            VeresiyeDefteriTheme {
                VeresiyeLockContainer(
                    lockUiState = AppLockAndSettingsUiState(isSettingsLoaded = true, isLocked = false),
                    onRequestUnlock = {},
                    onOpenDeviceSecuritySettings = {},
                    onDisableLockAsRecovery = {},
                ) {
                    VeresiyeNavGraph(
                        repository = EmptyFakeLedgerRepository(),
                        settingsUiState = AppLockAndSettingsUiState(isSettingsLoaded = true),
                        backupUiState = backupState,
                        onStartBackup = {
                            backupState = BackupRestoreUiState(
                                step = BackupDialogStep.BackupEnterPassword(targetUri = "content://test/backup.vrsy"),
                            )
                        },
                    )
                    BackupRestoreDialogs(
                        uiState = backupState,
                        onBackupPasswordChange = {},
                        onBackupConfirmPasswordChange = {},
                        onCancelBackupPassword = { backupState = BackupRestoreUiState() },
                        onSubmitBackup = {},
                        onRestorePasswordChange = {},
                        onCancelRestore = {},
                        onSubmitRestoreDecrypt = {},
                        onBackupCurrentFirst = {},
                        onProceedFromRestorePreview = {},
                        onBackToRestorePreview = {},
                        onConfirmFinalRestoreOverwrite = {},
                        onDismissCleanupWarning = {},
                        onDismissDestinationRejected = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Özet sekmesine geç, ardından yan menüden Ayarlar'ı aç
        composeRule.onNodeWithTag("nav_item_summary").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("main_menu_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("drawer_item_settings").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_item_about").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_item_privacy_policy").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_item_terms_of_use").assertIsDisplayed()

        composeRule.onNodeWithTag("drawer_item_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_tab_content").assertIsDisplayed()

        // Activity düzeyinde barındırılan yedek şifre diyalogu Ayarlar rotasının üzerinde görünür
        composeRule.runOnIdle {
            backupState = BackupRestoreUiState(
                step = BackupDialogStep.BackupEnterPassword(targetUri = "content://test/backup.vrsy"),
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("backup_password_dialog").assertIsDisplayed()

        // Diyalog kapatılıp Ayarlar'dan geri dönülünce kullanıcı bıraktığı Özet sekmesine döner
        composeRule.onNodeWithTag("backup_password_cancel_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_back_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("main_top_bar_title").assertTextEquals("Özet")
    }

    @Test
    fun appLock_hidesOpenDrawerAndContent_andClosesDrawerOnUnlock() {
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

        // Yan menüyü aç
        composeRule.onNodeWithTag("main_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawer_item_settings").assertIsDisplayed()

        // Uygulama kilitlenince kilit ekranı görünmeli, yan menü ve içerik tamamen gizlenmeli
        composeRule.runOnIdle {
            lockState = lockState.copy(isLocked = true)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("app_lock_screen").assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("drawer_item_settings").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("main_menu_button").fetchSemanticsNodes().isEmpty())

        // Kilit açılınca ana ekran geri gelmeli ve çekmece kapalı olmalıdır
        composeRule.runOnIdle {
            lockState = lockState.copy(isLocked = false)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("main_menu_button").assertIsDisplayed()
        composeRule.onNodeWithTag("customer_list_screen").assertIsDisplayed()
    }

    private class EmptyFakeLedgerRepository : LedgerRepository {
        override fun observeCustomersWithBalance(includeArchived: Boolean): Flow<List<CustomerWithBalance>> =
            flowOf(emptyList())

        override fun observeCustomer(customerId: Long): Flow<Customer?> = flowOf(null)
        override fun observeCustomerEntries(customerId: Long): Flow<List<LedgerEntry>> = flowOf(emptyList())
        override fun observeActiveTotalReceivableKurus(): Flow<Long> = flowOf(0L)
        override fun observeActiveCustomerEntries(): Flow<List<LedgerEntry>> = flowOf(emptyList())
        override fun observeGroups(): Flow<List<CustomerGroup>> = flowOf(emptyList())
        override suspend fun getCustomerBalanceKurus(customerId: Long): Long = 0L
        override suspend fun addGroup(name: String, nowMillis: Long): GroupMutationResult = error("Kullanılmıyor")
        override suspend fun renameGroup(groupId: Long, newName: String): GroupMutationResult = error("Kullanılmıyor")
        override suspend fun deleteGroup(groupId: Long): DeleteGroupResult = error("Kullanılmıyor")
        override suspend fun addCustomer(
            name: String,
            phone: String?,
            nowMillis: Long,
            accountType: AccountType,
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
            accountType: AccountType,
            companyTitle: String?,
            taxOffice: String?,
            taxNumber: String?,
            groupId: Long?,
        ): CustomerMutationResult = error("Kullanılmıyor")

        override suspend fun archiveCustomer(customerId: Long, nowMillis: Long): ArchiveCustomerResult =
            error("Kullanılmıyor")

        override suspend fun unarchiveCustomer(customerId: Long, nowMillis: Long): UnarchiveCustomerResult =
            error("Kullanılmıyor")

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
            paymentMethod: PaymentMethod?,
        ): EntryMutationResult = error("Kullanılmıyor")

        override suspend fun addPaymentCappedToCurrentDebt(
            customerId: Long,
            tenderedAmountKurus: Long,
            entryDateMillis: Long,
            note: String?,
            nowMillis: Long,
            paymentMethod: PaymentMethod?,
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
            newPaymentMethod: PaymentMethod?,
        ): CorrectionResult = error("Kullanılmıyor")
    }
}
