package io.github.jnesew.prss.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory

internal object ThumbnailDecoder {
    private const val MAX_DIMENSION = 8192
    private const val MAX_PIXELS = 24_000_000L
    private const val THUMBNAIL_DIMENSION = 384

    fun decode(bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty() || bytes.size > ThumbnailLoader.MAX_BYTES) return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        val width = options.outWidth
        val height = options.outHeight
        if (width !in 1..MAX_DIMENSION || height !in 1..MAX_DIMENSION || width.toLong() * height > MAX_PIXELS)
            return null
        var sample = 1
        while (maxOf(width, height) / sample > THUMBNAIL_DIMENSION) sample *= 2
        options.inJustDecodeBounds = false
        options.inSampleSize = sample
        options.inPreferredConfig = Bitmap.Config.ARGB_8888
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }
}
