package io.github.stephenjoy98.common.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import io.github.stephenjoy98.common.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class ColourMixerTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()
    private var colour by mutableIntStateOf(red)
    private var own by mutableStateOf(false)

    private fun show() = rule.setContent {
        AppTheme(dark = true, dynamicColor = false, expressive = true) {
            Column {
                ColourChoice(listOf(red to "Red", blue to "Blue"), colour, own, { colour = it; own = false }, { own = true })
                if (own) ColourMixer(colour, { colour = it })
            }
        }
    }

    @Test fun oneOfTheCircles() {
        show()
        rule.onNodeWithContentDescription("Red").assertIsSelected()
        rule.onNodeWithContentDescription("Blue").performClick().assertIsSelected()
        rule.onNodeWithContentDescription("Red").assertIsNotSelected()
        assertEquals(blue, colour)
    }

    @Test fun ownColourByCode() {
        show()
        rule.onNodeWithContentDescription("Your own colour").performClick().assertIsSelected()
        rule.onNodeWithText("#FF0000").performTextReplacement("1f62c4")
        assertEquals(0xFF1F62C4.toInt(), colour)
        rule.onNodeWithText("#1F62C4").performTextReplacement("12")
        rule.onNodeWithText("6 digits, like #1F62C4").assertExists()
        assertEquals("half a code changes nothing", 0xFF1F62C4.toInt(), colour)
    }

    @Test fun ownColourByFinger() {
        show()
        rule.onNodeWithContentDescription("Your own colour").performClick()
        // Two thirds along the bar is blue.
        rule.onNodeWithContentDescription("Hue").performTouchInput { click(Offset(width * 2f / 3, height / 2f)) }
        rule.waitForIdle()
        assertEquals("#0000FF", String.format("#%06X", colour and 0xFFFFFF))
        rule.onNodeWithContentDescription("Shade").performTouchInput { click(Offset(width / 2f, height - 1f)) }
        rule.waitForIdle()
        assertEquals("the bottom is black", 0, colour and 0xF0F0F0)
    }
}
