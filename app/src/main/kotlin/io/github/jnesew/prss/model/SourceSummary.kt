package io.github.jnesew.prss.model

data class SourceSummary(
    val id: Long,
    val name: String,
    val unreadCount: Int,
    val lastSync: Long,
    val lastError: String,
    val showThumbnails: Boolean,
    val imagePolicy: String,
    val markReadOnOpen: Boolean,
    val useGlobalSchedule: Boolean,
    val refreshIntervalMinutes: Long,
    val networkPolicy: String,
)
