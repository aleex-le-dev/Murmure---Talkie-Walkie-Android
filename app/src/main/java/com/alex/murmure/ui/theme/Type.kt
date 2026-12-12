package com.alex.murmure.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.alex.murmure.R

@OptIn(ExperimentalTextApi::class)
private fun schibsted(weight: FontWeight) = Font(
    R.font.schibsted_grotesk, weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight))
)

private val Schibsted = FontFamily(
    schibsted(FontWeight.Normal), schibsted(FontWeight.Medium),
    schibsted(FontWeight.SemiBold), schibsted(FontWeight.Bold)
)

private fun style(weight: FontWeight, size: Int, line: Int, spacing: Double = 0.0) = TextStyle(
    fontFamily = Schibsted, fontWeight = weight,
    fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing.sp
)

val MurmureTypography = Typography(
    displaySmall = style(FontWeight.Bold, 38, 42, -0.8),
    headlineLarge = style(FontWeight.Bold, 32, 38, -0.5),
    headlineMedium = style(FontWeight.Bold, 28, 34, -0.4),
    headlineSmall = style(FontWeight.Bold, 24, 30, -0.3),
    titleLarge = style(FontWeight.SemiBold, 20, 26, -0.1),
    titleMedium = style(FontWeight.SemiBold, 17, 23),
    titleSmall = style(FontWeight.SemiBold, 14, 20),
    bodyLarge = style(FontWeight.Normal, 16, 24),
    bodyMedium = style(FontWeight.Normal, 14, 20),
    bodySmall = style(FontWeight.Normal, 12, 16),
    labelLarge = style(FontWeight.SemiBold, 15, 20),
    labelMedium = style(FontWeight.SemiBold, 13, 16),
    labelSmall = style(FontWeight.Medium, 11, 16),
)
