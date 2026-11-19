package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Official EDUSANGAM Aesthetic White-Blue-Gold Palette
// Airy porcelain white merged with luminous royal & sky blue, accented with imperial gold.

val RoyalBlueDeep = Color(0xFF1E3A8A)
val RoyalBluePrimary = Color(0xFF1D4ED8)
val RoyalBlueBright = Color(0xFF2563EB)
val AzureSkyAccent = Color(0xFF3B82F6)
val SkyBlueLight = Color(0xFFDBEAFE)
val IceBlueMist = Color(0xFFEAF3FF)
val BlueCanvasWhite = Color(0xFFF6FAFF)
val BlueBorderSoft = Color(0xFFD4E3F8)

// Harmonized brand aliases used across components
val NavyDeep = Color(0xFF102A54)
val NavyPrimary = RoyalBluePrimary
val NavyElevated = RoyalBlueBright
val NavySurfaceDark = Color(0xFF12284A)
val NavyCardDark = Color(0xFF1A3660)
val NavyBorderDark = Color(0xFF2E5085)

val GoldPrimary = Color(0xFFD4A72C)
val GoldLight = Color(0xFFF6DF8E)
val GoldDark = Color(0xFF9A7411)
val GoldContainerLight = Color(0xFFFEF8E3)
val GoldContainerDark = Color(0xFF3D3110)

val IvoryBackground = BlueCanvasWhite
val PureWhite = Color(0xFFFFFFFF)
val SlateSurfaceVariant = IceBlueMist
val SlateOutline = BlueBorderSoft
val SlateTextSecondary = Color(0xFF4B6284)
val TextOnDarkSecondary = Color(0xFFDCEBFF)

val SuccessGreen = Color(0xFF147A4B)
val SuccessContainer = Color(0xFFDDF5E9)
val ErrorCrimson = Color(0xFFB3261E)
val ErrorContainerLight = Color(0xFFFCE8E6)
val WarningAmber = Color(0xFFB86E00)
val WarningContainer = Color(0xFFFFF1D6)

// Aesthetic White-Blue Merge Brushes
val WhiteBlueScreenBrush: Brush = Brush.verticalGradient(
    colors = listOf(
        Color(0xFFD8E9FF),
        Color(0xFFEEF5FF),
        Color(0xFFFAFCFF),
        PureWhite
    )
)

val WhiteBlueSubtleCanvasBrush: Brush = Brush.verticalGradient(
    colors = listOf(
        Color(0xFFEAF3FF),
        Color(0xFFF7FAFF),
        PureWhite
    )
)

val WhiteBlueCardBrush: Brush = Brush.linearGradient(
    colors = listOf(
        PureWhite,
        Color(0xFFF0F6FF),
        Color(0xFFE3EEFF)
    )
)

val RoyalBlueBannerBrush: Brush = Brush.linearGradient(
    colors = listOf(
        RoyalBlueDeep,
        RoyalBluePrimary,
        AzureSkyAccent
    )
)
