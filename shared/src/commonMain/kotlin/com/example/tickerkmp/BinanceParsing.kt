package com.example.tickerkmp

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

private val json = Json { ignoreUnknownKeys = true }

/** Combined-stream wrapper: {"stream":"btcusdt@trade","data":{...}} */
@Serializable
private data class StreamEnvelope(val data: TradeDto)

@Serializable
private data class TradeDto(
    @SerialName("s") val symbol: String,
    @SerialName("p") val price: String,
)

internal fun parseTrade(text: String): Trade {
    val dto = json.decodeFromString<StreamEnvelope>(text).data
    return Trade(dto.symbol, dto.price.toDouble())
}

/**
 * Klines are positional arrays, not objects:
 * [openTime, "open", "high", "low", "close", "volume", closeTime, ...]
 */
internal fun parseKlines(text: String): List<Candle> =
    json.parseToJsonElement(text).jsonArray.map { element ->
        val row = element.jsonArray
        require(row.size >= 6) { "Kline row has only ${row.size} fields" }
        fun number(index: Int) = row[index].jsonPrimitive.content.toDouble()
        Candle(
            openTimeMillis = row[0].jsonPrimitive.long,
            open = number(1),
            high = number(2),
            low = number(3),
            close = number(4),
            volume = number(5),
        )
    }
