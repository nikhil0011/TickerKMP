package com.example.tickerkmp

/*
 * expect/actual: common code declares the signature, every target supplies a body.
 * See Logger.ios.kt (NSLog) and Logger.jvm.kt (println). Resolved at compile time and
 * `internal`, so Swift never sees it.
 */
internal expect fun platformLog(tag: String, message: String)
