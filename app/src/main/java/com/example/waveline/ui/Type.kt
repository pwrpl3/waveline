package com.example.waveline.ui

import android.content.Context
import android.graphics.Typeface
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontFamily
import com.example.waveline.data.FontChoice

/**
 * The app's main typeface: SF Pro Display Bold (or Inter Bold) when a copy was added under
 * assets/fonts/, otherwise null and the system font is used. The font file is used as it is, so
 * every text weight in the app renders in that one (bold) face.
 */
fun hasCustomFont(context: Context): Boolean {
    val files = runCatching { context.applicationContext.assets.list("fonts")?.toList() }.getOrNull().orEmpty()
    return FontChoice.choose(files) != null
}

fun loadMainFont(context: Context): FontFamily? {
    val assets = context.applicationContext.assets
    val files = runCatching { assets.list("fonts")?.toList() }.getOrNull().orEmpty()
    val name = FontChoice.choose(files) ?: return null
    val typeface = runCatching { Typeface.createFromAsset(assets, "fonts/$name") }.getOrNull() ?: return null
    return FontFamily(typeface)
}

/** Material's text styles with [family] as their typeface (sizes, spacing and weights stay as they are). */
fun Typography.withFontFamily(family: FontFamily): Typography = copy(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)
