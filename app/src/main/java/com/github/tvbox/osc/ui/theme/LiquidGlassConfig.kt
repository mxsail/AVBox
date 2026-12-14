package com.github.tvbox.osc.ui.theme

const val GLASS_BACKDROP_BAND_MARGIN_DP = 64

data class LiquidGlassConfig(
    val navbarEnabled: Boolean,
    val controlsEnabled: Boolean,
    val blurDp: Float,
    val distortionDp: Float,
    val translucency: Float,
    val dispersion: Boolean,
) {
    val lensEnabled: Boolean get() = navbarEnabled

    val frostedBlurDp: Float get() = if (blurDp <= 0f) 0f else (blurDp + 12f).coerceAtMost(40f)

    val activeBlurDp: Float get() = if (navbarEnabled) blurDp else frostedBlurDp

    val containerAlphaScale: Float get() = 2f - translucency * 2f

    val contentBrightness: Float get() = (0.5f - translucency).coerceAtLeast(0f) * 0.12f

    val contentContrast: Float get() = 1f - (0.5f - translucency).coerceAtLeast(0f) * 0.25f

    val contentSaturation: Float get() = 1.5f - (translucency - 0.5f).coerceAtLeast(0f)
}
