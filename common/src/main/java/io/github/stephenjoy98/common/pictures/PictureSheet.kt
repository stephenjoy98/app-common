package io.github.stephenjoy98.common.pictures

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.stephenjoy98.common.R
import io.github.stephenjoy98.common.crop.CropShape
import io.github.stephenjoy98.common.crop.CropWords
import io.github.stephenjoy98.common.crop.PictureCropSheet
import io.github.stephenjoy98.common.settings.SettingRow
import io.github.stephenjoy98.common.settings.tileShape
import io.github.stephenjoy98.common.ui.AppSheet

/**
 * The ways to give something a picture: take a photo, find one on Google Images, choose one of the phone's, whatever the app adds, or take the picture away.
 * A photo is then fitted in a frame, and [onUse] gets the result, on a background thread, to be saved right there. Then comes [onDone], and the sheet closes.
 *
 * @param title such as "Picture of Ibuprofen"
 * @param line what the picture is for, under the title
 * @param onSearch opens [FindPicturePage], a page of the app's own stack; the sheet closes first. Null for no search
 * @param searchOff why there's nothing to search for yet ("Type its name first"): shown in the row, which is then off
 * @param photoNote what to photograph, under "Take a photo"
 * @param more rows of the app's own ([SettingRow]s), after the ones here. They close the sheet themselves
 * @param onRemove takes the picture away; null when there is none
 * @param shape the frame; [longSide], [words], [mayShrink] and [worked] too are as in [PictureCropSheet]
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PictureSheet(
    title: String,
    onDismiss: () -> Unit,
    onUse: (Bitmap) -> Unit,
    onDone: () -> Unit = {},
    line: String? = null,
    onSearch: (() -> Unit)? = null,
    searchOff: String? = null,
    photoNote: String? = null,
    more: List<@Composable () -> Unit> = emptyList(),
    onRemove: (() -> Unit)? = null,
    shape: CropShape = CropShape.Square,
    longSide: Int = 800,
    words: CropWords = CropWords(),
    mayShrink: Boolean = true,
    worked: () -> Boolean = { true },
) {
    val from = rememberPhotos()
    val under = from.problem ?: line
    AppSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = if (under == null) 14.dp else 0.dp))
            if (under != null) Text(
                under, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp, bottom = 14.dp),
                color = if (from.problem == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
            val rows = buildList<@Composable () -> Unit> {
                add { SettingRow(R.drawable.ic_photo_camera, "Take a photo", photoNote, chevron = true, onClick = from.take) }
                if (onSearch != null) add {
                    SettingRow(
                        R.drawable.ic_image_search, "Find on Google Images", searchOff ?: "Press and hold a picture to use it", enabled = searchOff == null,
                        chevron = true, onClick = if (searchOff != null) null else ({ onDismiss(); onSearch() }),
                    )
                }
                add { SettingRow(R.drawable.ic_photo_library, "Choose from your photos", chevron = true, onClick = from.choose) }
                addAll(more)
                if (onRemove != null) add { SettingRow(R.drawable.ic_delete, "Remove the picture", onClick = { onRemove(); onDismiss() }) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                rows.forEachIndexed { i, row -> Surface(color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = tileShape(i, rows.size, 24.dp), modifier = Modifier.fillMaxWidth()) { row() } }
            }
        }
    }
    from.picture?.let { picture ->
        PictureCropSheet(
            picture, onDismiss = from.forget, onUse = onUse, onDone = { from.forget(); onDone(); onDismiss() },
            shape = shape, longSide = longSide, words = words, mayShrink = mayShrink, worked = worked,
        )
    }
}
