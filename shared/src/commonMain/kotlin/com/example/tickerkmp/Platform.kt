package com.example.tickerkmp

/* Each target supplies the body: see Platform.ios.kt and Platform.jvm.kt. */
internal expect fun platformName(): String

/* The public entry point, so Swift depends on this and not on the expect/actual pair. */
fun platformCaption(): String = "Running on ${platformName()}"
