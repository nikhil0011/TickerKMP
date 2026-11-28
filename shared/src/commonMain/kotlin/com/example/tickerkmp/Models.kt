package com.example.tickerkmp

/*
 * Swift boundary: these data classes become Swift-visible classes (reference types, not structs).
 * Kotlin Long -> Swift Int64, Double -> Double, List<Candle> -> [Candle].
 * equals()/hashCode() become isEqual/hash, so `==` works in Swift.
 */

data class Candle(
    val openTimeMillis: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double,
)

data class CandleSeries(
    val symbol: String,
    val candles: List<Candle>,
    /** True when the network failed and these are bundled sample values. */
    val isMock: Boolean,
)

/** A Kotlin enum. SKIE exports it as a real Swift enum, so `switch` is exhaustive. */
enum class PriceSource {
    /** Received from the live trade stream. */
    LIVE,

    /** Was live, but the connection has since dropped. */
    STALE,

    /** Bundled sample value, never received from the network. */
    MOCK,

    PAUSED,
}

data class TickerPrice(
    val symbol: String,
    val price: Double,
    val source: PriceSource,
)

/** One executed trade from the stream. Not part of the Swift API. */
internal data class Trade(val symbol: String, val price: Double)
