package io.github.stephenjoy98.common.haptics

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

/** A button must act on what the page shows now, not on what it showed when it opened. */
class LatestHandlerTest {
    private val typed = mutableStateOf("")
    private var saved: String? = null
    private lateinit var click: State<() -> Unit>

    @Composable
    private fun WithReference() {
        val text = typed.value
        fun save() { saved = text }
        click = rememberLatest(::save)
    }

    @Composable
    private fun WithLambda() {
        val text = typed.value
        click = rememberLatest { saved = text }
    }

    @Test fun aReferenceToALocalFunctionIsTheLatest() = check { WithReference() }

    @Test fun aLambdaIsTheLatest() = check { WithLambda() }

    /** Shows [page], types into it, and clicks. */
    private fun check(page: @Composable () -> Unit) = runBlocking(Dispatchers.Unconfined) {
        val clock = BroadcastFrameClock()
        val recomposer = Recomposer(coroutineContext + clock)
        val running = launch(clock) { recomposer.runRecomposeAndApplyChanges() }
        val composition = Composition(NoNodes, recomposer)
        composition.setContent(page)
        typed.value = "80"
        Snapshot.sendApplyNotifications()
        repeat(3) { yield(); clock.sendFrame(it.toLong()) }
        click.value()
        assertEquals("80", saved)
        composition.dispose()
        recomposer.cancel()
        running.cancel()
    }

    private object NoNodes : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
}
