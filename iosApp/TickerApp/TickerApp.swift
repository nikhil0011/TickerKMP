import Shared // The Kotlin framework (shared/), delivered by the SharedKit package.
import SwiftUI

@main
struct TickerApp: App {
    init() {
        // KMP boundary: Kotlin `initKoin` appears as `doInitKoin`. Call it exactly once.
        // Enable "-offline" in the scheme's launch arguments to exercise the mock fallback.
        doInitKoin(
            simulateOffline: ProcessInfo.processInfo.arguments.contains("-offline")
        )
    }

    var body: some Scene {
        WindowGroup {
            RootView()
        }
    }
}
