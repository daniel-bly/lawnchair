package app.lawnchair.allapps

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.lawnchair.allapps.suggestions.loadDrawerRecents
import app.lawnchair.data.folder.FolderEntry
import app.lawnchair.data.folder.model.FolderViewModel
import app.lawnchair.preferences.PreferenceManager
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import app.lawnchair.util.categorizeAppsWithSystemAndGoogle
import app.lawnchair.util.observeOnce
import com.android.launcher3.InvariantDeviceProfile.OnIDPChangeListener
import com.android.launcher3.allapps.AllAppsStore
import com.android.launcher3.allapps.AlphabeticalAppsList
import com.android.launcher3.allapps.BaseAllAppsAdapter.AdapterItem
import com.android.launcher3.allapps.BaseAllAppsAdapter.VIEW_TYPE_ALL_APPS_DIVIDER
import com.android.launcher3.allapps.BaseAllAppsAdapter.VIEW_TYPE_DRAWER_RECENTS_HEADING
import com.android.launcher3.allapps.BaseAllAppsAdapter.VIEW_TYPE_ICON
import com.android.launcher3.allapps.PrivateProfileManager
import com.android.launcher3.allapps.WorkProfileManager
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon.FLAG_INSTALL_SESSION_ACTIVE
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.views.ActivityContext
import com.patrykmichalik.opto.core.onEach
import java.util.function.Predicate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Suppress("SYNTHETIC_PROPERTY_WITHOUT_JAVA_ORIGIN")
class LawnchairAlphabeticalAppsList<T>(
    private val context: T,
    private val appsStore: AllAppsStore<T>,
    workProfileManager: WorkProfileManager?,
    privateProfileManager: PrivateProfileManager?,
) : AlphabeticalAppsList<T>(context, appsStore, workProfileManager, privateProfileManager),
    OnIDPChangeListener,
    DefaultLifecycleObserver
    where T : Context, T : ActivityContext {

    private var hiddenApps: Set<String> = setOf()
    private val prefs2 = PreferenceManager2.getInstance(context)
    private val prefs = PreferenceManager.getInstance(context)

    private val viewModel = FolderViewModel(context.applicationContext as Application)
    private val folderList = mutableListOf<FolderEntry>()
    private val filteredList = mutableListOf<AppInfo>()
    private val isPersonalDrawer = privateProfileManager != null
    private var recentKeys: List<ComponentKey> = emptyList()
    private var prefetchedRecents: List<ComponentKey> = emptyList()
    private var recentsLoad: Job? = null
    private var showRecentUpdates = false
    private var waitingForAppModel = false

    fun refreshDrawerRecents(opening: Boolean) {
        showRecentUpdates = opening
        if (opening) setRecentKeys(prefetchedRecents)
        loadRecentKeys()
    }

    private fun loadRecentKeys() {
        recentsLoad?.cancel()
        waitingForAppModel = false
        if (!prefs2.drawerRecentsEnabled.firstCached()) {
            prefetchedRecents = emptyList()
            setRecentKeys(emptyList())
            return
        }
        val apps = appsStore.apps
        if (apps.isEmpty()) {
            waitingForAppModel = true
            return
        }
        recentsLoad = context.lifecycleScope.launch {
            prefetchedRecents = withContext(Dispatchers.IO) { loadDrawerRecents(context, apps) }
            if (showRecentUpdates) setRecentKeys(prefetchedRecents)
        }
    }

    fun freezeDrawerRecents() {
        showRecentUpdates = false
    }

    override fun onPause(owner: LifecycleOwner) {
        freezeDrawerRecents()
        waitingForAppModel = false
        recentsLoad?.cancel()
        // Recheck Usage Access after returning from Android settings.
        prefetchedRecents = emptyList()
    }

    override fun onAppsUpdated() {
        super.onAppsUpdated()
        if (waitingForAppModel && appsStore.apps.isNotEmpty()) loadRecentKeys()
    }

    private fun setRecentKeys(keys: List<ComponentKey>) {
        if (keys == recentKeys) return
        recentKeys = keys
        updateAdapterItems()
    }

    private fun addRecentApps(): Int {
        if (recentKeys.isEmpty() || !prefs2.drawerRecentsEnabled.firstCached()) return 0
        val maxApps = context.deviceProfile.numShownAllAppsColumns * prefs2.drawerRecentsRows.firstCached().coerceIn(1, 3)
        val icons = recentKeys.asSequence()
            .filterNot { it.toString() in hiddenApps }
            .mapNotNull(appsStore::getApp)
            .filter { !it.isDisabled && !it.isArchived && (it.runtimeStatusFlags and FLAG_INSTALL_SESSION_ACTIVE) == 0 }
            .take(maxApps)
            .map(::RecentAppItem)
            .toList()
        if (icons.isEmpty()) return 0
        if (prefs2.drawerRecentsHeading.firstCached()) mAdapterItems.add(AdapterItem(VIEW_TYPE_DRAWER_RECENTS_HEADING))
        mAdapterItems.addAll(icons)
        // The full-width divider finishes even a partial row before the A–Z grid.
        mAdapterItems.add(AdapterItem(VIEW_TYPE_ALL_APPS_DIVIDER))
        return mAdapterItems.size
    }

    private class RecentAppItem(app: AppInfo) : AdapterItem(VIEW_TYPE_ICON) {
        init {
            itemInfo = app
        }

        override fun isSameAs(other: AdapterItem) = other is RecentAppItem &&
            itemInfo.toComponentKey() == other.itemInfo.toComponentKey()
    }

    init {
        context.deviceProfile.inv.addOnChangeListener(this)
        context.lifecycle.addObserver(this)
        try {
            prefs2.hiddenApps.onEach(launchIn = context.lifecycleScope) {
                hiddenApps = it
                onAppsUpdated()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to initialize hidden apps", t)
        }
        observeFolders()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        context.deviceProfile.inv.removeOnChangeListener(this)
    }

    private fun observeFolders() {
        viewModel.folders.observeOnce(context) { folders ->
            if (folders != null) {
                folderList.clear()
                folderList.addAll(folders)
                updateAdapterItems()
            }
        }
    }

    override fun updateItemFilter(itemFilter: Predicate<ItemInfo>?) {
        mItemFilter = Predicate { info ->
            require(info is AppInfo) { "`info` must be an instance of `AppInfo`." }
            val componentKey = info.toComponentKey().toString()
            (itemFilter?.test(info) != false) && !hiddenApps.contains(componentKey)
        }
        onAppsUpdated()
    }

    override fun addAppsWithSections(appList: List<AppInfo?>?, startPosition: Int): Int {
        if (appList.isNullOrEmpty()) return startPosition
        val drawerListDefault = prefs.drawerList.get()
        filteredList.clear()
        var position = startPosition

        // Show app drawer folders only on main profile, to prevent state complexity
        if (isWorkOrPrivateSpace(appList)) return super.addAppsWithSections(appList, position)

        if (startPosition == 0 && isPersonalDrawer) position += addRecentApps()

        if (!drawerListDefault) {
            val validApps = appList.mapNotNull { it }
            val finalCategorizedApps = categorizeAppsWithSystemAndGoogle(validApps, context)

            finalCategorizedApps.forEach { (category, apps) ->
                if (apps.size == 1) {
                    mAdapterItems.add(AdapterItem.asApp(apps.first()))
                } else {
                    val folderInfo = FolderInfo().apply {
                        title = category
                        apps.forEach { add(it) }
                    }
                    mAdapterItems.add(AdapterItem.asFolder(folderInfo))
                }
                position++
            }
        } else {
            folderList.forEach { folderEntry ->
                val resolvedApps = folderEntry.itemComponentKeys.mapNotNull { keyString ->
                    val componentKey = ComponentKey.fromString(keyString) ?: return@mapNotNull null
                    appsStore.getApp(componentKey) as? AppInfo
                }

                val minFolderSize = if (prefs.hideSingleAppFolders.get()) 2 else 1
                if (resolvedApps.size >= minFolderSize) {
                    val folderInfo = FolderInfo().apply {
                        id = folderEntry.id
                        title = folderEntry.title
                        resolvedApps.forEach { add(it) }
                    }
                    mAdapterItems.add(AdapterItem.asFolder(folderInfo))
                    position++

                    if (prefs.folderApps.get()) {
                        filteredList.addAll(resolvedApps)
                    }
                }
            }
            val remainingApps = appList.filterNot { app -> filteredList.contains(app) && prefs.folderApps.get() }
            position = super.addAppsWithSections(remainingApps, position)
        }

        return position
    }

    override fun onIdpChanged(modelPropertiesChanged: Boolean) {
        onAppsUpdated()
    }
}
