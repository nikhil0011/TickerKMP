package com.example.tickerkmp

internal actual fun platformLog(tag: String, message: String) {
    println("[$tag] $message")
}
