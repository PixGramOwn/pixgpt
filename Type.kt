package com.example.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.example.R

// Inter is the closest open-source match to Apple's SF Pro (Android cannot ship SF itself).
// Weights bundled: Regular / Medium / SemiBold / Bold. Anything heavier (Black, ExtraBold)
// resolves to Bold, anything lighter resolves to Regular.
val IOSFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

private fun ios(
    size: Int,
    weight: FontWeight,
    tracking: Float
) = TextStyle(
    fontFamily = IOSFontFamily,
    fontWeight = weight,
    fontSize = size.sp,
    // Left unspecified on purpose: many call sites override only fontSize, and a fixed lineHeight
    // from the style would leave tiny text floating in a tall line box. Natural metrics look
    // like iOS (tight, font-driven).
    lineHeight = TextUnit.Unspecified,
    letterSpacing = tracking.sp
)

// Mapped from the iOS text styles: Large Title 34, Title1 28, Title2 22, Title3 20,
// Headline 17 semibold, Body 17, Callout 16, Subheadline 15, Footnote 13, Caption 12/11.
val Typography = Typography(
    displayLarge = ios(57, FontWeight.Bold, 0f),
    displayMedium = ios(45, FontWeight.Bold, 0f),
    displaySmall = ios(36, FontWeight.Bold, 0f),
    headlineLarge = ios(34, FontWeight.Bold, 0.3f),
    headlineMedium = ios(28, FontWeight.Bold, 0.3f),
    headlineSmall = ios(22, FontWeight.Bold, 0.3f),
    titleLarge = ios(20, FontWeight.SemiBold, 0.3f),
    titleMedium = ios(17, FontWeight.SemiBold, -0.3f),
    titleSmall = ios(15, FontWeight.SemiBold, -0.2f),
    bodyLarge = ios(17, FontWeight.Normal, -0.2f),
    bodyMedium = ios(15, FontWeight.Normal, -0.15f),
    bodySmall = ios(13, FontWeight.Normal, -0.05f),
    labelLarge = ios(15, FontWeight.Medium, -0.15f),
    labelMedium = ios(12, FontWeight.Medium, 0f),
    labelSmall = ios(11, FontWeight.Medium, 0.05f)
)
