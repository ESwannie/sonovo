package com.lastwave.app.data.network

import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.search.SearchTab
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

data class OfflineStatus(
    val isNetworkOnline: Boolean = true,
    val manualOfflineEnabled: Boolean = false,
) {
    val isEffectivelyOffline: Boolean get() = manualOfflineEnabled || !isNetworkOnline
    val isAutoOffline: Boolean get() = !manualOfflineEnabled && !isNetworkOnline
}

internal object OfflineModeResolver {
    fun resolveSearchTab(
        currentTab: SearchTab,
        offline: OfflineStatus,
        previousOnlineTab: SearchTab?,
    ): SearchTab = when {
        offline.isEffectivelyOffline -> SearchTab.LOCAL
        currentTab == SearchTab.LOCAL && previousOnlineTab != null -> previousOnlineTab
        else -> currentTab
    }
}

@Singleton
class OfflineModeController @Inject constructor(
    networkMonitor: NetworkMonitor,
    private val settingsPreferences: SettingsPreferences,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val status: StateFlow<OfflineStatus> = combine(
        networkMonitor.isOnline,
        settingsPreferences.settings.map { it.offlineModeEnabled }.distinctUntilChanged(),
    ) { online, manual ->
        OfflineStatus(isNetworkOnline = online, manualOfflineEnabled = manual)
    }
        .distinctUntilChanged()
        .stateIn(
            scope = scope,
            started = SharingStarted.Eagerly,
            initialValue = OfflineStatus(
                isNetworkOnline = networkMonitor.isCurrentlyConnected(),
                manualOfflineEnabled = false,
            ),
        )

    suspend fun setManualOffline(enabled: Boolean) {
        settingsPreferences.setOfflineModeEnabled(enabled)
    }
}
