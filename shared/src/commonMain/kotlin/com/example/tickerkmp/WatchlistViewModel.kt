package com.example.tickerkmp

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** At most four UI updates per second, however fast trades arrive. */
private const val PUBLISH_INTERVAL_MILLIS = 250L

/**
 * A plain Kotlin class, not an Android ViewModel: nothing manages its lifecycle for us.
 * The owner calls [start], and [close] when finished (Swift's ARC does not cancel coroutines).
 */
class WatchlistViewModel internal constructor(
    private val repository: MarketRepository,
    dispatcher: CoroutineDispatcher,
) {
    /** Swift boundary: `WatchlistViewModel(repository:)`. */
    constructor(repository: MarketRepository) : this(repository, Dispatchers.Default)

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private var feedJob: Job? = null

    private val _state = MutableStateFlow<WatchlistState>(WatchlistState.Loading)

    /*
     * Swift boundary: SKIE exports this as `SkieSwiftStateFlow<WatchlistState>`, an AsyncSequence:
     *     for await state in viewModel.state { ... }
     * `.value` is readable synchronously. The sequence never ends; cancel the Swift Task to stop.
     */
    val state: StateFlow<WatchlistState> = _state.asStateFlow()

    // replay = 0: an event emitted while nobody is collecting is dropped.
    private val _events = MutableSharedFlow<MarketEvent>(
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** Swift boundary: `for await event in viewModel.events`. */
    val events: SharedFlow<MarketEvent> = _events.asSharedFlow()

    /** Starts the live feed. Safe to call repeatedly. Call from the main thread. */
    fun start() {
        if (feedJob?.isActive == true) return
        feedJob = scope.launch {
            try {
                runFeed()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                platformLog("WatchlistViewModel", "Feed failed: $e")
                _state.value = WatchlistState.Error(e.message ?: "Unexpected error")
            }
        }
    }

    /** Restarts the feed after [WatchlistState.Error]. */
    fun retry() {
        feedJob?.cancel()
        feedJob = null
        _state.value = WatchlistState.Loading
        start()
    }

    private suspend fun runFeed() = coroutineScope {
        val prices = MutableStateFlow<Map<String, TickerPrice>>(emptyMap())

        // StateFlow conflates: while this collector sleeps, only the newest map is kept.
        launch {
            prices.filter { it.isNotEmpty() }.collect { latest ->
                _state.value = WatchlistState.Loaded(repository.symbols.mapNotNull(latest::get))
                delay(PUBLISH_INTERVAL_MILLIS)
            }
        }

        var connected: Boolean? = null // null until the first success or failure
        repository.priceFeed().collect { update ->
            when (update) {
                is FeedUpdate.Live -> {
                    if (connected == false) _events.emit(MarketEvent.ConnectionRestored)
                    connected = true
                    val (symbol, price) = update.trade
                    prices.update { it + (symbol to TickerPrice(symbol, price, PriceSource.LIVE)) }
                }

                is FeedUpdate.Offline -> {
                    // Report each outage once, not once per retry.
                    if (connected != false) _events.emit(MarketEvent.ConnectionLost(update.reason))
                    connected = false
                    prices.update { current ->
                        repository.symbols.associateWith { symbol ->
                            val known = current[symbol]
                            if (known == null || known.source == PriceSource.MOCK) {
                                TickerPrice(symbol, MockMarketData.price(symbol), PriceSource.MOCK)
                            } else {
                                known.copy(source = PriceSource.STALE)
                            }
                        }
                    }
                }
            }
        }
    }

    /*
     * Swift boundary: SKIE turns this into `try await viewModel.loadCandles(symbol:)`, and
     * cancelling the Swift Task cancels the Kotlin coroutine.
     */
    @Throws(CandleLoadException::class, CancellationException::class)
    suspend fun loadCandles(symbol: String): CandleSeries = repository.loadCandles(symbol)

    /** Cancels all work and releases the HTTP client. The instance cannot be reused. */
    fun close() {
        scope.cancel()
        repository.close()
    }
}
