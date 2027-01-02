package com.yunusemredogan.veresiye

import com.yunusemredogan.veresiye.ui.customers.CUSTOMER_CARD_NAME_MAX_LINES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Properties

/**
 * Tek kaynaklı sürüm (version.properties) yapılandırmasını, otomatik versionCode formülünü
 * ve müşteri kartı 2 satır ad kuralını doğrulayan yerel JVM birim testi.
 */
class AppVersionConfigTest {

    @Test
    fun `version properties defines 1_2_3 and matches BuildConfig`() {
        val versionFile = listOf(File("../version.properties"), File("version.properties"))
            .firstOrNull { it.isFile }
            ?: error("version.properties bulunamadı")

        val props = Properties().apply { versionFile.inputStream().use(::load) }
        val versionName = props.getProperty("VERSION_NAME")?.trim().orEmpty()

        assertEquals("1.2.3", versionName)
        assertEquals(versionName, BuildConfig.VERSION_NAME)
        assertEquals(10203, BuildConfig.VERSION_CODE)
        assertEquals(computeVersionCode(versionName), BuildConfig.VERSION_CODE)
    }

    @Test
    fun `versionCode formula strictly increases for newer semantic versions`() {
        val v100 = computeVersionCode("1.0.0")
        val v101 = computeVersionCode("1.0.1")
        val v102 = computeVersionCode("1.0.2")
        val v110 = computeVersionCode("1.1.0")
        val v120 = computeVersionCode("1.2.0")
        val v121 = computeVersionCode("1.2.1")
        val v122 = computeVersionCode("1.2.2")
        val v123 = computeVersionCode("1.2.3")
        val v200 = computeVersionCode("2.0.0")

        assertEquals(10000, v100)
        assertEquals(10001, v101)
        assertEquals(10002, v102)
        assertEquals(10100, v110)
        assertEquals(10200, v120)
        assertEquals(10201, v121)
        assertEquals(10202, v122)
        assertEquals(10203, v123)
        assertEquals(20000, v200)

        assertTrue(v101 > v100)
        assertTrue(v102 > v101)
        assertTrue(v110 > v102)
        assertTrue(v120 > v110)
        assertTrue(v121 > v120)
        assertTrue(v122 > v121)
        assertTrue(v123 > v122)
        assertTrue(v200 > v123)
    }

    @Test
    fun `customer card allows up to two lines for customer name`() {
        assertEquals(2, CUSTOMER_CARD_NAME_MAX_LINES)
    }

    private fun computeVersionCode(versionName: String): Int {
        val parts = versionName.split(".")
        require(parts.size == 3)
        val major = parts[0].toInt()
        val minor = parts[1].toInt()
        val patch = parts[2].toInt()
        return major * 10000 + minor * 100 + patch
    }
}
