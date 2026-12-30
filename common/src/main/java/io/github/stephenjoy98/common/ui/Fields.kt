package io.github.stephenjoy98.common.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.haptics.tapped

/** The corners of every text box. */
val FieldShape: Shape = RoundedCornerShape(14.dp)

/**
 * The background of a text box: the cards' colour on a page. Dialogs and bottom sheets are that colour themselves in the
 * light theme, so there, and with [onCard] for a box on a card, it's the next shade.
 */
@Composable
fun fieldColor(onCard: Boolean = inPopup()): Color =
    if (onCard) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainer

/** Whether this is drawn in a dialog or a bottom sheet: both have a window of their own, whose view's parent says so. */
@Composable
private fun inPopup(): Boolean = LocalView.current.parent is DialogWindowProvider

/**
 * Puts the background back under a label that sits in the outline. Material cuts the outline away there, and the background
 * with it, which leaves a notch in the page's colour. Only the label's lower half is in the box, so only that is filled; while
 * the box is empty and the label lies inside it, this is the same colour as what's behind it. A box of its own with a label
 * ([OutlinedTextField] with [fieldColors]) needs this on the label's text too.
 */
fun Modifier.fillNotch(container: Color): Modifier = drawBehind {
    // Material's cut is 4 dp wider than the label on both sides.
    val side = 4.dp.toPx()
    drawRect(container, Offset(-side, size.height / 2), Size(size.width + 2 * side, size.height / 2))
}

/** The colours of a text box: filled with [container], with its outline. [accent] colours the outline, the label and the note. */
@Composable
fun fieldColors(container: Color = fieldColor(), accent: Color? = null): TextFieldColors {
    val base = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = container, unfocusedContainerColor = container, disabledContainerColor = container, errorContainerColor = container,
    )
    return if (accent == null) base else base.copy(
        focusedIndicatorColor = accent, unfocusedIndicatorColor = accent, focusedLabelColor = accent, unfocusedLabelColor = accent,
        focusedSupportingTextColor = accent, unfocusedSupportingTextColor = accent,
    )
}

/**
 * The text box of every app: an outline with the label in it, and a background (mockup in MedicRx,
 * `docs/design/filled-fields-mockup.png`, A). [hint] shows while it's empty, [note] under it; [problem] takes the note's
 * place and turns the box red. [lines] is the most it grows to; with only [minLines] it grows with its text. [suffix] is a unit
 * after the text ("km"). [accent] marks one that needs attention without being wrong. For a search, use [SearchField].
 */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    hint: String? = null,
    note: String? = null,
    problem: String? = null,
    @DrawableRes icon: Int? = null,
    end: (@Composable () -> Unit)? = null,
    lines: Int = 1,
    minLines: Int = 1,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    isError: Boolean = problem != null,
    accent: Color? = null,
    container: Color = fieldColor(),
    textStyle: TextStyle = LocalTextStyle.current,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    interactionSource: MutableInteractionSource? = null,
    suffix: String? = null,
) = OutlinedTextField(
    value = value, onValueChange = onValueChange, modifier = modifier, enabled = enabled, readOnly = readOnly, isError = isError, textStyle = textStyle,
    label = label?.let { { Text(it, Modifier.fillNotch(container)) } },
    placeholder = hint?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
    leadingIcon = icon?.let { { Icon(painterResource(it), null) } }, trailingIcon = end,
    suffix = suffix?.let { { Text(it) } },
    supportingText = (problem ?: note)?.let { { Text(it) } },
    singleLine = lines == 1 && minLines == 1, minLines = minLines,
    maxLines = if (lines == 1 && minLines > 1) Int.MAX_VALUE else maxOf(lines, minLines),
    keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, interactionSource = interactionSource,
    shape = FieldShape, colors = fieldColors(container, accent),
)

/**
 * The search bar of every app, as in Waypoint: a filled pill without an outline or a label, with a cross once there's
 * something in it. [hint] says what it looks through ("Search recipes, ingredients, authors"). Hiding the keyboard also leaves
 * the bar: Android keeps the focus in it, so the cursor would go on blinking and the keyboard come back with the app.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchField(
    query: String,
    onQuery: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    container: Color = if (inPopup()) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerHigh,
    onSearch: (() -> Unit)? = null,
) {
    // Where the focus goes when the bar lets go of it: a place around the bar that shows nothing. Just clearing the focus isn't
    // enough: after typing on a real keyboard Android gives it to the first thing that can have it, which is the bar again.
    // It only takes the focus then, so a caller's own FocusRequester in [modifier] still reaches the bar.
    val aside = remember { FocusRequester() }
    var letGo by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val keyboard = WindowInsets.isImeVisible
    var hadKeyboard by remember { mutableStateOf(false) }
    LaunchedEffect(keyboard) {
        // Only when it goes away: at first it isn't there yet, and with a real keyboard it never is.
        if (hadKeyboard && !keyboard && focused) {
            letGo = true
            aside.requestFocus()
        }
        hadKeyboard = keyboard
    }
    TextField(
        value = query, onValueChange = onQuery, modifier = modifier.focusRequester(aside).focusProperties { canFocus = letGo }.focusTarget()
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) letGo = false }.fillMaxWidth(),
        singleLine = true, shape = RoundedCornerShape(28.dp),
        placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_search), null) },
        trailingIcon = if (query.isEmpty()) null else ({
            IconButton(onClick = tapped { onQuery("") }) { Icon(painterResource(R.drawable.ic_close), "Clear") }
        }),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = if (onSearch == null) KeyboardActions.Default else KeyboardActions(onSearch = { onSearch() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = container, unfocusedContainerColor = container,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}
