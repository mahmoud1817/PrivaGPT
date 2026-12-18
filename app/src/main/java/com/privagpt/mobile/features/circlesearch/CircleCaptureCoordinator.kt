package com.privagpt.mobile.features.circlesearch

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import com.privagpt.mobile.service.accessibility.PrivaAccessibilityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeoutOrNull

/** Owns Android screenshot callback conversion and recycles late buffers.
 * The service decides whether capture is allowed and whether the resulting frame is still current.
 */
internal suspend fun captureDefaultDisplay(a11y: PrivaAccessibilityService): Bitmap? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    val result = CompletableDeferred<Bitmap?>()
    try {
        a11y.takeScreenshot(
            Display.DEFAULT_DISPLAY,
            java.util.concurrent.Executor { work -> Dispatchers.IO.dispatch(kotlin.coroutines.EmptyCoroutineContext, work) },
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                    val bitmap = runCatching {
                        screenshot.hardwareBuffer.use { hardware ->
                            Bitmap.wrapHardwareBuffer(hardware, screenshot.colorSpace)?.let { wrapped ->
                                try {
                                    wrapped.copy(Bitmap.Config.ARGB_8888, false)
                                } finally {
                                    wrapped.recycle()
                                }
                            }
                        }
                    }.getOrNull()
                    if (!result.complete(bitmap)) bitmap?.recycle()
                }

                override fun onFailure(errorCode: Int) {
                    result.complete(null)
                }
            }
        )
        return withTimeoutOrNull(2_500L) { result.await() }
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Exception) {
        return null
    } finally {
        result.cancel()
    }
}
