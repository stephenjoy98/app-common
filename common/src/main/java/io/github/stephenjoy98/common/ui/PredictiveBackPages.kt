package io.github.stephenjoy98.common.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.stephenjoy98.common.theme.LocalExpressive
import io.github.stephenjoy98.common.theme.effectsSpring
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * A stack of full-screen pages with Material 3 expressive motion and **predictive back**: while the back gesture is
 * held, the page on top shrinks, rounds its corners and leans toward the side it's swiped from, with the page it goes
 * back to already showing behind it. Letting go finishes the move from where the gesture left it, and cancelling
 * springs it back. Going forward slides the new page in on the spatial spring.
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
    val seek = remember { SeekableTransitionState(current) }
    // Set while a back gesture runs, and until the page it went back to has settled.
    var gesture by remember { mutableStateOf(false) }
    var edge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    val scope = rememberCoroutineScope()
    val latestCurrent by rememberUpdatedState(current)
    val latestPrevious by rememberUpdatedState(previous)
    val latestOnBack by rememberUpdatedState(onBack)

    // Ordinary navigation (and the rest of a committed back gesture): animate to the page now shown.
    LaunchedEffect(current) {
        if (seek.currentState != current || seek.targetState != current) seek.animateTo(current)
        gesture = false
    }

    PredictiveBackHandler(enabled = canGoBack) { events ->
        val from = latestCurrent
        val to = latestPrevious
        gesture = true
        try {
            events.collect { e ->
                edge = e.swipeEdge
                if (to != from) seek.seekTo(e.progress, targetState = to)
            }
            latestOnBack()
        } catch (e: CancellationException) {
            // Cancelled: spring back to the page that stays.
            scope.launch {
                seek.animateTo(from)
                gesture = false
            }
            throw e
        }
    }

    val expressive = LocalExpressive.current
    val transition = rememberTransition(seek, label = "pages")
    transition.AnimatedContent(
        modifier = modifier,
        transitionSpec = {
            val slide = if (expressive) spring<IntOffset>(dampingRatio = 0.8f, stiffness = 380f) else spring(stiffness = 600f)
            val grow = if (expressive) spring<Float>(dampingRatio = 0.8f, stiffness = 380f) else spring(stiffness = 600f)
            if (gesture || backwards) {
                // Back: the page behind is there already (it grows the last bit into place); the page on top
                // shrinks to 90 % and leans toward the swiped side, over it.
                val lean = if (edge == BackEventCompat.EDGE_RIGHT) -1 else 1
                ContentTransform(
                    targetContentEnter = fadeIn(effectsSpring()) + scaleIn(grow, initialScale = 0.95f),
                    initialContentExit = scaleOut(grow, targetScale = 0.9f) +
                        slideOutHorizontally(slide) { lean * it / 10 } + fadeOut(effectsSpring()),
                    targetContentZIndex = -1f,
                )
            } else {
                (slideInHorizontally(slide) { it / 5 } + fadeIn(effectsSpring()))
                    .togetherWith(slideOutHorizontally(slide) { -it / 5 } + fadeOut(effectsSpring()))
            }
        },
    ) { page ->
        // The leaving page's corners round as it shrinks (Material 3 expressive's predictive back).
        val corner by this.transition.animateDp(label = "corner") { if (it == EnterExitState.PostExit && (gesture || backwards)) 32.dp else 0.dp }
        // Going back, the page that leaves lies on top. It fades quickly but stays until the slower springs have settled, and an invisible
        // page still takes touches: a tap on the page below would press something on the one just left. So a leaving page takes none,
        // and once it can't be seen it isn't placed, which lets them through to the page below. [seen] runs like its fade.
        val leaving = this.transition.targetState == EnterExitState.PostExit
        val seen = this.transition.animateFloat({ effectsSpring() }, label = "seen") { if (it == EnterExitState.Visible) 1f else 0f }
        Box(
            Modifier.fillMaxSize()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) { if (!leaving || seen.value > 0.02f) placeable.place(0, 0) }
                }
                .then(if (leaving) Modifier.takesNoTouches() else Modifier)
                .clip(RoundedCornerShape(corner)),
        ) { content(page) }
    }
}

/** Uses up every touch before anything inside gets it. */
private fun Modifier.takesNoTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}
