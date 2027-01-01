package com.yunusemredogan.veresiye

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CurrencyLira
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import com.yunusemredogan.veresiye.ui.theme.AppIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Yerel AppIcons.* vektörlerinin (36 adet) material-icons-extended-android:1.7.0
 * içindeki orijinal Icons.Rounded.* karşılıklarıyla birebir aynı geometriye ve
 * pathData dizisine sahip olduğunu doğrular.
 *
 * Not: testImplementation üzerinden gelen material-icons-extended debug/release
 * APK veya AAB paketlerine kesinlikle dahil edilmez.
 */
class AppIconsParityUnitTest {

    @Test
    fun allLocalAppIcons_matchOriginalMaterialRoundedIconsExactly() {
        val pairs: List<Triple<String, ImageVector, ImageVector>> = listOf(
            Triple("AccountBalanceWallet", AppIcons.AccountBalanceWallet, Icons.Rounded.AccountBalanceWallet),
            Triple("Archive", AppIcons.Archive, Icons.Rounded.Archive),
            Triple("Assessment", AppIcons.Assessment, Icons.Rounded.Assessment),
            Triple("Backup", AppIcons.Backup, Icons.Rounded.Backup),
            Triple("Book", AppIcons.Book, Icons.Rounded.Book),
            Triple("Business", AppIcons.Business, Icons.Rounded.Business),
            Triple("CalendarMonth", AppIcons.CalendarMonth, Icons.Rounded.CalendarMonth),
            Triple("CurrencyLira", AppIcons.CurrencyLira, Icons.Rounded.CurrencyLira),
            Triple("Description", AppIcons.Description, Icons.Rounded.Description),
            Triple("Download", AppIcons.Download, Icons.Rounded.Download),
            Triple("ErrorOutline", AppIcons.ErrorOutline, Icons.Rounded.ErrorOutline),
            Triple("EventBusy", AppIcons.EventBusy, Icons.Rounded.EventBusy),
            Triple("Fingerprint", AppIcons.Fingerprint, Icons.Rounded.Fingerprint),
            Triple("Gavel", AppIcons.Gavel, Icons.Rounded.Gavel),
            Triple("Groups", AppIcons.Groups, Icons.Rounded.Groups),
            Triple("Inventory2", AppIcons.Inventory2, Icons.Rounded.Inventory2),
            Triple("Label", AppIcons.Label, Icons.Rounded.Label),
            Triple("LockOpen", AppIcons.LockOpen, Icons.Rounded.LockOpen),
            Triple("NotificationsActive", AppIcons.NotificationsActive, Icons.Rounded.NotificationsActive),
            Triple("Payments", AppIcons.Payments, Icons.Rounded.Payments),
            Triple("People", AppIcons.People, Icons.Rounded.People),
            Triple("PictureAsPdf", AppIcons.PictureAsPdf, Icons.Rounded.PictureAsPdf),
            Triple("Print", AppIcons.Print, Icons.Rounded.Print),
            Triple("PrivacyTip", AppIcons.PrivacyTip, Icons.Rounded.PrivacyTip),
            Triple("Restore", AppIcons.Restore, Icons.Rounded.Restore),
            Triple("RestoreFromTrash", AppIcons.RestoreFromTrash, Icons.Rounded.RestoreFromTrash),
            Triple("Screenshot", AppIcons.Screenshot, Icons.Rounded.Screenshot),
            Triple("Storefront", AppIcons.Storefront, Icons.Rounded.Storefront),
            Triple("TableChart", AppIcons.TableChart, Icons.Rounded.TableChart),
            Triple("Today", AppIcons.Today, Icons.Rounded.Today),
            Triple("Unarchive", AppIcons.Unarchive, Icons.Rounded.Unarchive),
            Triple("Undo", AppIcons.Undo, Icons.Rounded.Undo),
            Triple("UploadFile", AppIcons.UploadFile, Icons.Rounded.UploadFile),
            Triple("Visibility", AppIcons.Visibility, Icons.Rounded.Visibility),
            Triple("VisibilityOff", AppIcons.VisibilityOff, Icons.Rounded.VisibilityOff),
            Triple("WarningAmber", AppIcons.WarningAmber, Icons.Rounded.WarningAmber),
        )

        assertEquals("Tüm 36 extended simge test edilmelidir", 36, pairs.size)

        for ((name, localIcon, originalIcon) in pairs) {
            assertEquals("$name defaultWidth", originalIcon.defaultWidth, localIcon.defaultWidth)
            assertEquals("$name defaultHeight", originalIcon.defaultHeight, localIcon.defaultHeight)
            assertEquals("$name viewportWidth", originalIcon.viewportWidth, localIcon.viewportWidth)
            assertEquals("$name viewportHeight", originalIcon.viewportHeight, localIcon.viewportHeight)
            assertEquals("$name autoMirror", originalIcon.autoMirror, localIcon.autoMirror)

            val localPaths = collectVectorPaths(localIcon.root)
            val originalPaths = collectVectorPaths(originalIcon.root)
            assertTrue("$name en az bir VectorPath içermelidir", localPaths.isNotEmpty())
            assertEquals("$name VectorPath sayısı", originalPaths.size, localPaths.size)

            for (index in originalPaths.indices) {
                val expected = originalPaths[index]
                val actual = localPaths[index]
                assertEquals("$name path[$index] pathFillType", expected.pathFillType, actual.pathFillType)
                assertEquals("$name path[$index] fillAlpha", expected.fillAlpha, actual.fillAlpha)
                assertEquals("$name path[$index] strokeAlpha", expected.strokeAlpha, actual.strokeAlpha)
                assertEquals("$name path[$index] pathData", expected.pathData, actual.pathData)
            }
        }
    }

    private fun collectVectorPaths(group: VectorGroup): List<VectorPath> {
        val result = mutableListOf<VectorPath>()
        for (i in 0 until group.size) {
            when (val node = group[i]) {
                is VectorPath -> result.add(node)
                is VectorGroup -> result.addAll(collectVectorPaths(node))
            }
        }
        return result
    }
}
