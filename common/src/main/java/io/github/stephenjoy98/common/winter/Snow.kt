package io.github.stephenjoy98.common.winter

// The winter theme (approved from a mockup, 2026-12-20, after a video the user sent): snow falls slowly over the
// pages and a little settles on the top of each card, chip and button. On by itself from December to February, with
// a Winter switch in Settings → Look and feel. In every app since 2026-12-23 (user): AppTheme provides it and lookTiles
// has the switch; an app only has to put Snowfall over its pages. Since 2026-12-28 (user) the snow follows the phone's
// tilt, piles up from the flakes that land, and slides off past 60°: SnowPile.kt has how it behaves, this file draws it.

import android.content.Context
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.settings.SettingRow
import io.github.stephenjoy98.common.settings.SettingsGroupScope
import io.github.stephenjoy98.common.theme.effectsSpring
import java.time.LocalDate
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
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
 * Snow on the top edge of a card, chip or button whose top corners are [corner]. It piles up slowly from the flakes of
 * [Snowfall] that land there, each card in its own shape ([seed], random unless given), and slides off when the phone is
 * tilted more than 60° to a side. A card that appears later starts with as much snow as has fallen so far. Put it before
 * the card's own clip (outside the shape), after its padding: `Modifier.padding(16.dp).snowCap(24.dp).clip(shape)`. [top]
 * is how far below the modifier's top the card is drawn: a chip or a small button is drawn in the middle of its 48 dp
 * touch area, so its snow would float above it (a 32 dp chip: `top = 8.dp`). The first card of a page that scrolls needs
 * [snowRoom] above it. Nothing is drawn unless [LocalSnow] is on.
 */
fun Modifier.snowCap(corner: Dp, seed: Int? = null, top: Dp = 0.dp): Modifier = composed {
    if (!LocalSnow.current) return@composed Modifier
    val dark = isDark(MaterialTheme.colorScheme.background)
    val s = seed ?: remember { Random.nextInt() }
    val edge = remember(corner, s) { SnowyEdge(corner.value, s) }
    val density = LocalDensity.current.density
    DisposableEffect(edge) {
        SnowSky.edges += edge
        onDispose { SnowSky.edges -= edge }
    }
    Modifier
        .onGloballyPositioned {
            val at = it.positionOnScreen()
            edge.placed(at.x / density, at.y / density + top.value, it.size.width / density, it.size.height / density - 2 * top.value)
        }
        .drawWithContent {
            drawContent()
            edge.version
            edge.pile?.let { pile -> translate(top = top.toPx()) { drawPile(pile, dark) } }
        }
}

/** The snow on one card and where that card is on the screen, for the flakes to land on. */
internal class SnowyEdge(private val corner: Float, private val seed: Int) {
    var pile: SnowPile? = null
        private set
    var x = 0f; private set
    var y = 0f; private set
    /** Goes up when the pile looks different; read while drawing, so only the drawing runs again. */
    var version by mutableIntStateOf(0)
    private var height = 0f

    /** The card's place and size on the screen, in dp. */
    fun placed(x: Float, y: Float, width: Float, height: Float) {
        this.x = x
        this.y = y
        if (width <= 0f || height <= 0f) return
        if (pile?.width != width || this.height != height) {
            this.height = height
            pile = SnowPile(width, min(corner, height / 2), seed, SnowSky.depth)
            version++
        }
    }
}

/** Draws [pile] with its card's top edge at y = 0. */
private fun DrawScope.drawPile(pile: SnowPile, dark: Boolean) {
    val snow = pile.covered() ?: return
    // Every other column is plenty for a curve, except round the card's corners.
    val round = 24f
    val at = snow.filter { it % 2 == 0 || it == snow.first || it == snow.last || pile.x(it) < round || pile.x(it) > pile.width - round }
    fun point(i: Int, y: Float) = Offset(pile.x(i).dp.toPx(), (pile.edge(pile.x(i)) + y).dp.toPx())
    val top = at.map { point(it, -pile.shown[it]) }
    // The snow from its top down to [y] below the card's edge.
    fun body(y: (Int) -> Float) = Path().apply {
        smoothly(top, start = true)
        smoothly(at.asReversed().map { point(it, y(it)) }, start = false)
        close()
    }
    val whole = body { pile.hang(it) }
    // The white ends a little above the blue underside, and closer to it where there's little snow.
    val white = body { val deep = pile.shown[it] + pile.hang(it); pile.hang(it) - min(2.2f, deep * 0.45f) }
    // a soft shadow on the card, the blue underside, the white body, and on light pages a thin blue-grey line on top so
    // white snow reads on a light page
    translate(top = 2.dp.toPx()) { drawPath(whole, Color.Black.copy(alpha = if (dark) 0.25f else 0.10f)) }
    drawPath(whole, if (dark) Color(0xFF9FBBDD) else Color(0xFFC9DCF2))
    drawPath(white, Color(0xFFFAFCFF))
    val line = Path().apply { smoothly(top, start = true) }
    if (!dark) drawPath(line, Color(0xFFB4C6DC), style = Stroke(width = 1.dp.toPx()))
}

/** A curve through [points] without corners: each point bends the line between the middles on either side of it. */
private fun Path.smoothly(points: List<Offset>, start: Boolean) {
    if (start) moveTo(points[0].x, points[0].y) else lineTo(points[0].x, points[0].y)
    for (i in 1 until points.size - 1) {
        val p = points[i]
        val next = points[i + 1]
        quadraticTo(p.x, p.y, (p.x + next.x) / 2, (p.y + next.y) / 2)
    }
    lineTo(points.last().x, points.last().y)
}

/** Room above the first card of a page that scrolls: the page cuts off whatever is above its top, the card's snow too. */
@Composable
fun Modifier.snowRoom(): Modifier = if (LocalSnow.current) padding(top = 12.dp) else this

/** True where the space above the cards is already seen to, so a `SettingsGroup` without a title doesn't add its own. */
internal val LocalSnowRoomMade = compositionLocalOf { false }

// ---- Falling snow ----

private class Flake(val u: Float, val v: Float, val depth: Float, val phase: Float, val freq: Float) {
    /** Heavier flakes fall faster and straighter; the small ones drift down slowly and sway more. In dp a second. */
    val speed = 12.0 + depth.toDouble().pow(1.5) * 72.0
}

/**
 * The snow that's falling, one for the whole app: which way it falls, how much has fallen, where the flakes are and
 * which cards they land on. The flakes are placed by how far the snow has fallen alone, so two pages drawing it at once
 * show the same snow, and it carries on where it was when a page comes back. In dp, on the screen; main thread only.
 */
internal object SnowSky {
    private val flakes = Random(2026).let { r -> List(90) { Flake(r.nextFloat(), r.nextFloat(), r.nextFloat(), r.nextFloat() * 6.28f, 0.4f + r.nextFloat() * 0.5f) } }
    val down = Down()
    val edges = mutableSetOf<SnowyEdge>()
    val clumps = mutableListOf<Clump>()

    /** How much has settled so far, from 0 to 1: what a card starts with. A little lies there when the app opens. */
    var depth = 0.25f
        private set
    private var last = 0L
    private var seconds = 0.0
    // How long the snow has fallen, sideways and down: seconds times the direction it fell in.
    private var fellX = 0.0
    private var fellY = 0.0
    private var sincePiles = 0f

    /** With Android's animations off nothing moves: the snow just lies there, nearly fully grown. */
    fun still() {
        depth = 0.8f
    }

    fun count(width: Float, height: Float) = min(flakes.size, (width * height / 5000f).toInt().coerceAtLeast(12))

    private fun x(f: Flake, width: Float, fell: Double): Float =
        ((f.u * (width + 24.0) + f.speed * fell).mod(width + 24.0) - 12.0).toFloat() + sway(f) * down.y

    private fun y(f: Flake, height: Float, fell: Double): Float =
        ((f.v * (height + 24.0) + f.speed * fell).mod(height + 24.0) - 12.0).toFloat() - sway(f) * down.x

    private fun sway(f: Flake) = sin(seconds * f.freq + f.phase).toFloat() * (13f - f.depth * 8f)

    /** Calls [draw] with each flake's place, radius and how solid it is, in an area [width] by [height]. */
    fun forEachFlake(width: Float, height: Float, draw: (x: Float, y: Float, radius: Float, alpha: Float) -> Unit) {
        for (i in 0 until count(width, height)) {
            val f = flakes[i]
            draw(x(f, width, fellX), y(f, height, fellY), 0.6f + f.depth * 1.25f, 0.45f + f.depth * 0.5f)
        }
    }

    /** The frame at [nanos], for snow over an area [width] by [height] whose corner is at ([left], [top]). */
    fun advance(nanos: Long, width: Float, height: Float, left: Float, top: Float) {
        if (nanos <= last) return // two layers of snow in the same frame
        // After a break (the app was away, the map moved) it carries on where it was.
        val dt = min((nanos - last) / 1e9f, 0.05f)
        last = nanos
        val justTipped = down.step(dt)
        seconds += dt
        val beforeY = fellY
        fellX += down.x * dt
        fellY += down.y * dt

        if (justTipped) {
            depth = 0f
            for (e in edges) e.pile?.slideOff(toRight = down.x > 0)
        }
        if (!down.tipped) {
            depth += (1 - depth) * dt / SETTLE_SECONDS
            for (i in 0 until count(width, height)) {
                val f = flakes[i]
                val y1 = y(f, height, beforeY) + top
                val y2 = y(f, height, fellY) + top
                if (y2 <= y1) continue
                val x = x(f, width, fellX) + left
                for (e in edges) {
                    val pile = e.pile ?: continue
                    if (e.y > y1 && e.y <= y2 && x >= e.x && x <= e.x + pile.width) pile.land(x - e.x)
                }
            }
        }
        sincePiles += dt
        // Growing is slow, so half the frames will do; sliding needs them all.
        if (sincePiles >= 1 / 30f || edges.any { it.pile?.sliding == true }) {
            for (e in edges) {
                val changed = e.pile?.step(sincePiles) { x, y, radius, speed ->
                    if (clumps.size < 600) clumps += Clump(
                        e.x + x, e.y + y, speed * (0.6f + 0.4f * Random.nextFloat()), Random.nextFloat() * 70f - 35f, radius,
                    )
                }
                if (changed == true) e.version++
            }
            sincePiles = 0f
        }
        for (c in clumps) {
            c.vx += down.x * GRAVITY * dt
            c.vy += down.y * GRAVITY * dt
            c.x += c.vx * dt
            c.y += c.vy * dt
            c.radius *= 1 - 0.35f * dt
        }
        clumps.removeAll { it.x < left - 40 || it.x > left + width + 40 || it.y < top - 40 || it.y > top + height + 40 }
    }

    private const val GRAVITY = 620f
    /** About how long a card takes to get two thirds of its snow: what the flakes landing on it add up to. */
    private const val SETTLE_SECONDS = 45f
}

/** Tells [SnowSky] how the phone is held, only while the app is in front. The accelerometer needs no permission. */
@Composable
private fun FollowTilt() {
    val context = LocalContext.current
    val view = LocalView.current
    LifecycleResumeEffect(view) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) =
                SnowSky.down.sensed(event.values[0], event.values[1], view.display?.rotation ?: 0)
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onPauseOrDispose { manager?.unregisterListener(listener) }
    }
}

/**
 * Snow falling slowly, swaying a little, over the whole of [modifier]'s area, towards whichever side of the phone is
 * down. It takes no touches. What crosses the top of a card with [snowCap] adds to the snow there. With [falling]
 * false it fades away (the map hides it while it moves) and comes back where it was. With Android's animations off, it
 * stays still. Nothing is drawn unless [LocalSnow] is on.
 */
@Composable
fun Snowfall(modifier: Modifier = Modifier, falling: Boolean = true) {
    if (!LocalSnow.current) return
    val context = LocalContext.current
    val still = remember {
        (Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f)
            .also { if (it) SnowSky.still() }
    }
    val fade by animateFloatAsState(if (falling) 1f else 0f, effectsSpring(), label = "snow")
    var now by remember { mutableLongStateOf(0L) }
    val density = LocalDensity.current.density
    var area by remember { mutableStateOf(Rect.Zero) }
    if (!still) {
        FollowTilt()
        if (fade > 0f) LaunchedEffect(density) {
            while (true) withFrameNanos {
                if (!area.isEmpty) SnowSky.advance(it, area.width / density, area.height / density, area.left / density, area.top / density)
                now = it
            }
        }
    }
    val dark = isDark(MaterialTheme.colorScheme.background)
    Canvas(modifier.fillMaxSize().onGloballyPositioned { area = Rect(it.positionOnScreen(), it.size.toSize()) }) {
        now // draws again every frame
        if (fade <= 0f) return@Canvas
        val dp = density
        SnowSky.forEachFlake(size.width / dp, size.height / dp) { x, y, radius, solid ->
            val alpha = solid * fade
            val at = Offset(x * dp, y * dp)
            if (!dark) drawCircle(Color(0xFF9DB0CA).copy(alpha = alpha * 0.55f), (radius + 0.6f) * dp, at)
            drawCircle(Color.White.copy(alpha = alpha), radius * dp, at)
        }
        for (c in SnowSky.clumps) {
            val at = Offset(c.x * dp - area.left, c.y * dp - area.top)
            if (!dark) drawCircle(Color(0xFF9DB0CA).copy(alpha = 0.6f * fade), (c.radius + 0.6f) * dp, at)
            drawCircle(Color(0xFFEEF4FC).copy(alpha = fade), c.radius * dp, at)
        }
    }
}
