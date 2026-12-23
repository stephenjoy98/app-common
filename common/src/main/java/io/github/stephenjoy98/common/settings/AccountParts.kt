package io.github.stephenjoy98.common.settings

// The parts of a Google account that are the same in every app with a backup. app-common knows nothing of Firebase: the
// app signs in and out itself, and hands over the name, the email and the picture's address.

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.BitmapFactory
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.stephenjoy98.common.haptics.Haptic
import io.github.stephenjoy98.common.haptics.rememberHaptic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** The name to show for an account: its own, else its email. */
fun accountName(name: String?, email: String?): String = name?.ifBlank { null } ?: email?.ifBlank { null } ?: "Your account"

/** The letter shown until there's a picture, or if the account has none. */
fun accountInitial(name: String?, email: String?): String = accountName(name, email).take(1).uppercase()

/**
 * The account's picture from [url] (Firebase's `photoUrl`), null while it loads and if there is none. It's downloaded
 * once and kept in the cache folder, so Settings doesn't ask for it each time and has it without a connection.
 */
@Composable
fun rememberAccountPicture(url: String?): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    val picture by produceState<ImageBitmap?>(null, url) { value = url?.let { loadPicture(context, it) } }
    return picture
}

private fun pictures(context: Context) = File(context.cacheDir, "account")

private suspend fun loadPicture(context: Context, url: String): ImageBitmap? = withContext(Dispatchers.IO) {
    // Named after the address, so another account, or a new picture, never shows the old one.
    val file = File(pictures(context), "${url.hashCode()}.img")
    runCatching {
        if (!file.exists()) {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            val bytes = try {
                connection.inputStream.use { it.readBytes() }
            } finally {
                connection.disconnect()
            }
            forgetAccountPicture(context)
            pictures(context).mkdirs()
            // In one step, so a download that is cut short leaves no half picture behind.
            val part = File(pictures(context), "part")
            part.writeBytes(bytes)
            part.renameTo(file)
        }
        BitmapFactory.decodeFile(file.path)?.asImageBitmap()
    }.getOrNull()
}

/** Deletes the downloaded picture. Call it when the person signs out. */
fun forgetAccountPicture(context: Context) {
    pictures(context).deleteRecursively()
}

/** The top of the account's page: the picture, the name and the email, in the middle. */
@Composable
fun AccountHeader(name: String?, email: String?, pictureUrl: String?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AccountPicture(rememberAccountPicture(pictureUrl), accountInitial(name, email), 76.dp)
        Text(accountName(name, email), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 12.dp))
        if (!email.isNullOrBlank() && !name.isNullOrBlank()) {
            Text(email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The account's row in Settings for someone signed in; [inside] names what its page holds, such as "Backup". */
@Composable
fun SignedInRow(name: String?, email: String?, pictureUrl: String?, inside: String, onOpen: () -> Unit) =
    AccountRow(accountName(name, email), inside, onOpen, rememberAccountPicture(pictureUrl), accountInitial(name, email))

/**
 * The account's row in Settings for someone signed out: tapping it signs in. [why] says what it's good for. With
 * [possible] false (a build without its Firebase project) it says so and can't be tapped. [signIn] is the app's own; a
 * failure is shown in [snackbar], but not when the person closed Google's sheet.
 */
@Composable
fun SignInRow(possible: Boolean, why: String, snackbar: SnackbarHostState, signIn: suspend (Activity) -> Unit, onSignedIn: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = rememberHaptic()
    var busy by remember { mutableStateOf(false) }
    AccountRow(
        if (possible) "Sign in with Google" else "No backup in this build",
        if (possible) why else "It was built without the Firebase project",
        busy = busy, onClick = if (!possible) null else ({
            val activity = context.activity()
            if (activity != null) {
                busy = true
                scope.launch {
                    val error = try {
                        signIn(activity)
                        null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        e
                    } finally {
                        busy = false
                    }
                    when {
                        error == null -> { haptic(Haptic.CONFIRM); onSignedIn() }
                        // By name, as app-common doesn't include the library it comes from.
                        error.javaClass.simpleName == "GetCredentialCancellationException" -> Unit
                        else -> { haptic(Haptic.REJECT); snackbar.showSnackbar("Couldn't sign in: ${error.message ?: error.javaClass.simpleName}") }
                    }
                }
            }
        }),
    )
}

/** The activity this is drawn in: Google's sign-in sheet needs one, and a themed context only wraps it. */
private fun Context.activity(): Activity? {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

/** The Backup row's line on the account's page: when the last one was ([last] in milliseconds, 0 for never). */
fun backupStatus(last: Long): String = when {
    last == 0L -> "Not backed up yet"
    System.currentTimeMillis() - last < DateUtils.MINUTE_IN_MILLIS -> "Last backup just now"
    else -> "Last backup " + DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString().replaceFirstChar(Char::lowercase)
}
