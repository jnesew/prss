package io.github.jnesew.prss.util

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RetentionPolicyTest {
    @Test
    fun savedArticlesBypassAgeAndCountCleanup() {
        val now = 2_000_000_000_000L
        val ninetyDaysAgo = now - 90L * 24 * 60 * 60 * 1000

        assertTrue(RetentionPolicy.shouldRetain(true, true, ninetyDaysAgo, now, 30))
        assertTrue(RetentionPolicy.shouldRetain(true, true, ninetyDaysAgo, now, 1))
        assertFalse(RetentionPolicy.countsTowardLimit(true))
        assertTrue(RetentionPolicy.countsTowardLimit(false))
    }

    @Test
    fun ageCleanupPreservesUnreadAndIndefinitelyRetainedArticles() {
        val now = 2_000_000_000_000L
        val ninetyDaysAgo = now - 90L * 24 * 60 * 60 * 1000

        assertFalse(RetentionPolicy.shouldRetain(false, true, ninetyDaysAgo, now, 30))
        assertTrue(RetentionPolicy.shouldRetain(false, false, ninetyDaysAgo, now, 30))
        assertTrue(RetentionPolicy.shouldRetain(false, true, ninetyDaysAgo, now, 0))
    }
}
