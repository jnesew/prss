package io.github.jnesew.prss.ui

import android.graphics.Bitmap
import android.util.LruCache
import java.io.File
import java.io.IOException
import java.security.MessageDigest

internal class ThumbnailCache(private val directory: File) {
    private val memory = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    @Volatile var generation = 0
        private set

    fun memory(url: String): Bitmap? = memory.get(url)

    @Synchronized
    fun read(url: String, generation: Int): Bitmap? {
        if (this.generation != generation) return null
        memory(url)?.let { return it }
        val file = File(directory, hash(url))
        if (!file.isFile) return null
        val bitmap = try {
            if (file.length() in 1L..ThumbnailLoader.MAX_BYTES.toLong())
                ThumbnailDecoder.decode(file.readBytes()) else null
        } catch (_: IOException) {
            null
        }
        if (bitmap == null) file.delete()
        else {
            file.setLastModified(System.currentTimeMillis())
            memory.put(url, bitmap)
        }
        return bitmap
    }

    @Synchronized
    fun write(url: String, bitmap: Bitmap, generation: Int) {
        if (this.generation != generation) return
        memory.put(url, bitmap)
        if (!directory.isDirectory && !directory.mkdirs()) return
        val file = File(directory, hash(url))
        try {
            val encoded = file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!encoded) file.delete()
            trim()
        } catch (_: IOException) {
            file.delete()
        }
    }

    @Synchronized
    fun clear() {
        generation++
        memory.evictAll()
        directory.listFiles()?.forEach { it.delete() }
    }

    private fun trim() {
        val files = directory.listFiles().orEmpty().sortedBy { it.lastModified() }
        var bytes = files.sumOf { it.length() }
        for (file in files) {
            if (bytes <= DISK_BUDGET) break
            val length = file.length()
            if (file.delete()) bytes -= length
        }
    }

    private fun hash(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    companion object {
        private const val DISK_BUDGET = 32L * 1024 * 1024
    }
}
