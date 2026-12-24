package io.github.stephenjoy98.common.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.stephenjoy98.common.theme.effectsSpring
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Material 3 Expressive's wavy circular progress indicator, which material3 1.4.0 doesn't offer publicly: the filled
 * part of the ring is a wave that travels slowly, the rest is a plain track, with a gap at each end. The wave flattens
 * near 0% and 100% (as the spec asks), so starting and finishing look calm.
 *
 * [progress] is 0..1; changes glide with the effects spring rather than jumping. Put the percentage or an icon in the
 * middle with a Box. Pair it with app-common's `ProgressHaptics` so it can be felt filling.
 */
@Composable
fun WavyCircularProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    stroke: Dp = 6.dp,
    amplitude: Dp = 2.5.dp,
    wavelength: Dp = 22.dp,
) {
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), effectsSpring(), label = "progress")
    // The wave's travel: one full wavelength every ~1.6 s, driven by frames so it never stops or snaps back.
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last != 0L) phase.floatValue = ((phase.floatValue + (now - last) / 1.6e9f * 2f * PI.toFloat()) % (2f * PI.toFloat()))
            last = now
        }
    }
    Canvas(modifier) {
        val strokePx = stroke.toPx()
        val amp = amplitude.toPx() * min(1f, min(shown, 1f - shown) * 12f).coerceAtLeast(0f)
        val r = min(size.width, size.height) / 2f - strokePx / 2f - amplitude.toPx()
        if (r <= 0f) return@Canvas
        val c = Offset(size.width / 2f, size.height / 2f)
        val waves = max(3, (2f * PI.toFloat() * r / wavelength.toPx()).roundToInt())
        // The gap at each end of the track: the stroke's width plus 4 dp, as an angle.
        val gap = ((strokePx + 4.dp.toPx()) / r) * 180f / PI.toFloat()
        val sweep = 360f * shown

        if (shown < 1f) {
            val start = -90f + sweep + (if (shown > 0f) gap else 0f)
            val end = 270f - (if (shown > 0f) gap else 0f)
            if (end > start) drawArc(
                trackColor, start, end - start, useCenter = false,
                topLeft = Offset(c.x - r, c.y - r), size = Size(2 * r, 2 * r), style = Stroke(strokePx, cap = StrokeCap.Round),
            )
        }
        if (sweep > 0.5f) {
            val path = Path()
            val steps = max(8, (sweep / 1.5f).toInt())
            for (i in 0..steps) {
                val deg = -90f + sweep * i / steps
                val a = deg * PI.toFloat() / 180f
                val rr = r + amp * sin((deg + 90f) * PI.toFloat() / 180f * waves - phase.floatValue)
                val p = Offset(c.x + rr * cos(a), c.y + rr * sin(a))
                if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, color, style = Stroke(strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
