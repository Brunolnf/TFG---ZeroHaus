package com.example.zerohaus.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

private val base = Typography()

// El interlineado va en em para que siga al fontSize de cada Text. En los 15
// estilos: OutlinedTextField interpola bodyLarge y bodySmall y, si las
// unidades no coinciden, la app se cierra.
val Typography = base.copy(
    displayLarge = base.displayLarge.copy(lineHeight = 1.2.em),
    displayMedium = base.displayMedium.copy(lineHeight = 1.2.em),
    displaySmall = base.displaySmall.copy(lineHeight = 1.2.em),
    headlineLarge = base.headlineLarge.copy(lineHeight = 1.2.em),
    headlineMedium = base.headlineMedium.copy(lineHeight = 1.2.em),
    headlineSmall = base.headlineSmall.copy(lineHeight = 1.2.em),
    titleLarge = base.titleLarge.copy(lineHeight = 1.4.em),
    titleMedium = base.titleMedium.copy(lineHeight = 1.4.em),
    titleSmall = base.titleSmall.copy(lineHeight = 1.4.em),
    bodyLarge = base.bodyLarge.copy(lineHeight = 1.4.em, letterSpacing = 0.sp),
    bodyMedium = base.bodyMedium.copy(lineHeight = 1.4.em, letterSpacing = 0.sp),
    bodySmall = base.bodySmall.copy(lineHeight = 1.4.em, letterSpacing = 0.sp),
    labelLarge = base.labelLarge.copy(lineHeight = 1.4.em),
    labelMedium = base.labelMedium.copy(lineHeight = 1.4.em),
    labelSmall = base.labelSmall.copy(lineHeight = 1.4.em)
)
