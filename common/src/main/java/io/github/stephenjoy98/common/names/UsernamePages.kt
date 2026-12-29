package io.github.stephenjoy98.common.names

// One username for every app: the pages, the same in each of them. Mockup in MedicRx, docs/design/username-mockup.png.

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.haptics.Haptic
import io.github.stephenjoy98.common.haptics.IndeterminateHaptics
import io.github.stephenjoy98.common.haptics.rememberHaptic
import io.github.stephenjoy98.common.haptics.tapped
import io.github.stephenjoy98.common.settings.SettingRow
import io.github.stephenjoy98.common.settings.SettingsGroup
import io.github.stephenjoy98.common.settings.SettingsGroupScope
import io.github.stephenjoy98.common.settings.section
import io.github.stephenjoy98.common.ui.AppTextField
import io.github.stephenjoy98.common.ui.ConnectedButtonGroup
import io.github.stephenjoy98.common.ui.MaterialIcon
import io.github.stephenjoy98.common.ui.SwipeSnackbarHost
import io.github.stephenjoy98.common.ui.TipIconButton
import io.github.stephenjoy98.common.ui.WideAlertDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

/** The username on the account's page (AccountPage's `own`): an offer to make one, or the one there is. */
fun SettingsGroupScope.usernameSection(name: String?, new: Boolean, onOpen: () -> Unit) =
    if (name == null) section(R.drawable.ic_alternate_email, "Create a username", "One name for all apps by @stephenjoy98", new = new, onOpen = onOpen)
    else section(R.drawable.ic_alternate_email, "@$name", "Your username in all the apps", onOpen = onOpen)

/** Why something with the service didn't work, for a snackbar. */
fun nameTrouble(e: Exception): String = if (e is IOException) "No connection. Try again later." else e.message ?: "That didn't work"

private sealed interface Look {
    data object None : Look
    data object Asking : Look
    data object Free : Look
    data class No(val why: String) : Look
    data class Unsure(val why: String) : Look
}

/** Making a username, or changing [names]' own: a page of its own with its top bar. [onClose] also comes once it's done. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsernameFormPage(names: Usernames, onClose: () -> Unit) {
    val old by names.name.collectAsState()
    // As it was when the page opened: it changes before the page is gone.
    val first by rememberSaveable { mutableStateOf(old) }
    var name by rememberSaveable { mutableStateOf(first.orEmpty()) }
    var look by remember { mutableStateOf<Look>(Look.None) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptic = rememberHaptic()
    val snackbar = remember { SnackbarHostState() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focus.requestFocus()
        // Made in another app, and not known here yet: making one now would replace it.
        if (first == null && names.refresh() && names.name.value != null) onClose()
    }
    LaunchedEffect(name) {
        look = Look.None
        if (name.isEmpty() || name == first) return@LaunchedEffect
        val wrong = Usernames.localProblem(name)
        // While it's still being typed, being short isn't a mistake.
        if (wrong != null) { if (name.length >= 3) look = Look.No(wrong); return@LaunchedEffect }
        delay(400)
        look = Look.Asking
        look = try {
            names.problem(name)?.let { Look.No(it) } ?: Look.Free
        } catch (e: IOException) {
            Look.Unsure(nameTrouble(e))
        } catch (e: NameRefused) {
            Look.Unsure(nameTrouble(e))
        }
    }
    val ready = !busy && name != first && Usernames.localProblem(name) == null && look !is Look.No
    fun take() {
        if (!ready) return
        busy = true
        scope.launch {
            try {
                names.take(name)
                haptic(Haptic.CONFIRM)
                onClose()
            } catch (e: NameRefused) {
                haptic(Haptic.REJECT)
                if (e.why in listOf("changes", "sign in", "too many")) snackbar.showSnackbar(nameTrouble(e)) else look = Look.No(nameTrouble(e))
            } catch (e: IOException) {
                haptic(Haptic.REJECT)
                snackbar.showSnackbar(nameTrouble(e))
            } finally {
                busy = false
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SwipeSnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(if (first == null) "Create a username" else "Change your username", maxLines = 1) },
                navigationIcon = { TipIconButton(R.drawable.ic_close, "Close", onClose) },
                actions = { Button(tapped { take() }, Modifier.padding(end = 12.dp), enabled = ready) { Text(if (first == null) "Create" else "Change") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background, scrolledContainerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            AppTextField(
                name, { name = it.trim().removePrefix("@").take(Usernames.MAX) }, Modifier.fillMaxWidth().padding(horizontal = 12.dp).focusRequester(focus), "Username",
                icon = R.drawable.ic_alternate_email, isError = look is Look.No, enabled = !busy,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, KeyboardType.Ascii, ImeAction.Done),
                keyboardActions = KeyboardActions { take() },
            )
            // Always as high, so the page doesn't jump with every letter.
            Row(Modifier.padding(start = 28.dp, end = 16.dp, top = 8.dp).height(24.dp), verticalAlignment = Alignment.CenterVertically) { Answer(if (busy) Look.Asking else look) }
            Small("3 to 20 letters, digits or _. Capitals make no difference.")
            if (first != null) Small("Nobody else can take @$first for 30 days, and until then you can have it back.")
            Spacer(Modifier.height(8.dp))
            SettingsGroup("Good to know") {
                tile { SettingRow(R.drawable.ic_apps, "The same in every app", "Sign in with this Google account in another of the apps, and it's there") }
                tile {
                    SettingRow(
                        R.drawable.ic_visibility, "Others only ever see ${if (Usernames.localProblem(name) == null) "@$name" else "this name"}",
                        "Not your real name, your email or your picture. Better not to use your own name here.",
                    )
                }
                tile { SettingRow(R.drawable.ic_visibility_off, "Shown only where you say so", "Having one changes nothing about what you share") }
            }
        }
    }
}

@Composable
private fun Small(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 28.dp, vertical = 4.dp))

@Composable
private fun Answer(look: Look) {
    val c = MaterialTheme.colorScheme
    val good = if (c.background.luminance() < 0.5f) Color(0xFF7BD88F) else Color(0xFF2E7D32)
    val (icon, text, color) = when (look) {
        Look.None -> return
        Look.Asking -> {
            IndeterminateHaptics()
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            return
        }
        Look.Free -> Triple(R.drawable.ic_check_circle, "Nobody has this one", good)
        is Look.No -> Triple(R.drawable.ic_error, look.why, c.error)
        is Look.Unsure -> Triple(R.drawable.ic_error, look.why, c.onSurfaceVariant)
    }
    MaterialIcon(icon, null, Modifier.size(18.dp), color)
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.padding(start = 8.dp), maxLines = 1)
}

/**
 * The page of the username there is; the app gives it a title with the name and a back arrow. [named] is what sharing in [appName]
 * starts with; [shared] says how many things it's on ("3 products"), null while that isn't known. [onDeleted] closes the page.
 */
@Composable
fun UsernameContent(
    names: Usernames, name: String, appName: String, snackbar: SnackbarHostState,
    named: Boolean, onNamed: (Boolean) -> Unit,
    shared: String?, onShared: () -> Unit, onChange: () -> Unit, onDeleted: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptic = rememberHaptic()
    var asking by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    Text("Your username in all the apps", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 28.dp, bottom = 8.dp))
    SettingsGroup("When you share something") {
        tile {
            Column(Modifier.padding(16.dp)) {
                Text("Share as", style = MaterialTheme.typography.bodyLarge)
                ShareAs(name, named, onNamed, Modifier.padding(vertical = 10.dp))
                Text("What $appName starts with. You can choose each time.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    SettingsGroup(null) { section(R.drawable.ic_list_alt, "Shared as @$name", if (shared == null) "Take your name off any of them" else "$shared. Take your name off any of them.", onOpen = onShared) }
    Spacer(Modifier.height(14.dp))
    SettingsGroup(null) {
        section(R.drawable.ic_edit, "Change it", "Also on what you've shared already", onOpen = onChange)
        tile { SettingRow(R.drawable.ic_delete, "Delete it", "What you shared stays, as anonymous", enabled = !busy, onClick = { haptic(Haptic.WARNING); asking = true }) }
    }
    if (busy) IndeterminateHaptics()
    if (asking) WideAlertDialog(
        onDismiss = { asking = false }, title = "Delete @$name?",
        text = { Text("It comes off everything you shared, in all the apps. For 30 days nobody else can take it, and you can have it back, but not on what it was on.") },
        confirm = {
            TextButton(onClick = tapped {
                asking = false
                busy = true
                scope.launch {
                    try {
                        names.delete()
                        haptic(Haptic.REJECT)
                        onDeleted()
                    } catch (e: NameRefused) {
                        haptic(Haptic.REJECT)
                        snackbar.showSnackbar(nameTrouble(e))
                    } catch (e: IOException) {
                        haptic(Haptic.REJECT)
                        snackbar.showSnackbar(nameTrouble(e))
                    } finally {
                        busy = false
                    }
                }
            }) { Text("Delete") }
        },
        dismiss = { TextButton(onClick = tapped { asking = false }) { Text("Cancel") } },
    )
}

/** Anonymous, or as @[name]: the two buttons wherever something is shared. Say under them what the name gives away there. */
@Composable
fun ShareAs(name: String, named: Boolean, onNamed: (Boolean) -> Unit, modifier: Modifier = Modifier) =
    ConnectedButtonGroup(listOf("Anonymous", "@$name"), if (named) 1 else 0, { onNamed(it == 1) }, modifier.fillMaxWidth())
