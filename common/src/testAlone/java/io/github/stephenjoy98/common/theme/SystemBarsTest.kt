package io.github.stephenjoy98.common.theme

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The status icons follow the app's Light · Dark · System choice, not the phone's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 34])
class SystemBarsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun bars() = WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView)
    /** True = dark icons, for a light page. */
    private fun icons() = rule.runOnIdle { bars().isAppearanceLightStatusBars to bars().isAppearanceLightNavigationBars }

    private fun followsTheApp() {
        rule.runOnUiThread { rule.activity.enableEdgeToEdge() }
        var dark by mutableStateOf(true)
        rule.setContent { AppTheme(dark, dynamicColor = false, expressive = true) { Text("Page") } }
        assertEquals(false to false, icons())
        dark = false
        assertEquals(true to true, icons())
        dark = true
        assertEquals(false to false, icons())
    }

    @Test @Config(qualifiers = "notnight") fun onALightPhone() = followsTheApp()
    @Test @Config(qualifiers = "night") fun onADarkPhone() = followsTheApp()

    /** Toolkit's picker shows a black page with the light theme. */
    @Test fun aPageCanStillChooseItsOwn() {
        rule.setContent {
            AppTheme(dark = false, dynamicColor = false, expressive = true) {
                SideEffect { bars().isAppearanceLightStatusBars = false }
                Text("Page")
            }
        }
        assertEquals(false to true, icons())
    }
}
