package io.github.stephenjoy98.common.changelog

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.stephenjoy98.common.ui.AppSheet
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.localization.Dates
import io.github.stephenjoy98.common.haptics.tapped
import io.github.stephenjoy98.common.theme.effectsSpring
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith

/** How many changes the short What's new lists before "and N more". */
private const val SHORT_MAX = 6

/** The release's date as chosen under Localization, or in the phone's own style ("Dec 21, 2026") in an app without that, or as written when it isn't a date. */
fun Release.dateLabel(): String? =
    date?.let { runCatching { LocalDate.parse(it).let { d -> if (Dates.chosenHere) Dates.show(d) else d.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) } }.getOrDefault(it) }

/** One release in full: "Version x.y.z · date", then each section's notes as bullets. */
@Composable
fun ReleaseNotes(release: Release, showHeader: Boolean = true) {
    if (showHeader) {
        Text(
            "Version ${release.version}" + (release.dateLabel()?.let { " · $it" } ?: ""),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
        )
    }
    release.sections.forEach { section ->
        Text(section.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
        section.items.forEach { item ->
            Row(Modifier.padding(vertical = 3.dp)) {
                Text("•", modifier = Modifier.padding(end = 10.dp))
                Text(item, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun sectionIcon(title: String) = when (title.lowercase()) {
    "added" -> R.drawable.ic_add_circle
    "fixed", "security" -> R.drawable.ic_build
    "removed", "deprecated" -> R.drawable.ic_remove_circle
    else -> R.drawable.ic_autorenew
}

/**
 * "What's new" after an update, as a sheet sliding up (owner, 2026-12-22: shorter): each change in a few words
 * ([Changelog.short], up to two lines), newest version first, at most six and then "and N more"; "All the notes"
 * shows every note in full in the same sheet. [releases] newest first, as [Changelog.whatsNew] gives them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsNewSheet(releases: List<Release>, onDismiss: () -> Unit) {
    var full by remember { mutableStateOf(false) }
    AppSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        // The notes scroll; the buttons stay under them, in sight however long All the notes is.
        Column(Modifier.padding(horizontal = 24.dp).navigationBarsPadding()) {
          Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_celebration), null, Modifier.size(28.dp), MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Updated to ${releases.first().version}", style = MaterialTheme.typography.headlineSmall)
                    if (releases.size > 1) {
                        Text("${releases.size} versions since you last looked", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            AnimatedContent(full, transitionSpec = { fadeIn(effectsSpring()) togetherWith fadeOut(effectsSpring()) }, label = "notes") { all ->
                Column {
                    if (all) releases.forEach { ReleaseNotes(it) } else ShortNotes(releases)
                }
            }
          }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = tapped { full = !full }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Text(if (full) "Just the gist" else "All the notes")
                }
                Button(onClick = tapped(onClick = onDismiss), modifier = Modifier.weight(1f).height(48.dp)) { Text("Got it") }
            }
        }
    }
}

@Composable
private fun ShortNotes(releases: List<Release>) {
    var shown = 0
    val total = releases.sumOf { r -> r.sections.sumOf { it.items.size } }
    releases.forEach { release ->
        if (shown >= SHORT_MAX) return@forEach
        if (releases.size > 1) {
            Text(release.version.toString(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 16.dp, bottom = 2.dp))
        } else {
            Spacer(Modifier.height(12.dp))
        }
        release.sections.forEach { section ->
            section.items.forEach { item ->
                if (shown < SHORT_MAX) {
                    Row(Modifier.padding(vertical = 4.dp)) {
                        Icon(painterResource(sectionIcon(section.title)), section.title, Modifier.padding(top = 1.dp, end = 12.dp).size(20.dp),
                            MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(Changelog.short(item), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    shown++
                }
            }
        }
    }
    if (total > shown) {
        Text("and ${total - shown} more", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp))
    }
}
