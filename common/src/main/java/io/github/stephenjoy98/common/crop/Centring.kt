package io.github.stephenjoy98.common.crop

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Where a picture's middle may be when it's fitted in a frame, one direction at a time. Everything is in parts of the frame's side in that direction, from
 * the frame's own middle: 0 is centred, 0.5 is on the edge.
 */
internal object Centring {
    /**
     * How far the middle can go either way with a picture of [size]. A bigger picture never leaves a gap at an edge, a smaller one never sticks out.
     */
    fun room(size: Float): Float = abs(size - 1f) / 2

    /** Where the finger has brought a picture of [size], before it's pulled anywhere. */
    fun held(at: Float, size: Float): Float = room(size).let { at.coerceIn(-it, it) }

    /**
     * Where the picture is shown when it's [held] there: in the middle if it's at most [near] away. Keep what's held as well: if each small move started from
     * the pulled place, a slow drag would never get away from the middle.
     */
    fun shown(held: Float, near: Float): Float = if (abs(held) <= near) 0f else held

    /** How much a picture of [w] x [h] is enlarged to just fill a frame of [frameW] x [frameH]. */
    fun fill(w: Float, h: Float, frameW: Float, frameH: Float): Float = max(frameW / w, frameH / h)

    /** The smallest zoom, where 1 fills the frame: the whole picture is in view. */
    fun whole(w: Float, h: Float, frameW: Float, frameH: Float): Float = min(frameW / w, frameH / h) / fill(w, h, frameW, frameH)

    /** The result's longer side: at most [wanted], and no more than the picture has in a frame of [frameW] x [frameH] when it's enlarged by [scale] there. */
    fun longSide(wanted: Int, frameW: Float, frameH: Float, scale: Float): Int = min(wanted, (max(frameW, frameH) / scale).roundToInt()).coerceAtLeast(1)
}
