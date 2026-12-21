package com.ytdost.app.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ytdost.app.ai.NudgeEngine
import com.ytdost.app.ai.NudgeText
import com.ytdost.app.data.Prefs
import com.ytdost.app.yt.YouTubeRepository
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

class NudgeWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {

    override suspend fun doWork(): Result {
        val p = Prefs.get(applicationContext)
        if (!p.nudgeEnabled || p.ytKey.isBlank() || p.handle.isBlank()) return Result.success()
        return try {
            val snap = YouTubeRepository().snapshot(p.ytKey, p.handle, force = true)
            val nudge = NudgeEngine.evaluate(p, snap)
            if (nudge != null) {
                val text = NudgeText.build(p, snap, nudge)
                Notifier.show(applicationContext, text)
                NudgeEngine.markShown(p, nudge)
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.success()
        }
    }
}

object NudgeScheduler {
    private const val NAME = "yt_dost_nudge"
    fun update(ctx: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(ctx.applicationContext)
        if (!enabled) {
            wm.cancelUniqueWork(NAME)
            return
        }
        val req = PeriodicWorkRequestBuilder<NudgeWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }
}
