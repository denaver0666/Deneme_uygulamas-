package com.yunusemredogan.veresiye

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `application id and version match stage one config`() {
        assertEquals("com.yunusemredogan.veresiye", BuildConfig.APPLICATION_ID)
        assertEquals("1.0.0", BuildConfig.VERSION_NAME)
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
