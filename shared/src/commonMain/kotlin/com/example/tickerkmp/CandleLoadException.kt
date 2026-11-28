package com.example.tickerkmp

/**
 * Thrown by `loadCandles` for failures that mock data should not hide.
 * Swift boundary: arrives as an `NSError`; the Kotlin object is in `userInfo["KotlinException"]`.
 */
class CandleLoadException(message: String, cause: Throwable? = null) : Exception(message, cause)
