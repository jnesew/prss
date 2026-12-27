package io.github.jnesew.prss.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import io.github.jnesew.prss.feed.FeedUrl
import io.github.jnesew.prss.feed.NetworkClient
import io.github.jnesew.prss.sync.NetworkPolicy
import java.io.File
import java.io.IOException
import java.lang.ref.WeakReference
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

internal class ThumbnailLoader(context: Context) {
    private val app = context.applicationContext
    private val policy = NetworkPolicy(app)
    private val cache = synchronized(ThumbnailLoader::class.java) {
        shared ?: ThumbnailCache(File(app.cacheDir, "feed_thumbnails")).also { shared = it }
    }

    private class Binding {
        @Volatile var cancelled = false
    }

    fun load(url: String, view: ImageView, imagePolicy: String) {
        (view.tag as? Binding)?.cancelled = true
        val binding = Binding()
        view.tag = binding
        view.setImageDrawable(null)
        if (url.isBlank()) return
        cache.memory(url)?.let {
            view.setImageBitmap(it)
            return
        }
        val target = WeakReference(view)
        val generation = cache.generation
        network.execute {
            if (binding.cancelled || target.get() == null || generation != cache.generation) return@execute
            val bitmap = try {
                // Validate absolute URLs before either loading disk content or starting a request.
                FeedUrl.origin(url)
                cache.read(url, generation) ?: if (policy.allows(imagePolicy)) {
                    ThumbnailDecoder.decode(transport.getImage(url, MAX_BYTES))?.also {
                        cache.write(url, it, generation)
                    }
                } else null
            } catch (_: IOException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
            if (bitmap != null) main.post {
                target.get()?.takeIf { it.tag === binding && generation == cache.generation }?.setImageBitmap(bitmap)
            }
        }
    }

    fun clear(complete: () -> Unit) {
        maintenance.execute {
            cache.clear()
            main.post { complete() }
        }
    }

    companion object {
        internal const val MAX_BYTES = 5 * 1024 * 1024
        private var shared: ThumbnailCache? = null
        private val transport = NetworkClient()
        private val main = Handler(Looper.getMainLooper())
        private val maintenance = java.util.concurrent.Executors.newSingleThreadExecutor()
        private val network = ThreadPoolExecutor(
            3, 3, 0, TimeUnit.MILLISECONDS, ArrayBlockingQueue(64), ThreadPoolExecutor.DiscardOldestPolicy(),
        )
    }
}
