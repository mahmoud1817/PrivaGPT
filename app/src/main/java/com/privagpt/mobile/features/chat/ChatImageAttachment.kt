package com.privagpt.mobile.features.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File

/** Read the user-selected content only; bound decode, strip EXIF, never persist in history. */
internal object ChatImageAttachment {
    fun makeJpeg(context: Context, uri: Uri): File {
        require(uri.scheme == "content") { "Select an image with Android's photo picker." }
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            require(w > 0 && h > 0 && w.toLong() * h <= 150_000_000L) { "Unsupported image size." }
            val scale = (1600.0 / maxOf(w, h)).coerceAtMost(1.0)
            decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        try {
            val output = File.createTempFile("chat-attachment-", ".jpg", context.cacheDir)
            try {
                output.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it)) }
                return output
            } catch (t: Throwable) {
                output.delete()
                throw t
            }
        } finally {
            bitmap.recycle()
        }
    }
}
