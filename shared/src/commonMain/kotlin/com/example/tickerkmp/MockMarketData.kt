package com.example.tickerkmp

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** Bundled sample data used when the network is unavailable. These are not market prices. */
internal object MockMarketData {
    // Fixed timestamp so the series is identical on every run.
    private const val START_MILLIS = 1_735_689_600_000L // 2025-01-01T00:00:00Z
    private const val HOUR_MILLIS = 3_600_000L

    private val basePrices = mapOf("BTCUSDT" to 99_999.0, "ETHUSDT" to 3_000.0)

    fun price(symbol: String): Double = basePrices.getValue(symbol)

    /** A seeded random walk: every candle opens where the previous one closed. */
    fun candles(symbol: String, count: Int): List<Candle> {
        val random = Random(symbol.hashCode())
        var previousClose = price(symbol)
        return List(count) { index ->
            val open = previousClose
            val close = open * (1 + random.nextDouble(-0.008, 0.008))
            previousClose = close
            Candle(
                openTimeMillis = START_MILLIS + index * HOUR_MILLIS,
                open = open,
                high = max(open, close) * (1 + random.nextDouble(0.0, 0.004)),
                low = min(open, close) * (1 - random.nextDouble(0.0, 0.004)),
                close = close,
                volume = random.nextDouble(10.0, 500.0),
            )
        }
    }
}

/** Behaves like a device with no network; used by `MarketRepository(simulateOffline = true)`. */
internal class OfflineDataSource : MarketDataSource {
    override suspend fun klines(symbol: String, interval: String, limit: Int): List<Candle> =
        throw kotlinx.io.IOException("Simulated offline mode")

    override fun trades(symbols: List<String>) = kotlinx.coroutines.flow.flow<Trade> {
        kotlinx.coroutines.delay(1_000)
        throw kotlinx.io.IOException("Simulated offline mode")
    }
}
