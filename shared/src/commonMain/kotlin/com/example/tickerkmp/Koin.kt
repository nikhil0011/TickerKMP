package com.example.tickerkmp

import io.ktor.client.HttpClient
import org.koin.core.context.startKoin
import org.koin.dsl.module
import org.koin.mp.KoinPlatform

/** The object graph. `single` is one instance per app; `factory` is a new one per request. */
internal fun marketModule(simulateOffline: Boolean) = module {
    /*
     * One HttpClient for the whole app, configured once. Lazy: never created in offline mode.
     * No engine named, so Ktor picks Darwin on iOS.
     *
     * It is never closed: it belongs to the app, not to a screen. A view model that closed it
     * would break networking for every other user, and a closed client cannot be reopened.
     * The OS reclaims it when the process ends. Individual requests and sockets are still
     * released by cancelling the coroutine that uses them.
     */
    single { HttpClient().configuredForBinance() }
    single<MarketDataSource> {
        if (simulateOffline) OfflineDataSource() else BinanceDataSource(get())
    }
    single { MarketRepository(get()) }
    factory { WatchlistViewModel(get()) }
}

/**
 * Call once, before [ViewModels] is used. A second call throws.
 *
 * Swift boundary: `doInitKoin(simulateOffline:)`. Objective-C treats names starting with `init`
 * as initializers, so Kotlin/Native prefixes this one with `do`.
 */
fun initKoin(simulateOffline: Boolean) {
    startKoin { modules(marketModule(simulateOffline)) }
}

/**
 * Swift boundary: the only way Swift obtains view models, as `ViewModels.shared.watchlist()`.
 * Dependencies and Koin types stay on the Kotlin side. Each call returns a new instance, which
 * the caller owns and must close.
 */
object ViewModels {
    fun watchlist(): WatchlistViewModel = KoinPlatform.getKoin().get()
}
