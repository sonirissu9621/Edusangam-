package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val EduSangamLightScheme = lightColorScheme(
    primary = RoyalBluePrimary,
    onPrimary = PureWhite,
    primaryContainer = SkyBlueLight,
    onPrimaryContainer = RoyalBlueDeep,
    secondary = GoldDark,
    onSecondary = PureWhite,
    secondaryContainer = GoldContainerLight,
    onSecondaryContainer = NavyDeep,
    tertiary = AzureSkyAccent,
    onTertiary = PureWhite,
    tertiaryContainer = IceBlueMist,
    onTertiaryContainer = RoyalBlueDeep,
    background = BlueCanvasWhite,
    onBackground = NavyDeep,
    surface = PureWhite,
    onSurface = NavyDeep,
    surfaceVariant = IceBlueMist,
    onSurfaceVariant = SlateTextSecondary,
    outline = BlueBorderSoft,
    outlineVariant = IceBlueMist,
    error = ErrorCrimson,
    onError = PureWhite,
    errorContainer = ErrorContainerLight,
    onErrorContainer = ErrorCrimson
)

private val ColorErrorDark = Color(0xFFFFB4AB)
private val ColorErrorContainerDark = Color(0xFF93000A)
private val ColorOnErrorContainerDark = Color(0xFFFFDAD6)

private val EduSangamDarkScheme = darkColorScheme(
    primary = SkyBlueLight,
    onPrimary = NavyDeep,
    primaryContainer = RoyalBlueDeep,
    onPrimaryContainer = PureWhite,
    secondary = GoldLight,
    onSecondary = NavyDeep,
    secondaryContainer = GoldContainerDark,
    onSecondaryContainer = GoldLight,
    tertiary = GoldLight,
    onTertiary = NavyDeep,
    background = NavySurfaceDark,
    onBackground = PureWhite,
    surface = NavyCardDark,
    onSurface = PureWhite,
    surfaceVariant = NavyBorderDark,
    onSurfaceVariant = TextOnDarkSecondary,
    outline = NavyBorderDark,
    outlineVariant = NavyCardDark,
    error = ColorErrorDark,
    onError = NavyDeep,
    errorContainer = ColorErrorContainerDark,
    onErrorContainer = ColorOnErrorContainerDark
)

val EduSangamShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun EduSangamTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) EduSangamDarkScheme else EduSangamLightScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = EduSangamTypography,
        shapes = EduSangamShapes,
        content = content
    )
}
