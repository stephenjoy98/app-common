package io.github.stephenjoy98.common.haptics

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.Log
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.ltfan.multihaptic.HapticEffect
import top.ltfan.multihaptic.getVibrator
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import top.ltfan.multihaptic.vibrator.Vibrator as MultiVibrator

/**
 * The kinds of action every app buzzes for. Each has a pattern of its own, so what happened can be felt without
 * looking. Pick by what the action means, not by which widget it is:
 */
enum class Haptic {
    /** A light tick. A button, a row, a link, a tile: anything that opens or does something ordinary. */
    TAP,
    /** A faint tick. One choice among several: a tab, a chip, a segmented button, a radio option, a slider step. */
    SELECT,
    /** One crisp click. Something switched or ticked on. */
    ON,
    /** Two ticks, the second softer: a step down. Something switched or ticked off (un-marked, unchecked). */
    OFF,
    /** A single firm thud. A long press: a menu, a drag, a shortcut. */
    LONG_PRESS,
    /** Two clicks, the second stronger. Something that took a moment went through: saved, backed up, imported. */
    CONFIRM,
    /** A slow swell. Asking first before something that can't be undone (the dialog appears). */
    WARNING,
    /** Two heavy thuds. Something failed, or was deleted, reset or undone in bulk. */
    REJECT,
    /** A rise and three quick clicks. A milestone: a set finished, a goal reached. */
    DONE,
    /**
     * A spin and a firm click. Something that downloaded by itself is ready, and its prompt appears: an app update
     * ready to install.
     */
    READY,
    /**
     * Two light ticks and a falling swell. New data arrived in the background and the page now shows it, e.g.
     * newer content pulled from a server.
     */
    REFRESHED,
    /**
     * A soft tick, much fainter than the rest as it comes often: a notch passed while dragging a slider, a dial or along a
     * graph. [slid] and [HapticNotches] play it.
     */
    STEP,
    /** A dull knock. A drag came to the end of where it can go. [slid] and [HapticNotches] play it. */
    EDGE,
    /** A quick lift. Something was picked up to be dragged: a marker, a row, a handle. */
    GRAB,
    /** A settling click. What was dragged was let go and stays there. */
    DROP,
    /** A pop and a patter that dies away, for as long as confetti flies: play it at the moment it bursts. */
    BURST,
}

/**
 * The haptics engine shared by every app: the patterns, written with multihaptic's [HapticEffect] DSL and played by
 * its vibrator from the phone's own tuned primitives (`VibrationEffect.Composition`, Android 11+). A phone that doesn't know
 * one of a pattern's primitives plays its own predefined clicks in the same rhythm, never made-up waveforms, and one that can
 * only buzz leaves the light ones out. The patterns are in Beats.kt; docs/HAPTICS.md says how to choose one.
 *
 * Nothing plays when the phone's touch feedback is off. There's no switch of the apps' own (user, 2026-12-23: removed), so
 * someone who had turned vibration off in an app feels it again, unless the phone's is off.
 */
object Haptics {
    private var appContext: Context? = null
    private var vibrator: MultiVibrator? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Lets [play] work without a context. Called on first use; call it from `Application.onCreate` to have it earlier. */
    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private val gate = HapticGate()

    /**
     * Plays [h] for an outcome that happens away from a view, e.g. after a save in a coroutine:
     * `Haptics.play(Haptic.CONFIRM)`. Does nothing before [init] (any `tapped`, `rememberHaptic` or [play] call
     * with a context does that).
     */
    fun play(h: Haptic) {
        appContext?.let { play(it, h) }
    }

    /** Plays [h], unless the phone's touch feedback is off. Safe to call from anywhere. */
    fun play(context: Context, h: Haptic) = play(context, h.beats, h.name, often = h == Haptic.STEP)

    /**
     * Plays [beats]. [often] is for ticks that come in quick succession: they're left out when they'd run together into a
     * buzz, or cut short something that means more. [name] is what the log says (`setprop log.tag.Haptics VERBOSE`).
     */
    internal fun play(context: Context, beats: List<Beat>, name: String, often: Boolean = false) {
        init(context)
        if (Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return
        if (!gate.lets(SystemClock.uptimeMillis(), beats.lasts, often)) return
        if (Log.isLoggable(TAG, Log.VERBOSE)) Log.v(TAG, name)
        runCatching {
            val phone = phone(context)
            fallback?.cancel()
            when {
                Build.VERSION.SDK_INT < 29 || knows(phone, beats) -> vibrator(context).vibrate(beats.effect())
                // Better nothing than a buzz: a motor that can only be on or off, without a click of its own.
                beats.light && onlyBuzzes(phone) -> Unit
                else -> fallback = scope.launch {
                    for (beat in beats) {
                        delay(beat.after.toLong())
                        phone.vibrate(VibrationEffect.createPredefined(beat.standIn()))
                    }
                }
            }
        }
    }

    private const val TAG = "Haptics"
    private var phone: Vibrator? = null
    private var fallback: Job? = null

    @Suppress("DEPRECATION") // VibratorManager is Android 12 and later; this still gives the phone's main motor
    private fun phone(context: Context): Vibrator =
        phone ?: (context.applicationContext.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator).also { phone = it }

    /** Whether the maker tuned all of [beats] for this phone. Where not, multihaptic would make them up out of buzzes. */
    @SuppressLint("WrongConstant") // they are Android's constants, only looked up through Touch.id
    private fun knows(phone: Vibrator, beats: List<Beat>): Boolean =
        Build.VERSION.SDK_INT >= 30 && phone.areAllPrimitivesSupported(*beats.map { it.touch.id }.distinct().toIntArray())

    private fun onlyBuzzes(phone: Vibrator): Boolean = !phone.hasAmplitudeControl() && Build.VERSION.SDK_INT >= 30 &&
        phone.areAllEffectsSupported(VibrationEffect.EFFECT_CLICK, VibrationEffect.EFFECT_TICK) == Vibrator.VIBRATION_EFFECT_SUPPORT_NO

    internal fun vibrator(context: Context): MultiVibrator =
        vibrator ?: getVibrator(scope, context.applicationContext).also { vibrator = it }
}

/**
 * One step of a progress bar filling, at [fraction] (0..1): a tick that grows from faint to firm as it fills.
 * [ProgressHaptics] calls it at each step; call it directly for progress that isn't on screen as Compose state.
 */
fun Haptics.progress(context: Context, fraction: Float) {
    play(context, listOf(Beat(Touch.TICK, 0.35f + 0.65f * fraction.coerceIn(0f, 1f))), "progress", often = true)
}

/**
 * One more of a set is done, [done] of [of]: found, ticked off, answered. Each click is firmer than the one before and the last
 * one is [Haptic.DONE], so the end can be felt coming. Play it in place of [Haptic.ON] where there's a set to finish.
 */
fun Haptics.toward(context: Context, done: Int, of: Int) {
    if (of > 1 && done >= of) play(context, Haptic.DONE) else play(context, towardBeats(done, of), "toward $done of $of")
}

/**
 * Ticks as a progress bar fills (a download, an import): once each time [progress] passes another 1/[steps] of the
 * way, faint at the start and firm near the end ([Haptics.progress]). Null (nothing in progress) or a value that goes
 * back starts over. Put it next to the bar, or wherever the progress is known while the app is open.
 */
@Composable
fun ProgressHaptics(progress: Float?, steps: Int = 10) {
    val context = LocalView.current.context
    val last = remember { intArrayOf(-1) }
    LaunchedEffect(progress) {
        if (progress == null) { last[0] = -1; return@LaunchedEffect }
        val step = (progress.coerceIn(0f, 1f) * steps).toInt()
        if (step < last[0]) last[0] = -1
        // The first value only sets the start, so a bar that appears half full doesn't buzz.
        if (last[0] >= 0 && step > last[0] && step in 1 until steps) Haptics.progress(context, step.toFloat() / steps)
        last[0] = step
    }
}

/**
 * Ticks steadily while an indeterminate progress indicator (a spinner, a bar with no amount) is on screen, so you
 * can feel that something is still going on: a faint tick every [intervalMs]. Put it next to the indicator, inside
 * the same `if`; it stops when it leaves the composition.
 */
@Composable
fun IndeterminateHaptics(intervalMs: Long = 800) {
    val context = LocalView.current.context
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(intervalMs)
            Haptics.progress(context, 0f)
        }
    }
}

/** The id of this feel among Android's own (`VibrationEffect.Composition`). */
private val Touch.id: Int
    @RequiresApi(30) get() = when (this) {
        Touch.TICK -> VibrationEffect.Composition.PRIMITIVE_TICK
        Touch.CLICK -> VibrationEffect.Composition.PRIMITIVE_CLICK
        Touch.THUD -> 2 // PRIMITIVE_THUD, SPIN: Android 12. On 11 the phone says it doesn't know them.
        Touch.SPIN -> 3
        Touch.QUICK_RISE -> VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
        Touch.SLOW_RISE -> VibrationEffect.Composition.PRIMITIVE_SLOW_RISE
        Touch.QUICK_FALL -> VibrationEffect.Composition.PRIMITIVE_QUICK_FALL
    }

/** The nearest of the clicks every Android phone has, tuned by its maker, for one it doesn't know. */
@RequiresApi(29)
private fun Beat.standIn(): Int = when {
    touch == Touch.THUD || touch == Touch.SLOW_RISE -> VibrationEffect.EFFECT_HEAVY_CLICK
    touch == Touch.CLICK && strength >= 0.6f || touch == Touch.SPIN -> VibrationEffect.EFFECT_CLICK
    else -> VibrationEffect.EFFECT_TICK
}

private fun List<Beat>.effect(): HapticEffect {
    val beats = this
    return HapticEffect {
        for (b in beats) {
            val wait = b.after.milliseconds
            when (b.touch) {
                Touch.TICK -> tick { scale = b.strength; delay = wait }
                Touch.CLICK -> click { scale = b.strength; delay = wait }
                Touch.THUD -> thud { scale = b.strength; delay = wait }
                Touch.SPIN -> spin { scale = b.strength; delay = wait }
                Touch.QUICK_RISE -> quickRise { scale = b.strength; delay = wait }
                Touch.SLOW_RISE -> slowRise { scale = b.strength; delay = wait }
                Touch.QUICK_FALL -> quickFall { scale = b.strength; delay = wait }
            }
        }
    }
}

/** Plays [h] (see [Haptics.play]). */
fun View.haptic(h: Haptic) = Haptics.play(context, h)

/** A function that plays a [Haptic], for Compose click handlers: `val haptic = rememberHaptic(); haptic(Haptic.ON)`. */
@Composable
fun rememberHaptic(): (Haptic) -> Unit {
    val view = LocalView.current
    return remember(view) {
        Haptics.init(view.context)
        val play: (Haptic) -> Unit = { h -> view.haptic(h) }
        play
    }
}

/**
 * [handler] as it was in the latest composition, for a click that comes later. Not rememberUpdatedState: that keeps the old
 * one when the new one is equal, and two references to one local function (`tapped(onClick = ::save)`) are, although each
 * has its own values. MedicRx's Save button kept saving the form as it was when it opened.
 */
@Composable
internal fun <T> rememberLatest(handler: T): State<T> = remember { mutableStateOf(handler, neverEqualPolicy()) }.apply { value = handler }

/** [onClick] with a [Haptic] first ([Haptic.TAP] unless said): `Button(onClick = tapped { save() })`. */
@Composable
fun tapped(kind: Haptic = Haptic.TAP, onClick: () -> Unit): () -> Unit {
    val haptic = rememberHaptic()
    val current = rememberLatest(onClick)
    return remember(haptic, kind) { { haptic(kind); current.value() } }
}

/** A switch or tick box handler that buzzes [Haptic.ON] or [Haptic.OFF] first: `onCheckedChange = switched { … }`. */
@Composable
fun switched(onChange: (Boolean) -> Unit): (Boolean) -> Unit {
    val haptic = rememberHaptic()
    val current = rememberLatest(onChange)
    return remember(haptic) { { on: Boolean -> haptic(if (on) Haptic.ON else Haptic.OFF); current.value(on) } }
}

/**
 * Notches along a drag: a soft tick each time it comes to another one, a knock at either end. A [round] one, like a dial that
 * can be turned on and on, has no ends. See [slid].
 */
class HapticNotches internal constructor(private val count: Int, private val round: Boolean = false, private val play: (Haptic) -> Unit) {
    private var last = -1

    /** The finger is at [fraction] (0 to 1) of the way. Nothing plays for the first place it's at. */
    fun at(fraction: Float) {
        val at = (fraction.coerceIn(0f, 1f) * count).roundToInt()
        val now = if (round) at % count else at
        if (last >= 0 && now != last) play(if (!round && (now == 0 || now == count)) Haptic.EDGE else Haptic.STEP)
        last = now
    }

    /** The finger went down or came up: the next place is a first one again. */
    fun reset() { last = -1 }
}

/** [HapticNotches] for a drag that isn't a slider: a dial, a colour bar, a finger along a graph with [count] parts. */
@Composable
fun rememberNotches(count: Int = 20, round: Boolean = false): HapticNotches {
    val haptic = rememberHaptic()
    return remember(count, round, haptic) { HapticNotches(count.coerceAtLeast(1), round, haptic) }
}

/**
 * A slider's handler with notches to feel (see [HapticNotches]): `onValueChange = slid(value, 0f..1f) { x = it }`. Give a slider
 * with `steps` the [notches] it has, steps + 1; otherwise 20, or one for each value if there are fewer.
 */
@Composable
fun slid(value: Float, range: ClosedFloatingPointRange<Float>, notches: Int = 20, onChange: (Float) -> Unit): (Float) -> Unit {
    val felt = rememberNotches(notches)
    val current = rememberLatest(onChange)
    val now = rememberLatest(value)
    return remember(felt, range) {
        {
            felt.reset()
            felt.at(range.share(now.value))
            felt.at(range.share(it))
            current.value(it)
        }
    }
}

/** [slid] for a slider with two handles. */
@Composable
fun slidRange(
    value: ClosedFloatingPointRange<Float>, range: ClosedFloatingPointRange<Float>, notches: Int = 20,
    onChange: (ClosedFloatingPointRange<Float>) -> Unit,
): (ClosedFloatingPointRange<Float>) -> Unit {
    val felt = rememberNotches(notches)
    val current = rememberLatest(onChange)
    val now = rememberLatest(value)
    return remember(felt, range) {
        {
            val was = now.value
            felt.reset()
            // Only one handle moves at a time.
            val first = it.start != was.start
            felt.at(range.share(if (first) was.start else was.endInclusive))
            felt.at(range.share(if (first) it.start else it.endInclusive))
            current.value(it)
        }
    }
}

private fun ClosedFloatingPointRange<Float>.share(v: Float) =
    if (endInclusive > start) (v - start) / (endInclusive - start) else 0f

/** [switched] for a handler that isn't composable-scoped: `haptic.switch(Prefs::setX)`. */
fun ((Haptic) -> Unit).switch(onChange: (Boolean) -> Unit): (Boolean) -> Unit = { on ->
    this(if (on) Haptic.ON else Haptic.OFF)
    onChange(on)
}
