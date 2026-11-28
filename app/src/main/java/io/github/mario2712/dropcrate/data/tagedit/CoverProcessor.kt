package io.github.mario2712.dropcrate.data.tagedit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream

/** Größenberechnung für Cover (reine Logik, testbar). */
object CoverMath {
    data class Rect(val left: Int, val top: Int, val size: Int)

    /** Zentrierter quadratischer Ausschnitt (ART-03). */
    fun centerSquare(width: Int, height: Int): Rect {
        val size = minOf(width, height)
        return Rect((width - size) / 2, (height - size) / 2, size)
    }

    /** Zielkantenlänge: nie hochskalieren, höchstens [maxSize]. */
    fun targetSize(squareSize: Int, maxSize: Int): Int = minOf(squareSize, maxSize)

    /** Zweierpotenz zum speicherschonenden Dekodieren großer Bilder. */
    fun sampleSize(width: Int, height: Int, maxSize: Int): Int {
        var sample = 1
        while (minOf(width, height) / (sample * 2) >= maxSize) sample *= 2
        return sample
    }
}

/** Bereitet ein gewähltes Bild als eingebettetes Cover auf: quadratisch, max. [maxSize] px, JPEG (ART-03). */
class CoverProcessor(private val context: Context) {

    fun fromUri(uri: Uri, maxSize: Int = DEFAULT_MAX_SIZE): ByteArray? = runCatching {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        fromBytes(bytes, maxSize)
    }.getOrNull()

    fun fromBytes(bytes: ByteArray, maxSize: Int = DEFAULT_MAX_SIZE): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply { inSampleSize = CoverMath.sampleSize(bounds.outWidth, bounds.outHeight, maxSize) }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val rect = CoverMath.centerSquare(decoded.width, decoded.height)
        val square = Bitmap.createBitmap(decoded, rect.left, rect.top, rect.size, rect.size)
        val target = CoverMath.targetSize(rect.size, maxSize)
        val scaled = if (target != rect.size) Bitmap.createScaledBitmap(square, target, target, true) else square
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        return out.toByteArray()
    }

    companion object {
        const val DEFAULT_MAX_SIZE = 800
        const val JPEG_QUALITY = 85
    }
}
