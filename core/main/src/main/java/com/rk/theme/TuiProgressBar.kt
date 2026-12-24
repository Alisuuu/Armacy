package com.rk.theme

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun TuiProgressBar(
    progress: Float? = null,
    widthChars: Int = 20,
    color: Color = OmarchyTokens.Cyan,
    showPercent: Boolean = true,
    suffix: String? = null,
    fontSize: TextUnit = 11.sp,
    modifier: Modifier = Modifier,
) {
    val safeWidth = widthChars.coerceAtLeast(4)
    var pulseTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(progress == null, safeWidth) {
        if (progress == null) {
            while (true) {
                delay(200L)
                pulseTick = (pulseTick + 1) % safeWidth
            }
        }
    }

    val bar =
        if (progress != null) {
            val clamped = progress.coerceIn(0f, 1f)
            val filled = (clamped * safeWidth).toInt().coerceIn(0, safeWidth)
            val pct = (clamped * 100f).toInt().coerceIn(0, 100)
            val base = "[${"█".repeat(filled)}${"░".repeat(safeWidth - filled)}]"
            buildString {
                append(base)
                if (showPercent) append(" $pct%")
                if (!suffix.isNullOrBlank()) append(" $suffix")
            }
        } else {
            val block = (safeWidth / 4).coerceIn(2, 5)
            val chars =
                CharArray(safeWidth) { idx ->
                    val dist = (idx - pulseTick + safeWidth) % safeWidth
                    if (dist < block) '█' else '░'
                }
            val base = "[${String(chars)}]"
            if (!suffix.isNullOrBlank()) "$base $suffix" else base
        }

    Text(
        text = bar,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = fontSize,
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = modifier,
    )
}
