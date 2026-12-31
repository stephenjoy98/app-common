package io.github.stephenjoy98.common.crop

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import io.github.stephenjoy98.common.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The choice of frames in the sheet, on a narrow phone. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class PictureCropSheetTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val frames = listOf(
        "Square" to CropShape.Square, "Circle" to CropShape.Circle, "4:3" to CropShape.Rectangle(4f, 3f),
        "3:4" to CropShape.Rectangle(3f, 4f), "16:9" to CropShape.Rectangle(16f, 9f),
    )
    private var shape by mutableStateOf<CropShape>(CropShape.Square)
    @Volatile private var out: Bitmap? = null
    private var done by mutableStateOf(false)

    private fun show(shapes: List<Pair<String, CropShape>>) = rule.setContent {
        AppTheme(dark = true, dynamicColor = false, expressive = true) {
            PictureCropSheet(
                Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888), {}, { out = it }, { done = true },
                shape = shape, longSide = 800, shapes = shapes, onShape = { shape = it },
            )
        }
    }

    @Test fun namesFit() {
        show(frames)
        val cut = frames.map { it.first }.mapNotNull { name ->
            val text = mutableListOf<TextLayoutResult>()
            rule.onNodeWithText(name, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(text) }
            text.single().run { if (size.width < multiParagraph.maxIntrinsicWidth) "$name in ${size.width} of ${multiParagraph.maxIntrinsicWidth}" else null }
        }
        assertEquals("cut off", emptyList<String>(), cut)
    }

    @Test fun anotherFrame() {
        show(frames)
        rule.onNodeWithText("Square").assertIsSelected()
        rule.onNodeWithText("16:9").performClick()
        assertEquals(CropShape.Rectangle(16f, 9f), shape)
        rule.onNodeWithText("16:9").assertIsSelected()
        rule.onNodeWithText("Use it").performClick()
        rule.waitUntil(5_000) { done }
        assertEquals(800 to 450, out!!.width to out!!.height)
    }

    @Test fun noChoiceUnlessAsked() {
        show(emptyList())
        rule.onNodeWithText("Square").assertDoesNotExist()
        rule.onNodeWithText("Use it").assertExists()
    }
}
