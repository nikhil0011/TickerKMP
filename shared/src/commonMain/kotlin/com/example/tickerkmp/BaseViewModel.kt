package com.example.tickerkmp

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.experimental.ExperimentalObjCRefinement
import kotlin.native.HiddenFromObjC

/**
 * Lifecycle shared by all view models. These are plain Kotlin classes, not Android ViewModels,
 * so nothing manages their lifecycle for us: whoever owns an instance must call [close].
 *
 * Swift boundary: owned by `KotlinViewModelHolder`, which calls `close()` in its `deinit`.
 * ARC alone does not cancel coroutines.
 *
 * `protected` does not hide members from Swift (Objective-C has no such visibility), so
 * `@HiddenFromObjC` keeps [scope] and [onClose] out of the framework's API.
 */
@OptIn(ExperimentalObjCRefinement::class)
abstract class BaseViewModel internal constructor(dispatcher: CoroutineDispatcher) {
    constructor() : this(Dispatchers.Default)

    @HiddenFromObjC
    protected val scope = CoroutineScope(SupervisorJob() + dispatcher)

    /** Cancels all work started in [scope]. The instance cannot be reused. */
    fun close() {
        scope.cancel()
        onClose()
    }

    /** Called by [close] after the scope is cancelled, for releasing anything else. */
    @HiddenFromObjC
    protected open fun onClose() {}
}
