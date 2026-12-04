package com.cellsense.core.telemetry.source

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.domain.repository.ForegroundAppSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidForegroundAppSource @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ForegroundAppSource {

    private val appOpsManager = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
    private val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
    private val packageManager = context.packageManager
    private val labelCache = ConcurrentHashMap<String, String>()

    override fun hasUsageAccess(): Boolean {
        val manager = appOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
                context.attributionTag,
            )
        } else {
            @Suppress("DEPRECATION")
            manager.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    override suspend fun getCurrentForegroundApp(): Pair<String, String>? = withContext(ioDispatcher) {
        if (!hasUsageAccess()) return@withContext null
        val stats = usageStatsManager ?: return@withContext null

        val now = System.currentTimeMillis()
        val events = stats.queryEvents(now - 120_000L, now) ?: return@withContext null
        val event = UsageEvents.Event()
        var latestPackage: String? = null
        var latestTime = 0L

        @Suppress("DEPRECATION")
        val resumedType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            UsageEvents.Event.ACTIVITY_RESUMED
        } else {
            UsageEvents.Event.MOVE_TO_FOREGROUND
        }

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == resumedType && event.timeStamp >= latestTime) {
                latestTime = event.timeStamp
                latestPackage = event.packageName
            }
        }

        val pkg = latestPackage ?: return@withContext null
        val label = labelCache.getOrPut(pkg) {
            runCatching {
                val appInfo = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(appInfo).toString()
            }.getOrElse { pkg }
        }
        pkg to label
    }
}
