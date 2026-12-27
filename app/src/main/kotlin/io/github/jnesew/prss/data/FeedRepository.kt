package io.github.jnesew.prss.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

internal class FeedRepository private constructor(context: Context) {
    private val database = AppDatabase.get(context)
    private val feeds = FeedOperations(context, database)
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    internal class Access(
        val database: AppDatabase,
        val timelines: ArticleStore,
        val sources: SourceStore,
        val feeds: FeedOperations,
    )

    private val access = Access(database, database.articles, database.sources, feeds)

    fun <T> submit(operation: Access.() -> T, complete: (Result<T>) -> Unit = {}) {
        worker.execute {
            val result = try {
                Result.success(access.operation())
            } catch (failure: Exception) {
                Result.failure(failure)
            }
            main.post { complete(result) }
        }
    }

    companion object {
        @Volatile private var instance: FeedRepository? = null

        fun get(context: Context): FeedRepository =
            instance ?: synchronized(this) {
                instance ?: FeedRepository(context.applicationContext).also { instance = it }
            }
    }
}
