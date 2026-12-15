package io.github.stephenjoy98.common.haptics

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import android.view.View
import androidx.compose.runtime.Composable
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
    /** One soft, low tick. Something switched or ticked off. */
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
        Haptic.OFF to HapticEffect { lowTick { scale = 1f } },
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
        runCatching {
            val v = vibrator ?: getVibrator(scope, context.applicationContext).also { vibrator = it }
            v.vibrate(effects.getValue(h))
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
