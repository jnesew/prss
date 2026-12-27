package io.github.jnesew.prss.ui

import io.github.jnesew.prss.sync.SyncCoordinator.Result
import io.github.jnesew.prss.sync.SyncCoordinator.Status
import io.github.jnesew.prss.sync.SyncCoordinator.Summary

internal fun Result.message(): String = when (status) {
    Status.UPDATED -> when {
        missingBodies > 0 -> "$missingBodies stored articles could not be refilled from this feed"
        inserted > 0 -> "$inserted new articles"
        else -> "Up to date"
    }
    Status.ALREADY_RUNNING -> "This feed is already refreshing"
    Status.NO_FEED -> "Feed no longer exists"
    Status.WAITING_FOR_NETWORK -> "Waiting for an allowed network"
    Status.SETTINGS_CHANGED -> "Feed settings changed. Refresh again."
    Status.AUTH -> "Check feed authentication"
    Status.HTTP -> "Feed request failed (HTTP $http)"
    Status.INVALID_FEED -> "Feed format could not be read"
    Status.FAILED -> "Feed could not be refreshed"
}

internal fun Summary.message(): String {
    val failed = results.filterNot { Summary(listOf(it)).succeeded }
    val inserted = results.sumOf { it.inserted }
    return when {
        failed.size == 1 && results.size == 1 -> failed.first().message()
        failed.isNotEmpty() -> "$inserted new · ${failed.size} feeds could not refresh"
        results.isNotEmpty() && results.all { it.status == Status.ALREADY_RUNNING } -> "Already refreshing"
        inserted > 0 -> "$inserted new articles"
        else -> "Up to date"
    }
}
