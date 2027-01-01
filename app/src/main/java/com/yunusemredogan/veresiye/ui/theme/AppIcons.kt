package com.yunusemredogan.veresiye.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * material-icons-extended-android:1.7.0 (Rounded varyantı) kaynağından birebir
 * üretilmiş hafif yerel vektör simgeleri. Tüm simgeler AppIconsParityUnitTest ile
 * orijinal Icons.Rounded.* yol verilerine karşı doğrulanır.
 *
 * Not: Orijinal kütüphanede Label ve Undo için ayrıca AutoMirrored.Rounded varyantı
 * bulunur; uygulama mevcut Icons.Rounded.Label ve Icons.Rounded.Undo geometrisini korur.
 */
object AppIcons {
    val AccountBalanceWallet: ImageVector by lazy { buildAccountBalanceWalletIcon() }
    val Archive: ImageVector by lazy { buildArchiveIcon() }
    val Assessment: ImageVector by lazy { buildAssessmentIcon() }
    val Backup: ImageVector by lazy { buildBackupIcon() }
    val Book: ImageVector by lazy { buildBookIcon() }
    val Business: ImageVector by lazy { buildBusinessIcon() }
    val CalendarMonth: ImageVector by lazy { buildCalendarMonthIcon() }
    val CurrencyLira: ImageVector by lazy { buildCurrencyLiraIcon() }
    val Description: ImageVector by lazy { buildDescriptionIcon() }
    val Download: ImageVector by lazy { buildDownloadIcon() }
    val ErrorOutline: ImageVector by lazy { buildErrorOutlineIcon() }
    val EventBusy: ImageVector by lazy { buildEventBusyIcon() }
    val Fingerprint: ImageVector by lazy { buildFingerprintIcon() }
    val Gavel: ImageVector by lazy { buildGavelIcon() }
    val Groups: ImageVector by lazy { buildGroupsIcon() }
    val Inventory2: ImageVector by lazy { buildInventory2Icon() }
    val Label: ImageVector by lazy { buildLabelIcon() }
    val LockOpen: ImageVector by lazy { buildLockOpenIcon() }
    val NotificationsActive: ImageVector by lazy { buildNotificationsActiveIcon() }
    val Payments: ImageVector by lazy { buildPaymentsIcon() }
    val People: ImageVector by lazy { buildPeopleIcon() }
    val PictureAsPdf: ImageVector by lazy { buildPictureAsPdfIcon() }
    val Print: ImageVector by lazy { buildPrintIcon() }
    val PrivacyTip: ImageVector by lazy { buildPrivacyTipIcon() }
    val Restore: ImageVector by lazy { buildRestoreIcon() }
    val RestoreFromTrash: ImageVector by lazy { buildRestoreFromTrashIcon() }
    val Screenshot: ImageVector by lazy { buildScreenshotIcon() }
    val Storefront: ImageVector by lazy { buildStorefrontIcon() }
    val TableChart: ImageVector by lazy { buildTableChartIcon() }
    val Today: ImageVector by lazy { buildTodayIcon() }
    val Unarchive: ImageVector by lazy { buildUnarchiveIcon() }
    val Undo: ImageVector by lazy { buildUndoIcon() }
    val UploadFile: ImageVector by lazy { buildUploadFileIcon() }
    val Visibility: ImageVector by lazy { buildVisibilityIcon() }
    val VisibilityOff: ImageVector by lazy { buildVisibilityOffIcon() }
    val WarningAmber: ImageVector by lazy { buildWarningAmberIcon() }
}

internal fun roundedAppIcon(
    name: String,
    block: PathBuilder.() -> Unit,
): ImageVector = ImageVector.Builder(
    name = name,
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
    autoMirror = false,
).apply {
    path(
        fill = SolidColor(Color.Black),
        fillAlpha = 1.0f,
        stroke = null,
        strokeAlpha = 1.0f,
        strokeLineWidth = 1.0f,
        strokeLineCap = StrokeCap.Butt,
        strokeLineJoin = StrokeJoin.Bevel,
        strokeLineMiter = 1.0f,
        pathFillType = PathFillType.NonZero,
        pathBuilder = block,
    )
}.build()

internal fun buildAccountBalanceWalletIcon(): ImageVector = roundedAppIcon("Rounded.AccountBalanceWallet") {
    moveTo(10.0f, 16.0f)
    lineTo(10.0f, 8.0f)
    curveToRelative(0.0f, -1.1f, 0.89f, -2.0f, 2.0f, -2.0f)
    horizontalLineToRelative(9.0f)
    lineTo(21.0f, 5.0f)
    curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
    lineTo(5.0f, 3.0f)
    curveToRelative(-1.11f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
    verticalLineToRelative(14.0f)
    curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 2.0f, 2.0f)
    horizontalLineToRelative(14.0f)
    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
    verticalLineToRelative(-1.0f)
    horizontalLineToRelative(-9.0f)
    curveToRelative(-1.11f, 0.0f, -2.0f, -0.9f, -2.0f, -2.0f)
    close()
    moveTo(13.0f, 8.0f)
    curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
    verticalLineToRelative(6.0f)
    curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
    horizontalLineToRelative(9.0f)
    lineTo(22.0f, 8.0f)
    horizontalLineToRelative(-9.0f)
    close()
    moveTo(16.0f, 13.5f)
    curveToRelative(-0.83f, 0.0f, -1.5f, -0.67f, -1.5f, -1.5f)
    reflectiveCurveToRelative(0.67f, -1.5f, 1.5f, -1.5f)
    reflectiveCurveToRelative(1.5f, 0.67f, 1.5f, 1.5f)
    reflectiveCurveToRelative(-0.67f, 1.5f, -1.5f, 1.5f)
    close()
}

internal fun buildArchiveIcon(): ImageVector = roundedAppIcon("Rounded.Archive") {
    moveTo(20.54f, 5.23f)
    lineToRelative(-1.39f, -1.68f)
    curveTo(18.88f, 3.21f, 18.47f, 3.0f, 18.0f, 3.0f)
    lineTo(6.0f, 3.0f)
    curveToRelative(-0.47f, 0.0f, -0.88f, 0.21f, -1.16f, 0.55f)
    lineTo(3.46f, 5.23f)
    curveTo(3.17f, 5.57f, 3.0f, 6.02f, 3.0f, 6.5f)
    lineTo(3.0f, 19.0f)
    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
    horizontalLineToRelative(14.0f)
    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
    lineTo(21.0f, 6.5f)
    curveToRelative(0.0f, -0.48f, -0.17f, -0.93f, -0.46f, -1.27f)
    close()
    moveTo(11.65f, 17.15f)
    lineTo(6.5f, 12.0f)
    lineTo(10.0f, 12.0f)
    verticalLineToRelative(-2.0f)
    horizontalLineToRelative(4.0f)
    verticalLineToRelative(2.0f)
    horizontalLineToRelative(3.5f)
    lineToRelative(-5.15f, 5.15f)
    curveToRelative(-0.19f, 0.19f, -0.51f, 0.19f, -0.7f, 0.0f)
    close()
    moveTo(5.12f, 5.0f)
    lineToRelative(0.81f, -1.0f)
    horizontalLineToRelative(12.0f)
    lineToRelative(0.94f, 1.0f)
    lineTo(5.12f, 5.0f)
    close()
}

internal fun buildAssessmentIcon(): ImageVector = roundedAppIcon("Rounded.Assessment") {
    moveTo(19.0f, 3.0f)
    lineTo(5.0f, 3.0f)
    curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
    verticalLineToRelative(14.0f)
    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
    horizontalLineToRelative(14.0f)
    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
    lineTo(21.0f, 5.0f)
    curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
    close()
    moveTo(8.0f, 17.0f)
    curveToRelative(-0.55f, 0.0f, -1.0f, -0.45f, -1.0f, -1.0f)
    verticalLineToRelative(-5.0f)
    curveToRelative(0.0f, -0.55f, 0.45f, -1.0f, 1.0f, -1.0f)
    reflectiveCurveToRelative(1.0f, 0.45f, 1.0f, 1.0f)
    verticalLineToRelative(5.0f)
    curveToRelative(0.0f, 0.55f, -0.45f, 1.0f, -1.0f, 1.0f)
    close()
    moveTo(12.0f, 17.0f)
    curveToRelative(-0.55f, 0.0f, -1.0f, -0.45f, -1.0f, -1.0f)
    lineTo(11.0f, 8.0f)
    curveToRelative(0.0f, -0.55f, 0.45f, -1.0f, 1.0f, -1.0f)
    reflectiveCurveToRelative(1.0f, 0.45f, 1.0f, 1.0f)
    verticalLineToRelative(8.0f)
    curveToRelative(0.0f, 0.55f, -0.45f, 1.0f, -1.0f, 1.0f)
    close()
    moveTo(16.0f, 17.0f)
    curveToRelative(-0.55f, 0.0f, -1.0f, -0.45f, -1.0f, -1.0f)
    verticalLineToRelative(-2.0f)
    curveToRelative(0.0f, -0.55f, 0.45f, -1.0f, 1.0f, -1.0f)
    reflectiveCurveToRelative(1.0f, 0.45f, 1.0f, 1.0f)
    verticalLineToRelative(2.0f)
    curveToRelative(0.0f, 0.55f, -0.45f, 1.0f, -1.0f, 1.0f)
    close()
}

internal fun buildBackupIcon(): ImageVector = roundedAppIcon("Rounded.Backup") {
    moveTo(19.0f, 11.0f)
    curveToRelative(0.0f, -3.87f, -3.13f, -7.0f, -7.0f, -7.0f)
    curveTo(8.78f, 4.0f, 6.07f, 6.18f, 5.26f, 9.15f)
    curveTo(2.82f, 9.71f, 1.0f, 11.89f, 1.0f, 14.5f)
    curveTo(1.0f, 17.54f, 3.46f, 20.0f, 6.5f, 20.0f)
    curveToRelative(1.76f, 0.0f, 10.25f, 0.0f, 12.0f, 0.0f)
    lineToRelative(0.0f, 0.0f)
    curveToRelative(2.49f, -0.01f, 4.5f, -2.03f, 4.5f, -4.52f)
    curveTo(23.0f, 13.15f, 21.25f, 11.26f, 19.0f, 11.0f)
    close()
    moveTo(13.0f, 13.0f)
    verticalLineToRelative(2.0f)
    curveToRelative(0.0f, 0.55f, -0.45f, 1.0f, -1.0f, 1.0f)
    horizontalLineToRelative(0.0f)
    curveToRelative(-0.55f, 0.0f, -1.0f, -0.45f, -1.0f, -1.0f)
    verticalLineToRelative(-2.0f)
    horizontalLineTo(9.21f)
    curveToRelative(-0.45f, 0.0f, -0.67f, -0.54f, -0.35f, -0.85f)
    lineToRelative(2.79f, -2.79f)
    curveToRelative(0.2f, -0.2f, 0.51f, -0.2f, 0.71f, 0.0f)
    lineToRelative(2.79f, 2.79f)
    curveToRelative(0.31f, 0.31f, 0.09f, 0.85f, -0.35f, 0.85f)
    horizontalLineTo(13.0f)
    close()
}

internal fun buildBookIcon(): ImageVector = roundedAppIcon("Rounded.Book") {
    moveTo(18.0f, 2.0f)
    horizontalLineTo(6.0f)
    curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
    verticalLineToRelative(16.0f)
    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
    horizontalLineToRelative(12.0f)
    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
    verticalLineTo(4.0f)
    curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
    close()
    moveTo(6.0f, 4.0f)
    horizontalLineToRelative(5.0f)
    verticalLineToRelative(8.0f)
    lineToRelative(-2.5f, -1.5f)
    lineTo(6.0f, 12.0f)
    verticalLineTo(4.0f)
    close()
}

internal fun buildBusinessIcon(): ImageVector = roundedAppIcon("Rounded.Business") {
    moveTo(12.0f, 7.0f)
    lineTo(12.0f, 5.0f)
    curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
    lineTo(4.0f, 3.0f)
    curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
    verticalLineToRelative(14.0f)
    curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
    horizontalLineToRelative(16.0f)
    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
    lineTo(22.0f, 9.0f)
    curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
    horizontalLineToRelative(-8.0f)
    close()
    moveTo(6.0f, 19.0f)
    lineTo(4.0f, 19.0f)
    verticalLineToRelative(-2.0f)
    horizontalLineToRelative(2.0f)
    verticalLineToRelative(2.0f)
    close()
    moveTo(6.0f, 15.0f)
    lineTo(4.0f, 15.0f)
    verticalLineToRelative(-2.0f)
    horizontalLineToRelative(2.0f)
    verticalLineToRelative(2.0f)
    close()
    moveTo(6.0f, 11.0f)
    lineTo(4.0f, 11.0f)
    lineTo(4.0f, 9.0f)
    horizontalLineToRelative(2.0f)
    verticalLineToRelative(2.0f)
    close()
    moveTo(6.0f, 7.0f)
    lineTo(4.0f, 7.0f)
    lineTo(4.0f, 5.0f)
    horizontalLineToRelative(2.0f)
    verticalLineToRelative(2.0f)
    close()
    moveTo(10.0f, 19.0f)
    lineTo(8.0f, 19.0f)
    verticalLineToRelative(-2.0f)
    horizontalLineToRelative(2.0f)
    verticalLineToRelative(2.0f)
    close()
    moveTo(10.0f, 15.0f)
    lineTo(8.0f, 15.0f)
    verticalLineToRelative(-2.0f)
    horizontalLineToRelative(2.0f)
    verticalLineToRelative(2.0f)
    close()
    moveTo(10.0f, 11.0f)
    lineTo(8.0f, 11.0f)
    lineTo(8.0f, 9.0f)
    horizontalLineToRelative(2.0f)
    verticalLineToRelative(2.0f)
    close()
    moveTo(10.0f, 7.0f)
    lineTo(8.0f, 7.0f)
    lineTo(8.0f, 5.0f)
    horizontalLineToRelative(2.0f)
    verticalLineToRelative(2.0f)
    close()
    moveTo(19.0f, 19.0f)
    horizontalLineToRelative(-7.0f)
    verticalLineToRelative(-2.0f)
    horizontalLineToRelative(2.0f)
    verticalLineToRelative(-2.0f)
    horizontalLineToRelative(-2.0f)
    verticalLineToRelative(-2.0f)
    horizontalLineToRelative(2.0f)
    verticalLineToRelative(-2.0f)
    horizontalLineToRelative(-2.0f)
    lineTo(12.0f, 9.0f)
    horizontalLineToRelative(7.0f)
    curveToRelative(0.55f, 0.0f, 1.0f, 0.45f, 1.0f, 1.0f)
    verticalLineToRelative(8.0f)
    curveToRelative(0.0f, 0.55f, -0.45f, 1.0f, -1.0f, 1.0f)
    close()
    moveTo(18.0f, 11.0f)
    horizontalLineToRelative(-2.0f)
    verticalLineToRelative(2.0f)
    horizontalLineToRelative(2.0f)
    verticalLineToRelative(-2.0f)
    close()
    moveTo(18.0f, 15.0f)
    horizontalLineToRelative(-2.0f)
    verticalLineToRelative(2.0f)
    horizontalLineToRelative(2.0f)
    verticalLineToRelative(-2.0f)
    close()
}

internal fun buildCalendarMonthIcon(): ImageVector = roundedAppIcon("Rounded.CalendarMonth") {
    moveTo(17.0f, 2.0f)
    curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
    verticalLineToRelative(1.0f)
    horizontalLineTo(8.0f)
    verticalLineTo(3.0f)
    curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
    reflectiveCurveTo(6.0f, 2.45f, 6.0f, 3.0f)
    verticalLineToRelative(1.0f)
    horizontalLineTo(5.0f)
    curveTo(3.89f, 4.0f, 3.01f, 4.9f, 3.01f, 6.0f)
    lineTo(3.0f, 20.0f)
    curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 2.0f, 2.0f)
    horizontalLineToRelative(14.0f)
    curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
    verticalLineTo(6.0f)
    curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
    horizontalLineToRelative(-1.0f)
    verticalLineTo(3.0f)
    curveTo(18.0f, 2.45f, 17.55f, 2.0f, 17.0f, 2.0f)
    close()
    moveTo(19.0f, 20.0f)
    horizontalLineTo(5.0f)
    verticalLineTo(10.0f)
    horizontalLineToRelative(14.0f)
    verticalLineTo(20.0f)
    close()
    moveTo(11.0f, 13.0f)
    curveToRelative(0.0f, -0.55f, 0.45f, -1.0f, 1.0f, -1.0f)
    reflectiveCurveToRelative(1.0f, 0.45f, 1.0f, 1.0f)
    reflectiveCurveToRelative(-0.45f, 1.0f, -1.0f, 1.0f)
    reflectiveCurveTo(11.0f, 13.55f, 11.0f, 13.0f)
    close()
    moveTo(7.0f, 13.0f)
    curveToRelative(0.0f, -0.55f, 0.45f, -1.0f, 1.0f, -1.0f)
    reflectiveCurveToRelative(1.0f, 0.45f, 1.0f, 1.0f)
    reflectiveCurveToRelative(-0.45f, 1.0f, -1.0f, 1.0f)
    reflectiveCurveTo(7.0f, 13.55f, 7.0f, 13.0f)
    close()
    moveTo(15.0f, 13.0f)
    curveToRelative(0.0f, -0.55f, 0.45f, -1.0f, 1.0f, -1.0f)
    reflectiveCurveToRelative(1.0f, 0.45f, 1.0f, 1.0f)
    reflectiveCurveToRelative(-0.45f, 1.0f, -1.0f, 1.0f)
    reflectiveCurveTo(15.0f, 13.55f, 15.0f, 13.0f)
    close()
    moveTo(11.0f, 17.0f)
    curveToRelative(0.0f, -0.55f, 0.45f, -1.0f, 1.0f, -1.0f)
    reflectiveCurveToRelative(1.0f, 0.45f, 1.0f, 1.0f)
    reflectiveCurveToRelative(-0.45f, 1.0f, -1.0f, 1.0f)
    reflectiveCurveTo(11.0f, 17.55f, 11.0f, 17.0f)
    close()
    moveTo(7.0f, 17.0f)
    curveToRelative(0.0f, -0.55f, 0.45f, -1.0f, 1.0f, -1.0f)
    reflectiveCurveToRelative(1.0f, 0.45f, 1.0f, 1.0f)
    reflectiveCurveToRelative(-0.45f, 1.0f, -1.0f, 1.0f)
    reflectiveCurveTo(7.0f, 17.55f, 7.0f, 17.0f)
    close()
    moveTo(15.0f, 17.0f)
    curveToRelative(0.0f, -0.55f, 0.45f, -1.0f, 1.0f, -1.0f)
    reflectiveCurveToRelative(1.0f, 0.45f, 1.0f, 1.0f)
    reflectiveCurveToRelative(-0.45f, 1.0f, -1.0f, 1.0f)
    reflectiveCurveTo(15.0f, 17.55f, 15.0f, 17.0f)
    close()
}

internal fun buildCurrencyLiraIcon(): ImageVector = roundedAppIcon("Rounded.CurrencyLira") {
    moveTo(9.0f, 15.84f)
    lineToRelative(-1.47f, 0.92f)
    curveTo(6.86f, 17.18f, 6.0f, 16.7f, 6.0f, 15.91f)
    curveToRelative(0.0f, -0.34f, 0.18f, -0.66f, 0.47f, -0.85f)
    lineTo(9.0f, 13.48f)
    verticalLineToRelative(-2.36f)
    lineToRelative(-1.47f, 0.92f)
    curveTo(6.86f, 12.46f, 6.0f, 11.98f, 6.0f, 11.19f)
    curveToRelative(0.0f, -0.34f, 0.18f, -0.66f, 0.47f, -0.85f)
    lineTo(9.0f, 8.76f)
    verticalLineTo(4.0f)
    curveToRelative(0.0f, -0.55f, 0.45f, -1.0f, 1.0f, -1.0f)
    reflectiveCurveToRelative(1.0f, 0.45f, 1.0f, 1.0f)
    verticalLineToRelative(3.51f)
    lineToRelative(2.47f, -1.55f)
    curveTo(14.14f, 5.54f, 15.0f, 6.02f, 15.0f, 6.81f)
    curveToRelative(0.0f, 0.34f, -0.18f, 0.66f, -0.47f, 0.85f)
    lineTo(11.0f, 9.87f)
    lineToRelative(0.01f, 2.35f)
    lineToRelative(2.46f, -1.54f)
    curveToRelative(0.67f, -0.42f, 1.53f, 0.06f, 1.53f, 0.85f)
    curveToRelative(0.0f, 0.34f, -0.18f, 0.66f, -0.47f, 0.85f)
    lineTo(11.0f, 14.59f)
    verticalLineTo(19.0f)
    curveToRelative(2.47f, 0.0f, 4.52f, -1.79f, 4.93f, -4.15f)
    curveToRelative(0.08f, -0.49f, 0.49f, -0.85f, 0.98f, -0.85f)
    curveToRelative(0.61f, 0.0f, 1.09f, 0.54f, 1.0f, 1.14f)
    curveTo(17.37f, 18.46f, 14.48f, 21.0f, 11.0f, 21.0f)
    horizontalLineToRelative(-1.0f)
    curveToRelative(-0.55f, 0.0f, -1.0f, -0.45f, -1.0f, -1.0f)
    verticalLineTo(15.84f)
    close()
}
