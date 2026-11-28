import Shared
import SwiftUI

struct Toast: Equatable {
    let id = UUID()
    let message: String
    let systemImage: String

    init(event: MarketEvent) {
        // KMP boundary: sealed class -> exhaustive switch.
        switch onEnum(of: event) {
        case .connectionLost:
            // The event's `reason` is technical text; Kotlin logs it, the user gets plain words.
            message = "Connection lost. Retrying…"
            systemImage = "wifi.slash"
        case .connectionRestored:
            message = "Connection restored"
            systemImage = "wifi"
        }
    }
}

private struct ToastModifier: ViewModifier {
    @Binding var toast: Toast?

    func body(content: Content) -> some View {
        content
            .overlay(alignment: .bottom) {
                if let toast {
                    Label(toast.message, systemImage: toast.systemImage)
                        .font(.subheadline.weight(.medium))
                        .padding(.horizontal, 16)
                        .padding(.vertical, 12)
                        .background(.regularMaterial, in: Capsule())
                        .shadow(radius: 4, y: 2)
                        .padding(.bottom, 24)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
            .animation(.spring, value: toast)
            // A newer toast changes the id, which restarts the dismissal timer.
            .task(id: toast?.id) {
                guard let shown = toast else { return }
                AccessibilityNotification.Announcement(shown.message).post()
                do {
                    try await Task.sleep(for: .seconds(3))
                    toast = nil
                } catch {
                    // Cancelled: a newer toast owns the timer now.
                }
            }
    }
}

extension View {
    func toast(_ toast: Binding<Toast?>) -> some View {
        modifier(ToastModifier(toast: toast))
    }
}
