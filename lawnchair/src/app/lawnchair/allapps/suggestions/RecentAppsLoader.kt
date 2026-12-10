package app.lawnchair.allapps.suggestions

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import androidx.annotation.WorkerThread
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.util.ComponentKey
import java.util.concurrent.TimeUnit

private val usageLookback = TimeUnit.DAYS.toMillis(7)

private val lawnchairPackages = setOf(
    "app.lawnchair",
    "app.lawnchair.debug",
    "app.lawnchair.nightly",
    "app.lawnchair.nightly.debug",
    "app.lawnchair.play",
    "app.lawnchair.play.debug",
)

fun hasDrawerUsageAccess(context: Context): Boolean {
    val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
    @Suppress("DEPRECATION")
    return when (appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)) {
        AppOpsManager.MODE_ALLOWED -> true
        AppOpsManager.MODE_DEFAULT -> context.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        else -> false
    }
}

@WorkerThread
internal fun loadDrawerRecents(context: Context, apps: Array<AppInfo>): List<ComponentKey> {
    val prefs = PreferenceManager2.getInstance(context)
    val eligible = eligibleSuggestionApps(context, apps).filterValues {
        it.targetPackage !in lawnchairPackages && !it.isDisabled && !it.isArchived
    }
    if (eligible.isEmpty()) return emptyList()
    val packages = eligible.values.mapNotNull { it.targetPackage }.toSet()
    val launchHistory = AppLaunchStore.getInstance(context).getLaunches()
    val now = System.currentTimeMillis()
    val foreground = if (prefs.drawerRecentsDeviceUsage.firstCached()) loadForegroundTimes(context, packages, now) else emptyMap()
    val candidates = eligible.mapNotNull { (key, app) ->
        app.targetPackage?.let { RecentAppRanking.Candidate(key, it, launchHistory[key]?.lastLaunched ?: 0) }
    }
    return RecentAppRanking.rank(candidates, foreground, now).map { eligible.getValue(it).toComponentKey() }
}

@WorkerThread
private fun loadForegroundTimes(context: Context, packages: Set<String>, now: Long): Map<String, Long> {
    return try {
        if (!hasDrawerUsageAccess(context)) return emptyMap()
        val stats = context.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val start = now - usageLookback
        val events = stats.queryEvents(start, now) ?: return emptyMap()
        val event = UsageEvents.Event()
        val latest = mutableMapOf<String, Long>()
        // ACTIVITY_RESUMED is the same event ID called MOVE_TO_FOREGROUND before Android 10.
        while (events.hasNextEvent() && events.getNextEvent(event)) {
            val name = event.packageName
            val time = event.timeStamp
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED && name in packages && time in start..now) {
                latest[name] = maxOf(time, latest[name] ?: 0)
            }
        }
        if (hasDrawerUsageAccess(context)) latest else emptyMap()
    } catch (_: RuntimeException) {
        // Access can change during a query, and vendors can return incomplete data.
        emptyMap()
    }
}
