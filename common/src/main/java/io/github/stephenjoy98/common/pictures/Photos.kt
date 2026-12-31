package io.github.stephenjoy98.common.pictures

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import kotlin.math.max

/*
 * Getting a picture from the person: from the camera, their photos or Google Images. From MedicRx (its ui/PictureSheets.kt; look approved there 2026-12-28).
 * What comes out is a bitmap; keeping it is the app's own.
 */

/** Hands the camera app the one file it may write a photo to. In app-common's manifest, so apps don't declare anything. */
class PhotoProvider : FileProvider()

/** Photos on their way through; each is deleted once it has been read. */
private fun folder(context: Context) = File(context.cacheDir, "common-pictures")

/** Left behind when Android closed the app while the camera was open. */
private const val LEFTOVER_MS = 24 * 60 * 60 * 1000L

/**
 * A photo from the camera or from the phone's own.
 *
 * @property picture one that was taken or chosen, upright, ready for [io.github.stephenjoy98.common.crop.PictureCropSheet]; null until then
 * @property problem why there is none, in words for the person; null if nothing went wrong
 * @property take opens the phone's camera app
 * @property choose opens Android's photo picker, which needs no permission
 * @property forget call it when the picture has been used or put aside
 */
class Photos(val picture: Bitmap?, val problem: String?, val take: () -> Unit, val choose: () -> Unit, val forget: () -> Unit)

/**
 * The camera and the photo picker, for [PictureSheet] or a page of the app's own. Pictures are at most [maxSide] pixels on their longer side.
 *
 * The camera permission is asked for only in apps that have it in their manifest: Android then wants it even to open the camera app. Other apps don't need it.
 */
@Composable
fun rememberPhotos(maxSide: Int = 1440): Photos {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var picture by remember { mutableStateOf<Bitmap?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    // Where the camera app puts its photo. Saved, as Android may restart the page while the camera is open.
    var photo by rememberSaveable { mutableStateOf<String?>(null) }

    fun read(then: () -> Unit = {}, open: () -> InputStream?) = scope.launch {
        picture = withContext(Dispatchers.IO) { runCatching { uprightPicture(maxSide, open) }.getOrNull().also { then() } }
        problem = if (picture == null) "Android can't read that picture" else null
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) read { context.contentResolver.openInputStream(uri) } }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        photo?.let(::File)?.let { f -> if (ok) read({ f.delete() }) { f.inputStream() } else f.delete() }
        photo = null
    }
    fun shoot() {
        val dir = folder(context).apply { mkdirs() }
        dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > LEFTOVER_MS) it.delete() }
        val f = File(dir, "photo-${System.nanoTime()}.jpg")
        photo = f.path
        problem = null
        try { camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.common.pictures", f)) }
        catch (_: ActivityNotFoundException) { photo = null; problem = "There's no camera app on this phone" }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) shoot() else problem = "The camera is off for ${context.applicationInfo.loadLabel(context.packageManager)}, in Android's settings"
    }
    return Photos(
        picture, problem,
        take = { if (mustAskForCamera(context)) ask.launch(Manifest.permission.CAMERA) else shoot() },
        choose = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        forget = { picture = null },
    )
}

/** Whether the app has the camera permission in its manifest but hasn't been given it. One that doesn't name it must not ask: Android would just refuse. */
internal fun mustAskForCamera(context: Context): Boolean {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) return false
    val named = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions
    return named != null && Manifest.permission.CAMERA in named
}

/**
 * The picture that [open] gives, turned upright and at most [maxSide] pixels on its longer side (never enlarged), or null if it isn't one. [open] is called up
 * to three times: for the size, the pixels and which way up it is. Not on the main thread.
 */
fun uprightPicture(maxSide: Int, open: () -> InputStream?): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    (open() ?: return null).use { BitmapFactory.decodeStream(it, null, bounds) }
    val long = max(bounds.outWidth, bounds.outHeight)
    if (long <= 0) return null
    // Only halves while decoding, so a large photo never fills the memory; the rest is done exactly below.
    var sample = 1
    while (long / (sample * 2) >= maxSide) sample *= 2
    val read = open()?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
    val exif = runCatching { open()?.use { ExifInterface(it) } }.getOrNull()
    val scale = maxSide.toFloat() / max(read.width, read.height)
    val place = Matrix().apply {
        if (scale < 1f) postScale(scale, scale)
        if (exif?.isFlipped == true) postScale(-1f, 1f)
        exif?.rotationDegrees?.takeIf { it != 0 }?.let { postRotate(it.toFloat()) }
    }
    if (place.isIdentity) return read
    return Bitmap.createBitmap(read, 0, 0, read.width, read.height, place, true).also { if (it != read) read.recycle() }
}
