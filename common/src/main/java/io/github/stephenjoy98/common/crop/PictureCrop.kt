package io.github.stephenjoy98.common.crop

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.stephenjoy98.common.ui.AppSheet
import io.github.stephenjoy98.common.ui.ConnectedButtonGroup
import io.github.stephenjoy98.common.haptics.Haptic
import io.github.stephenjoy98.common.haptics.Haptics
import io.github.stephenjoy98.common.haptics.tapped
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * Fitting a picture in a frame: picture in, cropped picture out. From MedicRx (its crop/ package, 0.4.5; approved there 2026-12-29). Reading and saving
 * files is the app's own.
 */

/** The frame a picture is fitted in: [width] to [height], in any unit. */
sealed class CropShape(val width: Float, val height: Float) {
    data object Square : CropShape(1f, 1f)

    /** Shown as a circle. The result is the square around it, corners included, as Android's contacts and round avatars want it. */
    data object Circle : CropShape(1f, 1f)

    /** Such as `Rectangle(4f, 3f)`, or `Rectangle(3f, 4f)` for a tall one. */
    data class Rectangle(val wide: Float, val high: Float) : CropShape(wide, high) {
        init { require(wide > 0 && high > 0) { "A frame has to have a size" } }
    }

    /** The result's size in pixels when its longer side is [longSide]. */
    fun pixels(longSide: Int): Pair<Int, Int> = max(width, height).let { (longSide * width / it).roundToInt().coerceAtLeast(1) to (longSide * height / it).roundToInt().coerceAtLeast(1) }
}

/** What [PictureCropSheet] says. */
data class CropWords(
    val title: String = "Use this picture?",
    val hint: String = "Pinch and drag to fit it in the frame",
    val cancel: String = "Another one",
    val use: String = "Use it",
)

/** The line through the middle of a centred picture: the same green in both themes, as it's on a picture. */
private val CENTRED = Color(0xFF2FBF4F)

/** The other lines: a grey between white and black, so they show on either. */
private val LINE = Color(0xFF8E8E8E)

/** This close to the middle a picture is pulled there. */
private val NEAR = 13.dp

/**
 * Shows [picture] in a frame of [shape] to pinch and drag. "Use it" gives [onUse] the part in the frame, its longer side at most [longSide] pixels and never enlarged, and buzzes when
 * [onUse] is through; [onUse] runs on a background thread, so it can save the picture right there. Then comes [onDone].
 * An [onUse] that can fail says so with [worked], asked right after it: false plays [Haptic.REJECT] instead, and [onDone] tells the person why.
 *
 * Thin lines at each third and dashed ones through the middle help to line it up; they aren't in the result. Close to the middle the picture is pulled there,
 * and that line turns green ([Centring]).
 *
 * @param shapes frames to choose from in the sheet, each with its name; empty for no choice. [shape] is the one chosen now
 * @param onShape another one was chosen: keep it, and give it back as [shape]. The picture is fitted anew in it
 * @param source where the picture is from, shown under it
 * @param mayShrink whether the picture can be made smaller than the frame, until all of it is in view, with [background] beside it
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PictureCropSheet(
    picture: Bitmap,
    onDismiss: () -> Unit,
    onUse: (Bitmap) -> Unit,
    onDone: () -> Unit,
    shape: CropShape = CropShape.Square,
    longSide: Int = 800,
    words: CropWords = CropWords(),
    source: String? = null,
    mayShrink: Boolean = true,
    background: Color = Color.White,
    worked: () -> Boolean = { true },
    shapes: List<Pair<String, CropShape>> = emptyList(),
    onShape: (CropShape) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val image = remember(picture) { picture.asImageBitmap() }
    val w = picture.width.toFloat()
    val h = picture.height.toFloat()
    // 1 fills the frame.
    val least = if (mayShrink) Centring.whole(w, h, shape.width, shape.height) else 1f
    var zoom by remember(picture, shape) { mutableFloatStateOf(1f) }
    // In parts of the frame's sides, so it stays right whatever size the frame has.
    var offset by remember(picture, shape) { mutableStateOf(Offset.Zero) }
    // Where the finger has it, which isn't the same while the picture is pulled to the middle.
    var held by remember(picture, shape) { mutableStateOf(Offset.Zero) }
    var busy by remember { mutableStateOf(false) }

    /** How much the picture is enlarged in a frame that is [frameW] x [frameH] now. */
    fun scale(frameW: Float, frameH: Float) = Centring.fill(w, h, frameW, frameH) * zoom

    /** The finger moved the picture to [to]; close to the middle it's pulled there: a tick when it's centred one way, a firmer click once it's centred both ways. */
    fun move(to: Offset, near: Offset) {
        val k = scale(shape.width, shape.height)
        held = Offset(Centring.held(to.x, w * k / shape.width), Centring.held(to.y, h * k / shape.height))
        val next = Offset(Centring.shown(held.x, near.x), Centring.shown(held.y, near.y))
        if ((next.x == 0f && offset.x != 0f) || (next.y == 0f && offset.y != 0f)) Haptics.play(context, if (next == Offset.Zero) Haptic.DROP else Haptic.SELECT)
        offset = next
    }

    // Dragging the picture down mustn't drag the sheet away.
    AppSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), sheetGesturesEnabled = false) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text(words.title, style = MaterialTheme.typography.titleLarge)
            Text(words.hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // Not while the picture is being cut out: that's done in the frame it was in. Little room at the sides, so five names fit on a narrow phone.
            if (shapes.isNotEmpty()) ConnectedButtonGroup(
                shapes.map { it.first }, shapes.indexOfFirst { it.second == shape }, { if (!busy) onShape(shapes[it].second) },
                Modifier.fillMaxWidth().padding(top = 12.dp), height = 40.dp, showCheck = false, sidePadding = 4.dp,
            )
            // A tall frame is as high as a square one would be, and narrower.
            Canvas(
                Modifier.align(Alignment.CenterHorizontally).padding(vertical = 16.dp).widthIn(max = 330.dp * minOf(1f, shape.width / shape.height)).fillMaxWidth()
                    .aspectRatio(shape.width / shape.height).clip(RoundedCornerShape(28.dp))
                    .pointerInput(picture, shape) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false); held = offset } }
                    .pointerInput(picture, shape, mayShrink) {
                        detectTransformGestures { _, pan, by, _ ->
                            zoom = (zoom * by).coerceIn(least, 6f)
                            move(held + Offset(pan.x / size.width, pan.y / size.height), Offset(NEAR.toPx() / size.width, NEAR.toPx() / size.height))
                        }
                    },
            ) {
                drawRect(background)
                val k = scale(size.width, size.height)
                drawImage(
                    image, dstSize = IntSize((w * k).roundToInt(), (h * k).roundToInt()),
                    dstOffset = IntOffset(corner(size.width, w * k, offset.x).roundToInt(), corner(size.height, h * k, offset.y).roundToInt()),
                )
                if (shape == CropShape.Circle) {
                    val circle = Path().apply { addOval(Rect(Offset.Zero, size)) }
                    clipPath(circle) { lines(offset) }
                    clipPath(circle, ClipOp.Difference) { drawRect(Color.Black.copy(alpha = .55f)) }
                    drawCircle(Color.White, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
                } else lines(offset)
            }
            if (source != null) Text(
                "From $source", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 14.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = tapped(onClick = onDismiss), modifier = Modifier.weight(1f)) { Text(words.cancel) }
                Button(enabled = !busy, modifier = Modifier.weight(1f), onClick = tapped {
                    busy = true
                    val (outW, outH) = shape.pixels(Centring.longSide(longSide, shape.width, shape.height, scale(shape.width, shape.height)))
                    val k = scale(outW.toFloat(), outH.toFloat())
                    val place = Matrix().apply { postScale(k, k); postTranslate(corner(outW.toFloat(), w * k, offset.x), corner(outH.toFloat(), h * k, offset.y)) }
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                            // A background too under a see-through picture, which would turn black in a JPEG.
                            android.graphics.Canvas(out).apply { drawColor(background.toArgb()); drawBitmap(picture, place, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)) }
                            onUse(out)
                        }
                        Haptics.play(context, if (worked()) Haptic.CONFIRM else Haptic.REJECT)
                        onDone()
                    }
                }) { Text(words.use) }
            }
        }
    }
}

/** Where a picture of [size] starts in a frame of [frame], with its middle [offset] from the frame's. */
private fun corner(frame: Float, size: Float, offset: Float) = frame / 2 - size / 2 + offset * frame

/**
 * Thirds, and dashes through the middle, each green once the picture is centred that way. One plain grey line each, without an edge: grey shows on white and on dark
 * pictures. The dashes start in the middle, with half a dash each way, so the two lines always cross in a plus.
 */
private fun DrawScope.lines(offset: Offset) {
    val thin = 1.dp.toPx()
    for (i in 1..2) {
        val x = size.width * i / 3
        val y = size.height * i / 3
        drawLine(LINE, Offset(x, 0f), Offset(x, size.height), thin)
        drawLine(LINE, Offset(0f, y), Offset(size.width, y), thin)
    }
    val dash = 9.dp.toPx()
    val dashes = PathEffect.dashPathEffect(floatArrayOf(dash, 7.5.dp.toPx()), dash / 2)
    fun half(to: Offset, centred: Boolean) = drawLine(if (centred) CENTRED else LINE, center, to, (if (centred) 2.dp else 1.25.dp).toPx(), pathEffect = dashes)
    for (y in listOf(0f, size.height)) half(Offset(center.x, y), offset.x == 0f)
    for (x in listOf(0f, size.width)) half(Offset(x, center.y), offset.y == 0f)
}
