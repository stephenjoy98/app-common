package io.github.stephenjoy98.common.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.haptics.Haptic
import io.github.stephenjoy98.common.haptics.rememberHaptic
import io.github.stephenjoy98.common.theme.effectsSpring
import io.github.stephenjoy98.common.theme.fastSpatialSpring

/**
 * Material 3 expressive's connected button group, for a single choice (Light · Dark · System): separate buttons with
 * a 2 dp gap, the group's outer corners round, the inner ones small. The selected button is filled with the primary
 * colour and goes fully round; a pressed one squares off a little. Replaces `SingleChoiceSegmentedButtonRow`.
 *
 * [labels] are the options, [selected] the chosen index; [onSelect] gets the tapped index (it buzzes SELECT, or TAP
 * when it's already chosen). Less [sidePadding] beside the labels makes room for more of them. None is chosen when [selected] is -1.
 *
 * [icons] gives a label its own icon, by position (`R.drawable.ic_*`; null or missing = none), chosen or not. It takes the tick's place there.
 */
@Composable
fun ConnectedButtonGroup(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    showCheck: Boolean = true,
    sidePadding: Dp = 12.dp,
    icons: List<Int?> = emptyList(),
) {
    val haptic = rememberHaptic()
    Row(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        labels.forEachIndexed { i, label ->
            ConnectedButton(
                label = label,
                selected = i == selected,
                first = i == 0,
                last = i == labels.lastIndex,
                height = height,
                showCheck = showCheck,
                sidePadding = sidePadding,
                icon = icons.getOrNull(i),
                onClick = { haptic(if (i == selected) Haptic.TAP else Haptic.SELECT); onSelect(i) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ConnectedButton(
    label: String, selected: Boolean, first: Boolean, last: Boolean, height: Dp, showCheck: Boolean, sidePadding: Dp,
    icon: Int?, onClick: () -> Unit, modifier: Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val full = height / 2
    val inner = 8.dp
    // Outer corners round, inner small; the chosen one fully round; pressed squares off.
    fun corner(outer: Boolean): Dp = when {
        pressed -> inner
        selected || outer -> full
        else -> inner
    }
    // Corners morph on a bouncy spring, colours fade without one (Material 3 expressive motion).
    val start by animateDpAsState(corner(first), fastSpatialSpring(), label = "start")
    val end by animateDpAsState(corner(last), fastSpatialSpring(), label = "end")
    val c = MaterialTheme.colorScheme
    val container by animateColorAsState(if (selected) c.primary else c.secondaryContainer, effectsSpring(), label = "container")
    val content by animateColorAsState(if (selected) c.onPrimary else c.onSecondaryContainer, effectsSpring(), label = "content")
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end),
        color = container,
        contentColor = content,
        interactionSource = interaction,
        modifier = modifier.height(height).semantics { this.selected = selected; role = Role.RadioButton },
    ) {
        Row(Modifier.padding(horizontal = sidePadding), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            val shown = icon ?: R.drawable.ic_check.takeIf { showCheck && selected }
            if (shown != null) {
                Icon(painterResource(shown), null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
