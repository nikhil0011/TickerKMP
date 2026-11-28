package com.example.tickerkmp

import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame

class KoinModuleTest {

    @Test
    fun sharesDependenciesAndCreatesAViewModelPerRequest() {
        // An isolated Koin instance, so tests do not share global state.
        val application = koinApplication { modules(marketModule(simulateOffline = true)) }
        val koin = application.koin

        assertIs<OfflineDataSource>(koin.get<MarketDataSource>())
        assertSame(koin.get<MarketRepository>(), koin.get<MarketRepository>())
        val first = koin.get<WatchlistViewModel>()
        val second = koin.get<WatchlistViewModel>()
        assertNotSame(first, second)

        first.close()
        second.close()
        application.close()
    }
}
