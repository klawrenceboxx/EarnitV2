package com.kaleel.earnitv2.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.kaleel.earnitv2.R

@OptIn(ExperimentalTextApi::class)
private fun dmSans(weight: FontWeight) = Font(
    resId = R.font.dm_sans,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight))
)

/** DM Sans (variable font) is the app-wide typeface. */
val DmSans = FontFamily(
    dmSans(FontWeight.Normal),
    dmSans(FontWeight.Medium),
    dmSans(FontWeight.SemiBold),
    dmSans(FontWeight.Bold),
    dmSans(FontWeight.ExtraBold)
)

private val Base = Typography()

private fun TextStyle.dm(weight: FontWeight? = null) = copy(
    fontFamily = DmSans,
    fontWeight = weight ?: fontWeight,
    letterSpacing = 0.sp
)

val Typography = Typography(
    displayLarge = Base.displayLarge.dm(FontWeight.Bold),
    displayMedium = Base.displayMedium.dm(FontWeight.Bold),
    displaySmall = Base.displaySmall.dm(FontWeight.Bold),
    headlineLarge = Base.headlineLarge.dm(FontWeight.Bold),
    headlineMedium = Base.headlineMedium.dm(FontWeight.Bold),
    headlineSmall = Base.headlineSmall.dm(FontWeight.Bold),
    titleLarge = Base.titleLarge.dm(FontWeight.Bold),
    titleMedium = Base.titleMedium.dm(FontWeight.SemiBold),
    titleSmall = Base.titleSmall.dm(FontWeight.SemiBold),
    bodyLarge = Base.bodyLarge.dm(FontWeight.Normal),
    bodyMedium = Base.bodyMedium.dm(FontWeight.Normal),
    bodySmall = Base.bodySmall.dm(FontWeight.Normal),
    labelLarge = Base.labelLarge.dm(FontWeight.SemiBold),
    labelMedium = Base.labelMedium.dm(FontWeight.SemiBold),
    labelSmall = Base.labelSmall.dm(FontWeight.SemiBold).copy(letterSpacing = 0.6.sp)
)
