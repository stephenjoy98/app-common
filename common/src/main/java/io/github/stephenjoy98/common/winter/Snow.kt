package io.github.stephenjoy98.common.winter

// The winter theme (approved from a mockup, 2026-12-20, after a video the user sent): snow falls slowly over the
// pages and a little settles on the top of each card, chip and button. On by itself from December to February, with
// a Winter switch in Settings → Look and feel. In every app since 2026-12-23 (user): AppTheme provides it and lookTiles
// has the switch; an app only has to put Snowfall over its pages.

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.settings.SettingRow
import io.github.stephenjoy98.common.settings.SettingsGroupScope
import io.github.stephenjoy98.common.theme.effectsSpring
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The Winter setting, kept in app-common's own preferences. Until the person switches it,
 * it follows the season: on from December to February.
 */
object Snow {
    private var prefs: SharedPreferences? = null

    /** What the person chose with the Winter switch; null until they switch it, so the season decides. */
    var chosen by mutableStateOf<Boolean?>(null)
        private set
    /** Whether the Winter row has been switched once, which retires its NEW badge. */
    var tried by mutableStateOf(true)
        private set

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("app_common_snow", Context.MODE_PRIVATE)
        prefs = p
        chosen = if (p.contains("on")) p.getBoolean("on", false) else null
        tried = p.getBoolean("tried", false)
    }

    /** December, January and February. */
    fun inSeason(date: LocalDate = LocalDate.now()): Boolean = date.monthValue == 12 || date.monthValue <= 2

    /** Whether it snows now. Compose state: reading it in composition follows it. */
    val on: Boolean get() = chosen ?: inSeason()

    fun set(context: Context, on: Boolean) {
        init(context)
        chosen = on
        tried = true
        prefs?.edit()?.putBoolean("on", on)?.putBoolean("tried", true)?.apply()
    }
}

/** True where it snows: [snowCap] and [Snowfall] draw nothing without it. Provided by [ProvideSnow]. */
val LocalSnow = compositionLocalOf { false }

/** Lets it snow in [content] when the Winter setting is on. `AppTheme` does this for every app. */
@Composable
fun ProvideSnow(content: @Composable () -> Unit) {
    Snow.init(LocalContext.current)
    CompositionLocalProvider(LocalSnow provides Snow.on, content = content)
}

/** The Winter switch for Settings → Look, highlighted with a NEW badge until it's been switched once. */
fun SettingsGroupScope.winterTile() {
    tile(highlight = !Snow.tried) { WinterRow() }
}

/** The Winter row alone, for a page built with `TiledCard`. */
@Composable
fun WinterRow() {
    val context = LocalContext.current
    Snow.init(context)
    SettingRow(
        R.drawable.ic_ac_unit, "Winter", "Snow falls and settles on the cards, Dec to Feb",
        checked = Snow.on, new = !Snow.tried, onChecked = { Snow.set(context, it) },
    )
}

private fun isDark(background: Color) = background.luminance() < 0.4f

// ---- Snow on top of a card ----

/**
 * A drift of snow along the top edge of a card, chip or button whose top corners are [corner]: soft mounds on top, a
 * smooth bumpy underside hanging a little over the edge with blue shade along it, and now and then a pile split in
 * two or three. Each card gets its own shape ([seed], random unless given). Put it before the card's own clip
 * (outside the shape), after its padding: `Modifier.padding(16.dp).snowCap(24.dp).clip(shape)`. [top] is how far below
 * the modifier's top the card is drawn: a chip or a small button is drawn in the middle of its 48 dp touch area, so
 * its snow would float above it (a 32 dp chip: `top = 8.dp`). Nothing is drawn unless [LocalSnow] is on.
 */
fun Modifier.snowCap(corner: Dp, seed: Int? = null, top: Dp = 0.dp): Modifier = composed {
    if (!LocalSnow.current) return@composed Modifier
    val dark = isDark(MaterialTheme.colorScheme.background)
    val s = seed ?: remember { Random.nextInt() }
    Modifier.drawWithCache {
        val y = top.toPx()
        val drift = Drift.of(size.width, min(corner.toPx(), (size.height - 2 * y) / 2f), density, s)
        onDrawWithContent {
            drawContent()
            translate(top = y) { drift.draw(this, dark) }
        }
    }
}

private class Drift(val fill: Path, val top: Path) {
    fun draw(scope: DrawScope, dark: Boolean) = with(scope) {
        // a soft shadow on the card, the blue underside, then the white body lifted so the blue shows along the
        // bottom, and on light pages a thin blue-grey line on top so white snow reads on a light page
        translate(top = 2.dp.toPx()) { drawPath(fill, Color.Black.copy(alpha = if (dark) 0.25f else 0.10f)) }
        drawPath(fill, if (dark) Color(0xFF9FBBDD) else Color(0xFFC9DCF2))
        clipPath(fill) { translate(top = -3.dp.toPx()) { drawPath(fill, Color(0xFFFAFCFF)) } }
        if (!dark) drawPath(top, Color(0xFFB4C6DC), style = Stroke(width = 1.dp.toPx()))
    }

    companion object {
        fun of(w: Float, r: Float, dp: Float, seed: Int): Drift {
            val rng = Random(seed)
            fun rnd(a: Float, b: Float) = a + rng.nextFloat() * (b - a)
            val hmax = (if (w > 120 * dp) 15f else 10f) * dp
            // the card's own top outline: flat, curving down into the corners
            fun edge(x: Float): Float {
                val dx = when {
                    x < r -> r - x
                    x > w - r -> x - (w - r)
                    else -> return 0f
                }
                return r - sqrt(max(r * r - dx * dx, 0f))
            }
            // one pile, or on a wide card sometimes two or three with gaps between
            val a0 = r * 0.12f
            val b0 = w - r * 0.12f
            val segments = if (w > 200 * dp && rng.nextFloat() < 0.4f) {
                val gap = rnd(10f, 24f) * dp
                val cuts = if (rng.nextBoolean()) listOf(rnd(0.25f, 0.75f)) else listOf(rnd(0.25f, 0.4f), rnd(0.6f, 0.75f))
                val points = listOf(a0) + cuts.map { a0 + it * (b0 - a0) } + b0
                points.zipWithNext().mapIndexed { i, (s, e) ->
                    (s + if (i > 0) gap / 2 else 0f) to (e - if (i < points.size - 2) gap / 2 else 0f)
                }
            } else listOf(a0 to b0)
            val fill = Path()
            val top = Path()
            for ((a, b) in segments) {
                val span = b - a
                val mounds = List((span / (18 * dp)).toInt() + 2) { Triple(rnd(a, b), rnd(9f, 22f) * dp, rnd(0.35f, 0.9f)) }
                val lobes = List(max(1, (span / (55 * dp)).toInt())) {
                    Triple(rnd(a + 0.1f * span, b - 0.1f * span), rnd(4f, 8f) * dp, rnd(2.5f, 6f) * dp)
                }
                val l1 = rnd(9f, 14f) * dp; val p1 = rnd(0f, 6.28f)
                val l2 = rnd(4f, 7f) * dp; val p2 = rnd(0f, 6.28f)
                val n = max(8, (span / (1.5f * dp)).toInt())
                val tops = ArrayList<Offset>(n + 1)
                val bottoms = ArrayList<Offset>(n + 1)
                for (i in 0..n) {
                    val x = a + span * i / n
                    val wave = sin(PI * i / n).toFloat().coerceAtLeast(0f)
                    var h = 0.15f
                    for ((mx, mw, mh) in mounds) h += mh * exp(-((x - mx) / mw).pow(2))
                    h = min(h, 1.3f) / 1.3f
                    var hang = 2.5f * dp + 1.5f * dp * (0.5f + 0.5f * sin(x / l1 + p1)) + 0.6f * dp * (0.5f + 0.5f * sin(x / l2 + p2))
                    for ((lx, lw, lh) in lobes) hang += lh * exp(-((x - lx) / lw).pow(2))
                    val e = edge(x)
                    tops += Offset(x, e - (1.5f * dp + hmax * h) * wave.pow(0.6f))
                    bottoms += Offset(x, e + hang * wave.pow(0.3f))
                }
                top.moveTo(tops[0].x, tops[0].y)
                for (pt in tops.drop(1)) top.lineTo(pt.x, pt.y)
                fill.moveTo(tops[0].x, tops[0].y)
                for (pt in tops.drop(1)) fill.lineTo(pt.x, pt.y)
                for (pt in bottoms.asReversed()) fill.lineTo(pt.x, pt.y)
                fill.close()
            }
            return Drift(fill, top)
        }
    }
}

// ---- Falling snow ----

private class Flake(val u: Float, val v: Float, val depth: Float, val phase: Float, val freq: Float)

// The same flakes everywhere, placed by the clock alone: two pages drawing snow at once (a page sliding over
// another) show the same snow, and it carries on where it was when a page comes back.
private val flakes = Random(2026).let { r -> List(90) { Flake(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat() * 6.28f, 0.4f + r.nextFloat() * 0.5f) } }

/**
 * Snow falling slowly, swaying a little, over the whole of [modifier]'s area. It takes no touches. With [falling]
 * false it fades away (the map hides it while it moves) and comes back where the clock says. With Android's
 * animations off, it stays still. Nothing is drawn unless [LocalSnow] is on.
 */
@Composable
fun Snowfall(modifier: Modifier = Modifier, falling: Boolean = true) {
    if (!LocalSnow.current) return
    val context = LocalContext.current
    val still = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val fade by animateFloatAsState(if (falling) 1f else 0f, effectsSpring(), label = "snow")
    var now by remember { mutableLongStateOf(System.nanoTime()) }
    if (!still && fade > 0f) {
        LaunchedEffect(Unit) { while (true) withFrameNanos { now = it } }
    }
    val dark = isDark(MaterialTheme.colorScheme.background)
    Canvas(modifier.fillMaxSize()) {
        if (fade <= 0f) return@Canvas
        val t = now / 1e9 // seconds, as a Double: a Float would lose the fractions after a few hours
        val dp = density
        val wDp = size.width / dp
        val hDp = size.height / dp
        val travel = hDp + 20.0
        val count = min(flakes.size, (wDp * hDp / 5000f).toInt().coerceAtLeast(12))
        for (i in 0 until count) {
            val f = flakes[i]
            // heavier flakes fall faster and straighter; the small ones drift down slowly and sway more
            val speed = 12.0 + f.depth.toDouble().pow(1.5) * 72.0
            val y = ((f.v * travel + speed * t) % travel - 10.0).toFloat() * dp
            val x = (f.u * wDp + sin(t * f.freq + f.phase).toFloat() * (13f - f.depth * 8f)) * dp
            val radius = (0.8f + f.depth * 1.8f) * dp
            val alpha = (0.45f + f.depth * 0.5f) * fade
            if (!dark) drawCircle(Color(0xFF9DB0CA).copy(alpha = alpha * 0.55f), radius + 0.7f * dp, Offset(x, y))
            drawCircle(Color.White.copy(alpha = alpha), radius, Offset(x, y))
        }
    }
}
