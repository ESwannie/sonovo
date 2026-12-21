package com.lastwave.app.data.backup

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import com.lastwave.app.data.local.db.RecommendationExclusionDao
import com.lastwave.app.data.local.db.SavedPlaylistDao
import com.lastwave.app.data.playlist.PlaylistPublicMirror
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class BackupListeningHistoryTest {

    @Test
    fun backupExportsAndRestoresListeningHistoryWithoutWipingExisting(): Unit = runBlocking {
        val desktopPlay = ListeningHistoryEntity(
            eventId = "evt-desktop-1",
            trackKey = "são paulo' interlude|venna",
            title = "São Paulo’ Interlude",
            artist = "Venna",
            album = "MALIK",
            listenedAtMillis = 1_796_648_000_000L,
            durationMs = 180_000L,
            source = "local",
            sourceAccount = "",
        )
        val phonePlay = ListeningHistoryEntity(
            eventId = "evt-phone-1",
            trackKey = "f.t.b.|robert glasper",
            title = "F.T.B.",
            artist = "Robert Glasper",
            album = "In My Element",
            listenedAtMillis = 1_797_800_000_000L,
            durationMs = 240_000L,
            source = "local",
            sourceAccount = "",
        )

        val sourceDao = FakeListeningHistoryDao(mutableListOf(desktopPlay))
        val content = repository(sourceDao).buildBackup("1.0.5")
        val backup = Json.decodeFromString<BackupFile>(content)
        assertThat(backup.schemaVersion).isEqualTo(10)
        assertThat(backup.listeningHistory).hasSize(1)
        assertThat(backup.listeningHistory.first().title).isEqualTo("São Paulo’ Interlude")

        val destDao = FakeListeningHistoryDao(mutableListOf(phonePlay))
        val result = repository(destDao).restore(content)
        assertThat(result).isEqualTo(RestoreResult.Success(playlistCount = 0, exclusionCount = 0, historyCount = 1))
        assertThat(destDao.rows.map { it.title }).containsExactly("F.T.B.", "São Paulo’ Interlude")
        Unit
    }

    @Test
    fun restoringOlderSchemaBackupKeepsExistingListeningHistory(): Unit = runBlocking {
        val phonePlay = ListeningHistoryEntity(
            eventId = "evt-phone-1",
            trackKey = "f.t.b.|robert glasper",
            title = "F.T.B.",
            artist = "Robert Glasper",
            listenedAtMillis = 1_797_800_000_000L,
        )
        val destDao = FakeListeningHistoryDao(mutableListOf(phonePlay))
        val legacyJson = """
            {"type":"lastwave-backup","schemaVersion":9,"createdAt":1700000000000,"appVersion":"1.0.5","prefs":{},"playlists":[]}
        """.trimIndent()

        val result = repository(destDao).restore(legacyJson)
        assertThat(result).isEqualTo(RestoreResult.Success(0, 0, 0))
        assertThat(destDao.rows).containsExactly(phonePlay)
        Unit
    }

    private fun repository(historyDao: ListeningHistoryDao) = BackupRepository(
        context = RuntimeEnvironment.getApplication(),
        dataStore = MemoryPreferences(),
        playlistDao = mockk<SavedPlaylistDao>(relaxUnitFun = true) { coEvery { getAll() } returns emptyList() },
        recommendationExclusionDao = mockk<RecommendationExclusionDao>(relaxUnitFun = true) {
            coEvery { getAll() } returns emptyList()
        },
        listeningHistoryDao = historyDao,
        playlistPublicMirror = mockk<PlaylistPublicMirror> { coEvery { writeFromDatabase() } returns Result.success(Unit) },
    )

    private class FakeListeningHistoryDao(
        val rows: MutableList<ListeningHistoryEntity>,
    ) : ListeningHistoryDao by mockk(relaxed = true) {
        override suspend fun getAll(): List<ListeningHistoryEntity> = rows.toList()
        override suspend fun getInRange(startInclusiveMs: Long, endExclusiveMs: Long): List<ListeningHistoryEntity> =
            rows.filter { it.listenedAtMillis in startInclusiveMs until endExclusiveMs }
        override suspend fun insert(listens: List<ListeningHistoryEntity>): List<Long> =
            listens.map { row ->
                if (rows.any { it.eventId == row.eventId }) -1L
                else {
                    rows += row
                    rows.size.toLong()
                }
            }
        override suspend fun clearAll() {
            rows.clear()
        }
    }

    private class MemoryPreferences : DataStore<Preferences> {
        private val state = MutableStateFlow<Preferences>(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }
}
