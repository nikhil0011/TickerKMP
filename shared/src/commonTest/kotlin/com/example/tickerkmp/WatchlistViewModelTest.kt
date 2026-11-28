package com.example.tickerkmp

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

internal class FakeSource(private val feed: (attempt: Int) -> Flow<Trade>) : MarketDataSource {
    private var attempts = 0

    override suspend fun klines(symbol: String, interval: String, limit: Int): List<Candle> = emptyList()

    override fun trades(symbols: List<String>): Flow<Trade> = flow { feed(attempts++).collect { emit(it) } }
}

@OptIn(ExperimentalCoroutinesApi::class)
class WatchlistViewModelTest {

    private fun TestScope.viewModel(feed: (Int) -> Flow<Trade>) =
        WatchlistViewModel(MarketRepository(FakeSource(feed)), StandardTestDispatcher(testScheduler))

    private fun TestScope.record(viewModel: WatchlistViewModel): List<MarketEvent> {
        val events = mutableListOf<MarketEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.collect(events::add) }
        return events
    }

    private fun WatchlistViewModel.prices() = assertIs<WatchlistState.Loaded>(state.value).prices

    @Test
    fun startsLoadingThenShowsLivePricesInWatchlistOrder() = runTest {
        val viewModel = viewModel {
            flow {
                emit(Trade("ETHUSDT", 2.0))
                emit(Trade("BTCUSDT", 1.0))
                awaitCancellation()
            }
        }
        assertEquals(WatchlistState.Loading, viewModel.state.value)

        viewModel.start()
        advanceTimeBy(300)

        assertEquals(
            listOf(
                TickerPrice("BTCUSDT", 1.0, PriceSource.LIVE),
                TickerPrice("ETHUSDT", 2.0, PriceSource.LIVE),
            ),
            viewModel.prices(),
        )
        viewModel.close()
    }

    @Test
    fun offlineShowsMockPricesAndReportsOneEventPerOutage() = runTest {
        val viewModel = viewModel { flow { throw IOException("no network") } }
        val events = record(viewModel)

        viewModel.start()
        advanceTimeBy(20_000) // several retries

        assertEquals(listOf<MarketEvent>(MarketEvent.ConnectionLost("no network")), events)
        assertEquals(listOf(PriceSource.MOCK, PriceSource.MOCK), viewModel.prices().map { it.source })
        viewModel.close()
    }

    @Test
    fun disconnectKeepsLastLivePriceAsStaleThenRecovers() = runTest {
        val viewModel = viewModel { attempt ->
            flow {
                if (attempt == 0) {
                    emit(Trade("BTCUSDT", 1.0))
                    throw IOException("dropped")
                }
                emit(Trade("BTCUSDT", 3.0))
                awaitCancellation()
            }
        }
        val events = record(viewModel)

        viewModel.start()
        advanceTimeBy(1_000)
        assertEquals(listOf(PriceSource.STALE, PriceSource.MOCK), viewModel.prices().map { it.source })
        assertEquals(1.0, viewModel.prices().first().price)

        advanceTimeBy(5_000)
        assertEquals(TickerPrice("BTCUSDT", 3.0, PriceSource.LIVE), viewModel.prices().first())
        assertEquals(
            listOf(MarketEvent.ConnectionLost("dropped"), MarketEvent.ConnectionRestored),
            events,
        )
        viewModel.close()
    }

    @Test
    fun unexpectedFailureBecomesErrorAndRetryRecovers() = runTest {
        val viewModel = viewModel { attempt ->
            flow {
                if (attempt == 0) error("bad payload")
                emit(Trade("BTCUSDT", 1.0))
                awaitCancellation()
            }
        }

        viewModel.start()
        runCurrent()
        assertEquals(WatchlistState.Error("bad payload"), viewModel.state.value)

        viewModel.retry()
        advanceTimeBy(300)
        assertIs<WatchlistState.Loaded>(viewModel.state.value)
        viewModel.close()
    }
}
