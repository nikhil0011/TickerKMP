package com.example.tickerkmp

/**
 * One-off events. Unlike state, an event is delivered once and is not replayed to later collectors.
 * Swift boundary: consumed with `switch onEnum(of: event)`.
 */
sealed class MarketEvent {
    data class ConnectionLost(val reason: String) : MarketEvent()

    data object ConnectionRestored : MarketEvent()
}
