package com.yunusemredogan.veresiye.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Açık tema — "Sıcak Esnaf Defteri" yüksek kontrastlı kâğıt ve zümrüt paleti
val LedgerEmerald = Color(0xFF10503F)
val LedgerEmeraldLight = Color(0xFF1A6B56)
val LedgerEmeraldContainer = Color(0xFFD2EFE4)
val LedgerOnEmeraldContainer = Color(0xFF052A20)

val LedgerPaperBackground = Color(0xFFFAF7F2)
val LedgerPaperSurface = Color(0xFFFFFFFF)
val LedgerPaperSurfaceVariant = Color(0xFFEEE8DD)
val LedgerOutline = Color(0xFFC9C1B3)
val LedgerOutlineVariant = Color(0xFFE3DDD1)

val LedgerInkPrimary = Color(0xFF1A1F1D)
val LedgerInkSecondary = Color(0xFF4A5651)

// Borç / Alacak / Vade / Durum semantik renkleri (Açık tema)
val DebtCrimsonLight = Color(0xFFB33628)
val DebtContainerLight = Color(0xFFFDE6E3)
val OnDebtContainerLight = Color(0xFF47100B)

val CollectionGreenLight = Color(0xFF126347)
val CollectionContainerLight = Color(0xFFD8F3E8)
val OnCollectionContainerLight = Color(0xFF062C1E)

val DueAmberLight = Color(0xFF8C5A00)
val DueAmberContainerLight = Color(0xFFFFF0C7)
val OnDueAmberContainerLight = Color(0xFF3A2300)

// Koyu tema — Göz yormayan yüksek kontrastlı koyu zümrüt paleti
val LedgerDarkBackground = Color(0xFF111614)
val LedgerDarkSurface = Color(0xFF19211E)
val LedgerDarkSurfaceVariant = Color(0xFF24302B)
val LedgerDarkOutline = Color(0xFF4A5A53)
val LedgerDarkOutlineVariant = Color(0xFF2E3B35)

val LedgerDarkPrimary = Color(0xFF7FD9B8)
val LedgerDarkOnPrimary = Color(0xFF063829)
val LedgerDarkPrimaryContainer = Color(0xFF154E3D)
val LedgerDarkOnPrimaryContainer = Color(0xFFD2EFE4)

val LedgerDarkInkPrimary = Color(0xFFF0F2EF)
val LedgerDarkInkSecondary = Color(0xFFB9C5BE)

val DebtCrimsonDark = Color(0xFFF59A8E)
val DebtContainerDark = Color(0xFF561D17)
val OnDebtContainerDark = Color(0xFFFFDAD5)

val CollectionGreenDark = Color(0xFF80DDBB)
val CollectionContainerDark = Color(0xFF0E4734)
val OnCollectionContainerDark = Color(0xFFD2F5E7)

val DueAmberDark = Color(0xFFF4C86A)
val DueAmberContainerDark = Color(0xFF4B3200)
val OnDueAmberContainerDark = Color(0xFFFFE7B0)

@Immutable
data class VeresiyeSemanticColors(
    val debt: Color,
    val debtContainer: Color,
    val onDebtContainer: Color,
    val collection: Color,
    val collectionContainer: Color,
    val onCollectionContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val headerGradientStart: Color,
    val headerGradientEnd: Color,
    val onHeader: Color,
)

val LightVeresiyeSemanticColors = VeresiyeSemanticColors(
    debt = DebtCrimsonLight,
    debtContainer = DebtContainerLight,
    onDebtContainer = OnDebtContainerLight,
    collection = CollectionGreenLight,
    collectionContainer = CollectionContainerLight,
    onCollectionContainer = OnCollectionContainerLight,
    warning = DueAmberLight,
    warningContainer = DueAmberContainerLight,
    onWarningContainer = OnDueAmberContainerLight,
    headerGradientStart = LedgerEmerald,
    headerGradientEnd = LedgerEmeraldLight,
    onHeader = Color.White,
)

val DarkVeresiyeSemanticColors = VeresiyeSemanticColors(
    debt = DebtCrimsonDark,
    debtContainer = DebtContainerDark,
    onDebtContainer = OnDebtContainerDark,
    collection = CollectionGreenDark,
    collectionContainer = CollectionContainerDark,
    onCollectionContainer = OnCollectionContainerDark,
    warning = DueAmberDark,
    warningContainer = DueAmberContainerDark,
    onWarningContainer = OnDueAmberContainerDark,
    headerGradientStart = Color(0xFF0E3D30),
    headerGradientEnd = Color(0xFF195846),
    onHeader = Color(0xFFF2FBF7),
)
