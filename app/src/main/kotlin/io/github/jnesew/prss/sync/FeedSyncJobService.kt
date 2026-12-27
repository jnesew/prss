package io.github.jnesew.prss.sync

import android.app.job.JobParameters
import android.app.job.JobService
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

class FeedSyncJobService : JobService() {
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var active: JobParameters? = null

    override fun onStartJob(parameters: JobParameters): Boolean {
        active = parameters
        executor.execute {
            val retry = runCatching { !SyncCoordinator.get(this).refreshDue().succeeded }.getOrDefault(true)
            main.post {
                if (active === parameters) {
                    active = null
                    jobFinished(parameters, retry)
                }
            }
        }
        return true
    }

    override fun onStopJob(parameters: JobParameters): Boolean {
        if (active === parameters) active = null
        return true
    }

    override fun onDestroy() {
        active = null
        executor.shutdownNow()
        super.onDestroy()
    }
}
