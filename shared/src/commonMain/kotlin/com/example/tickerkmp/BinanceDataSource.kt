package com.example.tickerkmp

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.IOException
import kotlin.time.Duration.Companion.seconds

private const val REST_URL = "https://api.binance.com/api/v3/klines"
private const val STREAM_URL = "wss://stream.binance.com:9443/stream"
private val CONNECT_TIMEOUT = 10.seconds
private val SILENCE_TIMEOUT = 15.seconds

internal fun HttpClient.configuredForBinance(): HttpClient = config {
    expectSuccess = true // non-2xx responses throw ResponseException
    install(HttpTimeout) { requestTimeoutMillis = 10_000 }
    install(WebSockets)
}

internal class BinanceDataSource(
    // No engine named: Ktor picks the one on the classpath (Darwin on iOS).
    baseClient: HttpClient = HttpClient(),
) : MarketDataSource {
    private val client = baseClient.configuredForBinance()
    private val ownedClient = baseClient

    override suspend fun klines(symbol: String, interval: String, limit: Int): List<Candle> {
        val body = client.get(REST_URL) {
            parameter("symbol", symbol)
            parameter("interval", interval)
            parameter("limit", limit)
        }.bodyAsText()
        return parseKlines(body)
    }

    override fun trades(symbols: List<String>): Flow<Trade> = channelFlow {
        val streams = symbols.joinToString("/") { "${it.lowercase()}@trade" }
        val session = withTimeoutOrNull(CONNECT_TIMEOUT) {
            client.webSocketSession("$STREAM_URL?streams=$streams")
        } ?: throw IOException("Timed out connecting to the trade stream")

        try {
            while (true) {
                // A dead network often produces silence rather than an error.
                val result = withTimeoutOrNull(SILENCE_TIMEOUT) { session.incoming.receiveCatching() }
                    ?: throw IOException("No trades received for $SILENCE_TIMEOUT")
                val frame = result.getOrNull()
                    ?: throw IOException("Trade stream closed", result.exceptionOrNull())
                if (frame is Frame.Text) send(parseTrade(frame.readText()))
            }
        } finally {
            session.cancel()
        }
    }

    override fun close() {
        client.close()
        ownedClient.close()
    }
}
