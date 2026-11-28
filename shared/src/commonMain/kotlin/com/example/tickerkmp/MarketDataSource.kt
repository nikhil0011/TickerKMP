package com.example.tickerkmp

import kotlinx.coroutines.flow.Flow

/** The network seam: tests and offline mode replace Binance with their own implementation. */
internal interface MarketDataSource {
    suspend fun klines(symbol: String, interval: String, limit: Int): List<Candle>

    /**
     * Live trades. The flow never completes normally: a dropped, silent or unreachable
     * connection fails it with `kotlinx.io.IOException`.
     */
    fun trades(symbols: List<String>): Flow<Trade>

    // No close(): implementations own nothing that outlives a call. The HttpClient is app-wide
    // (see Koin.kt), and each socket ends when its flow is cancelled.
}
