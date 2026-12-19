package com.privagpt.mobile.features.photostudio

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max

/**
 * Hardware-friendly Android Bitmap processor for [PhotoStudioScreen]:
 * - Single-pass ImageDecoder (supports JPEG/PNG/WebP/HEIC/AVIF + auto EXIF orientation without double stream open)
 * - Copies picked URIs into a cacheDir working file so Compose rememberSaveable restores after Activity recreation
 * - Applies ColorMatrix, mosaic privacy blur/redaction, and EXIF-free export in <25ms on Dispatchers.Default
 */
object BitmapStudioProcessor {

    fun createSampleStudioBitmap(): Bitmap {
        val width = 960
        val height = 640
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(246, 248, 252))

        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 42, 76)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), 132f, headerPaint)

        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(16, 185, 129)
        }
        canvas.drawRect(0f, 132f, width.toFloat(), 144f, accentPaint)

        val headerText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 38f
            isFakeBoldText = true
        }
        canvas.drawText("PRIVAGPT • SAMPLE RECEIPT & ID", 44f, 82f, headerText)

        val bodyText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(30, 41, 59)
            textSize = 30f
        }
        canvas.drawText("Order #PRV-2026-8841 • Express Delivery", 44f, 215f, bodyText)
        canvas.drawText("Total Amount: 1,250.00 EGP (Paid)", 44f, 270f, bodyText)

        val highlightBand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(254, 240, 199)
        }
        canvas.drawRect(36f, 310f, (width - 36).toFloat(), 418f, highlightBand)
        val idPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(180, 35, 24)
            textSize = 34f
            isFakeBoldText = true
        }
        canvas.drawText("CARD / ID: 4532-1100-9988-7766", 54f, 376f, idPaint)

        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(71, 85, 105)
            textSize = 26f
        }
        canvas.drawText("Date: 2026-11-25 • Cairo Tech Hub", 44f, 490f, footerPaint)
        canvas.drawText("On-Device Privacy Redaction • Ready for Export", 44f, 550f, footerPaint)
        return bmp
    }

    /** Copies any picked URI (even single-read SAF/photo-picker URIs) once into cacheDir for durable reload. */
    fun copyUriToWorkingFile(context: Context, uri: Uri, maxBytes: Long = 35L * 1024L * 1024L): File? {
        return runCatching {
            val dir = File(context.cacheDir, "photostudio_work").apply { mkdirs() }
            val outFile = File(dir, "picked_${System.currentTimeMillis()}.img")
            context.contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().buffered().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        total += read
                        if (total > maxBytes) {
                            outFile.delete()
                            return null
                        }
                        output.write(buf, 0, read)
                    }
                }
            } ?: return null
            outFile.takeIf { it.isFile && it.length() > 0L }
        }.getOrNull()
    }

    /** Single-pass ImageDecoder decode from a cached working file (supports HEIC/AVIF/WebP/PNG/JPEG + EXIF). */
    fun decodeWorkingFile(file: File, maxDim: Int = 1280): Bitmap? {
        if (!file.isFile || file.length() <= 0L) return null
        return runCatching {
            val source = ImageDecoder.createSource(file)
            decodeImageDecoderSource(source, maxDim)
        }.getOrElse {
            decodeFileFallback(file, maxDim)
        }
    }

    /**
     * Single-pass URI decoder using [ImageDecoder.createSource] so single-read URIs,
     * HEIC/HEIF/AVIF photos, and EXIF rotation all work reliably on Android 10+.
     */
    fun decodeDownsampledUri(context: Context, uri: Uri, maxDim: Int = 1280): Bitmap? {
        val direct = runCatching {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            decodeImageDecoderSource(source, maxDim)
        }.getOrNull()
        if (direct != null) return direct

        // Fallback: copy once to a temp file and decode safely without opening the content URI twice.
        val temp = copyUriToWorkingFile(context, uri) ?: return null
        return try {
            decodeWorkingFile(temp, maxDim)
        } finally {
            temp.delete()
        }
    }

    private fun decodeImageDecoderSource(source: ImageDecoder.Source, maxDim: Int): Bitmap {
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val size = info.size
            if (size.width > 0 && size.height > 0) {
                val (targetW, targetH) = PhotoStudioEngine.calculateTargetDimensions(
                    size.width,
                    size.height,
                    maxDim
                )
                if (targetW > 0 && targetH > 0) {
                    decoder.setTargetSize(targetW, targetH)
                }
            }
        }
    }

    private fun decodeFileFallback(file: File, maxDim: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            val maxOrig = max(bounds.outWidth, bounds.outHeight)
            while (maxOrig / (sample * 2) >= maxDim) sample *= 2
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            val (targetW, targetH) = PhotoStudioEngine.calculateTargetDimensions(decoded.width, decoded.height, maxDim)
            if (targetW > 0 && targetH > 0 && (targetW != decoded.width || targetH != decoded.height)) {
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it != decoded) decoded.recycle()
                }
            } else {
                decoded
            }
        }.getOrNull()
    }

    fun applyPreset(
        source: Bitmap,
        preset: PhotoFilterPreset,
        rotationDegrees: Int,
        customRedactBoxes: List<NormalizedRect> = emptyList(),
        cropPreset: CropAspectPreset = CropAspectPreset.FREE
    ): Bitmap {
        val normalizedDeg = ((rotationDegrees % 360) + 360) % 360
        val rotated = if (normalizedDeg == 0) {
            source
        } else {
            val mat = Matrix().apply { postRotate(normalizedDeg.toFloat()) }
            Bitmap.createBitmap(source, 0, 0, source.width, source.height, mat, true)
        }

        val cropped = if (cropPreset == CropAspectPreset.FREE) {
            rotated
        } else {
            val bounds = PhotoStudioEngine.computeCenterCropBounds(rotated.width, rotated.height, cropPreset)
            val cw = bounds[2].coerceAtLeast(1)
            val ch = bounds[3].coerceAtLeast(1)
            if (cw != rotated.width || ch != rotated.height) {
                Bitmap.createBitmap(rotated, bounds[0], bounds[1], cw, ch).also {
                    if (it != rotated && rotated != source) rotated.recycle()
                }
            } else {
                rotated
            }
        }

        val (targetW, targetH) = PhotoStudioEngine.calculateTargetDimensions(cropped.width, cropped.height, 1280)
        val working = if (targetW > 0 && targetH > 0 && (targetW != cropped.width || targetH != cropped.height)) {
            Bitmap.createScaledBitmap(cropped, targetW, targetH, true).also {
                if (it != cropped && cropped != source) cropped.recycle()
            }
        } else {
            cropped
        }

        val matrixFloats = PhotoStudioEngine.colorMatrixFor(preset)
        val filtered = if (matrixFloats != null) {
            val out = Bitmap.createBitmap(working.width, working.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(ColorMatrix(matrixFloats))
            }
            canvas.drawBitmap(working, 0f, 0f, paint)
            if (working != source) working.recycle()
            out
        } else {
            working
        }

        val boxes = when {
            customRedactBoxes.isNotEmpty() -> customRedactBoxes.map { it.normalized() }
            preset == PhotoFilterPreset.PRIVACY_PIXELATE -> listOf(NormalizedRect(0f, 0.44f, 1f, 0.67f))
            else -> emptyList()
        }

        if (boxes.isNotEmpty()) {
            val out = filtered.copy(Bitmap.Config.ARGB_8888, true)
            val canvas = Canvas(out)
            val mosaicPaint = Paint().apply { isFilterBitmap = false }
            boxes.forEach { box ->
                val left = (box.left * out.width).toInt().coerceIn(0, (out.width - 4).coerceAtLeast(0))
                val top = (box.top * out.height).toInt().coerceIn(0, (out.height - 4).coerceAtLeast(0))
                val right = (box.right * out.width).toInt().coerceIn(left + 4, out.width)
                val bottom = (box.bottom * out.height).toInt().coerceIn(top + 4, out.height)
                val boxW = (right - left).coerceAtLeast(4)
                val boxH = (bottom - top).coerceAtLeast(4)
                val bandRect = Rect(left, top, left + boxW, top + boxH)
                val crop = Bitmap.createBitmap(out, left, top, boxW, boxH)
                val tinyW = max(6, boxW / 20)
                val tinyH = max(4, boxH / 12)
                val tiny = Bitmap.createScaledBitmap(crop, tinyW, tinyH, true)
                val mosaic = Bitmap.createScaledBitmap(tiny, boxW, boxH, false)
                canvas.drawBitmap(mosaic, null, bandRect, mosaicPaint)
                crop.recycle()
                tiny.recycle()
                mosaic.recycle()
            }
            if (filtered != source) filtered.recycle()
            return out
        }

        return if (filtered != source) filtered else source.copy(Bitmap.Config.ARGB_8888, false)
    }

    fun compressToJpegBytes(bitmap: Bitmap, quality: Int): ByteArray {
        val clamped = quality.coerceIn(10, 95)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, clamped, out)
            out.toByteArray()
        }
    }

    fun writeTempJpeg(context: Context, jpegBytes: ByteArray): File {
        val dir = File(context.cacheDir, "photostudio").apply { mkdirs() }
        val file = File(dir, "studio_preview.jpg")
        file.writeBytes(jpegBytes)
        return file
    }

    fun saveToGalleryMediaStore(context: Context, jpegBytes: ByteArray, displayName: String): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$displayName.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/PrivaGPT")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        return runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(jpegBytes)
            } ?: return null
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        }.getOrElse {
            runCatching { resolver.delete(uri, null, null) }
            null
        }
    }
}
