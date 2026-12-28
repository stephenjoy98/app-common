package io.github.stephenjoy98.common.ui

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import io.github.stephenjoy98.common.haptics.Haptic
import io.github.stephenjoy98.common.haptics.rememberHaptic

/** A snackbar host whose snackbars (Undo bars and the like) can be swiped away sideways, as in Google's apps. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeSnackbarHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(state, modifier) { data ->
        key(data) {
            val haptic = rememberHaptic()
            // Its button (Undo) and its cross buzz like every other button.
            val felt = remember(data) {
                object : SnackbarData by data {
                    override fun performAction() { haptic(Haptic.TAP); data.performAction() }
                    override fun dismiss() { haptic(Haptic.TAP); data.dismiss() }
                }
            }
            val swipe = rememberSwipeToDismissBoxState()
            LaunchedEffect(swipe.currentValue) {
                if (swipe.currentValue != SwipeToDismissBoxValue.Settled) { haptic(Haptic.SELECT); data.dismiss() }
            }
            SwipeToDismissBox(state = swipe, backgroundContent = {}) { Snackbar(felt) }
        }
    }
}
