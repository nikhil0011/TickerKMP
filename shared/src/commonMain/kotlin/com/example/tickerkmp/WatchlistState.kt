package com.example.tickerkmp

/*
 * Swift boundary: Objective-C has no sealed classes, so on its own this exports as an open class
 * hierarchy and Swift needs `as?` casts plus a `default` branch. SKIE generates `onEnum(of:)`,
 * which turns it into a Swift enum that the compiler checks for exhaustiveness. Adding a subclass
 * here then breaks the Swift build until the new case is handled.
 */
sealed class WatchlistState {
    data object Loading : WatchlistState()

    data class Loaded(val prices: List<TickerPrice>) : WatchlistState()

    data class Error(val message: String) : WatchlistState()
}
