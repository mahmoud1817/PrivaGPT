package com.privagpt.mobile.ai.local

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Wait for inference/preloading, then serialize with loading and switching in lock order. */
internal suspend fun <T> withLocalModelReleaseLocks(
    inference: Mutex,
    model: Mutex,
    release: suspend () -> T
): T = inference.withLock { model.withLock { release() } }
