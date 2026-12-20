package io.github.stephenjoy98.common.about

// The pieces of the About page that look the same in every app by @stephenjoy98 (the user's rule, 2026-12-09):
// cards, link rows, the "What it does" card, the credits card and the "Made with" line at the very bottom.
// Each app's AboutScreen arranges them and supplies its own text, FEATURES and libraries.

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import io.github.stephenjoy98.common.haptics.tapped
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.winter.snowCap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The owner's GitHub name, shown in [MadeWith] and used for the profile link. */
const val GITHUB_USER = "stephenjoy98"

/** The owner's GitHub profile, opened by [MadeWith] and the GitHub link row. */
const val GITHUB_PROFILE = "https://github.com/$GITHUB_USER"

/** One About card: `surfaceContainer`, the theme's large corners, [padding] inside (0 for cards made of rows). */
@Composable
fun AboutCard(padding: Dp = 20.dp, content: @Composable () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth().snowCap(28.dp)) {
        Column(Modifier.padding(padding)) { content() }
    }
}

/**
 * A link row in the About links card: icon in onSurfaceVariant, title (bodyLarge) and a grey line (bodyMedium).
 * [trailing] is drawn at the end, e.g. heat-map's red dot when the changelog is unread.
 */
@Composable
fun LinkRow(
    @DrawableRes icon: Int,
    title: String,
    subtitle: String,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = tapped(onClick = onClick)).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

/** One feature line: a 20 dp icon, top-aligned, then the text (also used by each app's FeaturesScreen). */
@Composable
fun FeatureRow(@DrawableRes icon: Int, text: String) {
    Row(Modifier.padding(vertical = 6.dp)) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 14.dp))
    }
}

/**
 * "What it does": the first three [features], a divider, then "See all N features", which opens the app's
 * FeaturesScreen page (a page rather than a sheet: a sheet's scroll fought its drag). Order an app's FEATURES so the
 * first three say the most.
 */
@Composable
fun FeaturesCard(features: List<Pair<Int, String>>, onSeeAll: () -> Unit) {
    AboutCard(padding = 0.dp) {
        Column(Modifier.padding(top = 20.dp)) {
            Text("What it does", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp))
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp)) {
                features.take(3).forEach { (icon, text) -> FeatureRow(icon, text) }
            }
            HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth().clickable(onClick = tapped(onClick = onSeeAll)).padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "See all ${features.size} features",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                Icon(painterResource(R.drawable.ic_chevron_right), null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** Something an app is built with or draws on, with its licence; tapping it opens [url]. */
class Credit(val name: String, val licence: String, val url: String)

/** A titled list of [credits] ("Open-source libraries", "Maps and data", …): name, then the licence in grey. */
@Composable
fun CreditsCard(title: String, credits: List<Credit>, open: (String) -> Unit) {
    AboutCard(padding = 0.dp) {
        Column(Modifier.padding(vertical = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            for (c in credits) {
                Column(Modifier.fillMaxWidth().clickable(onClick = tapped { open(c.url) }).padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text(c.name, style = MaterialTheme.typography.bodyLarge)
                    Text(c.licence, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * The last thing on every About page, centred: "Made with ♥ by @stephenjoy98 / with the help of ✳ Claude by
 * Anthropic / in 🇨🇦 Canada". Tapping it calls [onProfile] (open [GITHUB_PROFILE]). The flag is JoyPixels artwork
 * (credited in each app's THIRD_PARTY_NOTICES), bundled as a PNG so no image library is needed.
 */
@Composable
fun MadeWith(modifier: Modifier = Modifier, onProfile: () -> Unit) {
    val inline = mapOf(
        "heart" to inlineIcon { Icon(painterResource(R.drawable.ic_favorite), null, Modifier.size(20.dp), Color(0xFFE53935)) },
        "claude" to inlineIcon { ClaudeMark(Modifier.size(20.dp)) },
        "canada" to inlineIcon { Image(painterResource(R.drawable.joy_flag_ca), null, Modifier.size(20.dp)) },
    )
    val accent = MaterialTheme.colorScheme.primary
    val text = buildAnnotatedString {
        append("Made with ")
        appendInlineContent("heart", "love")
        append(" by ")
        withStyle(SpanStyle(color = accent, fontWeight = FontWeight.SemiBold)) { append("@$GITHUB_USER") }
        append("\nwith the help of ")
        appendInlineContent("claude", "Claude logo")
        append(" ")
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("Claude") }
        append(" by Anthropic\nin ")
        appendInlineContent("canada", "Canadian flag")
        append(" Canada")
    }
    Text(
        text,
        inlineContent = inline,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        modifier = modifier.clickable(onClick = tapped(onClick = onProfile)),
    )
}

// 1.3 em, centred on the middle of the letters (not the line box), so each picture sits level with the words.
private fun inlineIcon(content: @Composable () -> Unit) = InlineTextContent(
    Placeholder(width = 1.3.em, height = 1.3.em, placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter),
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

/** A simplified drawing of Claude's spark mark: tapered rays of uneven length in Claude's orange (#D97757). */
@Composable
fun ClaudeMark(modifier: Modifier = Modifier) {
    val orange = Color(0xFFD97757)
    // Relative ray lengths, going round clockwise from the top.
    val rays = floatArrayOf(1f, 0.78f, 0.92f, 0.7f, 1f, 0.82f, 0.9f, 0.74f, 0.96f, 0.8f, 0.88f, 0.72f)
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val max = size.minDimension / 2
        val base = max * 0.12f
        rays.forEachIndexed { i, len ->
            val a = (i * 2 * PI / rays.size - PI / 2).toFloat()
            val tip = Offset(c.x + cos(a) * max * len, c.y + sin(a) * max * len)
            val side = Offset(-sin(a) * base, cos(a) * base)
            drawPath(
                Path().apply {
                    moveTo(c.x + side.x, c.y + side.y)
                    lineTo(tip.x + side.x * 0.35f, tip.y + side.y * 0.35f)
                    lineTo(tip.x - side.x * 0.35f, tip.y - side.y * 0.35f)
                    lineTo(c.x - side.x, c.y - side.y)
                    close()
                },
                orange,
            )
        }
        drawCircle(orange, radius = base * 1.4f, center = c)
    }
}
