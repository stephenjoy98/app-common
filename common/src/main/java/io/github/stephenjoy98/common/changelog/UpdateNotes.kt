package io.github.stephenjoy98.common.changelog

// A new version's notes, for the Updates page and the sheet that offers an update (user, 2026-12-28: "The changelog in the
// update card is hard to scroll through and is not easily identifiable as scrollable. Add a background and a scrollbar to
// it"). Mockup: docs/design/update-notes.png, approved with the box lighter than the card around it.

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.launch

/** One piece of a release's notes as GitHub has them (Markdown). */
internal sealed interface NoteLine {
    val text: String

    data class Heading(override val text: String) : NoteLine
    data class Bullet(override val text: String) : NoteLine
    data class Paragraph(override val text: String) : NoteLine
}

/** Splits [markdown] into headings, bullets and paragraphs. Comments, rules and pictures are left out. */
internal fun noteLines(markdown: String): List<NoteLine> {
    val lines = mutableListOf<NoteLine>()
    var goesOn = false // whether a plain line continues what's before it
    for (raw in markdown.lines()) {
        val line = raw.trim()
        when {
            line.isEmpty() -> goesOn = false
            line.startsWith("<!--") || line.startsWith("![") || line.all { it == '-' } -> goesOn = false
            line.startsWith("#") -> {
                lines += NoteLine.Heading(line.trimStart('#').trim())
                goesOn = false
            }
            line.startsWith("- ") || line.startsWith("* ") -> {
                lines += NoteLine.Bullet(line.drop(2).trim())
                goesOn = true
            }
            goesOn -> {
                val whole = lines.last().text + " " + line
                lines[lines.lastIndex] = if (lines.last() is NoteLine.Bullet) NoteLine.Bullet(whole) else NoteLine.Paragraph(whole)
            }
            else -> {
                lines += NoteLine.Paragraph(line)
                goesOn = true
            }
        }
    }
    return lines
}

private val link = Regex("""\[([^\]]+)]\([^)]*\)""")

/** [text] with its `**bold**` bold, and links and code as plain words. */
internal fun noteText(text: String): AnnotatedString = buildAnnotatedString {
    val parts = text.replace(link, "$1").replace("`", "").split("**")
    parts.forEachIndexed { i, part ->
        // An odd one out has no closing mark, so it isn't bold.
        if (i % 2 == 1 && i < parts.lastIndex) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
    }
}

/**
 * The notes of a new version ([markdown], as in a GitHub release) in a box of their own, a little lighter than the card it's
 * on. Longer notes than [maxHeight] scroll inside it: then a scrollbar is always there and the text fades out at the bottom.
 *
 * Dragging the notes moves only the notes. Compose would first offer the drag to the page, which folds up its large title,
 * or to the sheet, which slides away: so this scrolls by itself instead of with `verticalScroll`'s own gesture.
 */
@Composable
fun UpdateNotes(markdown: String, modifier: Modifier = Modifier, maxHeight: Dp = 240.dp) {
    val scheme = MaterialTheme.colorScheme
    val lines = remember(markdown) { noteLines(markdown) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val decay = rememberSplineBasedDecay<Float>()
    val scrolls = scroll.maxValue in 1 until Int.MAX_VALUE
    val track = scheme.onSurface.copy(alpha = 0.14f)
    val thumb = scheme.onSurface.copy(alpha = 0.75f)
    Surface(
        // Lets the card through, so it's a little lighter than whatever it's on (darker in the light theme).
        color = scheme.onSurface.copy(alpha = 0.07f),
        contentColor = scheme.onSurfaceVariant,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier
                .heightIn(max = maxHeight)
                .semantics {
                    // The gesture below isn't verticalScroll's, so tell TalkBack how to scroll.
                    if (scrolls) scrollBy { _, y -> scope.launch { scroll.scrollBy(y) }; true }
                }
                .draggable(
                    rememberDraggableState { scroll.dispatchRawDelta(-it) }, Orientation.Vertical, enabled = scrolls,
                    startDragImmediately = scroll.isScrollInProgress,
                    onDragStarted = { scroll.stopScroll() },
                    onDragStopped = { velocity ->
                        scroll.scroll {
                            var last = 0f
                            AnimationState(initialValue = 0f, initialVelocity = -velocity).animateDecay(decay) {
                                val step = value - last
                                last = value
                                if (abs(step - scrollBy(step)) > 0.5f) cancelAnimation() // at the end
                            }
                        }
                    },
                )
                .drawWithContent {
                    drawContent()
                    if (!scrolls) return@drawWithContent
                    // The scrollbar: there all the time, so it's plain that there's more.
                    val inset = 12.dp.toPx()
                    val w = 4.dp.toPx()
                    val x = size.width - 8.dp.toPx() - w
                    val room = size.height - 2 * inset
                    val long = (room * size.height / (size.height + scroll.maxValue)).coerceAtLeast(24.dp.toPx())
                    val y = inset + (room - long) * scroll.value / scroll.maxValue
                    drawRoundRect(track, Offset(x, inset), Size(w, room), CornerRadius(w / 2))
                    drawRoundRect(thumb, Offset(x, y), Size(w, long), CornerRadius(w / 2))
                }
                // Text fades out where it goes on above or below; its own layer, so only the text does.
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val deep = 28.dp.toPx()
                    val above = (scroll.value / deep).coerceIn(0f, 1f)
                    val below = if (scrolls) ((scroll.maxValue - scroll.value) / deep).coerceIn(0f, 1f) else 0f
                    drawRect(
                        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1 - above), Color.Black), 0f, deep),
                        size = Size(size.width, deep), blendMode = BlendMode.DstIn,
                    )
                    drawRect(
                        Brush.verticalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1 - below)), size.height - deep, size.height),
                        topLeft = Offset(0f, size.height - deep), size = Size(size.width, deep), blendMode = BlendMode.DstIn,
                    )
                }
                .verticalScroll(scroll, enabled = false)
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 26.dp),
        ) {
            lines.forEachIndexed { i, line ->
                val text = remember(line) { noteText(line.text) }
                when (line) {
                    is NoteLine.Heading -> Text(
                        text, style = MaterialTheme.typography.titleSmall, color = scheme.onSurface,
                        modifier = Modifier.padding(top = if (i == 0) 0.dp else 10.dp, bottom = 2.dp),
                    )
                    is NoteLine.Bullet -> Row(Modifier.padding(vertical = 3.dp)) {
                        Text("•", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 10.dp))
                        Text(text, style = MaterialTheme.typography.bodyMedium)
                    }
                    is NoteLine.Paragraph -> Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))
                }
            }
        }
    }
}
