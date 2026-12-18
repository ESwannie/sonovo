package com.lastwave.app.data.download

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.lastwave.app.MainActivity
import com.lastwave.app.R
import com.lastwave.app.data.local.db.DownloadedTrackDao
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.data.lyrics.LyricsRepository
import com.lastwave.app.data.lyrics.LyricsResult
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.TextMatch
import com.lastwave.app.data.music.YouTubeMusicTrack
import android.media.AudioManager
import android.media.MediaCodecList
import com.lastwave.app.data.local.DownloadFolderStructure
import com.lastwave.app.data.local.DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.StreamingQuality
import com.lastwave.app.data.local.SettingsPreferences
import com.lastwave.app.data.local.sanitizeDownloadFolderName
import com.lastwave.app.data.artwork.ArtworkNormalizer
import com.lastwave.app.data.artwork.ArtworkRepository
import com.lastwave.app.playback.formatDetailedQualityBadge
import com.lastwave.app.util.ArtistHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.EOFException
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.InterruptedIOException
import java.io.IOException
import java.io.RandomAccessFile
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
class TrackDownloadManager internal constructor(
    @ApplicationContext internal val context: Context,
    internal val innerTube: InnerTubeMusicApi,
    internal val artworkRepository: ArtworkRepository,
    internal val lyricsRepository: LyricsRepository,
    internal val audioTagWriter: AudioTagWriter,
    okHttpClient: OkHttpClient,
    internal val downloadedTrackDao: DownloadedTrackDao,
    internal val settingsPreferences: SettingsPreferences,
    internal val applicationScope: CoroutineScope,
    internal val cachedPlaybackProvider: ((title: String, artist: String, videoId: String?, requestedQuality: Int, targetFile: File) -> com.lastwave.app.playback.CachedPlaybackMatch?)? = null,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        innerTube: InnerTubeMusicApi,
        artworkRepository: ArtworkRepository,
        lyricsRepository: LyricsRepository,
        audioTagWriter: AudioTagWriter,
        okHttpClient: OkHttpClient,
        downloadedTrackDao: DownloadedTrackDao,
        settingsPreferences: SettingsPreferences,
        applicationScope: CoroutineScope,
        musicPlayer: dagger.Lazy<com.lastwave.app.playback.MusicPlayer>,
    ) : this(
        context = context,
        innerTube = innerTube,
        artworkRepository = artworkRepository,
        lyricsRepository = lyricsRepository,
        audioTagWriter = audioTagWriter,
        okHttpClient = okHttpClient,
        downloadedTrackDao = downloadedTrackDao,
        settingsPreferences = settingsPreferences,
        applicationScope = applicationScope,
        cachedPlaybackProvider = { title, artist, videoId, requestedQuality, targetFile ->
            runCatching {
                musicPlayer.get().findCachedPlaybackForDownload(title, artist, videoId, requestedQuality, targetFile)
            }.getOrNull()
        },
    )
    companion object {
        const val CHANNEL_ID = "lastwave_downloads"
        const val ACTION_CANCEL_DOWNLOAD = "com.lastwave.app.ACTION_CANCEL_DOWNLOAD"
        const val ACTION_RECONNECT_DOWNLOAD = "com.lastwave.app.ACTION_RECONNECT_DOWNLOAD"
        const val ACTION_VIEW_DOWNLOADS = "com.lastwave.app.ACTION_VIEW_DOWNLOADS"
        const val EXTRA_DOWNLOAD_KEY = "download_key"
        const val EXTRA_DOWNLOAD_TITLE = "download_title"
        const val EXTRA_DOWNLOAD_ARTIST = "download_artist"
        const val EXTRA_NAVIGATE_TO = "navigate_to"
        internal const val PUBLIC_DIR_NAME = "LastWave"
        /** Legacy default kept for reading files downloaded before a custom folder was chosen. */
        internal const val LEGACY_PUBLIC_DIR_NAME = "LastWave"
        // 128 KB keeps per-connection buffers out of the large-object heap:
        // 512 KB chunks fragmented ART heaps on low-RAM devices and a burst
        // of parallel ranges could OOM the process after a few downloads.
        internal const val DOWNLOAD_BUFFER_SIZE = 128 * 1024 // 128 KB
        internal const val PARALLEL_YOUTUBE_PARTS = 4
        // Up to 5 tracks download at once; per-download buffers stay small
        // (128 KB x 4 ranges) so this remains safe on low-RAM devices.
        internal const val MAX_CONCURRENT_DOWNLOADS = 5
        internal const val MAX_CONCURRENT_YOUTUBE_RESOLVES = 2
        internal const val RESOLVE_RETRY_DELAY_MS = 3_000L
        internal const val RESOLVE_RETRY_NETWORK_WAIT_MS = 15_000L
        /** Reconnectable transfer failures tolerated before the attempt is abandoned. */
        internal const val MAX_TRANSFER_RETRIES = 6
        /** Bound on each YouTube stream-resolve step so one candidate can't wedge a slot. */
        internal const val YT_STREAM_RESOLVE_TIMEOUT_MS = InnerTubeMusicApi.STREAM_RESOLVE_TOTAL_TIMEOUT_MS
        /** Resolve + transfer passes before a YouTube download is given up. */
        internal const val YT_DOWNLOAD_ATTEMPTS = 3
        internal const val MIN_PARALLEL_DOWNLOAD_BYTES = 2L * 1024 * 1024
        /** googlevideo range limit (same as playback's ChunkedRangeDataSource). */
        internal const val YOUTUBE_RANGE_BYTES = 512L * 1024
        internal const val MIN_VALID_AUDIO_BYTES = 1_024L
        internal const val RECONNECT_POLL_INTERVAL_MS = 500L
        internal const val RECONNECT_RETRY_BASE_DELAY_MS = 1_000L
        internal const val RECONNECT_RETRY_MAX_DELAY_MS = 30_000L
        internal const val DOWNLOAD_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"
        internal val CONTENT_RANGE_PATTERN = Regex("""bytes\s+(\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)

        fun makeDownloadKey(title: String, artist: String): String =
            "${artist.trim().lowercase()}_${title.trim().lowercase()}"

        const val SCAN_PREFS_NAME = "downloads_restore_prefs"
        const val KEY_DOWNLOADS_SCANNED = "downloads_scanned"
        internal const val HIDDEN_PREFS_NAME = "download_history_hidden"
        internal const val KEY_HIDDEN_REFS = "hidden_refs"
        internal const val SCAN_MARKER_FILE = "downloads_scanned.marker"

        fun isDownloadsScanned(context: Context): Boolean = runCatching {
            val prefs = context.getSharedPreferences(SCAN_PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.getBoolean(KEY_DOWNLOADS_SCANNED, false)) return@runCatching true
            val marker = File(context.noBackupFilesDir, SCAN_MARKER_FILE)
            marker.exists()
        }.getOrDefault(false)

        fun getRequiredAudioPermission(): String =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Manifest.permission.READ_MEDIA_AUDIO
            } else {
                Manifest.permission.READ_EXTERNAL_STORAGE
            }
        internal val AUDIO_EXTENSIONS = setOf("flac", "m4a", "mp3", "opus", "ogg", "webm", "wav", "aac")
        internal val BRACKET_SONG_ID_REGEX = Regex("""\[([a-zA-Z0-9_-]{11})\]""")
        internal val PAREN_SONG_ID_REGEX = Regex("""\(([a-zA-Z0-9_-]{11})\)""")
        internal val TRAILING_SONG_ID_REGEX = Regex("""(?:^|[\s\-_])([a-zA-Z0-9_-]{11})$""")
        internal val EXACT_SONG_ID_REGEX = Regex("""^[a-zA-Z0-9_-]{11}$""")

        fun extractSongId(nameWithoutExt: String): String? {
            BRACKET_SONG_ID_REGEX.find(nameWithoutExt)?.let { return it.groupValues[1] }
            PAREN_SONG_ID_REGEX.find(nameWithoutExt)?.let { return it.groupValues[1] }
            if (EXACT_SONG_ID_REGEX.matches(nameWithoutExt)) return nameWithoutExt
            TRAILING_SONG_ID_REGEX.find(nameWithoutExt)?.let { return it.groupValues[1] }
            return null
        }

        fun cleanSongTitle(rawTitle: String, songId: String?): String {
            var title = rawTitle.trim()
            if (!songId.isNullOrBlank()) {
                title = title
                    .replace("[$songId]", "")
                    .replace("($songId)", "")
                    .replace(" - $songId", "")
                    .replace("_$songId", "")
                    .trim()
            }
            title = title.replace(BRACKET_SONG_ID_REGEX, "")
                .replace(PAREN_SONG_ID_REGEX, "")
                .trim()
            return title.ifBlank { rawTitle.trim() }
        }

        fun parseArtistAndTitleFromFilename(nameWithoutExt: String, songId: String?): Pair<String, String> {
            val cleanName = cleanSongTitle(nameWithoutExt, songId)
            return if (cleanName.contains(" - ")) {
                val artist = cleanName.substringBefore(" - ").trim().ifBlank { "Unknown Artist" }
                val title = cleanName.substringAfter(" - ").trim().ifBlank { cleanName }
                artist to title
            } else {
                "Unknown Artist" to cleanName.ifBlank { nameWithoutExt }
            }
        }
    }

    // Dedicated HTTP client with extended timeouts and bounded pooling.
    // Caps are deliberately low: each parallel range holds a socket plus a
    // read buffer, and unbounded pooling kept idle connections (and their
    // buffers) alive for minutes across successive downloads.
    internal val downloadClient = okHttpClient.newBuilder()
        .dispatcher(Dispatcher().apply {
            // 5 concurrent downloads x 4 ranges, usually on one googlevideo
            // host: a per-host cap of 8 queued ranges behind each other.
            maxRequests = 40
            maxRequestsPerHost = 24
        })
        .connectionPool(ConnectionPool(20, 5, TimeUnit.MINUTES))
        .connectTimeout(20, TimeUnit.SECONDS)
        // A stalled socket is detected in 30s and resumed by the retry loop
        // instead of hanging the download for 2 minutes per stall.
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.MINUTES)
        .build()

    // This class is constructed eagerly inside the Hilt graph. A system
    // service lookup that throws or returns null on a modified ROM would
    // otherwise fail every injection and take down app launch, so the
    // manager is resolved lazily and tolerated as absent.
    internal val notificationManager: NotificationManager? by lazy {
        runCatching {
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        }.getOrNull()
    }
    internal val activeKeys = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    internal val activeJobs = ConcurrentHashMap<String, Job>()
    /** Shared with [downloadTrack] so a wipe can freeze admission before it snapshots jobs. */
    internal val admissionLock = Any()
    @Volatile
    internal var downloadsWiping = false
    internal val activeUris = ConcurrentHashMap<String, Uri>()
    internal val activeFiles = ConcurrentHashMap<String, File>()
    internal val reconnectGenerations = ConcurrentHashMap<String, AtomicLong>()
    internal val downloadSlots = Semaphore(MAX_CONCURRENT_DOWNLOADS)
    internal val youtubeResolveGate = Semaphore(MAX_CONCURRENT_YOUTUBE_RESOLVES)
    internal val restoreMutex = Mutex()

    internal val _downloads = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadProgress>> = _downloads.asStateFlow()

    @Volatile
    internal var hiddenHistoryCache: HiddenHistory? = null
    internal val hiddenRefsLock = Any()

    suspend fun restoreDownloadsAfterReinstall(): Boolean = restoreDownloadsAfterReinstallImpl()
    suspend fun syncDownloadsFromStorage() = syncDownloadsFromStorageImpl()
    suspend fun removeFromHistoryOnly(track: DownloadedTrackEntity) = removeFromHistoryOnlyImpl(track)
    suspend fun clearHistoryOnly() = clearHistoryOnlyImpl()
    suspend fun deleteDownloadedTrack(track: DownloadedTrackEntity) = deleteDownloadedTrackImpl(track)
    suspend fun finishConsentedDelete(track: DownloadedTrackEntity): Boolean = finishConsentedDeleteImpl(track)
    suspend fun clearAllDownloads() = clearAllDownloadsImpl()
    suspend fun clearAllDownloadsWithConsent(): ClearAllDownloadsResult = clearAllDownloadsWithConsentImpl()
    suspend fun finishConsentedClearAllDownloads(tracks: List<DownloadedTrackEntity>): Boolean = finishConsentedClearAllDownloadsImpl(tracks)

    init {
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = notificationManager ?: return
        runCatching {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Downloads",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Download progress and status notifications"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }.onFailure { error ->
            android.util.Log.w("TrackDownloadManager", "Notification channel unavailable", error)
        }
    }

    fun makeDownloadKey(title: String, artist: String): String =
        "${artist.trim().lowercase()}_${title.trim().lowercase()}"

    /** Active download subfolder under Music/ (sanitized single segment). */
    internal suspend fun currentDownloadDirName(): String {
        val folder = try {
            settingsPreferences.settings.first().downloadFolder
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return PUBLIC_DIR_NAME
        }
        return runCatching { sanitizeDownloadFolderName(folder) }.getOrDefault(PUBLIC_DIR_NAME)
    }

    /** All dirs to search for existing files: active folder first, then the
     *  legacy default so tracks downloaded before a folder change still resolve. */
    internal fun downloadSearchDirs(preferred: String): List<File> {
        val dirs = mutableListOf<File>()
        dirs.add(File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), preferred))
        if (preferred != LEGACY_PUBLIC_DIR_NAME) {
            dirs.add(File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), LEGACY_PUBLIC_DIR_NAME))
        }
        return dirs
    }

    /** Strips featured/collaborating artists for folder names:
     *  "A feat. B", "A, B", "A & B", "A x B" -> "A". */
    private fun primaryArtistName(artist: String): String {
        var name = artist.trim()
        name = name.split(Regex("(?i)\\s+(feat\\.?|ft\\.?|featuring|with)\\s+.*$"))
            .firstOrNull()?.trim().orEmpty().ifBlank { name }
        name = name.split(',', ';', '&', '/', '、', '×')
            .firstOrNull()?.trim().orEmpty().ifBlank { name }
        name = name.split(Regex("(?i)\\s+x\\s+"))
            .firstOrNull()?.trim().orEmpty().ifBlank { name }
        return name.ifBlank { artist.trim() }
    }

    /**
     * Relative subfolder under Music/<dir>/ for a track, "" = flat.
     * Singles = missing/blank/"Singles" album (no release-type metadata exists
     * to distinguish EPs, so Artist/Album and Artist/Album+Singles coincide).
     */
    private fun downloadSubpath(
        artist: String,
        albumArtist: String? = null,
        album: String? = null,
        year: String? = null,
        structure: DownloadFolderStructure = DownloadFolderStructure.FLAT,
        useAlbumArtist: Boolean = true,
        primaryOnly: Boolean = true,
    ): String {
        if (structure == DownloadFolderStructure.FLAT) return ""
        var folderArtist = (if (useAlbumArtist) albumArtist?.takeIf { it.isNotBlank() } else null)
            ?: artist
        if (primaryOnly) folderArtist = primaryArtistName(folderArtist)
        folderArtist = sanitizeFilename(folderArtist.trim()).trim().ifBlank { "Unknown Artist" }
        val rawAlbum = album?.trim().orEmpty()
        val isSingle = rawAlbum.isBlank() || rawAlbum.equals("Singles", ignoreCase = true)
        val albumSeg = sanitizeFilename(rawAlbum).trim().ifBlank { "Singles" }
        val yearSeg = year?.filter { it.isDigit() }?.take(4)?.takeIf { it.length == 4 }
        val yearAlbumSeg = if (yearSeg != null && !isSingle) "[$yearSeg] $albumSeg" else albumSeg
        val segments = when (structure) {
            DownloadFolderStructure.FLAT -> emptyList()
            DownloadFolderStructure.ARTIST_ALBUM,
            DownloadFolderStructure.ARTIST_ALBUM_SINGLES ->
                if (isSingle) listOf(folderArtist, "Singles") else listOf(folderArtist, albumSeg)
            DownloadFolderStructure.ARTIST_YEAR_ALBUM ->
                if (isSingle) listOf(folderArtist, "Singles") else listOf(folderArtist, yearAlbumSeg)
            DownloadFolderStructure.ALBUM_ONLY ->
                listOf(if (isSingle) "Singles" else albumSeg)
            DownloadFolderStructure.YEAR_ALBUM ->
                listOf(if (isSingle) "Singles" else yearAlbumSeg)
            DownloadFolderStructure.ARTIST_ALBUM_SINGLES_FLAT ->
                if (isSingle) listOf(folderArtist) else listOf(folderArtist, albumSeg)
        }
        return segments.filter { it.isNotBlank() }.joinToString("/")
    }

    fun isDownloading(title: String, artist: String): Boolean {
        val key = makeDownloadKey(title, artist)
        val progress = _downloads.value[key]
        if (activeKeys.contains(key) || (progress != null && !progress.isFinished && progress.error == null)) return true
        // Stale callers may still pass a counter string ("15 ml listens") that can
        // never match the sanitized in-flight key; fall back to title match so the
        // UI doesn't offer a duplicate download.
        if (ArtistHelper.isPlayCountOrStat(artist)) {
            return _downloads.value.values.any {
                !it.isFinished && it.error == null && it.title.equals(title.trim(), ignoreCase = true)
            }
        }
        return false
    }

    suspend fun isTrackDownloaded(title: String, artist: String): Boolean = withContext(Dispatchers.IO) {
        val key = makeDownloadKey(title, artist)
        val existing = runCatching {
            downloadedTrackDao.findByTrackKey(key)
                ?: downloadedTrackDao.findByTitleAndArtist(title.trim(), artist.trim())
        }.getOrNull() ?: runCatching {
            // Stat-artist lookup could never match repaired rows; fall back to
            // title-only so stale callers still see the track as downloaded.
            if (ArtistHelper.isPlayCountOrStat(artist)) {
                downloadedTrackDao.getAllList().firstOrNull {
                    it.title.equals(title.trim(), ignoreCase = true)
                }
            } else null
        }.getOrNull()

        if (existing != null) {
            val fileStillPresent = when {
                existing.mediaStoreUri != null -> runCatching {
                    context.contentResolver.openInputStream(Uri.parse(existing.mediaStoreUri))?.use { }
                    true
                }.getOrDefault(false)
                else -> runCatching {
                    val f = File(existing.filePath)
                    f.exists() && f.length() > 0
                }.getOrDefault(false)
            }
            if (fileStillPresent) return@withContext true
        }
        // Removed from history: the file may still be on disk, but offer
        // Download again so the user can bring it back into the list.
        if (existing == null && isHiddenFromHistory(key)) return@withContext false

        val onDisk = findDownloadOnDisk(title, artist) ?: return@withContext false
        existing != null || !isHiddenFromHistory(key, onDisk.absolutePath)
    }

    /**
     * Looks for "Artist - Title.ext" in the download folders (active + legacy,
     * incl. subfolders). Guarded: on scoped-storage devices the public Music
     * dir can throw, or a concurrent download can churn it, and that must
     * degrade to "not found" rather than crashing the caller.
     */
    private suspend fun findDownloadOnDisk(title: String, artist: String): File? {
        val dirName = currentDownloadDirName()
        return runCatching {
            val sanitizedBase = sanitizeFilename("${artist.trim()} - ${title.trim()}")
            val candidateNames = listOf("flac", "m4a", "opus", "mp3", "webm").map { "$sanitizedBase.$it" }.toSet()
            downloadSearchDirs(dirName).asSequence()
                .filter { it.exists() && it.isDirectory }
                .flatMap { it.walkTopDown().maxDepth(6) }
                .firstOrNull { f -> f.isFile && f.name in candidateNames && f.length() > 0 }
        }.getOrNull()
    }

    fun cancelDownload(key: String) {
        activeKeys.remove(key)
        reconnectGenerations.remove(key)?.incrementAndGet()
        val job = activeJobs.remove(key)
        job?.cancel()

        // Clean up partial media entry/file
        activeUris.remove(key)?.let { uri ->
            runCatching { context.contentResolver.delete(uri, null, null) }
        }
        activeFiles.remove(key)?.let { file ->
            runCatching { if (file.exists()) file.delete() }
        }

        notificationManager?.cancel(key.hashCode())
        _downloads.update { it - key }
    }

    fun cancelDownload(title: String, artist: String) {
        cancelDownload(makeDownloadKey(title, artist))
    }

    fun cancelAllDownloads() {
        val allKeys = (activeKeys + _downloads.value.keys).toSet()
        allKeys.forEach { key ->
            cancelDownload(key)
        }
    }

    fun reconnectDownload(key: String): Boolean {
        if (key !in activeKeys) return false
        reconnectGenerations[key]?.incrementAndGet() ?: return false
        return true
    }

    fun downloadTrack(
        title: String,
        artist: String,
        album: String? = null,
        artworkUrl: String? = null,
        year: String? = null,
        videoId: String? = null,
        durationMs: Long? = null,
        qualityOverride: Int? = null,
    ) {
        val key = makeDownloadKey(title, artist)
        // Admission and job registration share [admissionLock] with the wipe so a
        // worker cannot start, or publish its handle, after the wipe has snapshotted.
        synchronized(admissionLock) {
            if (downloadsWiping) return
            if (!activeKeys.add(key)) return
            reconnectGenerations[key] = AtomicLong()
            val job = applicationScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
                runDownloadJob(key, title, artist, album, artworkUrl, year, videoId, durationMs, qualityOverride)
            }
            activeJobs[key] = job
            job.start()
        }
    }

    private suspend fun CoroutineScope.runDownloadJob(
        key: String,
        title: String,
        artist: String,
        album: String?,
        artworkUrl: String?,
        year: String?,
        videoId: String?,
        durationMs: Long?,
        qualityOverride: Int?,
    ) {
            // Bound the number of simultaneous downloads: each one holds
            // sockets, buffers and (during tagging) a decoded cover bitmap,
            // and unbounded overlap OOMed low-RAM devices after a few songs.
            // acquire() is cancellable; a cancel while queued must still
            // release the key so the slot never strands.
            try {
                downloadSlots.acquire()
            } catch (cancelled: CancellationException) {
                forgetDownloadKey(key)
                return
            }
            if (downloadsWiping) {
                abandonAcquiredDownload(key)
                return
            }
            // Already downloaded? Skip re-downloading entirely rather than
            // re-fetching the file and inserting a duplicate DB row or (1).flac file.
            val existing = try {
                downloadedTrackDao.findByTrackKey(key)
                    ?: downloadedTrackDao.findByTitleAndArtist(title.trim(), artist.trim())
            } catch (cancelled: CancellationException) {
                abandonAcquiredDownload(key)
                return
            } catch (_: Exception) {
                null
            }
            if (downloadsWiping) {
                abandonAcquiredDownload(key)
                return
            }
            if (existing != null) {
                val fileStillPresent = when {
                    existing.mediaStoreUri != null -> runCatching {
                        context.contentResolver.openInputStream(Uri.parse(existing.mediaStoreUri))?.use { }
                        true
                    }.getOrDefault(false)
                    else -> runCatching {
                        val f = File(existing.filePath)
                        f.exists() && f.length() > 0
                    }.getOrDefault(false)
                }
                if (fileStillPresent) {
                    downloadSlots.release()
                    forgetDownloadKey(key)
                    return
                }
                // Row is stale (file was deleted outside the app) — fall through
                // and re-download; the unique trackKey index means the insert
                // below will REPLACE this row instead of duplicating it.
            } else {
                val found = findDownloadOnDisk(title, artist)
                if (found != null) {
                    downloadSlots.release()
                    forgetDownloadKey(key)
                    // Removed from history but the file is still here: bring
                    // the existing file back instead of downloading it again.
                    if (unhideKey(key, found.absolutePath)) {
                        try {
                            syncDownloadsFromStorage()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            android.util.Log.w("TrackDownloadManager", "Couldn't restore hidden download $key", error)
                        }
                    }
                    return
                }
            }
            val notifId = key.hashCode()
            updateProgress(DownloadProgress(key = key, title = title, artist = artist, progressPercent = 0))
            // Notifications are best-effort: a PendingIntent/Notification
            // failure must never escape the coroutine and kill the app.
            runCatching {
                showDownloadNotification(notifId, key, title, artist, 0, false, "Preparing high-res stream...")
            }
            // Live stage text: tier failures used to be invisible until the
            // terminal skip. Stage updates are progress-only except on major
            // transitions, so notifications don't spam per tier.
            fun updateStage(stage: String, notify: Boolean = false) {
                updateProgress(
                    DownloadProgress(
                        key = key, title = title, artist = artist,
                        progressPercent = 0, formatBadge = stage,
                    ),
                )
                if (notify) {
                    runCatching {
                        showDownloadNotification(notifId, key, title, artist, 0, false, stage)
                    }
                }
            }

            var destinationUri: Uri? = null
            var destinationFile: File? = null
            var tempDownloadFile: File? = null

            try {
                ensureDownloadStillAllowed()
                val meta = resolveInitialMetadata(
                    title = title,
                    artist = artist,
                    album = album,
                    artworkUrl = artworkUrl,
                    videoId = videoId,
                )
                val finalTitle = meta.finalTitle
                val finalArtist = meta.finalArtist
                val finalKey = meta.finalKey
                val lookupArtist = meta.lookupArtist
                val preloadedBestMatch = meta.preloadedBestMatch
                var resolvedArtworkUrl = meta.artworkUrl
                var resolvedAlbum = meta.album

                val artworkFallback = if (resolvedArtworkUrl == null) {
                    async(Dispatchers.IO) {
                        try {
                            artworkRepository.resolve(finalTitle, finalArtist)
                            val cacheKey = ArtworkNormalizer.cacheKey(finalTitle, finalArtist)
                            artworkRepository.resolved.value[cacheKey]
                                ?.takeIf { ArtworkNormalizer.isRealImage(it) }
                                ?: kotlinx.coroutines.withTimeoutOrNull(3_500L) {
                                    artworkRepository.resolved.first { it.containsKey(cacheKey) }[cacheKey]
                                }?.takeIf { ArtworkNormalizer.isRealImage(it) }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            null
                        }
                    }
                } else {
                    null
                }

                // 1. Resolve source — respect user's download quality preference (Lossless tiers or YouTube Music)
                val misc = runCatching { settingsPreferences.settings.first() }.getOrDefault(MiscSettings())
                ensureDownloadStillAllowed()
                // Custom SAF folder (e.g. SD card): resolve once per download.
                // A stale grant (revoked permission / removed card) fails fast
                // with an actionable message instead of silently filling
                // internal storage the user explicitly moved away from.
                val customTreeUri = SafTreeFiles.parseTreeUri(misc.downloadTreeUri)
                if (customTreeUri != null && !SafTreeFiles.hasPersistedAccess(context, misc.downloadTreeUri)) {
                    val staleMsg = "Download folder unavailable — reselect it in Downloads → Download location"
                    updateProgress(
                        DownloadProgress(key = key, title = title, artist = artist, error = staleMsg),
                    )
                    runCatching { showErrorNotification(notifId, key, title, artist, staleMsg) }
                    return
                }
                var resolvedUrl: String? = null
                // Exact YouTube videoId that produced this download (when the
                // YouTube path was used) — feeds the thumbnail fallback and
                // honest logging at tagging time.
                var resolvedYtVideoId: String? = videoId?.takeIf { it.isNotBlank() }
                var mimeType = "audio/flac"
                var extension = "flac"
                // No depth claim until a stream actually resolves one: this
                // seed is what a progress notification shows, and "24-BIT" here
                // advertised a bit depth nothing had measured yet.
                var formatBadge = "FLAC"
                var isLossless = false
                var durationMs = 0L
                var downloadHeaders = emptyMap<String, String>()
                var expectedContentLength: Long? = null
                var useParallelDownload = false

                // Honor the download-quality setting or explicit caller override (Dolby Atmos / stereo tiers / YouTube).
                // Do not force Dolby Atmos unless explicitly selected or requested by auto-save.
                val requestedDownloadQuality = qualityOverride?.takeIf {
                    it in com.lastwave.app.data.local.AUTO_SAVE_QUALITY_OVERRIDES
                } ?: misc.downloadQuality.takeUnless { it == DOWNLOAD_QUALITY_SELECT_AT_DOWNLOAD_TIME }
                    ?: StreamingQuality.MAX_HI_RES
                var bytesReadTotal = 0L
                var totalBytesRecorded = -1L
                var downloadSucceeded = false

                // 0. Reuse bytes already streamed/cached in MusicPlayer's SimpleCache when available
                // and matching the requested quality tier (complete hit = 0 network bytes; partial hit = Range resume).
                val cacheProvider = cachedPlaybackProvider
                if (cacheProvider != null) {
                    val cacheRawFile = File.createTempFile("dl_cache_", ".tmp", context.cacheDir)
                    val cachedMatch = runCatching {
                        cacheProvider(finalTitle, finalArtist, resolvedYtVideoId, requestedDownloadQuality, cacheRawFile)
                    }.getOrNull()
                    if (cachedMatch != null) {
                        val isAtmosCache = cachedMatch.qualityTier == StreamingQuality.DOLBY_ATMOS ||
                            cachedMatch.audioCodec == "DOLBY ATMOS"
                        val cacheMime = cachedMatch.mimeType.ifBlank { if (isAtmosCache) "audio/mp4" else "audio/flac" }
                        val detectedCacheContainer = detectValidContainer(cacheRawFile)
                        extension = detectedCacheContainer ?: when {
                            cacheMime.contains("webm", ignoreCase = true) -> "webm"
                            cacheMime.contains("ogg", ignoreCase = true) || cacheMime.contains("opus", ignoreCase = true) -> "opus"
                            cacheMime.contains("mp3", ignoreCase = true) || cacheMime.contains("mpeg", ignoreCase = true) -> "mp3"
                            isAtmosCache || cacheMime.contains("mp4", ignoreCase = true) || cacheMime.contains("m4a", ignoreCase = true) || cacheMime.contains("aac", ignoreCase = true) -> "m4a"
                            else -> "flac"
                        }
                        mimeType = mimeTypeForContainer(extension) ?: mimeType
                        isLossless = cachedMatch.isLossless && extension != "webm" && extension != "opus" && extension != "mp3"
                        val rateKHz = cachedMatch.samplingRateKHz ?: 0.0
                        val depth = cachedMatch.bitDepth?.takeIf { it > 0 }
                        formatBadge = cachedMatch.audioCodec?.takeIf { it.isNotBlank() } ?: when {
                            isAtmosCache -> "DOLBY ATMOS"
                            isLossless -> formatDetailedQualityBadge(depth, rateKHz)
                            else -> extension.uppercase()
                        }
                        durationMs = cachedMatch.durationMs?.takeIf { it > 0L } ?: 0L

                        if (cachedMatch.isComplete) {
                            tempDownloadFile = cacheRawFile
                            bytesReadTotal = cachedMatch.cachedPrefixBytes
                            totalBytesRecorded = cachedMatch.expectedTotalBytes ?: cachedMatch.cachedPrefixBytes
                            updateProgress(
                                DownloadProgress(
                                    key = key, title = title, artist = artist,
                                    progressPercent = 100,
                                    bytesDownloaded = bytesReadTotal,
                                    totalBytes = totalBytesRecorded,
                                    formatBadge = formatBadge,
                                ),
                            )
                            downloadSucceeded = true
                        } else {
                            try {
                                tempDownloadFile = cacheRawFile
                                val transfer = downloadSingleStream(
                                    downloadKey = key,
                                    url = cachedMatch.url,
                                    target = cacheRawFile,
                                    requestHeaders = cachedMatch.requestHeaders,
                                    expectedContentLength = cachedMatch.expectedTotalBytes,
                                    onConnectionStateChanged = {},
                                ) { downloadedBytes, totalBytes ->
                                    val total = totalBytes.takeIf { it > 0L } ?: -1L
                                    val progress = if (total > 0L) ((downloadedBytes * 100) / total).toInt().coerceIn(0, 100) else 0
                                    updateProgress(
                                        DownloadProgress(
                                            key = key, title = title, artist = artist,
                                            progressPercent = progress,
                                            bytesDownloaded = downloadedBytes,
                                            totalBytes = total,
                                            formatBadge = formatBadge,
                                        ),
                                    )
                                }
                                val finalDetected = detectValidContainer(cacheRawFile)
                                if (finalDetected != null) {
                                    extension = finalDetected
                                    mimeType = mimeTypeForContainer(finalDetected) ?: mimeType
                                }
                                bytesReadTotal = transfer.bytesDownloaded
                                totalBytesRecorded = transfer.totalBytes
                                downloadSucceeded = true
                            } catch (cancellation: CancellationException) {
                                throw cancellation
                            } catch (partialErr: Throwable) {
                                android.util.Log.w("TrackDownloadManager", "Cached partial resume failed for $finalTitle; falling back to upstream", partialErr)
                                runCatching { cacheRawFile.delete() }
                                tempDownloadFile = null
                                bytesReadTotal = 0L
                                totalBytesRecorded = -1L
                                downloadSucceeded = false
                            }
                        }
                    } else {
                        runCatching { cacheRawFile.delete() }
                    }
                }

                // 2. YouTube Music
                // A failed YouTube transfer (URL expired, refused mid-file, bad
                // payload) is retried on a fresh resolve: reporting the stream
                // cools its client down, so the next pass lands on another one.
                // It used to skip the song after the first stream failed.
                var ytAttempt = 0
                val rejectedYtStreams = mutableSetOf<String>()
                var failedYtStream: com.lastwave.app.data.music.YouTubeAudioStream? = null
                while (!downloadSucceeded) {
                    ytAttempt++
                    failedYtStream = null
                    try {
                        updateStage("Finding YouTube stream…", notify = true)
                        // Same path as playback (SimpMusic/Metrolist/ArchiveTune style):
                        // explicit videoId first, then cached/broad search candidates.
                        // Never single-shot strict match — search more, try each.
                        // Budgeted so one wedged track cannot hold a
                        // download slot and stall the batch queue.
                        val ytResolveBudgetMs = 60_000L
                        val candidateTracks = linkedMapOf<String, YouTubeMusicTrack>()
                        val isPlausibleTrack: (YouTubeMusicTrack) -> Boolean = { track ->
                            track.videoId.isNotBlank() && (track.videoId == videoId || TextMatch.isSafeTitleMatch(track.title, finalTitle, lookupArtist))
                        }
                        videoId?.takeIf { it.isNotBlank() }?.let { candidateTracks[it] =
                            preloadedBestMatch?.takeIf { match -> match.videoId == it }
                                ?: YouTubeMusicTrack(videoId = it, title = finalTitle, artist = finalArtist)
                        }
                        preloadedBestMatch?.takeIf(isPlausibleTrack)?.let { match ->
                            candidateTracks.putIfAbsent(match.videoId, match)
                        }
                        // Broad search is capped inside (10 merged candidates);
                        // the 60s resolve budget below bounds the slow path.
                        runCatching {
                            innerTube.findDownloadCandidates(finalTitle, lookupArtist)
                        }.getOrDefault(emptyList()).filter(isPlausibleTrack).forEach { track ->
                            candidateTracks.putIfAbsent(track.videoId, track)
                        }
                        // Last resort: legacy single strict match (kept for metadata only).
                        if (candidateTracks.isEmpty()) {
                            runCatching {
                                innerTube.findBestMatch(finalTitle, lookupArtist, prefetchStreams = false)
                            }.getOrNull()?.takeIf(isPlausibleTrack)?.let { track ->
                                candidateTracks.putIfAbsent(track.videoId, track)
                            }
                        }
                        if (candidateTracks.isEmpty()) throw IOException("No YouTube match found for $finalTitle by $finalArtist")
                        var pickedStream: com.lastwave.app.data.music.YouTubeAudioStream? = null
                        var chosenTrack: YouTubeMusicTrack? = null
                        var lastResolveError: Throwable? = null
                        // Parallel resolves queue on one local cipher until their budgets
                        // expire, and bursts of player requests invite the bot check.
                        // Only resolving is limited here; transfers still run in parallel.
                        youtubeResolveGate.acquire()
                        try {
                            val ytFallbackStartMs = android.os.SystemClock.elapsedRealtime()
                            for (resolveRound in 0..1) {
                                for ((candidateId, candidateTrack) in candidateTracks) {
                                    if (android.os.SystemClock.elapsedRealtime() - ytFallbackStartMs > ytResolveBudgetMs) {
                                        android.util.Log.w(
                                            "TrackDownloadManager",
                                            "YouTube resolve budget exhausted for $finalTitle by $finalArtist; skipping remaining candidates",
                                        )
                                        break
                                    }
                                    pickedStream = try {
                                        innerTube.resolveDownloadCandidate(candidateId, rejectedYtStreams) {
                                            ytResolveBudgetMs - (android.os.SystemClock.elapsedRealtime() - ytFallbackStartMs)
                                        }
                                    } catch (error: Exception) {
                                        currentCoroutineContext().ensureActive()
                                        lastResolveError = error
                                        null
                                    }
                                    if (pickedStream != null) {
                                        resolvedYtVideoId = candidateId
                                        chosenTrack = candidateTrack
                                        break
                                    }
                                }
                                if (pickedStream != null ||
                                    android.os.SystemClock.elapsedRealtime() - ytFallbackStartMs > ytResolveBudgetMs
                                ) {
                                    break
                                }
                                // One more pass for a dropped connection or a brief failure.
                                if (resolveRound == 0) awaitNetworkForResolveRetry()
                            }
                        } finally {
                            youtubeResolveGate.release()
                        }
                        val resolvedStream = pickedStream
                            ?: throw (lastResolveError ?: IOException("No playable YouTube stream for $finalTitle by $finalArtist"))
                        failedYtStream = resolvedStream
                        if (resolvedArtworkUrl == null) {
                            resolvedArtworkUrl = (chosenTrack?.artworkUrl ?: preloadedBestMatch?.artworkUrl)
                                ?.takeIf { ArtworkNormalizer.isRealImage(it) }
                        }
                        if (resolvedAlbum == null) resolvedAlbum = (chosenTrack?.album ?: preloadedBestMatch?.album)?.trim()
                            ?.takeUnless { ArtistHelper.isPlayCountOrStat(it) }
                            ?.takeIf { it.isNotBlank() }
                        val ytStream = resolvedStream
                        resolvedUrl = ytStream.url
                        // The URL is bound to the client that minted it: send that
                        // client's User-Agent, as playback does, or googlevideo 403s.
                        downloadHeaders = ytStream.requestHeaders.let { headers ->
                            if (headers.keys.any { it.equals("User-Agent", ignoreCase = true) }) headers
                            else headers + ("User-Agent" to ytStream.userAgent)
                        }
                        expectedContentLength = ytStream.contentLength
                            ?: runCatching { Uri.parse(ytStream.url).getQueryParameter("clen")?.toLongOrNull() }.getOrNull()
                        if (durationMs <= 0L) {
                            val candidateMs = pickedStream?.durationMs
                                ?: (chosenTrack?.durationSeconds?.takeIf { it > 0 }?.times(1000L))
                                ?: (preloadedBestMatch?.durationSeconds?.takeIf { it > 0 }?.times(1000L))
                            if (candidateMs != null && candidateMs > 0L) {
                                durationMs = candidateMs
                            }
                        }
                        useParallelDownload = true
                        val rawMime = ytStream.mimeType.orEmpty().lowercase()
                        if (rawMime.contains("mp4") || rawMime.contains("m4a") || rawMime.contains("aac")) {
                            extension = "m4a"
                            mimeType = "audio/mp4"
                            formatBadge = "M4A AAC"
                        } else if (rawMime.contains("webm")) {
                            extension = "webm"
                            mimeType = "audio/webm"
                            formatBadge = "WEBM OPUS"
                        } else if (rawMime.contains("ogg") || rawMime.contains("opus")) {
                            extension = "opus"
                            mimeType = "audio/ogg"
                            formatBadge = "OPUS"
                        } else if (rawMime.contains("mpeg") || rawMime.contains("mp3")) {
                            extension = "mp3"
                            mimeType = "audio/mpeg"
                            formatBadge = "MP3"
                        } else {
                            extension = "m4a"
                            mimeType = "audio/mp4"
                            formatBadge = "AUDIO"
                        }
                        isLossless = false

                        val rawFile = File.createTempFile("dl_raw_", ".$extension", context.cacheDir)
                        tempDownloadFile = rawFile

                        val transfer = downloadStreamWithProgress(
                            downloadKey = key,
                            notificationId = notifId,
                            title = title,
                            artist = artist,
                            formatBadge = formatBadge,
                            url = checkNotNull(resolvedUrl),
                            target = rawFile,
                            requestHeaders = downloadHeaders,
                            expectedContentLength = expectedContentLength,
                            useParallelRanges = useParallelDownload,
                        )
                        val contentType = transfer.contentType.lowercase()
                        if (contentType.contains("webm")) {
                            extension = "webm"
                            mimeType = "audio/webm"
                            formatBadge = "WEBM OPUS"
                        } else if (contentType.contains("ogg") || contentType.contains("opus")) {
                            extension = "opus"
                            mimeType = "audio/ogg"
                            formatBadge = "OPUS"
                        } else if (contentType.contains("mpeg") || contentType.contains("mp3")) {
                            extension = "mp3"
                            mimeType = "audio/mpeg"
                            formatBadge = "MP3"
                        } else if (contentType.contains("mp4") || contentType.contains("m4a") || contentType.contains("aac")) {
                            extension = "m4a"
                            mimeType = "audio/mp4"
                            formatBadge = "M4A AAC"
                        }
                        bytesReadTotal = transfer.bytesDownloaded
                        totalBytesRecorded = transfer.totalBytes

                        extension = validateDownloadedAudio(rawFile)
                        mimeType = when (extension) {
                            "m4a" -> "audio/mp4"
                            "webm" -> "audio/webm"
                            "opus" -> "audio/ogg"
                            "mp3" -> "audio/mpeg"
                            "flac" -> "audio/flac"
                            else -> mimeType
                        }
                        downloadSucceeded = true
                    } catch (cancellation: CancellationException) {
                        throw cancellation
                    } catch (ytError: Exception) {
                        tempDownloadFile?.let { runCatching { if (it.exists()) it.delete() } }
                        tempDownloadFile = null
                        val rejected = failedYtStream
                        if (ytAttempt < YT_DOWNLOAD_ATTEMPTS) {
                            android.util.Log.w(
                                "TrackDownloadManager",
                                "YouTube download failed for $title by $artist (attempt $ytAttempt); re-resolving",
                                ytError,
                            )
                            if (rejected != null) {
                                rejectedYtStreams += rejected.downloadRenditionKey()
                                runCatching { innerTube.reportPlaybackFailure(rejected.videoId, rejected) }
                            } else {
                                awaitNetworkForResolveRetry()
                            }
                            continue
                        }
                        // Surface the real reason (no match vs no stream vs
                        // network) so a playable song never shows a generic skip.
                        val reason = ytError.localizedMessage?.takeIf { it.isNotBlank() }
                            ?: "Stream unavailable"
                        val shortReason = if (reason.length > 90) reason.take(90) + "…" else reason
                        android.util.Log.w("TrackDownloadManager", "YouTube download failed for $title by $artist: $reason", ytError)
                        tempDownloadFile?.let { runCatching { if (it.exists()) it.delete() } }
                        tempDownloadFile = null
                        updateProgress(
                            DownloadProgress(
                                key = key,
                                title = title,
                                artist = artist,
                                progressPercent = 0,
                                error = "Skipped: $shortReason",
                            ),
                        )
                        runCatching {
                            showErrorNotification(notifId, key, title, artist, "Skipped: $shortReason")
                        }
                        return
                    }
                }

                // 3. Proactively start lyrics lookup concurrently with the download
                val shouldDownloadLyrics = runCatching {
                    settingsPreferences.settings.first().downloadLyrics
                }.getOrDefault(true)

                val albumForLyrics = resolvedAlbum
                val lyricsDeferred = if (shouldDownloadLyrics) {
                    async(Dispatchers.IO) {
                        runCatching {
                            lyricsRepository.getLyrics(
                                title = finalTitle,
                                artist = finalArtist,
                                album = albumForLyrics,
                                durationSeconds = null,
                            )
                        }.getOrNull()
                    }
                } else {
                    null
                }

                    val downloadedFile = tempDownloadFile ?: throw IOException("Downloaded file is missing")
                    var currentAudioFile = downloadedFile

                    // Losslessly remux WebM Opus into standard Ogg Opus for universal player & tag compatibility
                    if (extension == "webm") {
                        val opusFile = File.createTempFile("dl_remux_", ".opus", context.cacheDir)
                        if (WebmOpusRemuxer.remux(currentAudioFile, opusFile)) {
                            currentAudioFile.delete()
                            currentAudioFile = opusFile
                            tempDownloadFile = opusFile
                            extension = "opus"
                            mimeType = "audio/ogg"
                            formatBadge = "OPUS"
                        } else {
                            opusFile.delete()
                        }
                    }

                    val safeFilename = sanitizeFilename("$finalArtist - $finalTitle") + ".$extension"

                    // 4. Resolve exact audio duration, lyrics, artwork, and embed file tags
                    val preparedMeta = prepareFinalTrackMetadata(
                        audioFile = currentAudioFile,
                        initialDurationMs = durationMs,
                        initialAlbum = resolvedAlbum,
                        initialArtworkUrl = resolvedArtworkUrl,
                        shouldDownloadLyrics = shouldDownloadLyrics,
                        awaitLyrics = { lyricsDeferred?.await() },
                        awaitArtworkFallback = { artworkFallback?.await() },
                        cancelArtworkFallback = { artworkFallback?.cancel() },
                        finalTitle = finalTitle,
                        finalArtist = finalArtist,
                        preloadedBestMatch = preloadedBestMatch,
                        resolvedYtVideoId = resolvedYtVideoId,
                        year = year,
                    )
                    durationMs = preparedMeta.durationMs
                    resolvedAlbum = preparedMeta.album
                    resolvedArtworkUrl = preparedMeta.artworkUrl
                    val hasLyrics = preparedMeta.hasLyrics
                    val syncedLyrics = preparedMeta.syncedLyrics
                    val plainLyrics = preparedMeta.plainLyrics
                    val metadataEmbedded = preparedMeta.metadataEmbedded

                    if (!currentAudioFile.exists() || currentAudioFile.length() == 0L) {
                        throw IOException("Downloaded cache file missing before save")
                    }

                    // 4b. Finalize fragmented MP4 indexing (Atmos & AAC .m4a):
                    // Patch duration into mvhd/mdhd and append Movie Fragment Random
                    // Access (mfra) index so ExoPlayer and external players can seek.
                    if (extension.equals("m4a", ignoreCase = true) || extension.equals("mp4", ignoreCase = true)) {
                        Fmp4IndexBuilder.finalizeFmp4(currentAudioFile, durationMs)
                    }

                    // 5. Transfer tagged file to public storage / MediaStore
                    val dirName = sanitizeDownloadFolderName(misc.downloadFolder)
                    val subpath = downloadSubpath(
                        artist = finalArtist,
                        album = resolvedAlbum,
                        year = year,
                        structure = misc.downloadStructure,
                        useAlbumArtist = misc.useAlbumArtistForFolders,
                        primaryOnly = misc.primaryArtistOnly,
                    )
                    ensureDownloadStillAllowed()
                    val (destStream, uri, file) = openPublicOutputStream(
                        filename = safeFilename,
                        mimeType = mimeType,
                        title = finalTitle,
                        artist = finalArtist,
                        album = resolvedAlbum,
                        year = year,
                        durationMs = durationMs,
                        dirName = dirName,
                        subpath = subpath,
                        treeUri = customTreeUri,
                    )
                    destinationUri = uri
                    destinationFile = file
                    if (uri != null) activeUris[key] = uri
                    if (file != null) activeFiles[key] = file

                    val taggedFileLength = currentAudioFile.length()
                    val copiedBytes = currentAudioFile.inputStream().use { input ->
                        destStream.use { output ->
                            val copied = input.copyTo(output, DOWNLOAD_BUFFER_SIZE)
                            output.flush()
                            if (output is FileOutputStream) output.fd.sync()
                            copied
                        }
                    }
                    if (copiedBytes != taggedFileLength) {
                        throw IOException("Public file copy truncated: received $copiedBytes of $taggedFileLength bytes")
                    }

                    // 6. Mark public MediaStore file as finished (IS_PENDING = 0)
                    finalizePublicFile(uri)
                    if (file != null) {
                        MediaScannerConnection.scanFile(
                            context,
                            arrayOf(file.absolutePath),
                            arrayOf(mimeType),
                            null,
                        )
                    }

                    val publicMusicDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), dirName)
                    val publicSubdir = if (subpath.isNotBlank()) File(publicMusicDir, subpath) else publicMusicDir
                    val expectedPublicFile = File(publicSubdir, safeFilename)
                    val finalPath = file?.absolutePath
                        ?: expectedPublicFile.takeIf { it.exists() && it.length() > 0 }?.absolutePath
                        ?: uri?.toString()
                        ?: expectedPublicFile.absolutePath


                persistCompletedDownload(
                    key = key,
                    finalKey = finalKey,
                    finalTitle = finalTitle,
                    finalArtist = finalArtist,
                    resolvedAlbum = resolvedAlbum,
                    resolvedArtworkUrl = resolvedArtworkUrl,
                    finalPath = finalPath,
                    mediaStoreUri = uri,
                    fileSizeBytes = currentAudioFile.length(),
                    dirName = dirName,
                    subpath = subpath,
                    customTreeUri = customTreeUri,
                    formatBadge = formatBadge,
                    durationMs = durationMs,
                    isLossless = isLossless,
                    shouldDownloadLyrics = shouldDownloadLyrics,
                    hasLyrics = hasLyrics,
                    syncedLyrics = syncedLyrics,
                    plainLyrics = plainLyrics,
                    metadataEmbedded = metadataEmbedded,
                    bytesReadTotal = bytesReadTotal,
                    totalBytesRecorded = totalBytesRecorded,
                    notifId = notifId,
                )
            } catch (cancelled: CancellationException) {
                // Cancelled by user — clean up partial file
                destinationUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
                destinationFile?.let { runCatching { if (it.exists()) it.delete() } }
                notificationManager?.cancel(notifId)
                _downloads.update { it - key }
            } catch (oom: OutOfMemoryError) {
                // Memory pressure (parallel ranges + decoded cover art) used
                // to escape as an uncaught Error and kill the whole process.
                // Fail just this download instead so the app survives.
                android.util.Log.e("TrackDownloadManager", "Out of memory downloading $title", oom)
                destinationUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
                destinationFile?.let { runCatching { if (it.exists()) it.delete() } }
                updateProgress(
                    DownloadProgress(
                        key = key,
                        title = title,
                        artist = artist,
                        error = "Not enough memory — close other apps and download one song at a time",
                    ),
                )
                runCatching {
                    showErrorNotification(notifId, key, title, artist, "Not enough memory — retry one song at a time")
                }
            } catch (error: Throwable) {
                if (error is VirtualMachineError) throw error
                destinationUri?.let { runCatching { context.contentResolver.delete(it, null, null) } }
                destinationFile?.let { runCatching { if (it.exists()) it.delete() } }
                updateProgress(
                    DownloadProgress(
                        key = key,
                        title = title,
                        artist = artist,
                        error = error.localizedMessage ?: error.message ?: "Download failed",
                    ),
                )
                runCatching {
                    showErrorNotification(notifId, key, title, artist, error.localizedMessage ?: "Failed")
                }
            } finally {
                runCatching { downloadSlots.release() }
                activeKeys.remove(key)
                activeJobs.remove(key)
                activeUris.remove(key)
                activeFiles.remove(key)
                reconnectGenerations.remove(key)
                tempDownloadFile?.let { runCatching { if (it.exists()) it.delete() } }
            }
    }

    private data class PreparedTrackMetadata(
        val durationMs: Long,
        val album: String?,
        val artworkUrl: String?,
        val hasLyrics: Boolean,
        val syncedLyrics: String?,
        val plainLyrics: String?,
        val metadataEmbedded: Boolean,
    )

    // Split out of runDownloadJob so the coroutine state machine stays small enough for R8 slot allocation.
    private suspend fun prepareFinalTrackMetadata(
        audioFile: File,
        initialDurationMs: Long,
        initialAlbum: String?,
        initialArtworkUrl: String?,
        shouldDownloadLyrics: Boolean,
        awaitLyrics: suspend () -> LyricsResult?,
        awaitArtworkFallback: suspend () -> String?,
        cancelArtworkFallback: () -> Unit,
        finalTitle: String,
        finalArtist: String,
        preloadedBestMatch: YouTubeMusicTrack?,
        resolvedYtVideoId: String?,
        year: String?,
    ): PreparedTrackMetadata {
        var durationMs = initialDurationMs
        var resolvedAlbum = initialAlbum
        val durationRetriever = android.media.MediaMetadataRetriever()
        try {
            durationRetriever.setDataSource(audioFile.absolutePath)
            val durStr = durationRetriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
            durStr?.toLongOrNull()?.takeIf { it > 0 }?.let { durationMs = it }
            if (resolvedAlbum.isNullOrBlank()) {
                resolvedAlbum = durationRetriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM)
                    ?.takeIf(String::isNotBlank)
            }
        } catch (_: Exception) {
        } finally {
            runCatching { durationRetriever.release() }
        }

        var hasLyrics = false
        var syncedLyrics: String? = null
        var plainLyrics: String? = null

        if (shouldDownloadLyrics) {
            var lyricsRecord = awaitLyrics()
            if (lyricsRecord !is LyricsResult.Success && durationMs > 0) {
                lyricsRecord = runCatching {
                    lyricsRepository.getLyrics(
                        title = finalTitle,
                        artist = finalArtist,
                        album = resolvedAlbum,
                        durationSeconds = (durationMs / 1000).toInt(),
                    )
                }.getOrNull()
            }

            if (lyricsRecord is LyricsResult.Success) {
                syncedLyrics = lyricsRecord.lines.takeIf { lyricsRecord.isSynced && it.isNotEmpty() }
                    ?.joinToString("\n") { line ->
                        val timeMs = line.timeMs.coerceAtLeast(0L)
                        String.format(
                            java.util.Locale.ROOT,
                            "[%02d:%02d.%02d]%s",
                            timeMs / 60_000,
                            timeMs / 1_000 % 60,
                            timeMs / 10 % 100,
                            line.text,
                        )
                    }
                plainLyrics = lyricsRecord.plainLyrics?.takeIf(String::isNotBlank)
                    ?: lyricsRecord.lines.takeIf { it.isNotEmpty() }?.joinToString("\n") { it.text }
                hasLyrics = !(syncedLyrics.isNullOrBlank() && plainLyrics.isNullOrBlank())
            }
        }

        var resolvedArtworkUrl = initialArtworkUrl
        if (resolvedArtworkUrl == null) {
            resolvedArtworkUrl = runCatching { awaitArtworkFallback() }.getOrNull()
        } else {
            cancelArtworkFallback()
        }
        if (resolvedArtworkUrl == null) {
            val ytMusicThumb = preloadedBestMatch?.artworkUrl?.takeIf {
                ArtworkNormalizer.isRealImage(it) && ArtworkNormalizer.isYtMusicThumbnail(it)
            }
            resolvedArtworkUrl = ytMusicThumb
                ?: preloadedBestMatch?.artworkUrl?.takeIf { ArtworkNormalizer.isRealImage(it) }
                ?: resolvedYtVideoId?.takeIf { it.isNotBlank() }?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
        }

        val metadataEmbedded = audioTagWriter.embedMetadata(
            audioFile = audioFile,
            title = finalTitle,
            artist = finalArtist,
            album = resolvedAlbum,
            artworkUrl = resolvedArtworkUrl,
            artworkFallbackUrl = preloadedBestMatch?.artworkUrl,
            lyrics = if (shouldDownloadLyrics) (syncedLyrics ?: plainLyrics) else null,
            year = year,
        )
        if (!metadataEmbedded) {
            android.util.Log.w("TrackDownloadManager", "Could not safely embed audio metadata; preserving audio file")
        }

        return PreparedTrackMetadata(
            durationMs = durationMs,
            album = resolvedAlbum,
            artworkUrl = resolvedArtworkUrl,
            hasLyrics = hasLyrics,
            syncedLyrics = syncedLyrics,
            plainLyrics = plainLyrics,
            metadataEmbedded = metadataEmbedded,
        )
    }

    private suspend fun persistCompletedDownload(
        key: String,
        finalKey: String,
        finalTitle: String,
        finalArtist: String,
        resolvedAlbum: String?,
        resolvedArtworkUrl: String?,
        finalPath: String,
        mediaStoreUri: Uri?,
        fileSizeBytes: Long,
        dirName: String,
        subpath: String,
        customTreeUri: Uri?,
        formatBadge: String,
        durationMs: Long,
        isLossless: Boolean,
        shouldDownloadLyrics: Boolean,
        hasLyrics: Boolean,
        syncedLyrics: String?,
        plainLyrics: String?,
        metadataEmbedded: Boolean,
        bytesReadTotal: Long,
        totalBytesRecorded: Long,
        notifId: Int,
    ) {
        ensureDownloadStillAllowed()
        var lrcPath: String? = null
        if (shouldDownloadLyrics) {
            val lyricsText = syncedLyrics ?: plainLyrics
            if (!lyricsText.isNullOrBlank()) {
                val lrcFilename = sanitizeFilename("$finalArtist - $finalTitle") + ".lrc"
                lrcPath = writePublicCompanionFile(lrcFilename, lyricsText, "text/plain", dirName, subpath, customTreeUri)
            }
        }

        val entity = DownloadedTrackEntity(
            trackKey = finalKey,
            title = finalTitle,
            artist = finalArtist,
            album = resolvedAlbum.orEmpty(),
            artworkUrl = resolvedArtworkUrl,
            filePath = finalPath,
            mediaStoreUri = mediaStoreUri?.toString(),
            fileSizeBytes = fileSizeBytes,
            formatBadge = formatBadge,
            durationMs = durationMs,
            isLossless = isLossless,
            hasLyrics = hasLyrics,
            syncedLyrics = syncedLyrics,
            plainLyrics = plainLyrics,
            lrcFilePath = lrcPath,
            downloadedAtMillis = System.currentTimeMillis(),
        )
        downloadedTrackDao.insert(entity)
        unhideFromHistory(entity)

        updateProgress(
            DownloadProgress(
                key = key,
                title = finalTitle,
                artist = finalArtist,
                progressPercent = 100,
                bytesDownloaded = bytesReadTotal,
                totalBytes = if (totalBytesRecorded > 0) totalBytesRecorded else bytesReadTotal,
                formatBadge = formatBadge,
                isFinished = true,
            ),
        )

        val missingExtras = buildList {
            if (shouldDownloadLyrics && !hasLyrics) add("no lyrics")
            if (resolvedArtworkUrl == null) add("no art")
            if (!metadataEmbedded) add("untagged")
        }
        if (missingExtras.isNotEmpty()) {
            android.util.Log.w(
                "TrackDownloadManager",
                "Download complete with missing extras for $finalTitle by $finalArtist: ${missingExtras.joinToString()}",
            )
        }
        val completedBadge = if (missingExtras.isEmpty()) {
            formatBadge
        } else {
            "$formatBadge • ${missingExtras.joinToString(" + ")}"
        }
        runCatching { showCompletedNotification(notifId, finalTitle, finalArtist, completedBadge) }
    }

    private data class ResolvedDownloadMeta(
        val finalTitle: String,
        val finalArtist: String,
        val finalKey: String,
        val lookupArtist: String,
        val artworkUrl: String?,
        val album: String?,
        val preloadedBestMatch: YouTubeMusicTrack?,
    )

    private suspend fun resolveInitialMetadata(
        title: String,
        artist: String,
        album: String?,
        artworkUrl: String?,
        videoId: String?,
    ): ResolvedDownloadMeta {
        // Never let counter strings ("15 ml listens", "Track 16", "10K views")
        // leak into filenames, tags or the DB.
        val rawTitle = title.trim()
        val rawArtistIsStat = ArtistHelper.isPlayCountOrStat(artist)
        var safeArtist = artist.trim().takeUnless { ArtistHelper.isPlayCountOrStat(it) }?.ifBlank { null }
        var safeAlbumInput = album?.trim()?.takeUnless { ArtistHelper.isPlayCountOrStat(it) }?.takeIf { it.isNotBlank() }
        if (safeArtist.isNullOrBlank() && rawTitle.isNotBlank()) {
            val recoveryQueryArtist = safeAlbumInput.orEmpty()
            val recovered = runCatching {
                if (recoveryQueryArtist.isNotBlank()) {
                    innerTube.findBestMatch(rawTitle, recoveryQueryArtist, prefetchStreams = false)
                } else {
                    innerTube.findBestMatch(rawTitle, "", prefetchStreams = false)
                }
            }.getOrNull()
            val recoveredArtist = recovered?.artist?.trim()
                ?.takeUnless { ArtistHelper.isPlayCountOrStat(it) }
                ?.takeIf { it.isNotBlank() }
            if (recoveredArtist != null) {
                safeArtist = recoveredArtist
                if (safeAlbumInput.isNullOrBlank()) {
                    safeAlbumInput = recovered.album?.trim()
                        ?.takeUnless { ArtistHelper.isPlayCountOrStat(it) }
                        ?.takeIf { it.isNotBlank() }
                }
            }
        }
        val effTitle = rawTitle.ifBlank { title.trim() }
        val effArtist = safeArtist?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
        val effArtistForLookup = safeArtist?.takeIf { it.isNotBlank() } ?: ""
        val artistWasStat = rawArtistIsStat || safeArtist.isNullOrBlank()

        var resolvedArtworkUrl = artworkUrl?.takeIf { ArtworkNormalizer.isRealImage(it) }
        var resolvedAlbum = safeAlbumInput?.takeIf { it.isNotBlank() }
        var preloadedBestMatch: YouTubeMusicTrack? = null

        if (!videoId.isNullOrBlank()) {
            preloadedBestMatch = runCatching {
                innerTube.fetchSongDetails(videoId)
            }.getOrNull()
        }
        if (preloadedBestMatch == null && (resolvedArtworkUrl == null || resolvedAlbum == null)) {
            preloadedBestMatch = runCatching {
                innerTube.findBestMatch(effTitle, effArtistForLookup, prefetchStreams = false)
            }.getOrNull()
        }
        if (preloadedBestMatch != null) {
            val isPlausible = !videoId.isNullOrBlank() ||
                TextMatch.isSafeTitleMatch(preloadedBestMatch.title, effTitle, effArtistForLookup)
            if (!isPlausible) {
                preloadedBestMatch = null
            }
        }
        if (preloadedBestMatch != null) {
            val cleanMatchArtist = preloadedBestMatch.artist
                .takeUnless { ArtistHelper.isPlayCountOrStat(it) }
            if (artistWasStat && cleanMatchArtist != null && cleanMatchArtist.isNotBlank()) {
                safeArtist = cleanMatchArtist.trim()
            }
            if (resolvedArtworkUrl == null) {
                resolvedArtworkUrl = preloadedBestMatch.artworkUrl?.takeIf { ArtworkNormalizer.isRealImage(it) }
            }
            if (resolvedAlbum == null) {
                resolvedAlbum = preloadedBestMatch.album?.trim()
                    ?.takeUnless { ArtistHelper.isPlayCountOrStat(it) }
                    ?.takeIf { it.isNotBlank() }
            }
        }
        if (resolvedAlbum != null) {
            resolvedAlbum = resolvedAlbum.trim()
                .takeUnless { ArtistHelper.isPlayCountOrStat(it) }
                ?.takeIf { it.isNotBlank() }
        }
        val finalArtist = safeArtist?.trim()?.takeIf { it.isNotBlank() } ?: effArtist
        return ResolvedDownloadMeta(
            finalTitle = effTitle,
            finalArtist = finalArtist,
            finalKey = makeDownloadKey(effTitle, finalArtist),
            lookupArtist = safeArtist?.trim()?.takeIf { it.isNotBlank() } ?: "",
            artworkUrl = resolvedArtworkUrl,
            album = resolvedAlbum,
            preloadedBestMatch = preloadedBestMatch,
        )
    }

    /**
     * Transfers [url] to [target] while updating UI progress and notification state.
     * Takes [formatBadge] by value so the caller does not box a mutable string across
     * coroutine suspension points.
     */
    private suspend fun downloadStreamWithProgress(
        downloadKey: String,
        notificationId: Int,
        title: String,
        artist: String,
        formatBadge: String,
        url: String,
        target: File,
        requestHeaders: Map<String, String>,
        expectedContentLength: Long?,
        useParallelRanges: Boolean,
    ): DownloadTransfer {
        var lastProgress = 0
        var lastNotifTime = 0L
        var lastUnknownProgressBytes = 0L
        val progressLock = Any()
        return downloadToTempFile(
            downloadKey = downloadKey,
            url = url,
            target = target,
            requestHeaders = requestHeaders,
            expectedContentLength = expectedContentLength,
            useParallelRanges = useParallelRanges,
            onConnectionStateChanged = { isWaiting ->
                _downloads.value[downloadKey]?.let { current ->
                    val updated = current.copy(isWaitingForConnection = isWaiting)
                    updateProgress(updated)
                    runCatching {
                        showDownloadNotification(
                            notificationId = notificationId,
                            downloadKey = downloadKey,
                            title = title,
                            artist = artist,
                            progress = updated.progressPercent,
                            isIndeterminate = updated.totalBytes <= 0L,
                            badgeText = updated.formatBadge,
                            isWaitingForConnection = isWaiting,
                        )
                    }
                }
            },
        ) { downloadedBytes, totalBytes ->
            synchronized(progressLock) {
                val now = android.os.SystemClock.uptimeMillis()
                if (totalBytes > 0) {
                    val progress = ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
                    if (progress > lastProgress) {
                        lastProgress = progress
                        updateProgress(
                            DownloadProgress(
                                key = downloadKey, title = title, artist = artist,
                                progressPercent = progress,
                                bytesDownloaded = downloadedBytes,
                                totalBytes = totalBytes,
                                formatBadge = formatBadge,
                            ),
                        )
                        if (progress == 100 || now - lastNotifTime >= 250L) {
                            lastNotifTime = now
                            runCatching {
                                showDownloadNotification(notificationId, downloadKey, title, artist, progress, false, formatBadge)
                            }
                        }
                    }
                } else if (downloadedBytes - lastUnknownProgressBytes >= 1024 * 1024) {
                    lastUnknownProgressBytes = downloadedBytes
                    val mbDown = String.format("%.1f MB", downloadedBytes / (1024.0 * 1024.0))
                    updateProgress(
                        DownloadProgress(
                            key = downloadKey, title = title, artist = artist,
                            progressPercent = 0,
                            bytesDownloaded = downloadedBytes,
                            totalBytes = -1L,
                            formatBadge = "$formatBadge • $mbDown",
                        ),
                    )
                    if (now - lastNotifTime >= 500L) {
                        lastNotifTime = now
                        runCatching {
                            showDownloadNotification(notificationId, downloadKey, title, artist, 0, true, formatBadge)
                        }
                    }
                }
            }
        }
    }

    internal fun updateProgress(progress: DownloadProgress) {
        _downloads.update { it + (progress.key to progress) }
    }

    sealed interface DeleteDownloadResult {
        object Deleted : DeleteDownloadResult

        /** The file belongs to another app; the user has to confirm the delete. */
        class NeedsUserConsent(val request: android.content.IntentSender) : DeleteDownloadResult

        object Failed : DeleteDownloadResult
    }

    sealed interface ClearAllDownloadsResult {
        object Cleared : ClearAllDownloadsResult

        data class NeedsUserConsent(
            val request: android.content.IntentSender,
            val tracks: List<DownloadedTrackEntity>,
        ) : ClearAllDownloadsResult

        object Failed : ClearAllDownloadsResult
    }

}
