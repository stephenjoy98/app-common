package io.github.stephenjoy98.common.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.stephenjoy98.common.haptics.Haptic
import io.github.stephenjoy98.common.haptics.rememberHaptic
import io.github.stephenjoy98.common.haptics.tapped
import io.github.stephenjoy98.common.theme.effectsSpring
import io.github.stephenjoy98.common.theme.fastSpatialSpring
import io.github.stephenjoy98.common.winter.snowCap

/** The dock's height and its gap to the bottom edge, without the navigation bar. */
val DOCK_HEIGHT = 64.dp
val DOCK_GAP = 12.dp

/** Each tab's width in the pill where there's room: the same in every app, so a dock with fewer tabs is shorter. */
private val TAB_WIDTH = 88.dp

/** How much room the dock takes at the bottom: lists add it so their last rows scroll clear of it. */
val LocalDockInset = compositionLocalOf { 0.dp }

/** The room to leave under a page for the dock: dock, gaps and the navigation bar. */
@Composable
fun dockInset(): Dp = DOCK_HEIGHT + DOCK_GAP * 2 + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

/**
 * The dock's colour: a step lighter than the cards it floats over in a dark theme (they're surfaceContainer), a step
 * darker than the page in a light one. Things floating beside it (cards, chips, buttons on a map) can use it too.
 */
@Composable
fun dockColor(): Color {
    val c = MaterialTheme.colorScheme
    return if (c.background.luminance() < 0.5f) c.surfaceContainerHigh else c.surfaceContainerHighest
}

/** A tab of the dock: its name (read out, not shown), its icon, and an optional badge over the icon. */
class DockTab(val label: String, @DrawableRes val icon: Int, val badge: (@Composable () -> Unit)? = null)

/**
 * The floating dock every app shares (owner, 2026-12-22: "the home button on the left hand side, the settings on the
 * right. Keep these features same in all the apps and rest of the things let the individual apps decide"): a pill
 * with [home] first, then the app's own [middle] tabs, then [settings] last, and beside it any round buttons the app
 * puts in [actions] (use [DockButton]). [selected] counts along the pill: 0 is home, the last is settings; [onSelect]
 * gets the same index. It floats over the page; put it at the bottom of a Box over the page and give pages
 * [LocalDockInset] (= [dockInset]) of room at the bottom. Tabs buzz SELECT (TAP when already chosen).
 *
 * Tabs are 88 dp wide, and all narrower together when that doesn't fit: five of them, or a small screen (owner, 2026-12-28).
 */
@Composable
fun AppDock(
    home: DockTab,
    settings: DockTab,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    middle: List<DockTab> = emptyList(),
    actions: @Composable RowScope.() -> Unit = {},
) {
    val haptic = rememberHaptic()
    val container = dockColor()
    val tabs = listOf(home) + middle + settings
    Row(
        modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = DOCK_GAP),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The shadow is the Surface's own: clipping the Surface (as a clickable modifier would need) cuts it off.
        Surface(
            shape = RoundedCornerShape(DOCK_HEIGHT / 2), color = container, shadowElevation = 8.dp,
            // Weighted, so the round buttons beside it get their room first and the pill what's left.
            modifier = Modifier.weight(1f, fill = false).height(DOCK_HEIGHT).snowCap(DOCK_HEIGHT / 2),
        ) {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                tabs.forEachIndexed { i, t ->
                    val chosen = i == selected
                    // The chosen tab's pill fades in and its icon pops (Material 3 expressive springs).
                    val pill by animateColorAsState(
                        if (chosen) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0f),
                        effectsSpring(), label = "pill",
                    )
                    val pop by animateFloatAsState(if (chosen) 1.1f else 1f, fastSpatialSpring(), label = "pop")
                    Box(
                        // An equal share of the pill at most; the width gives way to it.
                        Modifier.weight(1f, fill = false).width(TAB_WIDTH).height(48.dp).padding(horizontal = 4.dp).clip(RoundedCornerShape(24.dp))
                            .background(pill)
                            .clickable { haptic(if (chosen) Haptic.TAP else Haptic.SELECT); onSelect(i) }
                            .semantics { contentDescription = t.label; this.selected = chosen },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.scale(pop)) {
                            Icon(
                                painterResource(t.icon), null,
                                tint = if (chosen) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            t.badge?.let { b -> Box(Modifier.align(Alignment.TopEnd).padding(start = 18.dp)) { b() } }
                        }
                    }
                }
            }
        }
        actions()
    }
}

/** A round button beside the dock's pill (Waypoint's search), in the dock's colour, with its shadow and snow. */
@Composable
fun DockButton(@DrawableRes icon: Int, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = tapped(onClick = onClick),
        shape = CircleShape, color = dockColor(), shadowElevation = 8.dp,
        modifier = modifier.size(DOCK_HEIGHT).snowCap(DOCK_HEIGHT / 2).semantics { this.contentDescription = contentDescription },
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), null) }
    }
}
