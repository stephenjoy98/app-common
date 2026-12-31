package io.github.stephenjoy98.common.pictures

import android.Manifest
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.view.children
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import io.github.stephenjoy98.common.settings.SettingRow
import io.github.stephenjoy98.common.theme.AppTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xhdpi")
class PicturesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    /** Red on the left, blue on the right. */
    private fun jpeg(w: Int, h: Int): ByteArray {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(b).apply { drawColor(Color.BLUE); clipRect(0, 0, w / 2, h); drawColor(Color.RED) }
        return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
    }
    private fun red(c: Int) = Color.red(c) > 200 && Color.blue(c) < 60

    @Test fun largePictureIsMadeSmaller() = uprightPicture(1440) { jpeg(4000, 3000).inputStream() }!!.let { assertEquals(1440 to 1080, it.width to it.height) }

    @Test fun smallPictureStaysAsItIs() = uprightPicture(1440) { jpeg(300, 200).inputStream() }!!.let { assertEquals(300 to 200, it.width to it.height) }

    @Test fun photoIsTurnedUpright() {
        val f = File(app.cacheDir, "turned.jpg").apply { writeBytes(jpeg(400, 200)) }
        ExifInterface(f).apply { setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString()); saveAttributes() }
        val out = uprightPicture(1440) { f.inputStream() }!!
        assertEquals(200 to 400, out.width to out.height)
        // Turned clockwise, what was on the left is at the top.
        assertTrue(red(out.getPixel(100, 50)))
        assertFalse(red(out.getPixel(100, 350)))
    }

    @Test fun notAPicture() = assertNull(uprightPicture(1440) { "hello".byteInputStream() })

    @Test fun pictureInsideAPage() {
        val got = download(app, "data:image/jpeg;base64," + Base64.encodeToString(jpeg(100, 80), Base64.NO_WRAP), "https://www.example.com/a?b=c")
        assertEquals(Triple(100, 80, "example.com"), Triple(got.bitmap.width, got.bitmap.height, got.source))
    }

    @Test fun onlyFromTheWeb() { for (src in listOf("file:///data/x.jpg", "content://x/1", "blob:https://x/1")) assertThrows(src, IllegalArgumentException::class.java) { download(app, src, null) } }

    @Test fun cameraIsAskedForOnlyWhereTheAppNamesIt() {
        val info = shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName)
        info.requestedPermissions = arrayOf(Manifest.permission.INTERNET)
        assertFalse(mustAskForCamera(app))
        info.requestedPermissions = arrayOf(Manifest.permission.INTERNET, Manifest.permission.CAMERA)
        assertTrue(mustAskForCamera(app))
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        assertFalse(mustAskForCamera(app))
    }

    @Test fun cameraAppGetsOnlyThePhotosFolder() {
        val authority = "${app.packageName}.common.pictures"
        assertEquals("content", FileProvider.getUriForFile(app, authority, File(app.cacheDir, "common-pictures/photo-1.jpg")).scheme)
        assertThrows(IllegalArgumentException::class.java) { FileProvider.getUriForFile(app, authority, File(app.filesDir, "secret")) }
    }

    @Test fun sheetShowsOnlyWhatItsGiven() {
        rule.setContent { AppTheme(dark = true, dynamicColor = false, expressive = true) { PictureSheet("Picture", {}, {}) } }
        rule.onNodeWithText("Take a photo").assertExists()
        rule.onNodeWithText("Choose from your photos").assertExists()
        rule.onNodeWithText("Find on Google Images").assertDoesNotExist()
        rule.onNodeWithText("Remove the picture").assertDoesNotExist()
    }

    @Test fun sheetWithEverything() {
        val log = mutableListOf<String>()
        rule.setContent {
            AppTheme(dark = true, dynamicColor = false, expressive = true) {
                PictureSheet("Picture of Tea", { log += "closed" }, {}, line = "To tell them apart", onSearch = { log += "search" }, onRemove = { log += "removed" },
                    more = listOf { SettingRow(io.github.stephenjoy98.common.R.drawable.ic_palette, "Use an icon") })
            }
        }
        for (text in listOf("To tell them apart", "Use an icon")) rule.onNodeWithText(text).assertExists()
        rule.onNodeWithText("Find on Google Images").performClick()
        rule.onNodeWithText("Remove the picture").performClick()
        assertEquals(listOf("closed", "search", "removed", "closed"), log)
    }

    @Test fun nothingToSearchForYet() {
        val log = mutableListOf<String>()
        rule.setContent { AppTheme(dark = true, dynamicColor = false, expressive = true) { PictureSheet("Picture", {}, {}, onSearch = { log += "search" }, searchOff = "Type its name first") } }
        rule.onNodeWithText("Type its name first").assertExists()
        rule.onNodeWithText("Find on Google Images").performClick()
        assertEquals(emptyList<String>(), log)
    }

    @Test fun nothingGoesToGoogleBeforeTheSearch() {
        ImageSearch.api = "https://example.invalid/?q="
        rule.setContent { AppTheme(dark = true, dynamicColor = false, expressive = true) { ImageSearchPage(null, {}, { _, _ -> }) } }
        // What Google gets is said right under the bar, where the keyboard can't cover it.
        val said = rule.onNodeWithText("Google gets what you search for, as in a browser").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("$said", said.bottom < 130.dp)
        rule.onNodeWithText("Search Google Images").assertIsDisplayed()
        assertEquals("typing alone", null, address())
        rule.onNode(hasSetTextAction()).assertIsFocused().performTextInput("red tea & milk")
        rule.waitForIdle()
        assertEquals("typing alone", null, address())
        rule.onNode(hasSetTextAction()).performImeAction()
        rule.waitForIdle()
        rule.onNodeWithText("Press and hold the picture you want").assertExists()
        assertEquals("https://example.invalid/?q=red%20tea%20%26%20milk", address())
        rule.onNode(hasSetTextAction()).performTextReplacement("coffee")
        rule.onNode(hasSetTextAction()).performImeAction()
        rule.waitForIdle()
        assertEquals("another search in the same page", "https://example.invalid/?q=coffee", address())
    }

    @Test fun theBarWaitsForTheWindow() {
        // A sheet that opened the page still has the focus.
        var focused by mutableStateOf(false)
        val window = object : WindowInfo { override val isWindowFocused get() = focused }
        rule.setContent { AppTheme(dark = true, dynamicColor = false, expressive = true) { CompositionLocalProvider(LocalWindowInfo provides window) { ImageSearchPage(null, {}, { _, _ -> }) } } }
        rule.onNode(hasSetTextAction()).assertIsNotFocused()
        focused = true
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).assertIsFocused()
    }

    @Test fun searchesAtOnceForWhatItsGiven() {
        ImageSearch.api = "https://example.invalid/?q="
        rule.setContent { AppTheme(dark = true, dynamicColor = false, expressive = true) { ImageSearchPage("Tea 20 bags", {}, { _, _ -> }) } }
        rule.onNodeWithText("Find on Google Images").assertExists()
        rule.onNode(hasSetTextAction()).assertDoesNotExist()
        assertEquals("https://example.invalid/?q=Tea%2020%20bags", address())
    }

    /** What the page's browser was last told to load; null if there's no browser. */
    private fun address(): String? {
        fun find(v: View): WebView? = v as? WebView ?: (v as? ViewGroup)?.children?.firstNotNullOfOrNull { find(it) }
        return rule.runOnIdle { find(rule.activity.window.decorView)?.let { shadowOf(it).lastLoadedUrl } }
    }
}
