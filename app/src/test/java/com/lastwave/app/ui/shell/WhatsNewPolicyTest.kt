package com.lastwave.app.ui.shell

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.backup.isSupportedBackupType
import org.junit.Test

class WhatsNewPolicyTest {

    @Test
    fun showsOnlyWhenUpgradingFromAPreviousVersion() {
        // Fresh install records current version silently without popping an upgrade sheet.
        assertThat(WhatsNewPolicy.shouldShow(lastSeenVersionCode = 0, currentVersionCode = 47)).isFalse()
        assertThat(WhatsNewPolicy.shouldRecordSilently(lastSeenVersionCode = 0, currentVersionCode = 47)).isTrue()

        // Existing user upgrading from an older version sees What's New once.
        assertThat(WhatsNewPolicy.shouldShow(lastSeenVersionCode = 46, currentVersionCode = 47)).isTrue()
        assertThat(WhatsNewPolicy.shouldRecordSilently(lastSeenVersionCode = 46, currentVersionCode = 47)).isFalse()

        // Already seen current (or newer) version stays quiet.
        assertThat(WhatsNewPolicy.shouldShow(lastSeenVersionCode = 47, currentVersionCode = 47)).isFalse()
        assertThat(WhatsNewPolicy.shouldShow(lastSeenVersionCode = 48, currentVersionCode = 47)).isFalse()
    }

    @Test
    fun backupAcceptsBothSonovoAndLegacyLastWaveTypes() {
        assertThat(isSupportedBackupType("lastwave-backup")).isTrue()
        assertThat(isSupportedBackupType("sonovo-backup")).isTrue()
        assertThat(isSupportedBackupType("unknown-backup")).isFalse()
        assertThat(isSupportedBackupType("")).isFalse()
    }
}
