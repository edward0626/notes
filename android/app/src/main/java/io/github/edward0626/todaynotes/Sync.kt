package io.github.edward0626.todaynotes

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** 背景同步：有網路時跑一次 DriveSync，跑完重畫小工具。 */
class SyncWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val outcome = DriveSync.sync(applicationContext)
        NotesWidgetProvider.refresh(applicationContext)
        return if (outcome == DriveSync.Outcome.ERROR && runAttemptCount < 3) Result.retry() else Result.success()
    }
}

object Sync {
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private fun online() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** 資料有變動後呼叫：排一個背景同步（沒網路時會等到有網路）。 */
    fun request(ctx: Context) {
        val app = ctx.applicationContext
        if (!DriveSync.isSignedIn(app)) return
        val work = OneTimeWorkRequest.Builder(SyncWorker::class.java)
            .setConstraints(online())
            .setInitialDelay(2, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork("sync-now", ExistingWorkPolicy.REPLACE, work)
        ensurePeriodic(app)
    }

    /** 每 15 分鐘（Android 允許的最短間隔）抓一次其他裝置的變更。 */
    fun ensurePeriodic(ctx: Context) {
        val work = PeriodicWorkRequest.Builder(SyncWorker::class.java, 15, TimeUnit.MINUTES)
            .setConstraints(online())
            .build()
        WorkManager.getInstance(ctx.applicationContext)
            .enqueueUniquePeriodicWork("sync-periodic", ExistingPeriodicWorkPolicy.KEEP, work)
    }

    /** App 開著時立刻同步，完成後在主執行緒回呼。 */
    fun runNow(ctx: Context, done: (DriveSync.Outcome) -> Unit) {
        val app = ctx.applicationContext
        executor.execute {
            val outcome = DriveSync.sync(app)
            NotesWidgetProvider.refresh(app)
            main.post { done(outcome) }
        }
    }
}
