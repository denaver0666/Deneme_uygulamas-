package com.yunusemredogan.veresiye

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yunusemredogan.veresiye.data.notification.DueNotificationHelper
import com.yunusemredogan.veresiye.data.preferences.AppPreferencesRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Android 13+ emülatörde FragmentActivity + ActivityResult API uyumluluğunu doğrular:
 * - Ayarlar'dan bildirim izni isteme (POST_NOTIFICATIONS)
 * - Ayarlar'dan "Yedek Al" (ACTION_CREATE_DOCUMENT) dosya seçicisini açma
 * - Ayarlar'dan "Yedekten Geri Yükle" (ACTION_OPEN_DOCUMENT) dosya seçicisini açma
 *
 * ActivityMonitor (block=true) gerçek FragmentActivity.startActivityForResult yolunu
 * eksiksiz çalıştırır ve harici sistem penceresini engelleyip RESULT_CANCELED döndürür;
 * böylece InvalidFragmentVersionForActivityResult kaynaklı çalışma zamanı çökmesi olsaydı
 * test hemen yakalardı.
 */
@RunWith(AndroidJUnit4::class)
class SettingsActivityResultInstrumentedTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val prefs = AppPreferencesRepository(context)
        runBlocking {
            prefs.setAppLockEnabled(false)
            prefs.setDueNotificationsEnabled(false)
        }
    }

    @Test
    fun settings_notificationPermissionAndFilePickersLaunchWithoutCrashing() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val cancelledResult = Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)

        val requestPermMonitor = instrumentation.addMonitor(
            IntentFilter("android.content.pm.action.REQUEST_PERMISSIONS"),
            cancelledResult,
            true,
        )
        val createDocFilter = IntentFilter(Intent.ACTION_CREATE_DOCUMENT).apply {
            addDataType("*/*")
        }
        val createDocMonitor = instrumentation.addMonitor(
            createDocFilter,
            cancelledResult,
            true,
        )
        val openDocFilter = IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply {
            addDataType("*/*")
        }
        val openDocMonitor = instrumentation.addMonitor(
            openDocFilter,
            cancelledResult,
            true,
        )

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            composeRule.waitUntil(timeoutMillis = 20_000L) {
                composeRule.onAllNodesWithTag("main_menu_button")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }

            // Yan menüden Ayarlar ekranına geç
            composeRule.onNodeWithTag("main_menu_button").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag("drawer_item_settings")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeRule.onNodeWithTag("drawer_item_settings").performClick()
            composeRule.waitUntil(timeoutMillis = 10_000L) {
                composeRule.onAllNodesWithTag("settings_tab_content")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }

            // 1. Android 13+ bildirim izni isteme akışı çökmeden çalışmalı
            val hadNotificationPermission = DueNotificationHelper.hasNotificationPermission(context)
            composeRule.onNodeWithTag("settings_tab_content")
                .performScrollToNode(hasTestTag("settings_due_notifications_card"))
            composeRule.onNodeWithTag("settings_due_notifications_switch").performClick()
            composeRule.waitForIdle()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hadNotificationPermission) {
                assertEquals(
                    "Android 13+ cihazda bildirim anahtarı açıldığında sistem izin istemi tetiklenmelidir",
                    1,
                    requestPermMonitor.hits,
                )
            }

            // 2. "Yedek Al" -> ACTION_CREATE_DOCUMENT dosya seçicisi çökmeden açılmalı
            composeRule.onNodeWithTag("settings_tab_content")
                .performScrollToNode(hasTestTag("settings_backup_button"))
            composeRule.onNodeWithTag("settings_backup_button").performClick()
            composeRule.waitForIdle()
            assertEquals(
                "Yedek Al düğmesi ACTION_CREATE_DOCUMENT dosya seçicisini çökmeden başlatmalıdır",
                1,
                createDocMonitor.hits,
            )

            // 3. "Yedekten Geri Yükle" -> ACTION_OPEN_DOCUMENT dosya seçicisi çökmeden açılmalı
            composeRule.onNodeWithTag("settings_tab_content")
                .performScrollToNode(hasTestTag("settings_restore_button"))
            composeRule.onNodeWithTag("settings_restore_button").performClick()
            composeRule.waitForIdle()
            assertEquals(
                "Yedekten Geri Yükle düğmesi ACTION_OPEN_DOCUMENT dosya seçicisini çökmeden başlatmalıdır",
                1,
                openDocMonitor.hits,
            )

            // Activity hâlâ ayakta ve Ayarlar ekranı sağlıklı görünür durumda olmalı
            assertTrue(
                composeRule.onAllNodesWithTag("settings_tab_content")
                    .fetchSemanticsNodes()
                    .isNotEmpty(),
            )
        } finally {
            instrumentation.removeMonitor(requestPermMonitor)
            instrumentation.removeMonitor(createDocMonitor)
            instrumentation.removeMonitor(openDocMonitor)
            scenario.close()
        }
    }
}
