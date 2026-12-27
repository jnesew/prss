package io.github.jnesew.prss.util

object RetentionPolicy {
    fun cutoff(now: Long, retentionDays: Int): Long? =
        if (retentionDays > 0) now - retentionDays * 86_400_000L else null

    fun shouldRetain(
        saved: Boolean,
        read: Boolean,
        publishedAt: Long,
        now: Long,
        retentionDays: Int,
    ): Boolean {
        val cutoff = cutoff(now, retentionDays) ?: return true
        return saved || !read || publishedAt <= 0 || publishedAt >= cutoff
    }

    fun countsTowardLimit(saved: Boolean): Boolean = !saved
}
