package com.example.tickerkmp

import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.io.IOException
import kotlin.time.Duration.Companion.seconds

internal sealed interface FeedUpdate {
    data class Live(val trade: Trade) : FeedUpdate

    data class Offline(val reason: String) : FeedUpdate
}

private val RETRY_DELAY = 5.seconds
private const val CANDLE_INTERVAL = "1h"
private const val CANDLE_LIMIT = 100

class MarketRepository internal constructor(private val source: MarketDataSource) {

    /*
     * Swift boundary: `MarketRepository(simulateOffline: false)`.
     * Kotlin default argument values are not visible from Swift, so none is declared.
     */
    constructor(simulateOffline: Boolean) : this(
        if (simulateOffline) OfflineDataSource() else BinanceDataSource(),
    )

    val symbols: List<String> = listOf("BTCUSDT", "ETHUSDT")

    /** Endless feed: reports each disconnect, then retries after a delay. */
    internal fun priceFeed(): Flow<FeedUpdate> =
        source.trades(symbols)
            .map<Trade, FeedUpdate> { FeedUpdate.Live(it) }
            .retryWhen { cause, _ ->
                // Only network failures are retried. Anything else is a bug and propagates.
                if (cause !is IOException && cause !is ResponseException) return@retryWhen false
                platformLog("MarketRepository", "Trade stream failed: ${cause.message}")
                emit(FeedUpdate.Offline(cause.message ?: "Network unavailable"))
                delay(RETRY_DELAY)
                true
            }

    /**
     * The last 100 hourly candles. Falls back to mock data if Binance cannot be reached.
     *
     * Swift boundary: `try await loadCandles(symbol:)`. @Throws is essential. Only the listed
     * exception types become Swift errors; any other exception that escapes to Swift
     * terminates the app. CancellationException maps to Swift task cancellation.
     */
    @Throws(CandleLoadException::class, CancellationException::class)
    suspend fun loadCandles(symbol: String): CandleSeries {
        if (symbol !in symbols) throw CandleLoadException("Unsupported symbol: $symbol")
        return try {
            CandleSeries(symbol, source.klines(symbol, CANDLE_INTERVAL, CANDLE_LIMIT), isMock = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            mockSeries(symbol, e)
        } catch (e: ResponseException) {
            // 400 means our request is wrong. Other statuses (429, 451, 5xx) mean "unavailable".
            if (e.response.status.value == 400) throw CandleLoadException("Binance rejected the request", e)
            mockSeries(symbol, e)
        } catch (e: IllegalArgumentException) {
            // Covers SerializationException and NumberFormatException.
            throw CandleLoadException("Could not read the Binance response", e)
        }
    }

    private fun mockSeries(symbol: String, cause: Exception): CandleSeries {
        platformLog("MarketRepository", "Using mock candles for $symbol: ${cause.message}")
        return CandleSeries(symbol, MockMarketData.candles(symbol, CANDLE_LIMIT), isMock = true)
    }

    internal fun close() = source.close()
}
