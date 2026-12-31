package io.github.stephenjoy98.common.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.haptics.Haptic
import io.github.stephenjoy98.common.haptics.Haptics
import io.github.stephenjoy98.common.haptics.rememberNotches
import io.github.stephenjoy98.common.haptics.tapped
import java.util.Locale

/*
 * Choosing a colour. From MedicRx (its ui/IconScreen.kt; look approved there 2026-12-28). Colours are ARGB ints, always opaque.
 */

private val RAINBOW = (0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }

private fun hex(colour: Int) = String.format(Locale.US, "#%06X", colour and 0xFFFFFF)

/** As many circles as fit beside each other on a narrow phone, each 44 dp to tap. */
private const val PER_ROW = 8

/**
 * [colours] with their names, as circles to choose from, and a last one for any other colour: when it's chosen ([own]), show [ColourMixer] below.
 *
 * @param colour the one chosen now
 */
@Composable
fun ColourChoice(colours: List<Pair<Int, String>>, colour: Int, own: Boolean, onColour: (Int) -> Unit, onOwn: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The null is the one for any other colour.
        for (line in (colours + null).chunked(PER_ROW)) Row {
            for (one in line) {
                val on = if (one == null) own else !own && one.first == colour
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).selectable(on, role = Role.RadioButton, onClick = tapped(Haptic.SELECT) { if (one == null) onOwn() else onColour(one.first) })
                            .semantics { contentDescription = one?.second ?: "Your own colour" }
                            .then(if (on) Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        val fill = if (one == null) Modifier.background(Brush.sweepGradient(RAINBOW), CircleShape) else Modifier.background(Color(one.first), CircleShape)
                        Box(Modifier.size(34.dp).then(fill), contentAlignment = Alignment.Center) {
                            if (on || one == null) MaterialIcon(if (on) R.drawable.ic_check else R.drawable.ic_add, null, Modifier.size(20.dp), Color.White)
                        }
                    }
                }
            }
            if (line.size < PER_ROW) Spacer(Modifier.weight((PER_ROW - line.size).toFloat()))
        }
    }
}

/**
 * Any colour, on a card: a box for how strong and light it is, a bar for the hue, and its code to type. Every change is passed on at once, so what's shown in
 * the colour follows the finger. Starts at [start] and keeps its own place from then on.
 */
@Composable
fun ColourMixer(start: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    val first = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(start, it) } }
    // Kept apart from the colour itself: black and white have no hue to read back.
    var hue by rememberSaveable { mutableFloatStateOf(first[0]) }
    var sat by rememberSaveable { mutableFloatStateOf(first[1]) }
    var light by rememberSaveable { mutableFloatStateOf(first[2]) }
    var text by rememberSaveable { mutableStateOf(hex(start)) }
    val change by rememberUpdatedState(onChange)
    val context = LocalContext.current
    // Something to feel along the bar, and across and down the box: few enough that it stays ticks.
    val hues = rememberNotches(18)
    val across = rememberNotches(10)
    val down = rememberNotches(10)
    fun moved() { val c = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, light)); text = hex(c); change(c) }

    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            fun shade(p: Offset, w: Int, h: Int) { sat = (p.x / w).coerceIn(0f, 1f); light = 1f - (p.y / h).coerceIn(0f, 1f); across.at(sat); down.at(light); moved() }
            Canvas(
                Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(16.dp)).semantics { contentDescription = "Shade" }
                    .pointerInput(Unit) { detectTapGestures { across.reset(); down.reset(); shade(it, size.width, size.height); Haptics.play(context, Haptic.SELECT) } }
                    .pointerInput(Unit) { detectDragGestures(onDragStart = { across.reset(); down.reset() }) { c, _ -> c.consume(); shade(c.position, size.width, size.height) } },
            ) {
                drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue.coerceIn(0f, 360f), 1f, 1f))))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val at = Offset(sat * size.width, (1f - light) * size.height)
                drawCircle(Color.White, 10.dp.toPx(), at, style = Stroke(3.dp.toPx()))
                drawCircle(Color.Black.copy(alpha = 0.4f), 12.dp.toPx(), at, style = Stroke(1.dp.toPx()))
            }
            fun turn(x: Float, w: Int) { hue = (x / w).coerceIn(0f, 1f) * 360f; hues.at(hue / 360f); moved() }
            Canvas(
                Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(16.dp)).semantics { contentDescription = "Hue" }
                    .pointerInput(Unit) { detectTapGestures { hues.reset(); turn(it.x, size.width); Haptics.play(context, Haptic.SELECT) } }
                    .pointerInput(Unit) { detectDragGestures(onDragStart = { hues.reset() }) { c, _ -> c.consume(); turn(c.position.x, size.width) } },
            ) {
                drawRect(Brush.horizontalGradient(RAINBOW))
                val r = 12.dp.toPx()
                drawCircle(Color.White, r, Offset((hue / 360f * size.width).coerceIn(r + 4, size.width - r - 4), size.height / 2), style = Stroke(3.dp.toPx()))
            }
            val ok = text.length == 7 && text[0] == '#' && text.drop(1).all { it.digitToIntOrNull(16) != null }
            AppTextField(text, { typed ->
                text = "#" + typed.uppercase(Locale.US).filter { it in "0123456789ABCDEF" }.take(6)
                if (text.length == 7) {
                    val c = 0xFF000000.toInt() or text.drop(1).toInt(16)
                    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(c, it) }
                    // Greys have no hue: the bar stays where it was.
                    if (hsv[1] > 0f) hue = hsv[0]
                    sat = hsv[1]; light = hsv[2]
                    change(c)
                }
            }, Modifier.fillMaxWidth(), label = "Colour code", problem = if (ok) null else "6 digits, like #1F62C4", icon = R.drawable.ic_palette, container = fieldColor(onCard = true))
        }
    }
}
