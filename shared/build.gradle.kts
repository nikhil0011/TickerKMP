import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.skie)
}

kotlin {
    // Name of the framework, and therefore of the Swift module: `import Shared`.
    val frameworkName = "Shared"
    val xcframework = XCFramework(frameworkName)

    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = frameworkName
            isStatic = true
            binaryOption("bundleId", "com.example.tickerkmp.shared")
            xcframework.add(this)
        }
    }

    // JVM exists only so the shared tests run quickly without a simulator.
    jvm()

    sourceSets {
        commonMain.dependencies {
            // `api` because Flow types appear in the public API.
            api(libs.coroutines.core)
            implementation(libs.serialization.json)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.websockets)
            implementation(libs.koin.core)
        }
        iosMain.dependencies {
            // HttpClient() discovers this engine (NSURLSession) automatically.
            implementation(libs.ktor.client.darwin)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
    }
}

skie {
    isEnabled.set(providers.gradleProperty("skie.enabled").map(String::toBoolean).orElse(true))
    analytics {
        // SKIE uploads anonymous build analytics by default; this project opts out.
        enabled.set(false)
    }
}

// ./gradlew :shared:buildXCFramework [-PxcframeworkConfig=debug]
// Builds the XCFramework and copies it into the local Swift package, because
// SwiftPM only accepts a binaryTarget path inside the package directory.
val xcframeworkConfig = providers.gradleProperty("xcframeworkConfig").orElse("release").get().lowercase()
require(xcframeworkConfig in listOf("debug", "release")) { "xcframeworkConfig must be 'debug' or 'release'" }
val xcframeworkVariant = xcframeworkConfig.replaceFirstChar(Char::uppercase)

tasks.register<Sync>("buildXCFramework") {
    group = "build"
    description = "Builds Shared.xcframework and copies it into iosApp/Packages/SharedKit."
    dependsOn("assembleShared${xcframeworkVariant}XCFramework")
    from(layout.buildDirectory.dir("XCFrameworks/$xcframeworkConfig/Shared.xcframework"))
    into(rootProject.layout.projectDirectory.dir("iosApp/Packages/SharedKit/Shared.xcframework"))
}
