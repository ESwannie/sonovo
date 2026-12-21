package com.lastwave.app.data.network

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.search.SearchTab
import org.junit.Test

class OfflineModeResolverTest {

    @Test
    fun computesEffectiveAndAutoOfflineStates() {
        val online = OfflineStatus(isNetworkOnline = true, manualOfflineEnabled = false)
        assertThat(online.isEffectivelyOffline).isFalse()
        assertThat(online.isAutoOffline).isFalse()

        val autoOffline = OfflineStatus(isNetworkOnline = false, manualOfflineEnabled = false)
        assertThat(autoOffline.isEffectivelyOffline).isTrue()
        assertThat(autoOffline.isAutoOffline).isTrue()

        val manualOffline = OfflineStatus(isNetworkOnline = true, manualOfflineEnabled = true)
        assertThat(manualOffline.isEffectivelyOffline).isTrue()
        assertThat(manualOffline.isAutoOffline).isFalse()
    }

    @Test
    fun switchesSearchTabToLocalWhenOfflineAndRestoresOnReconnect() {
        val offline = OfflineStatus(isNetworkOnline = false, manualOfflineEnabled = false)
        val online = OfflineStatus(isNetworkOnline = true, manualOfflineEnabled = false)

        assertThat(
            OfflineModeResolver.resolveSearchTab(
                currentTab = SearchTab.TRACKS,
                offline = offline,
                previousOnlineTab = null,
            ),
        ).isEqualTo(SearchTab.LOCAL)

        assertThat(
            OfflineModeResolver.resolveSearchTab(
                currentTab = SearchTab.LOCAL,
                offline = online,
                previousOnlineTab = SearchTab.ARTISTS,
            ),
        ).isEqualTo(SearchTab.ARTISTS)

        // If the user was already browsing LOCAL intentionally while online, keep LOCAL.
        assertThat(
            OfflineModeResolver.resolveSearchTab(
                currentTab = SearchTab.LOCAL,
                offline = online,
                previousOnlineTab = null,
            ),
        ).isEqualTo(SearchTab.LOCAL)
    }
}
