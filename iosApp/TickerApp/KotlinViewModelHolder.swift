import Shared
import SwiftUI

/// Ties a Kotlin view model's lifetime to a SwiftUI view, through `@StateObject`.
///
/// KMP boundary: ARC alone does not cancel Kotlin coroutines. Releasing the last Swift reference
/// leaves the view model's CoroutineScope running (and its work keeps the object alive on the
/// Kotlin side), so `close()` has to be called explicitly. `deinit` does that here.
@MainActor
final class KotlinViewModelHolder<VM: BaseViewModel>: ObservableObject {
    let viewModel: VM

    init(_ viewModel: VM) {
        self.viewModel = viewModel
    }

    deinit {
        // Safe off the main actor: cancelling a CoroutineScope is thread-safe.
        viewModel.close()
    }
}
