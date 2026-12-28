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

/** A bit of snow that slid off a card, on its way down. Positions are on the screen. */
internal class Clump(var x: Float, var y: Float, var vx: Float, var vy: Float, var radius: Float)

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
    /** While snow slides off: how high it was when it let go, how far it has come (negative to the left) and how fast. */
    private var slab: FloatArray? = null
    private var toRight = true
    private var wait = 0f
    private var gone = 0f
    private var speed = 0f
    /** Snow over the low end that hasn't dropped as a clump yet, in square dp. */
    private var over = 0f

    val sliding: Boolean get() = slab != null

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
     * All of it lets go and slides along the card's top in one piece (user, 2026-12-28: "Have the snow slide off the top"),
     * off the right end or, not [toRight], off the left. Each card's snow lets go at its own moment.
     */
    fun slideOff(toRight: Boolean) {
        if (sliding) return
        this.toRight = toRight
        slab = shown.copyOf()
        landed.fill(0f)
        wait = rng.nextFloat() * 0.2f
        gone = 0f
        speed = 0f
        over = 0f
    }

    /** How high the sliding snow is at [x] on the card. It gets thinner just before the low end, where it breaks off. */
    private fun slabAt(snow: FloatArray, x: Float): Float {
        val from = (if (toRight) x - gone else x + gone) / gap
        if (from < 0f || from > columns - 1f) return 0f
        val i = min(from.toInt(), columns - 2)
        val high = snow[i] + (snow[i + 1] - snow[i]) * (from - i)
        return high * sqrt(((if (toRight) width - x else x) / NOSE).coerceIn(0f, 1f))
    }

    /** [dt] seconds of sliding: ever faster, and what comes over the low end drops as clumps. */
    private fun slide(snow: FloatArray, dt: Float, fall: (x: Float, y: Float, radius: Float, speed: Float) -> Unit) {
        wait -= dt
        if (wait > 0f) return
        speed += SLIDE * dt
        gone += speed * dt
        for (i in 0 until columns) shown[i] = slabAt(snow, x(i))
        val end = if (toRight) width - NOSE / 2 else NOSE / 2
        val high = slabAt(snow, end)
        over += high * speed * dt
        while (over > 0f && high > LEAST) {
            val radius = (1.2f + 3.2f * rng.nextFloat()) * min(1f, 0.4f + high / 7f)
            over -= PI.toFloat() * radius * radius
            fall(end + (rng.nextFloat() - 0.5f) * NOSE, edge(end) - high * rng.nextFloat(), radius, if (toRight) speed else -speed)
        }
        if (gone > width) {
            shown.fill(0f)
            slab = null
        }
    }

    /**
     * [dt] seconds pass. Snow that comes over the end while it slides off becomes clumps, given to [fall] with their place
     * on the card and their speed to the right. True when it looks different enough from the last time this said so to be
     * worth drawing again.
     */
    fun step(dt: Float, fall: (x: Float, y: Float, radius: Float, speed: Float) -> Unit = { _, _, _, _ -> }): Boolean {
        val snow = slab
        if (snow != null) {
            slide(snow, dt, fall)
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
        /** How quickly sliding snow gets faster, in dp a second, every second: over a phone's width in about 1.4 s. */
        private const val SLIDE = 420f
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
        val follow = 1 - exp(-dt / 0.25f)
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
