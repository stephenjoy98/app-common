package io.github.stephenjoy98.common.haptics

// What each Haptic feels like, without any Android in it, so the rules in docs/HAPTICS.md can be tested.

/** The feels Android phones have tuned effects for. [lasts] is about how long one goes on, in ms. */
internal enum class Touch(val lasts: Int) {
    TICK(12), CLICK(20), THUD(100), SPIN(130), QUICK_RISE(150), SLOW_RISE(500), QUICK_FALL(100)
}

/** One beat of a pattern: [touch] at [strength] (0 to 1, 1 is the most a phone gives), [after] ms after the one before ends. */
internal data class Beat(val touch: Touch, val strength: Float = 1f, val after: Int = 0)

/** How long the whole pattern goes on, in ms. */
internal val List<Beat>.lasts: Int get() = sumOf { it.after + it.touch.lasts }

/** Whether it's only feedback to a touch, which a phone with a poor motor is better off without. */
internal val List<Beat>.light: Boolean get() = all { it.touch in setOf(Touch.TICK, Touch.CLICK) } && lasts <= 110

/**
 * The patterns. Strong (user, 2026-12-15: "increase the vibration intensity"; 2026-12-29: "make the vibrations stronger"): an
 * ordinary tap is already the firmest single click a phone has, so what matters more has more beats, not a stronger one. What
 * comes often is still lighter than what matters.
 */
internal val Haptic.beats: List<Beat>
    get() = when (this) {
        Haptic.TAP -> listOf(Beat(Touch.CLICK))
        Haptic.SELECT -> listOf(Beat(Touch.CLICK, 0.7f))
        // Into the click, and out of it: on and off can be told apart without looking.
        Haptic.ON -> listOf(Beat(Touch.TICK), Beat(Touch.CLICK, 1f, 20))
        Haptic.OFF -> listOf(Beat(Touch.CLICK, 0.8f), Beat(Touch.TICK, 0.8f, 70))
        Haptic.LONG_PRESS -> listOf(Beat(Touch.THUD))
        // Up, like a right answer's two notes.
        Haptic.CONFIRM -> listOf(Beat(Touch.CLICK, 0.8f), Beat(Touch.CLICK, 1f, 90))
        Haptic.WARNING -> listOf(Beat(Touch.SLOW_RISE), Beat(Touch.CLICK, 1f, 20))
        Haptic.REJECT -> listOf(Beat(Touch.THUD), Beat(Touch.THUD, 1f, 140))
        Haptic.DONE -> listOf(Beat(Touch.QUICK_RISE), Beat(Touch.CLICK, 0.8f, 40), Beat(Touch.CLICK, 0.9f, 90), Beat(Touch.CLICK, 1f, 90))
        Haptic.READY -> listOf(Beat(Touch.SPIN), Beat(Touch.CLICK, 1f, 120))
        Haptic.REFRESHED -> listOf(Beat(Touch.TICK), Beat(Touch.TICK, 1f, 70), Beat(Touch.QUICK_FALL, 1f, 70))
        Haptic.STEP -> listOf(Beat(Touch.TICK, 0.9f))
        Haptic.EDGE -> listOf(Beat(Touch.THUD, 0.6f))
        Haptic.GRAB -> listOf(Beat(Touch.QUICK_RISE, 0.8f))
        Haptic.DROP -> listOf(Beat(Touch.CLICK), Beat(Touch.TICK, 0.6f, 50))
        // Up with the sheet, and there.
        Haptic.SHEET -> listOf(Beat(Touch.QUICK_RISE, 0.8f), Beat(Touch.TICK, 1f, 10))
        // The pop, then pieces landing further and further apart.
        Haptic.BURST -> listOf(Beat(Touch.THUD)) +
            listOf(40, 60, 45, 80, 70, 110, 100, 150).mapIndexed { i, wait -> Beat(Touch.TICK, 1f - 0.08f * i, wait) }
    }

/** One step of a bar that is [share] full: from firm enough to feel to the strongest. */
internal fun progressBeats(share: Float): List<Beat> = listOf(Beat(Touch.CLICK, 0.5f + 0.5f * share.coerceIn(0f, 1f)))

/** Something is still going on: the same faint tick again and again. */
internal val stillGoing = listOf(Beat(Touch.TICK, 0.9f))

/** [Haptics.toward]'s click for [done] of [of]: from firm enough to feel to the strongest. */
internal fun towardBeats(done: Int, of: Int): List<Beat> {
    val share = if (of > 0) (done.toFloat() / of).coerceIn(0f, 1f) else 1f
    return listOf(Beat(Touch.CLICK, 0.7f + 0.3f * share))
}

/** Keeps quick ticks from running together into a buzz and from cutting short a pattern that means more. */
internal class HapticGate {
    private var last = Long.MIN_VALUE / 2
    private var busyUntil = Long.MIN_VALUE / 2

    /** Whether a pattern that [lasts] this long may start at [now] (both ms). One that comes [often] has to wait its turn. */
    fun lets(now: Long, lasts: Int, often: Boolean): Boolean {
        if (often && (now < busyUntil || now - last < APART)) return false
        last = now
        if (!often) busyUntil = now + lasts
        return true
    }

    companion object {
        /** Ticks closer together than this feel like one long buzz. */
        const val APART = 35
    }
}

/**
 * Which steps of a progress bar are still to be felt. A quick download jumps several at once, and every one of them counts:
 * they're then played one after the other rather than left out.
 */
internal class ProgressSteps(private val steps: Int) {
    private var felt = -1

    /** Whether it's still at the start: connecting, or waiting for its turn. */
    val waiting get() = felt == 0

    /** The next step to play, as a share of the whole, now that the bar is at [progress]; null when none is due. */
    fun next(progress: Float): Float? {
        val at = (progress.coerceIn(0f, 1f) * steps + 0.001f).toInt()
        // The first value only sets the start, so a bar that appears half full doesn't buzz. One that goes back starts over.
        if (felt < 0 || at < felt) { felt = at; return null }
        if (at == felt) return null
        felt++
        return felt.toFloat() / steps
    }
}
