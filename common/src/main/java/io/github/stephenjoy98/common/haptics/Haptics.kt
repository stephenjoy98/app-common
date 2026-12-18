package io.github.stephenjoy98.common.haptics

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import top.ltfan.multihaptic.HapticEffect
import top.ltfan.multihaptic.getVibrator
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
}

/**
 * The haptics engine shared by every app: the patterns, written with multihaptic's [HapticEffect] DSL and played by
 * its vibrator. It follows Hapticlabs' comparison of Android's haptics APIs: the phone's own tuned primitives
 * (`VibrationEffect.Composition`, Android 11+) where it has them, else envelopes (Android 16), else waveforms with
 * strength control, else plain on/off buzzes, so every phone gets a version of each pattern.
 *
 * Nothing plays when the person turned it off ([enabled], the Vibration row in each app's Settings) or the phone's
 * touch feedback is off. The setting is kept in app-common's own preferences, so apps needn't store it.
 */
object Haptics {
    private var prefs: SharedPreferences? = null
    private var appContext: Context? = null
    private var vibrator: MultiVibrator? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Whether the app buzzes at all (Settings → Vibration). Compose state: reading it in composition follows it. */
    var enabled by mutableStateOf(true)
        private set
    /** Whether the Vibration row has been switched once, which retires its NEW badge. */
    var tried by mutableStateOf(true)
        private set

    /** Reads the setting. Called on first use; call it from `Application.onCreate` to have it ready earlier. */
    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        appContext = context.applicationContext
        val p = context.applicationContext.getSharedPreferences("app_common_haptics", Context.MODE_PRIVATE)
        prefs = p
        enabled = p.getBoolean("enabled", true)
        tried = p.getBoolean("tried", false)
    }

    /** Switches vibration on or off; this also retires the NEW badge. */
    fun setEnabled(context: Context, on: Boolean) {
        init(context)
        enabled = on
        tried = true
        prefs?.edit()?.putBoolean("enabled", on)?.putBoolean("tried", true)?.apply()
    }

    /** For an app that kept its own setting before: carries it over once, then the app can forget its copy. */
    fun migrate(context: Context, enabled: Boolean, tried: Boolean) {
        init(context)
        if (prefs?.contains("enabled") == true) return
        this.enabled = enabled
        this.tried = tried
        prefs?.edit()?.putBoolean("enabled", enabled)?.putBoolean("tried", tried)?.apply()
    }

    // Firm (user, 2026-12-15: "slightly increase the intensity", then "increase the vibration intensity"): every
    // primitive at or near full strength (1 is the most a phone gives). Taps are a light click rather than a tick, as
    // a tick is faint even at full strength; the kinds still differ by primitive and rhythm.
    private val effects: Map<Haptic, HapticEffect> = mapOf(
        Haptic.TAP to HapticEffect { click { scale = 0.7f } },
        Haptic.SELECT to HapticEffect { tick { scale = 1f } },
        Haptic.ON to HapticEffect { click { scale = 1f } },
        // Two ticks rather than one low tick (user, 2026-12-18: un-marking should be felt): low ticks are too faint, or
        // not played at all, on many phones.
        Haptic.OFF to HapticEffect {
            tick { scale = 1f }
            tick { delay = 70.milliseconds; scale = 0.55f }
        },
        Haptic.LONG_PRESS to HapticEffect { thud { scale = 1f } },
        Haptic.CONFIRM to HapticEffect {
            click { scale = 1f }
            click { delay = 90.milliseconds }
        },
        Haptic.WARNING to HapticEffect { slowRise { scale = 1f } },
        Haptic.REJECT to HapticEffect {
            thud
            thud { delay = 140.milliseconds }
        },
        Haptic.DONE to HapticEffect {
            quickRise { scale = 1f }
            click { delay = 40.milliseconds }
            click { delay = 90.milliseconds }
            click { delay = 90.milliseconds }
        },
        Haptic.READY to HapticEffect {
            spin { scale = 1f }
            click { delay = 120.milliseconds }
        },
        Haptic.REFRESHED to HapticEffect {
            tick { scale = 1f }
            tick { delay = 70.milliseconds }
            quickFall { delay = 70.milliseconds; scale = 0.9f }
        },
    )

    /**
     * Plays [h] for an outcome that happens away from a view, e.g. after a save in a coroutine:
     * `Haptics.play(Haptic.CONFIRM)`. Does nothing before [init] (any `tapped`, `rememberHaptic` or [play] call
     * with a context does that).
     */
    fun play(h: Haptic) {
        appContext?.let { play(it, h) }
    }

    /** Plays [h], unless vibration or the phone's touch feedback is off. Safe to call from anywhere. */
    fun play(context: Context, h: Haptic) {
        init(context)
        if (!enabled) return
        if (Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return
        runCatching { vibrator(context).vibrate(effects.getValue(h)) }
    }

    internal fun vibrator(context: Context): MultiVibrator =
        vibrator ?: getVibrator(scope, context.applicationContext).also { vibrator = it }
}

/**
 * One step of a progress bar filling, at [fraction] (0..1): a tick that grows from faint to firm as it fills.
 * [ProgressHaptics] calls it at each step; call it directly for progress that isn't on screen as Compose state.
 */
fun Haptics.progress(context: Context, fraction: Float) {
    init(context)
    if (!enabled) return
    if (Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return
    val s = (0.35f + 0.65f * fraction.coerceIn(0f, 1f))
    runCatching { vibrator(context).vibrate(HapticEffect { tick { scale = s } }) }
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

/** Plays [h] (see [Haptics.play]). */
fun View.haptic(h: Haptic) = Haptics.play(context, h)

/** A function that plays a [Haptic], for Compose click handlers: `val haptic = rememberHaptic(); haptic(Haptic.ON)`. */
@Composable
fun rememberHaptic(): (Haptic) -> Unit {
    val view = LocalView.current
    // Reading the setting here too means a NEW badge or switch that reads Haptics' state shows the saved value.
    return remember(view) {
        Haptics.init(view.context)
        val play: (Haptic) -> Unit = { h -> view.haptic(h) }
        play
    }
}

/** [onClick] with a [Haptic] first ([Haptic.TAP] unless said): `Button(onClick = tapped { save() })`. */
@Composable
fun tapped(kind: Haptic = Haptic.TAP, onClick: () -> Unit): () -> Unit {
    val haptic = rememberHaptic()
    val current = rememberUpdatedState(onClick)
    return remember(haptic, kind) { { haptic(kind); current.value() } }
}

/** A switch or tick box handler that buzzes [Haptic.ON] or [Haptic.OFF] first: `onCheckedChange = switched { … }`. */
@Composable
fun switched(onChange: (Boolean) -> Unit): (Boolean) -> Unit {
    val haptic = rememberHaptic()
    val current = rememberUpdatedState(onChange)
    return remember(haptic) { { on: Boolean -> haptic(if (on) Haptic.ON else Haptic.OFF); current.value(on) } }
}

/** [switched] for a handler that isn't composable-scoped: `haptic.switch(Prefs::setX)`. */
fun ((Haptic) -> Unit).switch(onChange: (Boolean) -> Unit): (Boolean) -> Unit = { on ->
    this(if (on) Haptic.ON else Haptic.OFF)
    onChange(on)
}
