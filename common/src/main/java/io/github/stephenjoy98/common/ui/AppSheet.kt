package io.github.stephenjoy98.common.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import io.github.stephenjoy98.common.haptics.Haptic
import io.github.stephenjoy98.common.haptics.Haptics
import io.github.stephenjoy98.common.haptics.SheetHaptics

/**
 * **Every sheet that slides up from the bottom**: Material's own, felt when it comes up and when one that is half open is
 * pulled all the way up (user, 2026-12-29: "no vibration when any sheet pulls up to view"). Never a bare `ModalBottomSheet`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    sheetGesturesEnabled: Boolean = true,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    content: @Composable ColumnScope.() -> Unit,
) {
    val context = LocalView.current.context
    SheetHaptics()
    LaunchedEffect(sheetState) {
        var was = sheetState.currentValue
        snapshotFlow { sheetState.currentValue }.collect {
            if (was == SheetValue.PartiallyExpanded && it == SheetValue.Expanded) Haptics.play(context, Haptic.SHEET)
            was = it
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismissRequest, modifier = modifier, sheetState = sheetState, sheetGesturesEnabled = sheetGesturesEnabled,
        containerColor = containerColor, dragHandle = dragHandle, content = content,
    )
}
