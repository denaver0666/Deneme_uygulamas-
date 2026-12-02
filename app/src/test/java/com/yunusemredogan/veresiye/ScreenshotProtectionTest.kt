package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.domain.logic.AppLockSessionController
import com.yunusemredogan.veresiye.domain.logic.ScreenshotAllowanceController
import com.yunusemredogan.veresiye.domain.logic.ScreenshotAuthOutcome
import com.yunusemredogan.veresiye.domain.logic.ScreenshotProtectionPolicy
import com.yunusemredogan.veresiye.domain.logic.ScreenshotToggleFeedback
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * "Ekran görüntüsüne izin ver" anahtarının bellek içi yaşam döngüsünü,
 * kimlik doğrulama koşulunu, kilit/arka plan/ekran dönmesi davranışını
 * ve release/debug FLAG_SECURE kuralını doğrular.
 */
class ScreenshotProtectionTest {

    @Test
    fun `default is disabled and release applies FLAG_SECURE while debug keeps it off`() {
        val controller = ScreenshotAllowanceController()

        assertFalse("Varsayılan olarak kapalı başlamalıdır", controller.allowScreenshots)
        assertTrue(
            "Release sürümünde varsayılan olarak FLAG_SECURE açık olmalıdır",
            controller.shouldApplyFlagSecure(isDebugBuild = false, isAppLocked = false),
        )
        assertFalse(
            "Debug sürümünde mevcut davranış korunmalı ve FLAG_SECURE uygulanmamalıdır",
            controller.shouldApplyFlagSecure(isDebugBuild = true, isAppLocked = false),
        )
    }

    @Test
    fun `cannot be enabled when authentication is cancelled, failed, missing screen lock, or app is locked`() {
        val controller = ScreenshotAllowanceController()

        assertEquals(
            ScreenshotToggleFeedback.CANCELLED,
            controller.onAuthResultForEnable(ScreenshotAuthOutcome.CANCELLED, isAppLocked = false),
        )
        assertFalse(controller.allowScreenshots)
        assertTrue(controller.shouldApplyFlagSecure(isDebugBuild = false, isAppLocked = false))

        assertEquals(
            ScreenshotToggleFeedback.NO_SCREEN_LOCK,
            controller.onAuthResultForEnable(ScreenshotAuthOutcome.NO_SCREEN_LOCK, isAppLocked = false),
        )
        assertFalse(controller.allowScreenshots)
        assertTrue(controller.shouldApplyFlagSecure(isDebugBuild = false, isAppLocked = false))

        assertEquals(
            ScreenshotToggleFeedback.FAILED,
            controller.onAuthResultForEnable(ScreenshotAuthOutcome.FAILED, isAppLocked = false),
        )
        assertFalse(controller.allowScreenshots)
        assertTrue(controller.shouldApplyFlagSecure(isDebugBuild = false, isAppLocked = false))

        // Uygulama kilitliyken eski bir başarılı doğrulama sonucu gelse bile açılamaz
        assertEquals(
            ScreenshotToggleFeedback.IGNORED_WHILE_LOCKED,
            controller.onAuthResultForEnable(ScreenshotAuthOutcome.SUCCEEDED, isAppLocked = true),
        )
        assertFalse(controller.allowScreenshots)
        assertTrue(controller.shouldApplyFlagSecure(isDebugBuild = false, isAppLocked = true))
    }

    @Test
    fun `enables when authentication succeeds and removes FLAG_SECURE in release`() {
        val controller = ScreenshotAllowanceController()

        val feedback = controller.onAuthResultForEnable(
            outcome = ScreenshotAuthOutcome.SUCCEEDED,
            isAppLocked = false,
        )

        assertEquals(ScreenshotToggleFeedback.ENABLED, feedback)
        assertTrue(controller.allowScreenshots)
        assertFalse(
            "Anahtar açık ve uygulama kilitsizken release sürümünde FLAG_SECURE kalkmalıdır",
            controller.shouldApplyFlagSecure(isDebugBuild = false, isAppLocked = false),
        )
    }

    @Test
    fun `disabling without auth immediately restores FLAG_SECURE`() {
        val controller = ScreenshotAllowanceController()
        controller.onAuthResultForEnable(ScreenshotAuthOutcome.SUCCEEDED, isAppLocked = false)
        assertTrue(controller.allowScreenshots)
        assertFalse(controller.shouldApplyFlagSecure(isDebugBuild = false, isAppLocked = false))

        val feedback = controller.disableWithoutAuth()

        assertEquals(ScreenshotToggleFeedback.DISABLED, feedback)
        assertFalse(controller.allowScreenshots)
        assertTrue(
            "Anahtar kapatılınca FLAG_SECURE hemen geri gelmelidir",
            controller.shouldApplyFlagSecure(isDebugBuild = false, isAppLocked = false),
        )
    }

    @Test
    fun `auto disables when app locks or goes to background, preserves across rotation, and resets on new process`() {
        var now = 10_000L
        val lockSession = AppLockSessionController(clockMillisProvider = { now })
        val controller = ScreenshotAllowanceController()

        lockSession.onPreferencesLoaded(lockEnabled = true)
        lockSession.onUnlockSucceeded()
        assertFalse(lockSession.isLocked)

        // Doğrulamayla aç
        controller.onAuthResultForEnable(ScreenshotAuthOutcome.SUCCEEDED, isAppLocked = lockSession.isLocked)
        assertTrue(controller.allowScreenshots)
        assertFalse(controller.shouldApplyFlagSecure(isDebugBuild = false, isAppLocked = false))

        // Ekran dönmesi (isChangingConfigurations = true) -> anahtar ve pencere durumu tutarlı kalır
        lockSession.onAppBackgrounded(isChangingConfigurations = true)
        controller.onAppBackgrounded(isChangingConfigurations = true)
        assertTrue("Ekran dönmesinde anahtar durumu korunmalıdır", controller.allowScreenshots)
        assertFalse(controller.shouldApplyFlagSecure(isDebugBuild = false, isAppLocked = false))

        // Gerçek arka plana geçiş -> hemen kapanır ve FLAG_SECURE geri gelir
        lockSession.onAppBackgrounded(isChangingConfigurations = false)
        controller.onAppBackgrounded(isChangingConfigurations = false)
        assertFalse("Arka plana alınınca otomatik kapanmalıdır", controller.allowScreenshots)
        assertTrue(controller.shouldApplyFlagSecure(isDebugBuild = false, isAppLocked = false))

        // 60 saniyeden uzun arka plandan dönüşte kilit devreye girer -> kapalı ve korumalı kalır
        now += 61_000L
        val lockedAfterTimeout = lockSession.onAppForegrounded()
        assertTrue(lockedAfterTimeout)
        controller.onLockStateChanged(isLocked = lockedAfterTimeout)
        assertFalse(controller.allowScreenshots)
        assertTrue(controller.shouldApplyFlagSecure(isDebugBuild = false, isAppLocked = true))

        // Kilidi açıp tekrar izin verdikten sonra doğrudan kilitlenme olayı da kapatmalıdır
        lockSession.onUnlockSucceeded()
        controller.onAuthResultForEnable(ScreenshotAuthOutcome.SUCCEEDED, isAppLocked = false)
        assertTrue(controller.allowScreenshots)
        controller.onLockStateChanged(isLocked = true)
        assertFalse("Kilitlenince otomatik kapanmalıdır", controller.allowScreenshots)
        assertTrue(
            ScreenshotProtectionPolicy.shouldApplyFlagSecure(
                isDebugBuild = false,
                allowScreenshots = true,
                isAppLocked = true,
            ),
        )

        // Süreç yeniden başladığında (yeni kontrolcü örneği) kalıcı kayıt olmadığı için kapalı başlar
        val freshProcessController = ScreenshotAllowanceController()
        assertFalse(freshProcessController.allowScreenshots)
        assertTrue(freshProcessController.shouldApplyFlagSecure(isDebugBuild = false, isAppLocked = false))
    }

    @Test
    fun `settings warning string matches exact requested copy`() {
        val candidates = listOf(
            File("src/main/res/values/strings.xml"),
            File("app/src/main/res/values/strings.xml"),
        )
        val xmlFile = candidates.firstOrNull { it.exists() }
            ?: error("strings.xml bulunamadı")
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlFile)
        val nodes = doc.getElementsByTagName("string")
        val map = LinkedHashMap<String, String>(nodes.length)
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            val name = node.attributes?.getNamedItem("name")?.nodeValue ?: continue
            map[name] = node.textContent
        }

        assertEquals("Ekran görüntüsüne izin ver", map["settings_allow_screenshots_title"])
        assertEquals(
            "Ekran görüntüsünde müşteri bilgileri görünür. Yalnızca gerektiğinde açın; uygulama kilitlendiğinde veya arka plana alındığında otomatik kapanır.",
            map["settings_allow_screenshots_warning"],
        )
    }
}
