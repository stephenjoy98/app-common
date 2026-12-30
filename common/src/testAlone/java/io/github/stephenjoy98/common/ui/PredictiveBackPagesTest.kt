package io.github.stephenjoy98.common.ui

import android.graphics.Bitmap
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Pages 1, 2 and 3; each is one big button that says which page was tapped. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h800dp-xhdpi")
class PredictiveBackPagesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var stack by mutableStateOf(listOf(1))
    private var back by mutableStateOf(false)
    private val taps = mutableListOf<Int>()

    private fun show(vararg pages: Int) {
        stack = pages.toList()
        rule.setContent {
            MaterialTheme(darkColorScheme(background = Color(0xFF121212))) {
                PredictiveBackPages(stack.last(), stack.getOrElse(stack.size - 2) { 0 }, stack.size > 1, back, { pop() }, Modifier.fillMaxSize()) { p ->
                    Column(Modifier.fillMaxSize().background(listOf(Color.Gray, Color(0xFF1565C0), Color(0xFF38B000), Color(0xFFC62828))[p % 4]).clickable { taps += p }) {
                        repeat(8) { Box(Modifier.padding(16.dp).fillMaxWidth().height(60.dp).background(MaterialTheme.colorScheme.background), Alignment.Center) { Text("Page $p", color = Color.White) } }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    private fun pop() { back = true; stack = stack.dropLast(1) }
    private fun event(p: Float) = BackEventCompat(700f, 700f, p, BackEventCompat.EDGE_RIGHT)
    private val dispatcher get() = rule.activity.onBackPressedDispatcher
    private fun ui(block: () -> Unit) { rule.runOnUiThread(block); rule.mainClock.advanceTimeByFrame(); rule.mainClock.advanceTimeByFrame() }
    private fun pull(to: Float) { ui { dispatcher.dispatchOnBackStarted(event(0f)) }; for (i in 1..10) ui { dispatcher.dispatchOnBackProgressed(event(to * i / 10)) } }
    private fun tap() { rule.onRoot().performTouchInput { down(center); up() }; rule.mainClock.advanceTimeByFrame() }
    /** What's drawn near the left edge, where every page has its own colour, however far it's pulled. */
    private fun colour(): Int {
        var c = 0
        rule.runOnUiThread { val v = rule.activity.window.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b)); c = b.getPixel((v.width * 0.03f).toInt(), v.height / 2) }
        return c
    }

    private fun shot(name: String) = rule.runOnUiThread {
        val v = rule.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(android.graphics.Canvas(b))
        File("build/shots").mkdirs(); File("build/shots/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test fun heldPageStaysSolid() {
        show(1, 2)
        pull(0.35f); shot("held-35")
        for (i in 4..10) { ui { dispatcher.dispatchOnBackProgressed(event(i / 10f)) }; assertEquals(Integer.toHexString(0xFF38B000.toInt()), Integer.toHexString(colour())) }
        shot("held-100")
        ui { dispatcher.onBackPressed() }
        repeat(4) { shot("let-go-$it"); rule.mainClock.advanceTimeBy(32) }
        rule.mainClock.advanceTimeBy(1500); shot("done")
        tap(); assertEquals(listOf(1), taps)
        rule.onAllNodesWithText("Page 2").assertCountEquals(0)
    }

    @Test fun tapRightAfterASwipeReachesThePageShown() {
        show(1, 2); pull(0.6f); ui { dispatcher.onBackPressed() }
        tap(); assertEquals(listOf(1), taps)
    }

    /** The finger is up, but Android hasn't told the app yet: the page is still on top, and mustn't change a setting as it goes. */
    @Test fun heldPageTakesNoTaps() {
        show(1, 2); pull(0.3f)
        tap(); assertEquals(emptyList<Int>(), taps)
        ui { dispatcher.onBackPressed() }
        tap(); assertEquals(listOf(1), taps)
    }

    @Test fun tapRightAfterTheButtonReachesThePageShown() {
        show(1, 2); ui { dispatcher.onBackPressed() }
        repeat(6) { tap() }; assertEquals(List(6) { 1 }, taps)
        shot("button-mid")
    }

    @Test fun cancelledSwipeLeavesThePageUsable() {
        show(1, 2); pull(0.6f); ui { dispatcher.dispatchOnBackCancelled() }
        tap(); rule.mainClock.advanceTimeBy(1500); tap()
        assertEquals(listOf(2, 2), taps); shot("cancelled")
        pull(0.5f); shot("again"); ui { dispatcher.onBackPressed() }; rule.mainClock.advanceTimeBy(1500); tap()
        assertEquals(listOf(2, 2, 1), taps)
    }

    @Test fun twiceQuicklyAndForwardAgain() {
        show(1, 2, 3)
        ui { dispatcher.onBackPressed() }; pull(0.5f); shot("second-held")
        ui { dispatcher.onBackPressed() }; tap(); assertEquals(listOf(1), taps)
        ui { back = false; stack = listOf(1, 2) }; rule.mainClock.advanceTimeBy(1500); tap()
        assertEquals(listOf(1, 2), taps); shot("forward")
        ui { back = false; stack = listOf(1, 2, 3) }; rule.mainClock.advanceTimeBy(1500)
        ui { back = true; stack = listOf(1, 2) }; tap(); rule.mainClock.advanceTimeBy(1500); tap()
        assertEquals(listOf(1, 2, 2, 2), taps)
    }
}
