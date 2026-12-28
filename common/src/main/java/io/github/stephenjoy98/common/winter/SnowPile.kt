package io.github.stephenjoy98.common.winter

// How snow behaves, without any drawing or Android in it, so it can be tested on its own (user, 2026-12-28: "Have the
// snow pile up slowly on top of the cards as the snow falls", "use some kind of procedural generation for the snow
// piles", "If phone is tilted more than 60 degrees in either direction, have the snow fall off"). All lengths are in dp.

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** A bit of snow that came off a card, on its way down. Positions are on the screen. */
internal class Clump(var x: Float, var y: Float, var vx: Float, var vy: Float, var radius: Float) {
    /** How much the air holds it back: small bits float, big ones drop. */
    private val drag = 1.5f + 2.5f / (0.6f + radius)

    /**
     * [dt] seconds of falling towards ([downX], [downY]), wherever that is by now: the air slows it down, so it soon turns and
     * goes the other way when the phone does (user, 2026-12-28: "Sort of like fluid motion").
     */
    fun step(dt: Float, downX: Float, downY: Float) {
        val keep = exp(-drag * dt)
        val fastest = GRAVITY / drag
        vx = downX * fastest + (vx - downX * fastest) * keep
        vy = downY * fastest + (vy - downY * fastest) * keep
        x += vx * dt
        y += vy * dt
        radius *= 1 - 0.25f * dt
    }

    private companion object { const val GRAVITY = 760f }
}

/** What a pile tells about a bit of snow that came off it: its place on the card, its speed and its size. */
internal typealias Fall = (x: Float, y: Float, vx: Float, vy: Float, radius: Float) -> Unit

/**
 * The snow on one card, [width] wide with top corners of [corner]. It's a row of columns [STEP] apart, each as high as
 * the snow that landed there. A flake adds a small soft mound ([land]); snow then slumps from high columns to their
 * neighbours ([step]), which keeps the top smooth whatever lands. Every pile has its own rolling shape it can grow to,
 * from [seed], so no two cards end up alike. [level] (0 to 1) is how grown it is at the start.
 */
internal class SnowPile(val width: Float, corner: Float, seed: Int, level: Float) {
    private val r = min(corner, width / 2)
    val columns = max(3, (width / STEP).toInt() + 1)
    private val gap = width / (columns - 1)
    private val rng = Random(seed)

    /** The highest each column gets. */
    private val most = FloatArray(columns)
    /** How far the underside hangs over the card's edge once there's enough snow. */
    private val droop = FloatArray(columns)
    /** The snow that has landed, and what's drawn: it follows a little behind, so mounds swell instead of popping up. */
    private val landed = FloatArray(columns)
    val shown = FloatArray(columns)
    private val drawn = FloatArray(columns)
    private val spare = FloatArray(columns)
    /** While snow flows off, how fast it goes past each column's left side, and the last one's right; negative to the left. */
    private val flow = FloatArray(columns + 1)
    /** Snow doesn't let go evenly, so it bunches up and tears a little. */
    private val loose = FloatArray(columns + 1)
    /** Seconds since it let go; the snow nearest the low end goes first. */
    private var since = 0f
    /** Snow that came off without having become a clump yet, in square dp: over either end, and from the top. */
    private var over = 0f
    private var shed = 0f

    /** Whether the snow has let go of the card. */
    var sliding = false
        private set

    /** The columns from the first to the last with snow on them, or null when there's none to draw. */
    fun covered(): IntRange? {
        val first = shown.indexOfFirst { it > LEAST }
        return if (first < 0) null else max(0, first - 1)..min(columns - 1, shown.indexOfLast { it > LEAST } + 1)
    }

    init {
        fun phase() = rng.nextFloat() * 2 * PI.toFloat()
        val p = List(5) { phase() }
        val long = 34f + rng.nextFloat() * 16f
        val short = 15f + rng.nextFloat() * 6f
        val high = if (width > 120f) HIGHEST else HIGHEST_SMALL
        for (i in 0 until columns) {
            val x = x(i)
            // rises softly from nothing at both ends
            val end = (min(x, width - x) / max(r * 1.1f, 10f)).coerceIn(0f, 1f)
            val rise = end * end * (3 - 2 * end)
            most[i] = high * rise * (0.70f + 0.20f * sin(x / long + p[0]) + 0.10f * sin(x / short + p[1]))
            droop[i] = 2.2f + 1.2f * (0.5f + 0.5f * sin(x / 12f + p[2])) + 3f * (0.5f + 0.5f * sin(x / 27f + p[3])).pow(5)
            val patchy = 0.85f + 0.15f * sin(x / 22f + p[4])
            landed[i] = most[i] * (level * patchy).coerceIn(0f, 1f)
            shown[i] = landed[i]
            drawn[i] = -1f
        }
        for (i in 0..columns) loose[i] = 1f + 0.12f * sin(i * gap / 19f + p[1]) + 0.07f * sin(i * gap / 7f + p[2])
    }

    fun x(i: Int) = i * gap

    /** The card's own top outline at [x]: flat, curving down into the corners. */
    fun edge(x: Float): Float {
        val into = when {
            x < r -> r - x
            x > width - r -> x - (width - r)
            else -> return 0f
        }
        return r - sqrt(max(r * r - into * into, 0f))
    }

    /** How far the snow hangs below the card's edge at column [i]: hardly at all until there's some snow above it. */
    fun hang(i: Int): Float = droop[i] * min(1f, shown[i] / 4f)

    /** A flake lands at [x]. The higher the snow already is, the less it adds. */
    fun land(x: Float) {
        if (sliding) return
        val wide = 9f + rng.nextFloat() * 5f
        val from = max(1, ((x - 3 * wide) / gap).toInt())
        val to = min(columns - 2, ((x + 3 * wide) / gap).toInt() + 1)
        for (i in from..to) {
            val room = if (most[i] > 0.01f) max(0f, 1f - landed[i] / most[i]) else 0f
            landed[i] += FLAKE * exp(-((x(i) - x) / wide).pow(2)) * room
        }
    }

    /**
     * The snow lets go. From here on it flows along the card's top to whichever side is down at the time, a part of it crumbling
     * away over the card on its way (user, 2026-12-28: "Have some of it slide and some of it fall").
     */
    fun letGo() {
        if (sliding) return
        sliding = true
        flow.fill(0f)
        shown.copyInto(landed)
        since = -0.15f * rng.nextFloat()
        over = 0f
        shed = 0f
    }

    /** The snow stays where it is by now. */
    private fun settle() {
        sliding = false
        for (i in 0 until columns) landed[i] = min(landed[i], most[i])
    }

    /** [dt] seconds of flowing, pulled to the right by [pull] (-1 to 1), or coming to rest when it's no longer [steep]. */
    private fun slide(dt: Float, pull: Float, steep: Boolean, fall: Fall) {
        since += dt
        var fastest = 0f
        val grip = if (steep) 1f else 7f
        for (f in 0..columns) {
            val fromLow = if (pull > 0) width - f * gap else f * gap
            if (since < fromLow / LETS_GO) continue
            flow[f] += ((if (steep) SLIDE * pull * loose[f] else 0f) - grip * flow[f]) * dt
            fastest = max(fastest, abs(flow[f]))
        }
        if (!steep && fastest < 12f) return settle()

        // In steps so small that no snow passes a whole column in one of them.
        val times = (fastest * dt / gap / 0.8f).toInt() + 1
        val part = dt / times
        var lost = 0f
        repeat(times) {
            landed.copyInto(spare)
            for (f in 0..columns) {
                val v = flow[f]
                val from = if (v > 0) f - 1 else f
                if (from !in 0 until columns) continue
                val much = spare[from] * abs(v) * part / gap
                landed[from] -= much
                val to = if (v > 0) f else f - 1
                if (to in 0 until columns) landed[to] += much else lost += much * gap
            }
        }
        over += lost

        val side = if (flow.sum() > 0) 1 else -1
        while (over > 0f) {
            val radius = size()
            over -= area(radius)
            val x = if (side > 0) width - rng.nextFloat() * NOSE else rng.nextFloat() * NOSE
            val v = flow[if (side > 0) columns else 0]
            fall(x, edge(x) - rng.nextFloat() * 3f, v * (0.3f + 0.4f * rng.nextFloat()), 50f + 130f * rng.nextFloat(), radius)
        }
        // What crumbles away, from wherever there's snow that moves.
        val all = landed.sum()
        if (steep) shed += all * gap * (1 - exp(-CRUMBLES * dt * min(1f, fastest / 60f)))
        while (shed > 0f && all > 0f) {
            val radius = size()
            shed -= area(radius)
            var pick = rng.nextFloat() * all
            var i = 0
            while (i < columns - 1 && pick > landed[i]) pick -= landed[i++]
            val y = edge(x(i)) - landed[i] * rng.nextFloat()
            // Spread over a few columns, so it doesn't leave a notch.
            val take = area(radius) / gap
            for (k in max(0, i - 4)..min(columns - 1, i + 4)) landed[k] -= min(landed[k], take / 9f)
            fall(x(i), y, flow[i] * 0.7f + 50f * (rng.nextFloat() - 0.5f), 20f + 90f * rng.nextFloat(), radius)
        }
        val follow = 1 - exp(-dt / 0.05f)
        for (i in 0 until columns) {
            val end = sqrt((min(x(i), width - x(i)) / NOSE).coerceIn(0f, 1f))
            shown[i] += (min(landed[i], HIGHEST * 1.2f) * end - shown[i]) * follow
        }
        if (steep && landed.max() < LEAST) {
            landed.fill(0f)
            shown.fill(0f)
            sliding = false
        }
    }

    /** Mostly small bits and now and then a lump. */
    private fun size() = 0.8f + 2.6f * rng.nextFloat().pow(2)
    private fun area(radius: Float) = PI.toFloat() * radius * radius

    /**
     * [dt] seconds pass, the phone pulling the snow to the right by [pull] (-1 to 1, negative to the left) and [steep] when
     * snow that has let go keeps going. What comes off is given to [fall]. True when it looks different enough from the last
     * time this said so to be worth drawing again.
     */
    fun step(dt: Float, pull: Float = 0f, steep: Boolean = false, fall: Fall = { _, _, _, _, _ -> }): Boolean {
        if (sliding) {
            slide(dt, pull, steep, fall)
            shown.copyInto(drawn)
            return true
        }
        // Slumping: each column evens out with its neighbours.
        val k = min(0.25f, SLUMP * dt)
        landed.copyInto(spare)
        for (i in 1 until columns - 1) landed[i] = min(most[i], spare[i] + k * (spare[i - 1] + spare[i + 1] - 2 * spare[i]))
        val follow = 1 - exp(-dt / 0.35f)
        var change = 0f
        for (i in 0 until columns) {
            shown[i] += (landed[i] - shown[i]) * follow
            change = max(change, abs(shown[i] - drawn[i]))
        }
        if (change < 0.1f) return false
        shown.copyInto(drawn)
        return true
    }

    companion object {
        const val STEP = 2f
        /** The highest a pile gets on a card, and on something small such as a chip or a round button. */
        const val HIGHEST = 10f
        const val HIGHEST_SMALL = 7f
        private const val FLAKE = 1f
        private const val SLUMP = 0.6f
        /** Thinner snow than this isn't drawn: it would only be a coloured line along the card's edge. */
        private const val LEAST = 0.2f
        /** How quickly sliding snow gets faster, in dp a second, every second. */
        private const val SLIDE = 420f
        /** How quickly the letting go goes up from the low end, in dp a second. */
        private const val LETS_GO = 1200f
        /** How much of the sliding snow crumbles away each second. */
        private const val CRUMBLES = 0.65f
        /** The last bit of the card, where sliding snow bends over and breaks off. */
        private const val NOSE = 12f
    }
}

/**
 * Which way is down on the screen, from what the phone's motion sensor says: ([x], [y]) is a direction of length 1, right
 * and down on the screen, (0, 1) when the phone is held upright. It follows the phone softly. A phone lying flat has no
 * down on its screen, so there the snow falls as if it were upright.
 */
internal class Down {
    var x = 0f; private set
    var y = 1f; private set
    private var aimX = 0f
    private var aimY = 1f
    /** Whether the screen stands up enough for its tilt to mean something. */
    private var standing = false
    /** Tilted so far that snow doesn't stay on the cards: past 60°, until it's back under 50°. */
    var tipped = false; private set

    /** The tilt to the side in degrees: 0 upright, 90 on its right-hand edge, -90 on its left. */
    val tilt: Float get() = (atan2(x, y) * 180 / PI).toFloat()

    /** What the accelerometer reads ([ax], [ay], in m/s²), with the screen turned by [rotation] quarter turns. */
    fun sensed(ax: Float, ay: Float, rotation: Int) {
        val (sx, sy) = when (rotation) {
            1 -> ay to ax
            2 -> ax to -ay
            3 -> -ay to -ax
            else -> -ax to ay
        }
        val pull = hypot(sx, sy)
        standing = pull > 4f
        val sure = ((pull - 1.5f) / 2.5f).coerceIn(0f, 1f)
        aimX = if (pull > 0f) sure * sx / pull else 0f
        aimY = (1 - sure) + if (pull > 0f) sure * sy / pull else 0f
    }

    /** Follows the phone for [dt] seconds. True at the moment it tips over. */
    fun step(dt: Float): Boolean {
        val follow = 1 - exp(-dt / 0.18f)
        if (hypot(aimX, aimY) > 0.05f) {
            // Round the shorter way, so that turning the phone upside down turns the snow with it.
            val now = atan2(x, y)
            var turn = atan2(aimX, aimY) - now
            if (turn > PI) turn -= 2 * PI.toFloat() else if (turn < -PI) turn += 2 * PI.toFloat()
            x = sin(now + turn * follow)
            y = cos(now + turn * follow)
        }
        val was = tipped
        tipped = if (was) abs(tilt) > 50f else standing && abs(tilt) > 60f
        return tipped && !was
    }
}
