import Shared
import SwiftUI

struct WatchlistView: View {
    let viewModel: WatchlistViewModel

    /// SwiftUI cannot observe a Kotlin object, so each emission is copied into `@State`.
    @State private var state: WatchlistState

    init(viewModel: WatchlistViewModel) {
        self.viewModel = viewModel
        // KMP boundary: StateFlow.value is synchronous and typed.
        _state = State(initialValue: viewModel.state.value)
    }

    var body: some View {
        content
            .navigationTitle("Watchlist")
            .safeAreaInset(edge: .bottom) {
                // KMP boundary: a top-level Kotlin function -> a global Swift function (SKIE).
                // It calls the iOS `actual`; Swift never sees the expect/actual pair.
                Text(platformCaption())
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .padding(.vertical, 8)
            }
            // KMP boundary: Kotlin StateFlow -> `for await`. Runs on the main actor, so
            // assigning to @State is safe even though Kotlin emits from a background thread.
            .task {
                for await newState in viewModel.state {
                    state = newState
                }
            }
    }

    @ViewBuilder
    private var content: some View {
        // KMP boundary: Kotlin sealed class -> exhaustive Swift switch via SKIE's onEnum(of:).
        // No `default`: a new Kotlin subclass makes this fail to compile.
        switch onEnum(of: state) {
        case .loading:
            ProgressView("Connecting…")

        case .loaded(let loaded):
            // Kotlin List<TickerPrice> arrives as [TickerPrice].
            List(loaded.prices, id: \.symbol) { ticker in
                NavigationLink(value: ticker.symbol) {
                    PriceRow(ticker: ticker)
                }
            }

        case .error(let error):
            ContentUnavailableView {
                Label("Something went wrong", systemImage: "exclamationmark.triangle")
            } description: {
                Text(error.message)
            } actions: {
                Button("Retry") { viewModel.retry() }
            }
        }
    }
}

private struct PriceRow: View {
    let ticker: TickerPrice

    var body: some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(ticker.symbol).font(.headline)
                sourceLabel
            }
            Spacer()
            Text(ticker.price, format: .number.precision(.fractionLength(2)))
                .font(.title3.monospacedDigit())
        }
        .accessibilityElement(children: .combine)
    }

    private var sourceLabel: some View {
        // KMP boundary: Kotlin enum -> Swift enum (SKIE), also exhaustive.
        let (text, color): (String, Color) = switch ticker.source {
        case .live: ("Live", .green)
        case .stale: ("Stale · reconnecting", .orange)
        case .mock: ("Mock data", .secondary)
        case .paused:
            ("Paused", .black)
        }
        return Text(text).font(.caption).foregroundStyle(color)
    }
}
