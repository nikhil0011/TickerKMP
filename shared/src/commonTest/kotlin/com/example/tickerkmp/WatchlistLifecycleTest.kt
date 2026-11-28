package com.example.tickerkmp

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class WatchlistLifecycleTest {

    private fun TestScope.viewModel(source: MarketDataSource) =
        WatchlistViewModel(MarketRepository(source), StandardTestDispatcher(testScheduler))

    /** Emits a new BTC price every 10 ms, forever. */
    private fun ticking(): Flow<Trade> = flow {
        var price = 0.0
        while (true) {
            emit(Trade("BTCUSDT", ++price))
            delay(10)
        }
    }

    @Test
    fun closeCancelsTheFeed() = runTest {
        var starts = 0
        var cancelled = false
        val viewModel = viewModel(
            FakeSource {
                starts++
                ticking().onCompletion { cancelled = true }
            },
        )
        viewModel.start()
        advanceTimeBy(600)
        val stateAtClose = viewModel.state.value

        viewModel.close()
        runCurrent()
        assertTrue(cancelled)

        viewModel.start() // a closed instance cannot be restarted
        advanceTimeBy(10_000)
        assertEquals(1, starts)
        assertEquals(stateAtClose, viewModel.state.value)
    }

    @Test
    fun oneLostEventPerOutageAndRestoredOnlyAfterAnOutage() = runTest {
        val viewModel = viewModel(
            FakeSource { attempt ->
                flow {
                    when (attempt) {
                        0 -> { // first connection: no "restored" event
                            emit(Trade("BTCUSDT", 1.0))
                            emit(Trade("BTCUSDT", 2.0))
                            throw IOException("first outage")
                        }
                        1, 2 -> throw IOException("retry $attempt") // same outage
                        3 -> {
                            emit(Trade("BTCUSDT", 3.0))
                            emit(Trade("BTCUSDT", 4.0))
                            throw IOException("second outage")
                        }
                        else -> {
                            emit(Trade("BTCUSDT", 5.0))
                            awaitCancellation()
                        }
                    }
                }
            },
        )
        val events = mutableListOf<MarketEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.collect(events::add) }

        viewModel.start()
        advanceTimeBy(60_000)

        assertEquals(
            listOf(
                MarketEvent.ConnectionLost("first outage"),
                MarketEvent.ConnectionRestored,
                MarketEvent.ConnectionLost("second outage"),
                MarketEvent.ConnectionRestored,
            ),
            events,
        )
        viewModel.close()
    }

    @Test
    fun firstPriceWaitsForTheFirstTick() = runTest {
        val viewModel = viewModel(
            FakeSource {
                flow {
                    emit(Trade("BTCUSDT", 1.0))
                    awaitCancellation()
                }
            },
        )
        viewModel.start()

        advanceTimeBy(250) // runs everything scheduled before t = 250
        assertEquals(WatchlistState.Loading, viewModel.state.value)

        runCurrent() // the tick at t = 250
        assertIs<WatchlistState.Loaded>(viewModel.state.value)
        viewModel.close()
    }

    @Test
    fun stateUpdatesAtMostOncePer250Milliseconds() = runTest {
        val viewModel = viewModel(FakeSource { ticking() })
        val publishedAt = mutableListOf<Long>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.state.collect { if (it is WatchlistState.Loaded) publishedAt += currentTime }
        }

        viewModel.start()
        advanceTimeBy(2_001) // about 200 trades

        val gaps = publishedAt.zipWithNext { earlier, later -> later - earlier }
        assertTrue(gaps.all { it >= 250 }, "Gaps were $gaps")
        // And it keeps publishing: throttled, not stalled.
        assertTrue(publishedAt.size >= 8, "Published at $publishedAt")
        viewModel.close()
    }
}
