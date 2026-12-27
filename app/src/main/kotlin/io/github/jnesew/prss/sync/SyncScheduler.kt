package io.github.jnesew.prss.sync

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import io.github.jnesew.prss.model.SourceSummary
import io.github.jnesew.prss.data.FeedRepository
import io.github.jnesew.prss.data.ReaderPreferences

object SyncScheduler {
    private const val JOB_ID = 0x525353

    fun schedule(context: Context) {
        val app = context.applicationContext
        FeedRepository.get(app).submit({ schedule(app, sources.active()) })
    }

    private fun schedule(context: Context, sources: List<SourceSummary>) {
        val preferences = ReaderPreferences(context)
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (!preferences.backgroundRefresh()) {
            scheduler.cancel(JOB_ID)
            return
        }
        var minimumMinutes = maxOf(15L, preferences.refreshIntervalMinutes())
        for (source in sources) {
            if (!source.useGlobalSchedule) {
                minimumMinutes = minOf(minimumMinutes, maxOf(15L, source.refreshIntervalMinutes))
            }
        }
        val wifiOnly = sources.isNotEmpty() && sources.all {
            (if (it.useGlobalSchedule) preferences.networkPolicy() else it.networkPolicy) == "wifi"
        }
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, FeedSyncJobService::class.java))
            .setPeriodic(minimumMinutes * 60_000)
            .setPersisted(true)
        if (wifiOnly && Build.VERSION.SDK_INT >= 28) {
            job.setRequiredNetwork(NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .build())
        } else {
            // On older releases the coordinator checks transport. Unmetered is different from Wi-Fi.
            job.setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
        }
        scheduler.schedule(job.build())
    }
}
