package io.github.stephenjoy98.common.crop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CentringTest {
    @Test fun `close to the middle is the middle, on both sides`() {
        assertEquals(0f, Centring.shown(0.02f, 0.04f), 0f)
        assertEquals(0f, Centring.shown(-0.04f, 0.04f), 0f)
        assertEquals(0.05f, Centring.shown(0.05f, 0.04f), 0f)
        assertEquals(-0.05f, Centring.shown(-0.05f, 0.04f), 0f)
    }

    @Test fun `a slow drag gets away from the middle`() {
        var held = 0f
        repeat(10) { held = Centring.held(held + 0.01f, 2f) }
        assertEquals(0.1f, Centring.shown(held, 0.04f), 0.001f)
    }

    @Test fun `a big picture leaves no gap`() {
        assertEquals(0.5f, Centring.held(3f, 2f), 0f)
        assertEquals(-0.5f, Centring.held(-3f, 2f), 0f)
    }

    @Test fun `a small picture moves inside the square`() {
        assertEquals(0.25f, Centring.held(3f, 0.5f), 0f)
        assertEquals(0.1f, Centring.held(0.1f, 0.5f), 0f)
    }

    @Test fun `a picture that just fits is always centred`() {
        assertTrue(Centring.shown(Centring.held(0.4f, 1f), 0.04f) == 0f)
    }

    @Test fun `filling a frame, and seeing the whole picture`() {
        // A 400 x 200 picture in a 100 x 100 frame: half size fills it, a quarter shows all of it.
        assertEquals(0.5f, Centring.fill(400f, 200f, 100f, 100f), 0f)
        assertEquals(0.5f, Centring.whole(400f, 200f, 100f, 100f), 0f)
        // Already the frame's shape: nothing to shrink.
        assertEquals(1f, Centring.whole(400f, 300f, 4f, 3f), 0.0001f)
    }

    @Test fun `the result has the frame's shape`() {
        assertEquals(800 to 800, CropShape.Square.pixels(800))
        assertEquals(720 to 720, CropShape.Circle.pixels(720))
        assertEquals(800 to 600, CropShape.Rectangle(4f, 3f).pixels(800))
        assertEquals(600 to 800, CropShape.Rectangle(3f, 4f).pixels(800))
    }

    @Test fun `a small picture isn't enlarged`() {
        // 300 pixels of the picture in the frame, or 3000.
        assertEquals(300, Centring.longSide(800, 1f, 1f, 1f / 300))
        assertEquals(800, Centring.longSide(800, 1f, 1f, 1f / 3000))
        assertEquals(400, Centring.longSide(800, 4f, 3f, 4f / 400))
    }
}
