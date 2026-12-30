package io.github.stephenjoy98.common.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.stephenjoy98.common.theme.LocalExpressive
import io.github.stephenjoy98.common.theme.effectsSpring
import io.github.stephenjoy98.common.theme.spatialSpring
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * A stack of full-screen pages with Material 3 expressive motion and **predictive back**, as in Android's own settings: while the
 * back gesture is held, the page on top stays solid, shrinks evenly with the finger, rounds its corners and leans away from the side it's
 * swiped from; the page it goes back to waits behind it, darkened. Letting go finishes the move from where the gesture left it,
 * and cancelling springs it back. Going forward slides the new page in on the spatial spring.
 *
 * Only [current] ever takes touches, and not while a back gesture holds it: right after going back, a tap reaches the page shown, though the one just left is still fading.
 *
 * [current] is the page shown (any value with equals, e.g. the top of the app's stack, or null for its tabs);
 * [previous] is what Back goes to when [canGoBack]; [onBack] pops it. [backwards] says the last change of [current]
 * was a step back (Back button, an up arrow), so it animates as one. Key the page's saved state in [content] by
 * the page, as before.
 */
@Composable
fun <T> PredictiveBackPages(
    current: T,
    previous: T,
    canGoBack: Boolean,
    backwards: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable AnimatedContentScope.(T) -> Unit,
) {
    // Going back, the transition only keeps both pages there: how they look is drawn from [held] and [gone], as a seeked spring
    // doesn't follow the finger evenly, and a seeked fade is over long before the finger lets go.
    val seek = remember { SeekableTransitionState(current) }
    // The page on top while going back. It stays set afterwards, so the page can't show again in the frame before it's taken out.
    var top by remember { mutableStateOf<Leaving<T>?>(null) }
    // How far the page on top is pulled, 0 to 1, and how far it has faded once it's let go.
    val held = remember { Animatable(0f) }
    val gone = remember { Animatable(0f) }
    // Whether a back gesture holds the page on top. Then it takes no touches: Android tells the app a moment after the finger is up, and
    // a tap in that moment would still press something on the page that's leaving.
    var pulling by remember { mutableStateOf(false) }
    var edge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    // Which way the next page goes over or under the others: a page further back has a lower one, however often Back is used in a row.
    var level by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    val latestCurrent by rememberUpdatedState(current)
    val latestPrevious by rememberUpdatedState(previous)
    val latestOnBack by rememberUpdatedState(onBack)
    val shrink = spatialSpring<Float>()

    /** Puts [to] behind [from], which is on top and untouched as yet. Anything still moving ends first. */
    suspend fun startBack(from: T, to: T, dim: Boolean) {
        held.snapTo(0f)
        gone.snapTo(0f)
        if (seek.currentState != from || seek.targetState != from) seek.snapTo(from)
        top = Leaving(from, dim)
        level -= 1f
        seek.seekTo(0f, targetState = to)
    }

    // Ordinary navigation, and the rest of a back gesture that was let go.
    LaunchedEffect(current) {
        val shown = seek.targetState
        if (shown == current && seek.currentState == current) return@LaunchedEffect
        val pulled = top?.page == seek.currentState && shown == current && gone.value == 0f
        if (pulled || backwards) {
            if (!pulled) startBack(shown, current, dim = false)
            scope.launch { held.animateTo(1f, shrink) }
            gone.animateTo(1f, effectsSpring())
            seek.snapTo(current)
        } else {
            // A page still fading goes at once: this one is already on its way.
            if (top != null && seek.currentState != shown) seek.snapTo(shown)
            top = null
            level += 1f
            seek.animateTo(current)
        }
    }

    PredictiveBackHandler(enabled = canGoBack) { events ->
        val from = latestCurrent
        val to = latestPrevious
        var started = false
        try {
            // The Back button and very quick swipes have no events: then the change of [current] does it all.
            events.collect { e ->
                if (to == from) return@collect
                edge = e.swipeEdge
                if (!started) { started = true; pulling = true; startBack(from, to, dim = true) }
                held.snapTo(e.progress)
            }
            pulling = false
            latestOnBack()
        } catch (e: CancellationException) {
            pulling = false
            // Cancelled: spring back to the page that stays.
            if (started) scope.launch {
                held.animateTo(0f, shrink)
                if (latestCurrent == from) { seek.snapTo(from); top = null; level += 1f }
            }
            throw e
        }
    }

    val expressive = LocalExpressive.current
    val back = MaterialTheme.colorScheme.background
    val shade = if (back.luminance() < 0.5f) 0.72f else 0.4f
    val transition = rememberTransition(seek, label = "pages")
    transition.AnimatedContent(
        modifier = modifier,
        transitionSpec = {
            if (top?.page == initialState) {
                ContentTransform(EnterTransition.None, ExitTransition.None, targetContentZIndex = level, sizeTransform = null)
            } else {
                val slide = if (expressive) spring<IntOffset>(dampingRatio = 0.8f, stiffness = 380f) else spring(stiffness = 600f)
                ContentTransform(
                    slideInHorizontally(slide) { it / 5 } + fadeIn(effectsSpring()),
                    slideOutHorizontally(slide) { -it / 5 } + fadeOut(effectsSpring()),
                    targetContentZIndex = level, sizeTransform = null,
                )
            }
        },
    ) { page ->
        val leaving = top?.page == page
        Box(
            Modifier.fillMaxSize()
                .drawnFromAside(leaving && page != current)
                .then(if (page != current || pulling) Modifier.takesNoTouches() else Modifier)
                .graphicsLayer {
                    if (!leaving) return@graphicsLayer
                    val by = held.value
                    val lean = if (edge == BackEventCompat.EDGE_RIGHT) -1 else 1
                    scaleX = 1f - 0.1f * by
                    scaleY = scaleX
                    translationX = lean * size.width * (0.03f * by + 0.07f * gone.value)
                    alpha = (1f - gone.value).coerceIn(0f, 1f)
                    shape = RoundedCornerShape(32.dp * (by * 1.5f).coerceIn(0f, 1f))
                    clip = by > 0f
                }
                .drawWithContent {
                    // Solid, also when a page leaves its background to the app.
                    if (leaving) drawRect(back)
                    drawContent()
                    val over = top
                    if (over != null && over.dim && !leaving) {
                        val dark = shade * (held.value * 4f).coerceIn(0f, 1f) * (1f - gone.value).coerceIn(0f, 1f)
                        if (dark > 0f) drawRect(Color.Black, alpha = dark)
                    }
                },
        ) { content(page) }
    }
}

/** The page on top while going back, and whether the one behind is darkened: only under a gesture, as it would flash with a button. */
private class Leaving<T>(val page: T, val dim: Boolean)

/** Uses up every touch before anything inside gets it: for a page under the one shown, or one held by a back gesture. */
private fun Modifier.takesNoTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}

/**
 * When [on], the page is drawn where it is but laid out far off to the side, so touches go to what's under it: for a page that fades on
 * top of the one shown. Using the touches up would lose them, and a tap just after going back would do nothing. Not for the others: a
 * map or camera (a SurfaceView) goes along to the side and is gone at once.
 */
private fun Modifier.drawnFromAside(on: Boolean): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(if (on) placeable.width * AWAY else 0, 0) }
    }
    .drawWithContent { if (on) translate(-size.width * AWAY) { this@drawWithContent.drawContent() } else drawContent() }

private const val AWAY = 10
