package com.example.tickerkmp

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val KLINES = """[[1700000000000,"100.5","110.0","99.0","105.25","12.5",1700003599999,"0",1,"0","0","0"]]"""

class BinanceDataSourceTest {

    private fun repository(status: HttpStatusCode, body: String): Pair<MarketRepository, MockEngine> {
        val engine = MockEngine { respond(body, status) }
        return MarketRepository(BinanceDataSource(HttpClient(engine).configuredForBinance())) to engine
    }

    @Test
    fun requestsAndParsesKlines() = runTest {
        val (repository, engine) = repository(HttpStatusCode.OK, KLINES)

        val series = repository.loadCandles("BTCUSDT")

        assertFalse(series.isMock)
        assertEquals(Candle(1700000000000, 100.5, 110.0, 99.0, 105.25, 12.5), series.candles.single())
        assertEquals(
            "https://api.binance.com/api/v3/klines?symbol=BTCUSDT&interval=1h&limit=100",
            engine.requestHistory.single().url.toString(),
        )
    }

    @Test
    fun parsesCombinedStreamTrade() {
        val message = """{"stream":"btcusdt@trade","data":{"e":"trade","E":1,"s":"BTCUSDT","t":2,"p":"61635.99","q":"0.1","T":3,"m":false}}"""
        assertEquals(Trade("BTCUSDT", 61635.99), parseTrade(message))
    }

    @Test
    fun serverErrorFallsBackToMock() = runTest {
        val series = repository(HttpStatusCode.ServiceUnavailable, "").first.loadCandles("ETHUSDT")

        assertTrue(series.isMock)
        assertEquals(100, series.candles.size)
    }

    @Test
    fun badRequestThrows() = runTest {
        val repository = repository(HttpStatusCode.BadRequest, "{}").first
        assertFailsWith<CandleLoadException> { repository.loadCandles("BTCUSDT") }
    }

    @Test
    fun unreadableBodyThrows() = runTest {
        val repository = repository(HttpStatusCode.OK, "<html>not json</html>").first
        assertFailsWith<CandleLoadException> { repository.loadCandles("BTCUSDT") }
    }

    @Test
    fun unsupportedSymbolThrows() = runTest {
        val repository = repository(HttpStatusCode.OK, KLINES).first
        assertFailsWith<CandleLoadException> { repository.loadCandles("NOPE") }
    }

    @Test
    fun mockCandlesAreConsistent() {
        val candles = MockMarketData.candles("BTCUSDT", 100)
        assertEquals(candles, MockMarketData.candles("BTCUSDT", 100))
        assertTrue(candles.all { it.low <= minOf(it.open, it.close) && it.high >= maxOf(it.open, it.close) })
    }
}
