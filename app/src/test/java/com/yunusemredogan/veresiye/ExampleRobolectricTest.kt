package com.yunusemredogan.veresiye

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name and application id are configured correctly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Veresiye Defteri", context.getString(R.string.app_name))
        assertEquals("com.yunusemredogan.veresiye", BuildConfig.APPLICATION_ID)
    }

    @Test
    fun `auto backup is disabled and internet permission is absent`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val flags = context.applicationInfo.flags
        assertEquals(0, flags and ApplicationInfo.FLAG_ALLOW_BACKUP)

        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val requestedPermissions = packageInfo.requestedPermissions?.toList().orEmpty()
        assertFalse(
            "INTERNET izni kesinlikle bulunmamalıdır",
            requestedPermissions.contains(android.Manifest.permission.INTERNET),
        )
    }
}
