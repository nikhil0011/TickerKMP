import Shared
import SwiftUI

struct CandleDetailView: View {
    private enum Phase {
        case loading
        case loaded(CandleSeries)
        case failed(String)
    }

    let viewModel: WatchlistViewModel
    let symbol: String

    @State private var phase = Phase.loading
    @State private var attempt = 0

    var body: some View {
        content
            .navigationTitle(symbol)
            .navigationBarTitleDisplayMode(.inline)
            // Leaving the screen cancels this task, and SKIE forwards the cancellation to Kotlin.
            .task(id: attempt) { await load() }
    }

    @ViewBuilder
    private var content: some View {
        switch phase {
        case .loading:
            ProgressView("Loading candles…")

        case .loaded(let series):
            VStack(alignment: .leading, spacing: 12) {
                Text(series.isMock ? "Mock data (network unavailable)" : "Binance · 1 hour candles")
                    .font(.subheadline)
                    .foregroundStyle(series.isMock ? .orange : .secondary)
                CandlestickChart(candles: series.candles)
                    .frame(height: 360)
                Spacer()
            }
            .padding()

        case .failed(let message):
            ContentUnavailableView {
                Label("Could not load candles", systemImage: "chart.bar.xaxis")
            } description: {
                Text(message)
            } actions: {
                Button("Retry") {
                    phase = .loading
                    attempt += 1
                }
            }
        }
    }

    private func load() async {
        do {
            // KMP boundary: Kotlin `suspend fun` -> `async throws` (SKIE).
            let series = try await viewModel.loadCandles(symbol: symbol)
            phase = .loaded(series)
        } catch is CancellationError {
            // Kotlin CancellationException surfaces as Swift CancellationError.
        } catch {
            // Declared in Kotlin's @Throws; the message is the exception's message.
            phase = .failed(error.localizedDescription)
        }
    }
}
