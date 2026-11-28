package com.example.tickerkmp

import platform.Foundation.NSLog

internal actual fun platformLog(tag: String, message: String) {
    // NSLog reads its first argument as a printf format string, so escape any '%'.
    NSLog("[$tag] $message".replace("%", "%%"))
}
