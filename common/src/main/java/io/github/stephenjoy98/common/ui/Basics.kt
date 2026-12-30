package io.github.stephenjoy98.common.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.haptics.Haptic
import io.github.stephenjoy98.common.haptics.tapped

/*
 * Small building blocks every app had its own copy of (in each app's ui/Common.kt), moved here on 2026-12-28 so they stay
 * the same everywhere. An app that still has a copy in its own `ui` package keeps using it: Kotlin prefers a function from
 * the file's own package over one from a `*` import, so the two never clash. Switch by deleting the copy and importing these.
 */

/** A Material icon from res/drawable (the Round set, `R.drawable.ic_*`), tinted with [tint] or the content colour. */
@Composable
fun MaterialIcon(@DrawableRes res: Int, contentDescription: String?, modifier: Modifier = Modifier, tint: Color? = null) {
    if (tint != null) Icon(painterResource(res), contentDescription, modifier, tint)
    else Icon(painterResource(res), contentDescription, modifier)
}

/**
 * An icon button whose [label] shows as a tooltip on a long press (the house rule for every icon button) and is read out by
 * TalkBack. Buzzes [kind]: TAP, unless the button does something with a feel of its own (a favourite ON / OFF, a stepper STEP and
 * EDGE at its ends; docs/HAPTICS.md). Layout modifiers go on an outer Box: put on the TooltipBox, a parent Box's `align` was lost.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TipIconButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    kind: Haptic = Haptic.TAP,
) {
    Box(modifier) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
            tooltip = { PlainTooltip { Text(label) } },
            state = rememberTooltipState(),
        ) {
            IconButton(onClick = tapped(kind) { onClick() }, enabled = enabled) { MaterialIcon(icon, label) }
        }
    }
}

/**
 * An AlertDialog as wide as the screen less 16 dp a side: every pop-up in the apps is wide (the owner's rule, 2026-10-22).
 * Bigger choices belong in a bottom sheet instead. An [icon] goes centred above the title.
 */
@Composable
fun WideAlertDialog(
    onDismiss: () -> Unit,
    title: String,
    confirm: @Composable () -> Unit,
    dismiss: (@Composable () -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        icon = icon,
        title = { Text(title) },
        text = text,
        confirmButton = confirm,
        dismissButton = dismiss,
    )
}

/** A centred icon, title and line of text for an empty list or a missing permission, with an optional [action] below. */
@Composable
fun EmptyState(@DrawableRes icon: Int, title: String, body: String, modifier: Modifier = Modifier, action: @Composable ColumnScope.() -> Unit = {}) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        MaterialIcon(icon, null, Modifier.size(48.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
            textAlign = TextAlign.Center,
        )
        action()
    }
}

/** The back arrow at the top of a page. */
@Composable
fun BackButton(onBack: () -> Unit) = TipIconButton(R.drawable.ic_arrow_back, "Back", { onBack() })

/** A page with a large collapsing title and a back button. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageScaffold(
    title: String,
    onBack: () -> Unit,
    snackbar: SnackbarHostState? = null,
    navIcon: @Composable () -> Unit = { BackButton(onBack) },
    actions: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = navIcon,
                actions = { actions() },
                scrollBehavior = scroll,
            )
        },
        snackbarHost = { if (snackbar != null) SwipeSnackbarHost(snackbar) },
        content = content,
    )
}

/** A section heading in lists and settings. */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
    )
}
