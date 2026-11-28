// swift-tools-version: 5.9
import PackageDescription

// A local package whose only job is to hand the Kotlin XCFramework to Xcode.
// Shared.xcframework is generated; build it with `./gradlew :shared:buildXCFramework`.
let package = Package(
    name: "SharedKit",
    platforms: [.iOS(.v17)],
    products: [
        // App links this product, then writes `import Shared` (the framework's module name).
        .library(name: "SharedKit", targets: ["Shared"]),
    ],
    targets: [
        .binaryTarget(name: "Shared", path: "Shared.xcframework"),
    ]
)
