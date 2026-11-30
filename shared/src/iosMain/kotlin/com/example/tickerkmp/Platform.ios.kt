package com.example.tickerkmp

import platform.UIKit.UIDevice

internal actual fun platformName(): String {
    // UIKit called straight from Kotlin. `currentDevice` is `UIDevice.current` in Swift.
    val device = UIDevice.currentDevice
    return "${device.systemName} ${device.systemVersion}"
}
