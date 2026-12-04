package com.yunusemredogan.veresiye

import java.io.File
import java.util.Properties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `application id and version match single source version properties`() {
        val versionFile = listOf(File("../version.properties"), File("version.properties"))
            .firstOrNull { it.isFile }
            ?: error("version.properties bulunamadı")
        val props = Properties().apply { versionFile.inputStream().use(::load) }
        val expectedVersionName = props.getProperty("VERSION_NAME")?.trim().orEmpty()
        val (major, minor, patch) = expectedVersionName.split(".").map { it.toInt() }
        val expectedVersionCode = major * 10000 + minor * 100 + patch

        assertEquals("com.yunusemredogan.veresiye", BuildConfig.APPLICATION_ID)
        assertEquals(expectedVersionName, BuildConfig.VERSION_NAME)
        assertEquals(expectedVersionCode, BuildConfig.VERSION_CODE)
    }

    @Test
    fun `font license files are bundled in assets`() {
        val licensesDir = File("src/main/assets/licenses")
        assertTrue(
            "Inter OFL lisansı bulunamadı",
            File(licensesDir, "OFL_INTER.txt").isFile,
        )
        assertTrue(
            "Plus Jakarta Sans OFL lisansı bulunamadı",
            File(licensesDir, "OFL_PLUS_JAKARTA_SANS.txt").isFile,
        )
    }
}
