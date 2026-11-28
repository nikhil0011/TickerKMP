import Shared // The Kotlin framework (shared/), delivered by the SharedKit package.
import SwiftUI

@main
struct TickerApp: App {
    /// A Kotlin object held by Swift. It lives as long as the app, so `close()` is never needed
    /// here. A shorter-lived owner must call it: releasing the reference does not stop coroutines.
    private let viewModel = WatchlistViewModel(
        // Enable "-offline" in the scheme's launch arguments to exercise the mock fallback.
        repository: MarketRepository(
            simulateOffline: ProcessInfo.processInfo.arguments.contains("-offline")
        )
    )

    var body: some Scene {
        WindowGroup {
            RootView(viewModel: viewModel)
        }
    }
}
