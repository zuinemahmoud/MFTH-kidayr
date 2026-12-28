package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Warm French stationery palette — Paper & Terracotta Ink
val CreamBackground = Color(0xFFFAF7F2)
val CreamSurface = Color(0xFFFFFDF9)
val CreamSurfaceVariant = Color(0xFFF0EAE0)
val WarmOutline = Color(0xFFD6CEC2)
val WarmOutlineVariant = Color(0xFFE7E0D5)

val InkPrimary = Color(0xFF1F1D1A)
val InkSecondary = Color(0xFF5D564E)
val InkTertiary = Color(0xFF8A8176)

val TerracottaPrimary = Color(0xFFCC5432)
val TerracottaContainer = Color(0xFFFCE2D8)
val OnTerracottaContainer = Color(0xFF4B1606)

val SageSecondary = Color(0xFF3A6B58)
val SageContainer = Color(0xFFD6EBE1)
val OnSageContainer = Color(0xFF0E3023)

val AmberTertiary = Color(0xFF9A6B16)
val AmberContainer = Color(0xFFFBEAC5)
val OnAmberContainer = Color(0xFF362100)

val ErrorLight = Color(0xFFB3261E)
val ErrorContainerLight = Color(0xFFF9DEDC)
val OnErrorContainerLight = Color(0xFF410E0B)

// Dark mode — warm slate & lantern ink
val CharcoalBackground = Color(0xFF151412)
val CharcoalSurface = Color(0xFF1D1B18)
val CharcoalSurfaceVariant = Color(0xFF282520)
val DarkOutline = Color(0xFF474139)
val DarkOutlineVariant = Color(0xFF332F29)

val ParchmentPrimary = Color(0xFFF2ECE4)
val ParchmentSecondary = Color(0xFFC5BCB0)

val TerracottaDark = Color(0xFFFFB49E)
val TerracottaDarkContainer = Color(0xFF5D2110)
val OnTerracottaDarkContainer = Color(0xFFFFDBD0)

val SageDark = Color(0xFF9AD0B8)
val SageDarkContainer = Color(0xFF1E4033)
val OnSageDarkContainer = Color(0xFFC2EBDA)

val AmberDark = Color(0xFFEBCA80)
val AmberDarkContainer = Color(0xFF4B3200)
val OnAmberDarkContainer = Color(0xFFFFE5B0)

val ErrorDark = Color(0xFFF2B8B5)
val ErrorContainerDark = Color(0xFF8C1D18)
val OnErrorContainerDark = Color(0xFFF9DEDC)

// Authentic pastel post-it card colors (light & dark pairs)
data class PostItPalette(
    val key: String,
    val labelFr: String,
    val lightBg: Color,
    val lightHeader: Color,
    val darkBg: Color,
    val darkHeader: Color,
)

val PostItPalettes: List<PostItPalette> = listOf(
    PostItPalette("yellow", "Citron", Color(0xFFFFF2B8), Color(0xFFF4DF85), Color(0xFF3B331A), Color(0xFF524621)),
    PostItPalette("mint", "Menthe", Color(0xFFDCEEE3), Color(0xFFBDDEC9), Color(0xFF1C3328), Color(0xFF294A3A)),
    PostItPalette("blue", "Ciel", Color(0xFFDCEBFA), Color(0xFFBCD6F2), Color(0xFF1B2B3D), Color(0xFF273F59)),
    PostItPalette("peach", "Pêche", Color(0xFFFCE2DC), Color(0xFFF5C5B9), Color(0xFF3B231F), Color(0xFF54312B)),
    PostItPalette("lavender", "Lavande", Color(0xFFEAE2FA), Color(0xFFD3C3F5), Color(0xFF2B233D), Color(0xFF3F3359)),
    PostItPalette("sand", "Sable", Color(0xFFEFEAE0), Color(0xFFDFD5C3), Color(0xFF2E2B24), Color(0xFF443F34)),
    PostItPalette("rose", "Rose", Color(0xFFFAE0EB), Color(0xFFF2BDD3), Color(0xFF3B202C), Color(0xFF552E3F)),
    PostItPalette("teal", "Lagune", Color(0xFFD6EFEF), Color(0xFFB3DFDF), Color(0xFF1A3333), Color(0xFF264B4B)),
)

fun postItPaletteFor(key: String): PostItPalette =
    PostItPalettes.find { it.key == key } ?: PostItPalettes.first()
