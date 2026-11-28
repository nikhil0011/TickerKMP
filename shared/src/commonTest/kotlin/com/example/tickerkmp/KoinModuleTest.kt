package com.example.tickerkmp

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.isActive
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class KoinModuleTest {

    @Test
    fun closingAViewModelLeavesTheSharedHttpClientOpen() {
        val client = HttpClient(MockEngine { respond("[]") }).configuredForBinance()
        val application = koinApplication {
            // The later definition overrides the real client.
            modules(marketModule(simulateOffline = false), module { single { client } })
        }

        application.koin.get<WatchlistViewModel>().close()

        assertTrue(client.isActive)
        client.close()
        application.close()
    }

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
