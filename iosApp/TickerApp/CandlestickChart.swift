import Charts
import Shared
import SwiftUI

/// 100 candles do not fit legibly on a phone, so the chart shows 48 hours and scrolls.
struct CandlestickChart: View {
    let candles: [Candle] // Kotlin data class, used directly: no mapping layer.

    private static let hour: TimeInterval = 3600
    private static let visibleHours = 48.0

    var body: some View {
        let lowest = candles.map(\.low).min() ?? 0
        let highest = candles.map(\.high).max() ?? 1
        let padding = max((highest - lowest) * 0.05, 0.01)
        // A candle with open == close would be invisible, so bodies get a minimum height.
        let minimumBody = (highest - lowest) * 0.003

        Chart(candles, id: \.openTimeMillis) { candle in
            let color: Color = candle.close >= candle.open ? .green : .red
            let bottom = min(candle.open, candle.close)
            let top = max(max(candle.open, candle.close), bottom + minimumBody)

            // Wick: low to high.
            RuleMark(
                x: .value("Time", candle.openDate),
                yStart: .value("Low", candle.low),
                yEnd: .value("High", candle.high)
            )
            .lineStyle(StrokeStyle(lineWidth: 1))
            .foregroundStyle(color)

            // Body: between open and close.
            RectangleMark(
                x: .value("Time", candle.openDate),
                yStart: .value("Body bottom", bottom),
                yEnd: .value("Body top", top),
                width: .fixed(5)
            )
            .foregroundStyle(color)
        }
        .chartYScale(domain: (lowest - padding)...(highest + padding))
        .chartXScale(domain: xDomain)
        // One short label per day; the default date-and-time labels get truncated.
        .chartXAxis {
            AxisMarks(values: .stride(by: .day)) { _ in
                AxisGridLine()
                AxisValueLabel(format: .dateTime.day().month(.abbreviated))
            }
        }
        .chartScrollableAxes(.horizontal)
        .chartXVisibleDomain(length: Self.visibleHours * Self.hour)
        // Start at the newest candles.
        .chartScrollPosition(
            initialX: xDomain.upperBound.addingTimeInterval(-Self.visibleHours * Self.hour)
        )
    }

    private var xDomain: ClosedRange<Date> {
        let first = candles.first?.openDate ?? .now
        let last = candles.last?.openDate ?? first
        return first.addingTimeInterval(-Self.hour)...last.addingTimeInterval(Self.hour)
    }
}

private extension Candle {
    /// KMP boundary: Kotlin has no Foundation `Date`; it hands over epoch milliseconds (Int64).
    var openDate: Date {
        Date(timeIntervalSince1970: Double(openTimeMillis) / 1000)
    }
}
