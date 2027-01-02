package io.github.stephenjoy98.common.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class ConnectedButtonGroupTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var chosen by mutableIntStateOf(0)

    private fun show(icons: List<Int?>) = rule.setContent {
        AppTheme(dark = true, dynamicColor = false, expressive = true) {
            ConnectedButtonGroup(listOf("Add", "Use"), chosen, { chosen = it }, Modifier.width(300.dp), icons = icons)
        }
    }

    /** Where a label starts: an icon or a tick beside it moves it to the right. */
    private fun start(label: String) = rule.onNodeWithText(label, useUnmergedTree = true).getUnclippedBoundsInRoot().left

    /** An icon is there whether its button is chosen or not, with no tick beside it, so the label stays put. */
    @Test fun anIconStaysInPlaceOfTheTick() {
        show(listOf(R.drawable.ic_add, R.drawable.ic_remove))
        val add = start("Add")
        val use = start("Use")
        rule.onNodeWithText("Use").performClick().assertIsSelected()
        assertEquals(add.value, start("Add").value, 0.5f)
        assertEquals(use.value, start("Use").value, 0.5f)
    }

    /** A label without one still gets the tick when it's chosen. */
    @Test fun withoutAnIconTheTickComes() {
        show(listOf(R.drawable.ic_add))
        val use = start("Use")
        rule.onNodeWithText("Use").performClick().assertIsSelected()
        assertTrue("$use, then ${start("Use")}", start("Use") > use + 8.dp)
    }
}
