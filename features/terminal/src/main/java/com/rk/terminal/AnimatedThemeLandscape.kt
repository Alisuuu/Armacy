package com.rk.terminal

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.rk.theme.ThemeHolder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class LandscapeStyle {
    ARMACY_CYBER_PEAKS,
    BLACK_ECLIPSE,
    OMARCHY_AURORA,
    BLUEBERRY_OCEAN,
    LIME_BAMBOO_VALLEY,
    TOKYO_NEON_SKYLINE,
    GRUVBOX_DESERT_MESA,
    AYU_GOLDEN_DUSK,
    GENERIC_PALETTE,
}

private fun resolveLandscapeStyle(themeId: String): LandscapeStyle =
    when (themeId.lowercase()) {
        "armacy" -> LandscapeStyle.ARMACY_CYBER_PEAKS
        "black" -> LandscapeStyle.BLACK_ECLIPSE
        "omarchy" -> LandscapeStyle.OMARCHY_AURORA
        "blueberry-default" -> LandscapeStyle.BLUEBERRY_OCEAN
        "lime" -> LandscapeStyle.LIME_BAMBOO_VALLEY
        "tokyonight" -> LandscapeStyle.TOKYO_NEON_SKYLINE
        "gruvbox" -> LandscapeStyle.GRUVBOX_DESERT_MESA
        "ayu" -> LandscapeStyle.AYU_GOLDEN_DUSK
        else -> LandscapeStyle.GENERIC_PALETTE
    }

@Composable
fun AnimatedThemeLandscape(
    theme: ThemeHolder,
    modifier: Modifier = Modifier,
    animated: Boolean = true,
) {
    val isDark = isSystemInDarkTheme()
    val scheme = if (isDark) theme.darkScheme else theme.lightScheme
    val style = resolveLandscapeStyle(theme.id)

    val phaseSlow: Float
    val phaseMedium: Float
    val phasePulse: Float
    if (animated) {
        val transition = rememberInfiniteTransition(label = "landscape_${theme.id}")
        phaseSlow =
            transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(24000, easing = LinearEasing), RepeatMode.Restart),
                    label = "slow",
                )
                .value
        phaseMedium =
            transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(11000, easing = LinearEasing), RepeatMode.Restart),
                    label = "med",
                )
                .value
        phasePulse =
            transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Reverse),
                    label = "pulse",
                )
                .value
    } else {
        phaseSlow = 0.25f
        phaseMedium = 0.35f
        phasePulse = 0.5f
    }

    Canvas(modifier = modifier) {
        when (style) {
            LandscapeStyle.ARMACY_CYBER_PEAKS ->
                drawArmacyCyberPeaks(scheme.background, scheme.primary, scheme.secondary, scheme.tertiary, phaseSlow, phaseMedium, phasePulse)
            LandscapeStyle.BLACK_ECLIPSE ->
                drawBlackEclipse(scheme.background, scheme.primary, scheme.tertiary, phaseSlow, phasePulse)
            LandscapeStyle.OMARCHY_AURORA ->
                drawOmarchyAurora(scheme.background, scheme.primary, scheme.secondary, scheme.tertiary, phaseSlow, phaseMedium, phasePulse)
            LandscapeStyle.BLUEBERRY_OCEAN ->
                drawBlueberryOcean(scheme.background, scheme.primary, scheme.secondary, scheme.tertiary, phaseSlow, phaseMedium, phasePulse)
            LandscapeStyle.LIME_BAMBOO_VALLEY ->
                drawLimeBambooValley(scheme.background, scheme.primary, scheme.secondary, scheme.tertiary, phaseSlow, phaseMedium, phasePulse)
            LandscapeStyle.TOKYO_NEON_SKYLINE ->
                drawTokyoNeonSkyline(scheme.background, scheme.primary, scheme.secondary, scheme.tertiary, phaseSlow, phaseMedium, phasePulse)
            LandscapeStyle.GRUVBOX_DESERT_MESA ->
                drawGruvboxDesertMesa(scheme.background, scheme.primary, scheme.secondary, scheme.tertiary, phaseSlow, phasePulse)
            LandscapeStyle.AYU_GOLDEN_DUSK ->
                drawAyuGoldenDusk(scheme.background, scheme.primary, scheme.secondary, scheme.tertiary, phaseSlow, phaseMedium, phasePulse)
            LandscapeStyle.GENERIC_PALETTE ->
                drawGenericPaletteLandscape(scheme.background, scheme.primary, scheme.secondary, scheme.tertiary, phaseSlow, phasePulse)
        }
    }
}

private fun DrawScope.drawStars(count: Int, color: Color, phasePulse: Float, seedOffset: Int = 0) {
    val w = size.width
    val h = size.height
    for (i in 0 until count) {
        val fx = (((i + seedOffset) * 73 + 19) % 997) / 997f
        val fy = (((i + seedOffset) * 137 + 41) % 613) / 613f * 0.62f
        val twinkle = 0.35f + 0.65f * ((sin((phasePulse * 2f * PI + i * 0.9).toDouble()).toFloat() + 1f) * 0.5f)
        val r = (1.1f + (i % 3) * 0.65f).coerceAtMost(w * 0.008f.coerceAtLeast(2.4f))
        drawCircle(
            color = color.copy(alpha = twinkle * 0.85f),
            radius = r,
            center = Offset(fx * w, fy * h),
        )
    }
}

private fun DrawScope.drawMountainLayer(
    baseYFraction: Float,
    peaks: List<Pair<Float, Float>>,
    color: Color,
) {
    val w = size.width
    val h = size.height
    val path = Path().apply {
        moveTo(0f, h)
        lineTo(0f, h * baseYFraction)
        peaks.forEach { (px, py) ->
            lineTo(w * px, h * py)
        }
        lineTo(w, h * baseYFraction)
        lineTo(w, h)
        close()
    }
    drawPath(path, color = color)
}

private fun DrawScope.drawArmacyCyberPeaks(
    bg: Color,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    phaseSlow: Float,
    phaseMedium: Float,
    phasePulse: Float,
) {
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.verticalGradient(listOf(bg, primary.copy(alpha = 0.28f), bg)),
    )
    drawStars(26, tertiary, phasePulse, seedOffset = 3)

    // Glowing cyber sun/moon
    val orbCenter = Offset(w * 0.72f, h * (0.28f + 0.015f * sin(phasePulse * 2f * PI).toFloat()))
    drawCircle(
        brush = Brush.radialGradient(
            listOf(primary.copy(alpha = 0.55f), primary.copy(alpha = 0.12f), Color.Transparent),
            center = orbCenter,
            radius = w.coerceAtLeast(h) * 0.28f,
        ),
        radius = w.coerceAtLeast(h) * 0.28f,
        center = orbCenter,
    )
    drawCircle(color = tertiary.copy(alpha = 0.85f), radius = w.minDimensionSafe(h) * 0.075f, center = orbCenter)

    // Perspective horizon grid
    val horizonY = h * 0.68f
    for (i in 1..6) {
        val y = horizonY + (h - horizonY) * (i / 6f) * (i / 6f)
        drawLine(primary.copy(alpha = 0.22f), Offset(0f, y), Offset(w, y), strokeWidth = 1.2f)
    }

    // Layered mountains
    drawMountainLayer(
        0.70f,
        listOf(0.14f to 0.48f, 0.30f to 0.58f, 0.50f to 0.42f, 0.70f to 0.56f, 0.88f to 0.46f),
        secondary.copy(alpha = 0.35f),
    )
    drawMountainLayer(
        0.78f,
        listOf(0.10f to 0.62f, 0.24f to 0.52f, 0.42f to 0.68f, 0.62f to 0.50f, 0.82f to 0.64f, 0.94f to 0.55f),
        bg.copy(alpha = 0.92f),
    )

    // Floating data particles
    for (i in 0 until 12) {
        val px = ((i * 0.09f + phaseSlow) % 1f) * w
        val py = h * (0.35f + 0.45f * ((i * 37 % 100) / 100f)) - sin(phaseMedium * 2f * PI + i).toFloat() * h * 0.03f
        drawCircle(primary.copy(alpha = 0.55f), radius = 2.2f, center = Offset(px, py))
    }
}

private fun DrawScope.drawBlackEclipse(
    bg: Color,
    primary: Color,
    tertiary: Color,
    phaseSlow: Float,
    phasePulse: Float,
) {
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.verticalGradient(listOf(Color(0xFF040508), bg, Color(0xFF0A0D14))),
    )
    drawStars(34, Color.White, phasePulse, seedOffset = 11)

    // Eclipse corona
    val center = Offset(w * 0.5f, h * 0.36f)
    val coronaR = w.minDimensionSafe(h) * (0.20f + 0.02f * phasePulse)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(primary.copy(alpha = 0.65f), tertiary.copy(alpha = 0.25f), Color.Transparent),
            center = center,
            radius = coronaR * 1.9f,
        ),
        radius = coronaR * 1.9f,
        center = center,
    )
    drawCircle(color = Color(0xFF030406), radius = coronaR * 0.72f, center = center)

    // Drifting nebula wisps
    val drift = (phaseSlow - 0.5f) * w * 0.12f
    drawCircle(
        brush = Brush.radialGradient(
            listOf(primary.copy(alpha = 0.14f), Color.Transparent),
            center = Offset(w * 0.3f + drift, h * 0.58f),
            radius = w * 0.35f,
        ),
        radius = w * 0.35f,
        center = Offset(w * 0.3f + drift, h * 0.58f),
    )

    // Dark obsidian ridge
    drawMountainLayer(
        0.78f,
        listOf(0.18f to 0.60f, 0.36f to 0.70f, 0.54f to 0.56f, 0.76f to 0.67f, 0.92f to 0.60f),
        Color(0xFF07090E),
    )
}

private fun DrawScope.drawOmarchyAurora(
    bg: Color,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    phaseSlow: Float,
    phaseMedium: Float,
    phasePulse: Float,
) {
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.verticalGradient(listOf(bg, Color(0xFF132232), bg)),
    )
    drawStars(22, Color.White, phasePulse, seedOffset = 7)

    // Flowing aurora ribbons
    for (band in 0..2) {
        val baseY = h * (0.20f + band * 0.09f)
        val bandColor = when (band) {
            0 -> tertiary
            1 -> primary
            else -> secondary
        }
        val path = Path().apply {
            moveTo(0f, baseY)
            val steps = 16
            for (s in 0..steps) {
                val t = s / steps.toFloat()
                val wave = sin((t * 2.5f + phaseSlow * 2f + band * 0.6f) * PI).toFloat()
                val wave2 = cos((t * 1.4f - phaseMedium * 2f) * PI).toFloat()
                lineTo(w * t, baseY + (wave * 0.045f + wave2 * 0.025f) * h)
            }
            lineTo(w, baseY + h * 0.16f)
            lineTo(0f, baseY + h * 0.16f)
            close()
        }
        drawPath(
            path,
            brush = Brush.verticalGradient(
                listOf(bandColor.copy(alpha = 0.32f), Color.Transparent),
                startY = baseY - h * 0.05f,
                endY = baseY + h * 0.18f,
            ),
        )
    }

    // Arctic snowy peaks & pine silhouette
    drawMountainLayer(
        0.72f,
        listOf(0.15f to 0.48f, 0.33f to 0.60f, 0.55f to 0.44f, 0.77f to 0.59f, 0.92f to 0.50f),
        secondary.copy(alpha = 0.28f),
    )
    drawMountainLayer(
        0.82f,
        listOf(0.08f to 0.66f, 0.22f to 0.58f, 0.44f to 0.72f, 0.68f to 0.57f, 0.88f to 0.69f),
        bg.copy(alpha = 0.94f),
    )
}

private fun DrawScope.drawBlueberryOcean(
    bg: Color,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    phaseSlow: Float,
    phaseMedium: Float,
    phasePulse: Float,
) {
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.verticalGradient(listOf(bg, primary.copy(alpha = 0.32f), secondary.copy(alpha = 0.22f))),
    )
    drawStars(18, tertiary, phasePulse, seedOffset = 19)

    // Moon & reflection
    val moonCenter = Offset(w * 0.68f, h * 0.26f)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(tertiary.copy(alpha = 0.45f), Color.Transparent),
            center = moonCenter,
            radius = w.minDimensionSafe(h) * 0.24f,
        ),
        radius = w.minDimensionSafe(h) * 0.24f,
        center = moonCenter,
    )
    drawCircle(color = Color(0xFFEAF2FF), radius = w.minDimensionSafe(h) * 0.065f, center = moonCenter)

    // Distant islands
    drawMountainLayer(
        0.60f,
        listOf(0.15f to 0.52f, 0.34f to 0.57f, 0.60f to 0.54f, 0.84f to 0.51f),
        bg.copy(alpha = 0.78f),
    )

    // Animated ocean waves
    for (layer in 0..3) {
        val y0 = h * (0.62f + layer * 0.09f)
        val wavePath = Path().apply {
            moveTo(0f, h)
            lineTo(0f, y0)
            for (s in 0..20) {
                val t = s / 20f
                val amp = h * (0.016f + layer * 0.004f)
                val dy = sin((t * 3f + phaseMedium * 2f + layer * 0.7f) * PI).toFloat() * amp
                lineTo(w * t, y0 + dy)
            }
            lineTo(w, h)
            close()
        }
        val waveColor = if (layer % 2 == 0) primary.copy(alpha = 0.26f + layer * 0.12f) else bg.copy(alpha = 0.85f)
        drawPath(wavePath, color = waveColor)
    }
    // Moon shimmer on water
    val shimmerShift = sin(phaseSlow * 2f * PI).toFloat() * w * 0.015f
    for (i in 0..4) {
        val sy = h * (0.66f + i * 0.06f)
        val sw = w * (0.14f - i * 0.02f)
        drawRoundRect(
            color = tertiary.copy(alpha = 0.32f - i * 0.04f),
            topLeft = Offset(moonCenter.x - sw * 0.5f + shimmerShift, sy),
            size = Size(sw, 3f),
            cornerRadius = CornerRadius(2f, 2f),
        )
    }
}

private fun DrawScope.drawLimeBambooValley(
    bg: Color,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    phaseSlow: Float,
    phaseMedium: Float,
    phasePulse: Float,
) {
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.verticalGradient(listOf(bg, primary.copy(alpha = 0.24f), bg)),
    )

    // Misty hills
    drawMountainLayer(
        0.68f,
        listOf(0.20f to 0.50f, 0.45f to 0.60f, 0.72f to 0.46f, 0.92f to 0.58f),
        secondary.copy(alpha = 0.28f),
    )
    drawMountainLayer(
        0.82f,
        listOf(0.12f to 0.68f, 0.38f to 0.62f, 0.65f to 0.72f, 0.88f to 0.64f),
        bg.copy(alpha = 0.90f),
    )

    // Bamboo stalks
    val sway = sin(phaseSlow * 2f * PI).toFloat() * w * 0.018f
    val stalks = listOf(0.10f, 0.18f, 0.82f, 0.90f)
    stalks.forEachIndexed { idx, xFrac ->
        val x = w * xFrac
        val topX = x + sway * (if (idx % 2 == 0) 1f else -0.7f)
        drawLine(
            color = primary.copy(alpha = 0.42f),
            start = Offset(x, h),
            end = Offset(topX, h * 0.18f),
            strokeWidth = (w * 0.012f).coerceIn(3f, 8f),
        )
    }

    // Floating fireflies
    for (i in 0 until 14) {
        val fx = ((i * 0.13f + phaseSlow * 0.6f) % 1f) * w
        val fy = h * (0.30f + 0.55f * ((i * 29 % 100) / 100f)) + cos(phaseMedium * 2f * PI + i).toFloat() * h * 0.03f
        val glow = 0.35f + 0.65f * ((sin(phasePulse * 2f * PI + i).toFloat() + 1f) * 0.5f)
        drawCircle(tertiary.copy(alpha = glow * 0.75f), radius = 3.2f, center = Offset(fx, fy))
    }
}

private fun DrawScope.drawTokyoNeonSkyline(
    bg: Color,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    phaseSlow: Float,
    phaseMedium: Float,
    phasePulse: Float,
) {
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.verticalGradient(listOf(bg, secondary.copy(alpha = 0.30f), primary.copy(alpha = 0.22f))),
    )
    drawStars(20, tertiary, phasePulse, seedOffset = 23)

    // Neon moon
    val moonCenter = Offset(w * 0.28f, h * 0.28f)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(secondary.copy(alpha = 0.45f), Color.Transparent),
            center = moonCenter,
            radius = w.minDimensionSafe(h) * 0.22f,
        ),
        radius = w.minDimensionSafe(h) * 0.22f,
        center = moonCenter,
    )
    drawCircle(color = primary.copy(alpha = 0.85f), radius = w.minDimensionSafe(h) * 0.06f, center = moonCenter)

    // City skyline silhouettes
    val buildings = listOf(
        0.04f to 0.56f, 0.12f to 0.48f, 0.22f to 0.60f, 0.32f to 0.44f,
        0.44f to 0.54f, 0.56f to 0.40f, 0.68f to 0.58f, 0.78f to 0.47f, 0.88f to 0.55f,
    )
    val bw = w * 0.10f
    buildings.forEachIndexed { idx, (bxFrac, topFrac) ->
        val bx = w * bxFrac
        val by = h * topFrac
        drawRect(
            color = Color(0xFF0E111B),
            topLeft = Offset(bx, by),
            size = Size(bw, h - by),
        )
        // Lit neon windows
        val winColor = if (idx % 2 == 0) primary else tertiary
        for (row in 0..3) {
            val wy = by + (h - by) * (0.14f + row * 0.14f)
            val alpha = 0.35f + 0.45f * ((sin(phaseMedium * 2f * PI + idx + row).toFloat() + 1f) * 0.5f)
            drawRect(
                color = winColor.copy(alpha = alpha),
                topLeft = Offset(bx + bw * 0.25f, wy),
                size = Size(bw * 0.5f, 3f),
            )
        }
    }

    // Drifting neon rain/streaks
    for (i in 0 until 10) {
        val rx = ((i * 0.11f + phaseSlow * 0.4f) % 1f) * w
        val ry = ((i * 0.17f + phaseMedium) % 1f) * h * 0.7f
        drawLine(
            color = tertiary.copy(alpha = 0.32f),
            start = Offset(rx, ry),
            end = Offset(rx - 4f, ry + h * 0.05f),
            strokeWidth = 1.4f,
        )
    }
}

private fun DrawScope.drawGruvboxDesertMesa(
    bg: Color,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    phaseSlow: Float,
    phasePulse: Float,
) {
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.verticalGradient(listOf(bg, secondary.copy(alpha = 0.34f), primary.copy(alpha = 0.24f))),
    )

    // Warm desert sun
    val sunCenter = Offset(w * 0.5f, h * 0.44f)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(tertiary.copy(alpha = 0.65f), primary.copy(alpha = 0.25f), Color.Transparent),
            center = sunCenter,
            radius = w.minDimensionSafe(h) * 0.28f,
        ),
        radius = w.minDimensionSafe(h) * 0.28f,
        center = sunCenter,
    )
    drawCircle(color = tertiary.copy(alpha = 0.90f), radius = w.minDimensionSafe(h) * 0.09f, center = sunCenter)

    // Drifting warm clouds
    val drift = (phaseSlow * w) % (w * 1.2f) - w * 0.1f
    drawRoundRect(
        color = primary.copy(alpha = 0.22f),
        topLeft = Offset(drift, h * 0.22f),
        size = Size(w * 0.22f, h * 0.04f),
        cornerRadius = CornerRadius(12f, 12f),
    )

    // Stepped desert mesas
    drawMountainLayer(
        0.72f,
        listOf(0.08f to 0.56f, 0.22f to 0.56f, 0.28f to 0.66f, 0.66f to 0.66f, 0.72f to 0.52f, 0.88f to 0.52f, 0.95f to 0.68f),
        secondary.copy(alpha = 0.45f),
    )
    drawMountainLayer(
        0.85f,
        listOf(0.18f to 0.72f, 0.42f to 0.76f, 0.68f to 0.70f, 0.90f to 0.77f),
        bg.copy(alpha = 0.95f),
    )

    // Subtle heat shimmer dots
    for (i in 0 until 8) {
        val alpha = 0.25f + 0.4f * ((sin(phasePulse * 2f * PI + i).toFloat() + 1f) * 0.5f)
        drawCircle(
            color = tertiary.copy(alpha = alpha),
            radius = 2f,
            center = Offset(w * ((i * 19 + 11) % 100) / 100f, h * (0.28f + (i % 3) * 0.12f)),
        )
    }
}

private fun DrawScope.drawAyuGoldenDusk(
    bg: Color,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    phaseSlow: Float,
    phaseMedium: Float,
    phasePulse: Float,
) {
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.verticalGradient(listOf(bg, primary.copy(alpha = 0.26f), secondary.copy(alpha = 0.20f))),
    )
    drawStars(16, tertiary, phasePulse, seedOffset = 31)

    // Golden crescent / sun glow
    val orb = Offset(w * 0.75f, h * 0.30f)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(primary.copy(alpha = 0.5f), Color.Transparent),
            center = orb,
            radius = w.minDimensionSafe(h) * 0.25f,
        ),
        radius = w.minDimensionSafe(h) * 0.25f,
        center = orb,
    )
    drawCircle(color = primary.copy(alpha = 0.92f), radius = w.minDimensionSafe(h) * 0.068f, center = orb)

    // Drifting dusk clouds
    val c1x = ((0.15f + phaseSlow) % 1.2f - 0.1f) * w
    val c2x = ((0.65f + phaseMedium * 0.5f) % 1.2f - 0.1f) * w
    drawRoundRect(
        color = tertiary.copy(alpha = 0.22f),
        topLeft = Offset(c1x, h * 0.24f),
        size = Size(w * 0.24f, h * 0.045f),
        cornerRadius = CornerRadius(14f, 14f),
    )
    drawRoundRect(
        color = secondary.copy(alpha = 0.20f),
        topLeft = Offset(c2x, h * 0.38f),
        size = Size(w * 0.18f, h * 0.038f),
        cornerRadius = CornerRadius(14f, 14f),
    )

    // Soft rolling dunes/hills
    drawMountainLayer(
        0.72f,
        listOf(0.16f to 0.56f, 0.40f to 0.62f, 0.65f to 0.52f, 0.88f to 0.60f),
        secondary.copy(alpha = 0.30f),
    )
    drawMountainLayer(
        0.84f,
        listOf(0.14f to 0.70f, 0.45f to 0.65f, 0.76f to 0.73f, 0.94f to 0.67f),
        bg.copy(alpha = 0.94f),
    )
}

private fun DrawScope.drawGenericPaletteLandscape(
    bg: Color,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    phaseSlow: Float,
    phasePulse: Float,
) {
    val w = size.width
    val h = size.height
    drawRect(
        brush = Brush.verticalGradient(listOf(bg, primary.copy(alpha = 0.28f), bg)),
    )
    drawStars(18, tertiary, phasePulse, seedOffset = 5)
    val orb = Offset(w * 0.68f, h * 0.30f)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(primary.copy(alpha = 0.45f), Color.Transparent),
            center = orb,
            radius = w.minDimensionSafe(h) * 0.24f,
        ),
        radius = w.minDimensionSafe(h) * 0.24f,
        center = orb,
    )
    drawCircle(color = tertiary.copy(alpha = 0.85f), radius = w.minDimensionSafe(h) * 0.06f, center = orb)
    drawMountainLayer(
        0.70f,
        listOf(0.18f to 0.52f, 0.42f to 0.62f, 0.68f to 0.48f, 0.90f to 0.58f),
        secondary.copy(alpha = 0.32f),
    )
    drawMountainLayer(
        0.84f,
        listOf(0.12f to 0.68f, 0.36f to 0.60f, 0.64f to 0.72f, 0.88f to 0.63f),
        bg.copy(alpha = 0.93f),
    )
    val drift = ((0.2f + phaseSlow) % 1.2f - 0.1f) * w
    drawRoundRect(
        color = primary.copy(alpha = 0.18f),
        topLeft = Offset(drift, h * 0.22f),
        size = Size(w * 0.20f, h * 0.035f),
        cornerRadius = CornerRadius(12f, 12f),
    )
}

private fun Float.minDimensionSafe(other: Float): Float = if (this < other) this else other
