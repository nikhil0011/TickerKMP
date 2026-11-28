import Shared
import SwiftUI

/// Owns what must outlive individual screens: navigation, the feed, and event toasts.
struct RootView: View {
    /// KMP boundary: `@StateObject` creates the holder once per view identity and releases it
    /// with the view, which closes the Kotlin view model.
    @StateObject private var holder = KotlinViewModelHolder(
        WatchlistViewModel(
            // Enable "-offline" in the scheme's launch arguments to exercise the mock fallback.
            repository: MarketRepository(
                simulateOffline: ProcessInfo.processInfo.arguments.contains("-offline")
            )
        )
    )

    private var viewModel: WatchlistViewModel { holder.viewModel }

    @State private var toast: Toast?

    var body: some View {
        NavigationStack {
            WatchlistView(viewModel: viewModel)
                .navigationDestination(for: String.self) { symbol in
                    CandleDetailView(viewModel: viewModel, symbol: symbol)
                }
        }
        .toast($toast)
        // KMP boundary: a Kotlin SharedFlow consumed as an AsyncSequence (thanks to SKIE).
        // The loop never finishes by itself; SwiftUI cancels the task, which cancels collection.
        .task {
            for await event in viewModel.events {
                toast = Toast(event: event)
            }
        }
        // Declared after the collector because events are not replayed to late subscribers.
        .task {
            viewModel.start()
        }
    }
}
