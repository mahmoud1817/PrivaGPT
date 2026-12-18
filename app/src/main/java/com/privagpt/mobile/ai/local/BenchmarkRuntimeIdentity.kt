package com.privagpt.mobile.ai.local

/** Must run while holding the same inference lock as load/unload. Paths alone can be reused. */
internal fun matchesBenchmarkRuntime(
    requestedPath: String,
    expectedGeneration: Long?,
    loadedPath: String?,
    loadedGeneration: Long?,
    isLoading: Boolean,
): Boolean = requestedPath.isNotBlank() && requestedPath == loadedPath && !isLoading &&
    (expectedGeneration == null || expectedGeneration == loadedGeneration)

internal fun allowsRuntimeColdBenchmark(
    requestedPath: String,
    selectedPath: String,
    ownedGeneration: Long?,
    loadedPath: String?,
    loadedGeneration: Long?,
    isLoading: Boolean,
): Boolean = requestedPath.isNotBlank() && requestedPath == selectedPath && !isLoading &&
    (loadedPath == null || (ownedGeneration != null && matchesBenchmarkRuntime(
        requestedPath, ownedGeneration, loadedPath, loadedGeneration, isLoading
    )))
