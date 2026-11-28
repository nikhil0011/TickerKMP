# TickerKMP

A small learning project showing how a native SwiftUI app consumes a Kotlin Multiplatform (KMP) module.
It shows live BTCUSDT and ETHUSDT prices and an hourly candlestick chart from Binance's public API.
No API key is needed.

```
shared/   Kotlin: networking, parsing, state, events          -> Shared.xcframework
iosApp/   SwiftUI (iOS 17+): screens, chart, toast            <- via local Swift package
```

## Versions

| Tool | Version |
|---|---|
| Kotlin | 2.4.21 |
| SKIE | 0.10.16 |
| Ktor | 3.6.2 |
| kotlinx.coroutines | 1.11.0 |
| kotlinx.serialization | 1.13.0 |
| Koin | 4.2.2 |
| Gradle (wrapper) | 9.7.0 |

Built and checked with Xcode 26.2 and JDK 20 on an Apple silicon Mac. You need a JDK 17 or newer and
full Xcode (not just the command line tools).

Upgrading: SKIE is a compiler plugin tied to specific Kotlin versions. Check that SKIE supports a
Kotlin release before bumping `gradle/libs.versions.toml`. Kotlin's compatibility table lists Xcode
26.4 for 2.4.21; 26.2 worked here.

## Build and run

All commands run from this directory.

**1. Test the shared code** (JVM is the quick one; the second runs the same tests on a simulator):

```sh
./gradlew :shared:jvmTest
./gradlew :shared:iosSimulatorArm64Test
```

**2. Build the XCFramework** (required before Xcode can resolve the package):

```sh
./gradlew :shared:buildXCFramework                              # release (default)
./gradlew :shared:buildXCFramework -PxcframeworkConfig=debug    # faster to build, debuggable
```

The first run downloads the Kotlin/Native toolchain and takes a few minutes.

**3. Run the app**: open `iosApp/TickerApp.xcodeproj`, pick an iPhone simulator, press Run.
Or build from the command line:

```sh
xcodebuild -project iosApp/TickerApp.xcodeproj -scheme TickerApp \
  -destination 'generic/platform=iOS Simulator' build
```

After changing Kotlin code, repeat step 2, then build in Xcode. Xcode does not run Gradle for you.
Incremental builds can keep using the old framework, typically showing "cannot find ... in scope"
for something you just added. Use *Product > Clean Build Folder* (or `xcodebuild clean build`).

For a physical device, select your team under *Signing & Capabilities*. Only arm64 devices and
Apple silicon simulators are targeted (there is no `iosX64` slice).

### Trying the offline fallback

In Xcode, *Edit Scheme > Run > Arguments*, tick `-offline`. The Kotlin repository then behaves as if
there were no network: mock prices, mock candles, and a "Connection lost" toast.

The same fallback happens when Binance cannot be reached for real, including where `api.binance.com`
is regionally restricted. In that case you can point the two URLs in `BinanceDataSource.kt` at
Binance's market-data hosts, `data-api.binance.vision` and `data-stream.binance.vision`.

### Regenerating the Xcode project

`TickerApp.xcodeproj` is checked in. It was generated from `iosApp/project.yml` with
[XcodeGen](https://github.com/yonaskolb/XcodeGen); run `cd iosApp && xcodegen generate` only if you
edit that file.

## How the framework reaches Xcode

1. `shared/build.gradle.kts` declares `XCFramework("Shared")` with one static framework per iOS target.
2. Kotlin's plugin provides `assembleSharedReleaseXCFramework` (and the debug variant).
3. The `buildXCFramework` task runs it and copies the result into `iosApp/Packages/SharedKit/`.
4. `Package.swift` there declares `.binaryTarget(name: "Shared", path: "Shared.xcframework")`.
5. The app depends on the `SharedKit` product and writes `import Shared`.

There is no CocoaPods and no build-phase script.

## KMP concepts and where to find them

Kotlin paths are under `shared/src/commonMain/kotlin/com/example/tickerkmp/`. Search for
`Swift boundary` (Kotlin) and `KMP boundary` (Swift) to jump between the two sides.

| Concept | Kotlin | Seen from Swift |
|---|---|---|
| Targets and source sets | `shared/build.gradle.kts` (`commonMain`, `iosMain`, `jvmMain`) | one slice per iOS target |
| `expect` / `actual` | `Logger.kt`; `Logger.ios.kt` (NSLog), `Logger.jvm.kt` | not exported (`internal`) |
| Platform-specific engine | Ktor Darwin dependency in `iosMain`; `HttpClient()` finds it | not visible |
| Dependency injection | `Koin.kt` (`marketModule`, `initKoin`, `ViewModels`) | `doInitKoin` in `TickerApp.swift`, `ViewModels.shared.watchlist()` |
| REST + serialization | `BinanceDataSource.kt`, `BinanceParsing.kt` | not visible |
| WebSocket as a `Flow` | `BinanceDataSource.trades` | not visible |
| Retry and mock fallback | `MarketRepository.kt`, `MockMarketData.kt` | `PriceSource`, `CandleSeries.isMock` |
| `StateFlow` | `WatchlistViewModel.state` | `for await` in `WatchlistView.swift` |
| `SharedFlow` | `WatchlistViewModel.events` | `for await` in `RootView.swift`, shown by `Toast.swift` |
| `sealed class` | `WatchlistState.kt`, `MarketEvent.kt` | `switch onEnum(of:)` |
| `enum class` | `PriceSource` in `Models.kt` | `switch` in `PriceRow` |
| `suspend` + `@Throws` | `loadCandles` | `try await` in `CandleDetailView.swift` |
| Data classes and `List` | `Models.kt` | `loaded.prices`, `CandlestickChart.swift` |
| `Long` timestamps | `Candle.openTimeMillis` | `Int64`, converted to `Date` in Swift |
| Coroutine lifetime | `BaseViewModel.kt` (`scope`, `close()`) | `KotlinViewModelHolder.swift`, `start()` in `RootView.swift` |
| `internal` visibility | constructors, `MarketDataSource`, `Trade` | hidden: your tool for a small Swift API |
| `@HiddenFromObjC` | `BaseViewModel.scope`, `onClose()` | hidden even though `protected` would not be |

Data flow for prices:

```
Binance socket -> BinanceDataSource.trades -> MarketRepository.priceFeed (retry, offline signal)
  -> WatchlistViewModel (state + events, max 4 updates/s) -> for await -> @State -> SwiftUI
```

## Lifecycle ownership

Every object that runs coroutines needs one owner that stops them.

```
RootView ──@StateObject──► KotlinViewModelHolder ──holds──► WatchlistViewModel : BaseViewModel
                                    │ deinit                          │ scope
                                    └──────────► close() ─────────────┴─► cancels feed and socket
```

- **Kotlin, `BaseViewModel`:** owns a `CoroutineScope`. `close()` cancels it, then calls `onClose()`
  for subclasses that hold something else. A closed instance cannot be restarted.
- **Swift, `KotlinViewModelHolder`:** ARC alone does not cancel Kotlin coroutines. Dropping the
  Swift reference leaves the scope, and therefore the socket, running. The holder calls `close()` in
  `deinit`.
- **`@StateObject`:** creates the holder once per view identity and releases it with the view. For
  `RootView` that is the life of the window. A screen with its own view model would follow the same
  pattern, and leaving it for good would close that view model.
- **`start()` is separate from creation,** so `RootView` can subscribe to events first. Cancelling a
  `.task` only stops Swift from collecting; it does not stop the Kotlin feed.

### Why the shared HttpClient is never closed per screen

Koin provides one `HttpClient` as a `single`. It holds the connection resources that all requests
share, and it belongs to the app, not to any screen. View models are a `factory`: many can come and
go while that client lives on. If one of them closed it in `onClose()`, every other user would start
failing, and a closed client cannot be reopened. So `WatchlistViewModel` does not override
`onClose()`, and neither the repository nor the data source has a `close()`.

Nothing leaks as a result: cancelling a view model's scope cancels its requests, and the `finally`
block in `BinanceDataSource.trades` cancels that socket's session. The client itself lasts until the
process ends.

## Dependency injection

`initKoin(simulateOffline)` runs once in `TickerApp.init`. A second call throws, and so does
`ViewModels.shared.watchlist()` if it runs first; either would terminate the app.

Swift sees only those two entry points. Kotlin's `initKoin` becomes `doInitKoin` because
Objective-C reserves the `init` prefix for initializers, and the `object ViewModels` is reached
through `.shared`.

## What changed in the refactor, and why

| Change | Before | Now | Why |
|---|---|---|---|
| `BaseViewModel` | each view model managed its own scope | inherited `scope` and `close()` | lifecycle written once |
| `KotlinViewModelHolder` | `TickerApp` held the view model, never closed | `RootView` owns it, closed on `deinit` | an explicit owner that stops coroutines |
| Koin | Swift built `MarketRepository` | Swift asks `ViewModels` | dependencies stay in Kotlin; smaller Swift API |
| Shared `HttpClient` | created by the data source, closed with the view model | app-wide `single` | closing one screen cannot break others |
| `Flow.sample` throttle | publish, then `delay(250)` | `sample(250)` | the intent reads directly; first value now waits up to 250 ms |

## The Swift API without SKIE vs with SKIE

To inspect the plain Objective-C export yourself:

```sh
./gradlew :shared:linkDebugFrameworkIosSimulatorArm64 -Pskie.enabled=false
open shared/build/bin/iosSimulatorArm64/debugFramework/Shared.framework/Headers/Shared.h
```

The app uses SKIE APIs, so it does not compile against that variant. Run the command without the
flag (or step 2 above) to restore the normal build.

### Flows

Without SKIE, `state` is `id<SharedKotlinx_coroutines_coreStateFlow>`: the generic type is gone, and
you implement the collector protocol by hand.

```swift
final class StateCollector: Kotlinx_coroutines_coreFlowCollector {
    private let onState: (WatchlistState) -> Void
    init(onState: @escaping (WatchlistState) -> Void) { self.onState = onState }

    func emit(value: Any?, completionHandler: @escaping (Error?) -> Void) {
        if let state = value as? WatchlistState {             // cast from Any?
            DispatchQueue.main.async { self.onState(state) }  // emitted off the main thread
        }
        completionHandler(nil)                                // forget this and the flow stalls
    }
}

// You must keep a reference to the collector, and no handle comes back to cancel with.
viewModel.state.collect(collector: collector) { error in /* collection ended */ }
let current = viewModel.state.value as? WatchlistState        // value is Any?
```

With SKIE it is a typed `AsyncSequence`, cancelled along with its Swift task:

```swift
for await state in viewModel.state {   // state: WatchlistState
    self.state = state
}
let current = viewModel.state.value    // WatchlistState
```

### Suspend functions

Without SKIE, the export is a completion handler:

```objc
- (void)loadCandlesSymbol:(NSString *)symbol
        completionHandler:(void (^)(SharedCandleSeries * _Nullable, NSError * _Nullable))completionHandler;
```

```swift
viewModel.loadCandles(symbol: "BTCUSDT") { series, error in
    if let series { print(series.candles.count) }        // both optional; check by hand
    else { print(error?.localizedDescription ?? "unknown") }
}
```

Swift also imports any completion-handler method as `async`, so `try await` compiles even without
SKIE. The difference is cancellation: cancelling the Swift task does **not** cancel the Kotlin coroutine.

With SKIE it is a generated Swift `async throws` function with two-way cancellation:

```swift
let series = try await viewModel.loadCandles(symbol: "BTCUSDT")
```

### Sealed classes

Without SKIE: type casts and a mandatory `default`, so a new Kotlin subclass is silently ignored.

```swift
switch state {
case is WatchlistState.Loading: print("loading")
case let loaded as WatchlistState.Loaded: print(loaded.prices)
case let error as WatchlistState.Error: print(error.message)
default: break
}
```

With SKIE: exhaustive, so a new subclass is a compile error.

```swift
switch onEnum(of: state) {
case .loading: print("loading")
case .loaded(let loaded): print(loaded.prices)
case .error(let error): print(error.message)
}
```

### Enums

Without SKIE, `PriceSource` is a class with static instances, so `switch` needs a `default`.
With SKIE it is a real Swift `enum` and the `default` goes away.

## Things that catch people out

- **`@Throws` is a contract.** An exception that reaches Swift and is not listed terminates the app.
  Include `CancellationException` on suspend functions.
- **ARC does not stop coroutines.** See [Lifecycle ownership](#lifecycle-ownership).
- **`protected` is still exported to Swift.** Use `@HiddenFromObjC` to keep a member out.
- **Flows never complete here.** Code after a `for await` over `state` or `events` only runs once the
  task is cancelled.
- **SwiftUI does not observe Kotlin.** Copy each emission into `@State` (or an `@Observable` wrapper).
- **Events can be missed.** `events` has no replay, so subscribe before calling `start()`. The two
  `.task` modifiers in `RootView` rely on the first failure taking longer than subscribing, which is
  true in practice but not guaranteed. If an event must never be lost, model it as state.
- **No Kotlin default arguments in Swift** with this setup, so Swift-facing functions take every
  argument explicitly.
- **Swift 5 language mode** is used, to keep Swift 6 `Sendable` checks on Kotlin types out of the way.
- **SKIE analytics** are switched off in `shared/build.gradle.kts` (they are on by default).

## Behaviour notes

- The feed reconnects every 5 seconds. It also reconnects if no trade arrives for 15 seconds.
- While disconnected, a price that was once live stays on screen as *Stale*; a symbol that never
  received a price shows *Mock data*.
- Mock values are generated by `MockMarketData` and are not real market prices.
- `WatchlistState.Error` is only for unexpected failures, such as an unreadable stream message.
  Network failures use the fallback instead.
- The candle chart loads once per visit and does not update from the live stream.
