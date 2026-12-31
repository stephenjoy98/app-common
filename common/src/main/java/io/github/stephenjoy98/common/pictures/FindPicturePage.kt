package io.github.stephenjoy98.common.pictures

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.crop.CropShape
import io.github.stephenjoy98.common.crop.CropWords
import io.github.stephenjoy98.common.crop.PictureCropSheet
import io.github.stephenjoy98.common.haptics.Haptic
import io.github.stephenjoy98.common.haptics.Haptics
import io.github.stephenjoy98.common.haptics.IndeterminateHaptics
import io.github.stephenjoy98.common.haptics.ProgressHaptics
import io.github.stephenjoy98.common.ui.BackButton
import io.github.stephenjoy98.common.ui.EmptyState
import io.github.stephenjoy98.common.ui.MaterialIcon
import io.github.stephenjoy98.common.ui.SearchField
import io.github.stephenjoy98.common.ui.TipIconButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Where pictures are searched. An app's smoke test points [api] at a page of its own: it must not use Google. */
object ImageSearch {
    @Volatile var api = "https://www.google.com/search?tbm=isch&q="
    fun url(query: String) = api + Uri.encode(query)
}

internal class WebPicture(val bitmap: Bitmap, val source: String)

private const val MAX_DOWNLOAD = 25 * 1024 * 1024
private const val MAX_SIDE = 1440

/**
 * [ImageSearchPage], and then the picture fitted in a frame. [onUse] gets the result, on a background thread, to be saved right there; then come [onDone] and
 * [onBack].
 *
 * @param shape the frame; [longSide], [words], [mayShrink] and [worked] too are as in [PictureCropSheet]
 */
@Composable
fun FindPicturePage(
    query: String?,
    onBack: () -> Unit,
    onUse: (Bitmap) -> Unit,
    onDone: () -> Unit = {},
    editable: Boolean = query == null,
    shape: CropShape = CropShape.Square,
    longSide: Int = 800,
    words: CropWords = CropWords(),
    mayShrink: Boolean = true,
    worked: () -> Boolean = { true },
) {
    var picked by remember { mutableStateOf<WebPicture?>(null) }
    ImageSearchPage(query, onBack, { picture, source -> picked = WebPicture(picture, source) }, editable)
    picked?.let { p ->
        PictureCropSheet(
            p.bitmap, onDismiss = { picked = null }, onUse = onUse, onDone = { picked = null; onDone(); onBack() },
            source = p.source, shape = shape, longSide = longSide, words = words, mayShrink = mayShrink, worked = worked,
        )
    }
}

/**
 * "Find on Google Images", a page in the app: press and hold a picture, and [onPicked] gets it, at most 1440 pixels on its longer side, with the site it's from
 * ("example.com"). The page stays, so another one can be picked. From MedicRx, which had it from Mycopi's "Find online".
 *
 * Google gets the search and what any website gets from a browser, and only once there is a search. An app that uses this says so in its privacy text.
 *
 * @param query what to look for, or null to let the person type it: the page is empty then, with the keyboard up
 * @param editable whether the search can be changed: a search bar in place of the title
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ImageSearchPage(query: String?, onBack: () -> Unit, onPicked: (Bitmap, source: String) -> Unit, editable: Boolean = query == null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // What's in the search bar, and what was last searched for: nothing goes to Google while typing.
    var search by rememberSaveable { mutableStateOf(query.orEmpty()) }
    var searched by rememberSaveable { mutableStateOf(query?.trim()?.ifEmpty { null }) }
    val pickedNow by rememberUpdatedState(onPicked)
    val keyboard = LocalSoftwareKeyboardController.current
    val window = LocalWindowInfo.current
    val bar = remember { FocusRequester() }
    var web by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun use(src: String?, pageUrl: String?) {
        if (src.isNullOrBlank() || loading) return
        Haptics.play(context, Haptic.LONG_PRESS)
        loading = true
        error = null
        scope.launch {
            val got = withContext(Dispatchers.IO) { runCatching { download(context, src, pageUrl) } }
            loading = false
            got.onSuccess { pickedNow(it.bitmap, it.source) }.onFailure { error = "Couldn't get that picture. Open it first, or try another one."; Haptics.play(context, Haptic.REJECT) }
        }
    }
    BackHandler(enabled = canGoBack) { web?.goBack() }

    Scaffold(topBar = {
        TopAppBar(title = {
            // In here, as the bar isn't there yet when the page itself starts.
            // And only once the window has the focus: when a sheet opened this page, it's still closing, and Android ignores a window without the focus.
            LaunchedEffect(Unit) {
                if (!editable || searched != null) return@LaunchedEffect
                snapshotFlow { window.isWindowFocused }.first { it }
                bar.requestFocus()
                keyboard?.show()
            }
            // Not in the title's own style, which is larger and bold.
            if (editable) ProvideTextStyle(MaterialTheme.typography.bodyLarge) { SearchField(search, { search = it }, "Search for a picture", Modifier.focusRequester(bar), onSearch = {
                val words = search.trim()
                if (words.isNotEmpty()) { searched = words; error = null; web?.loadUrl(ImageSearch.url(words)); keyboard?.hide() }
            }) }
            else Text("Find on Google Images")
        }, navigationIcon = { BackButton(onBack) }, actions = {
            searched?.let { words ->
                TipIconButton(R.drawable.ic_open_in_new, "Open in your browser", { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(web?.url ?: ImageSearch.url(words)))) } })
            }
        })
    }) { padding ->
        val first = searched
        if (first == null) Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            // Right under the bar, so the keyboard never hides it: people should know this before they search.
            Text(
                "Google gets what you search for, as in a browser", Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            EmptyState(R.drawable.ic_image_search, "Search Google Images", "Type what you want a picture of, then press and hold the one you like", Modifier.weight(1f))
        }
        else Column(Modifier.fillMaxSize().padding(padding).imePadding().padding(horizontal = 12.dp).padding(top = if (editable) 8.dp else 0.dp)) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 18.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (loading) { IndeterminateHaptics(); CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) }
                    else MaterialIcon(R.drawable.ic_touch_app, null, Modifier.size(22.dp))
                    Text(if (loading) "Getting the picture…" else error ?: "Press and hold the picture you want", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
            // Always there, so the page doesn't jump when it goes.
            Box(Modifier.fillMaxWidth().height(12.dp), contentAlignment = Alignment.Center) {
                ProgressHaptics(if (progress in 1..99) progress / 100f else null)
                if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
            }
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        webViewClient = object : WebViewClient() {
                            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) { canGoBack = view.canGoBack() }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView, newProgress: Int) { progress = newProgress }
                        }
                        setOnLongClickListener {
                            val hit = hitTestResult
                            when (hit.type) {
                                WebView.HitTestResult.IMAGE_TYPE -> { use(hit.extra, url); true }
                                // An image inside a link: ask for the image itself, not the link.
                                WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                                    requestImageRef(Handler(Looper.getMainLooper()) { m -> use(m.data.getString("src") ?: hit.extra, url); true }.obtainMessage())
                                    true
                                }
                                else -> false
                            }
                        }
                        loadUrl(ImageSearch.url(first))
                        web = this
                    }
                },
                onRelease = { web = null; it.destroy() },
            )
        }
    }
}

/** Downloads [src] (an http(s) or data: address) and decodes it, upright and at most [MAX_SIDE] px. */
internal fun download(context: Context, src: String, pageUrl: String?): WebPicture {
    val bytes: ByteArray
    val source: String
    if (src.startsWith("data:")) {
        val comma = src.indexOf(',')
        require(comma > 0) { "not a picture" }
        bytes = if (src.substring(5, comma).endsWith(";base64")) Base64.decode(src.substring(comma + 1), Base64.DEFAULT) else Uri.decode(src.substring(comma + 1)).toByteArray()
        source = host(pageUrl)
    } else {
        require(src.startsWith("https://") || src.startsWith("http://")) { "not on the web" }
        val c = URL(src).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        // The same as the page itself would send: some sites give their pictures to nobody else.
        c.setRequestProperty("User-Agent", WebSettings.getDefaultUserAgent(context))
        CookieManager.getInstance().getCookie(src)?.let { c.setRequestProperty("Cookie", it) }
        pageUrl?.let { c.setRequestProperty("Referer", it) }
        try {
            if (c.responseCode !in 200..299) error("the site answered ${c.responseCode}")
            val out = ByteArrayOutputStream()
            c.inputStream.use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_DOWNLOAD) error("too large")
                }
            }
            bytes = out.toByteArray()
        } finally { c.disconnect() }
        source = host(src)
    }
    return WebPicture(uprightPicture(MAX_SIDE) { bytes.inputStream() } ?: error("not a picture"), source)
}

private fun host(url: String?) = url?.let { Uri.parse(it).host }?.removePrefix("www.") ?: "the web"
