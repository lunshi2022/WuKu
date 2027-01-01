package com.cleartune.music.apple

import androidx.compose.ui.geometry.Rect
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.cleartune.music.BuildConfig
import com.cleartune.music.data.Account
import com.cleartune.music.data.ApiException
import com.cleartune.music.data.DailyPayload
import com.cleartune.music.data.Song
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

@OptIn(UnstableApi::class)
class AppleViewModel(application: Application) : AndroidViewModel(application) {
    private val store = AppleStore(application)
    private val api = AppleApi(store)
    private val audioManager: AudioManager? = application.getSystemService(AudioManager::class.java)
    private var lastAudibleSystemStep = 1
    private val checkpointStore = PlaybackCheckpointStore(application)
    private val listeningArchive = ListeningArchive.get(application)
    private val restoredCheckpoint = checkpointStore.load()
    private val loadedLibrary = store.loadLibrary()
    private val initialLibrary = sanitizeFavoriteLibrary(loadedLibrary)
    private val _state = MutableStateFlow(
        AppleUiState(
            settings = store.loadSettings(),
            library = initialLibrary,
            // Hydrate before the first frame so a cold launch already shows the
            // last session's mini player and highlighted row, never an empty home.
            playback = restoredCheckpoint?.toRestoredPlayback() ?: PlaybackUi(),
            systemVolume = readSystemVolume(),
        ),
    )
    val state: StateFlow<AppleUiState> = _state.asStateFlow()

    // In-app update state lives outside AppleUiState so the updater stays a
    // self-contained feature; the dialog and About page collect this flow.
    private val updatePreferences = AppUpdatePreferences(application)
    private val _update = MutableStateFlow(AppUpdateUi())
    val update: StateFlow<AppUpdateUi> = _update.asStateFlow()
    private var updateCheckJob: Job? = null
    private var updateDownloadJob: Job? = null
    private var updateInstallPermissionPending = false

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var pendingPlay: PendingPlay? = null
    private var pendingRecentSongId: String? = null
    private var tickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var pendingSeekTimeoutJob: Job? = null
    private var searchJob: Job? = null
    private var searchMoreJob: Job? = null
    private var searchSuggestJob: Job? = null
    private var searchSequence = 0
    private var qrJob: Job? = null
    private var browseJob: Job? = null
    private var popularPicksJob: Job? = null
    private var popularPicksGeneration = 0
    private var featuredPlaylistJob: Job? = null
    private var playbackIntentGeneration = 0
    private var detailJob: Job? = null
    private var detailMoreJob: Job? = null
    private var artistAlbumsJob: Job? = null
    private var artistLookupJob: Job? = null
    private var lyricsJob: Job? = null
    private var climaxJob: Job? = null
    private var climaxTargetHash: String? = null
    private val climaxCache = object : LinkedHashMap<String, SongClimax>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SongClimax>?): Boolean = size > 64
    }
    private var qualitySwitchJob: Job? = null
    private var commentsJob: Job? = null
    private var commentsGeneration = 0
    private val commentsByQuery = mutableMapOf<CommentQuery, CommentsUi>()
    private var commentMetaJob: Job? = null
    private var commentMetaGeneration = 0
    private val commentCountInFlight = mutableSetOf<String>()
    private var repliesJob: Job? = null
    private var repliesGeneration = 0
    private var toastSeq = 0L
    private var toastUndo: (() -> Unit)? = null
    private var personalJob: Job? = null
    private var followArtistsJob: Job? = null
    private var librarySyncJob: Job? = null
    private var dailyJob: Job? = null
    private var lastDailyFetchedAtMs = 0L
    private var lastDailyLocalDate = ""
    private var lastBrowseFetchedAtMs = 0L
    private val lyricsCache = mutableMapOf<String, LyricsUi>()
    private val detailCache = DetailMemoryCache()
    internal val searchScrollMemory = SearchScrollMemory()
    private var lastCheckpoint: PlaybackCheckpoint? = null
    /** Account 「我喜欢」 list id learned from a real account listing; cleared on login/logout/error. */
    private var cachedLikedListId: String? = null
    /**
     * Recent local heart writes (still in flight or newer than upstream's
     * propagation window). A library sync must not overwrite them with a stale
     * cloud snapshot and flip the heart back.
     */
    private val localFavoriteWrites = mutableMapOf<String, LocalFavoriteWrite>()
    private var lastCheckpointAtMs = 0L
    private var awaitingRestore: PlaybackCheckpoint? = null
    private var prefetchedArtworkQueueKey: String? = null
    private val coverBackfillInFlight = mutableSetOf<String>()
    private val localArchiveCoverInFlight = mutableSetOf<String>()

    /** Closures handed to the playback service so the notification favorite key uses the real sync path. */
    private val notificationFavoriteState: () -> Boolean = {
        val current = _state.value.playback.currentSong
        current != null && isFavoriteSong(_state.value.library.favorites, current)
    }
    private val notificationFavoriteToggle: () -> Unit = {
        _state.value.playback.currentSong?.let(::toggleFavorite)
    }

    private data class PendingPlay(val songs: List<Song>, val index: Int, val title: String, val shuffle: Boolean)
    private data class CommentQuery(val sort: CommentSort, val filter: CommentFilter)

    /**
     * Warms the player-size cover for the active track and its queue neighbours.
     * Next/Previous then paints the new cover from Coil's memory cache instead
     * of falling back to the gradient + note placeholder while it loads. Covers
     * are public artwork URLs only; signed playback URLs are never prefetched.
     */
    private fun prefetchPlayerArtwork(queue: List<Song>, index: Int) {
        val current = queue.getOrNull(index) ?: return
        val key = "${System.identityHashCode(queue)}@$index"
        if (prefetchedArtworkQueueKey == key) return
        prefetchedArtworkQueueKey = key
        val urls = listOf(
            current.coverUrl,
            queue.getOrNull(index + 1)?.coverUrl.orEmpty(),
            queue.getOrNull(index + 2)?.coverUrl.orEmpty(),
            queue.getOrNull(index - 1)?.coverUrl.orEmpty(),
        ).filter { it.startsWith("http") }
        if (urls.isNotEmpty()) {
            AppleArtLoader.prefetch(urls, AppleArtLoader.PREFETCH_SIZE)
            AppleArtLoader.prefetch(
                listOf(current.coverUrl, queue.getOrNull(index + 1)?.coverUrl.orEmpty()).filter { it.startsWith("http") },
                AppleArtLoader.PREFETCH_SMALL_SIZE,
            )
        }
    }

    private fun songCoverKey(song: Song): String =
        song.hash.uppercase(Locale.ROOT).ifBlank { song.id }

    /**
     * Some legacy playlist rows arrive from upstream without any cover field.
     * Look those up asynchronously through a strict official-search match and
     * merge only real HTTPS artwork into the queue, detail list and library.
     */
    private fun backfillMissingCovers(songs: List<Song>) {
        val candidates = songs.asSequence()
            .filter {
                it.coverUrl.isBlank() &&
                    (it.hash.isNotBlank() || it.id.isNotBlank()) &&
                    it.title.isNotBlank() &&
                    it.artist.isNotBlank() &&
                    it.artist != "未知歌手"
            }
            .distinctBy(::songCoverKey)
            .take(32)
            .toList()
        val missing = ArrayList<Song>()
        for (song in candidates) {
            if (missing.size >= 16) break
            if (coverBackfillInFlight.add(songCoverKey(song))) missing += song
        }
        if (missing.isEmpty()) return
        viewModelScope.launch {
            try {
                val resolved = runCatching { api.resolveMissingCovers(missing) }.getOrDefault(emptyMap())
                if (resolved.isNotEmpty()) applyResolvedCovers(resolved)
            } finally {
                missing.forEach { coverBackfillInFlight.remove(songCoverKey(it)) }
            }
        }
    }

    private fun applyResolvedCovers(covers: Map<String, String>) {
        fun Song.withResolvedCover(): Song {
            if (coverUrl.isNotBlank()) return this
            val found = covers[hash.uppercase(Locale.ROOT)] ?: covers[id]
            return if (found.isNullOrBlank()) this else copy(coverUrl = found)
        }
        val snapshot = _state.value
        val queue = snapshot.playback.queue.map { it.withResolvedCover() }
        val detail = snapshot.detailSongs.map { it.withResolvedCover() }
        val daily = snapshot.daily?.let { payload -> payload.copy(items = payload.items.map { it.withResolvedCover() }) }
        val popularPicks = snapshot.popularPicks.copy(songs = snapshot.popularPicks.songs.map { it.withResolvedCover() })
        val library = snapshot.library.copy(
            favorites = snapshot.library.favorites.map { it.withResolvedCover() },
            recents = snapshot.library.recents.map { it.copy(song = it.song.withResolvedCover()) },
            playlists = snapshot.library.playlists.map { playlist ->
                playlist.copy(songs = playlist.songs.map { it.withResolvedCover() })
            },
        )
        val queueChanged = queue != snapshot.playback.queue
        val detailChanged = detail != snapshot.detailSongs
        val libraryChanged = library != snapshot.library
        if (!queueChanged && !detailChanged && !libraryChanged &&
            daily == snapshot.daily && popularPicks == snapshot.popularPicks
        ) {
            return
        }
        if (libraryChanged) store.saveLibrary(library)
        _state.update {
            it.copy(
                playback = if (queueChanged) it.playback.copy(queue = queue) else it.playback,
                detailSongs = if (detailChanged) detail else it.detailSongs,
                daily = daily ?: it.daily,
                popularPicks = popularPicks,
                library = if (libraryChanged) library else it.library,
            )
        }
        if (detailChanged) _state.value.detailRoute?.let(::cacheLoadedDetail)
        if (queueChanged) {
            prefetchedArtworkQueueKey = null
            prefetchPlayerArtwork(queue, _state.value.playback.currentIndex)
            persistCurrentCheckpoint()
        }
        val resolvedUrls = covers.values.filter { it.startsWith("http") }.distinct()
        if (resolvedUrls.isNotEmpty()) {
            AppleArtLoader.prefetch(resolvedUrls, AppleArtLoader.PREFETCH_SIZE)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                _state.update { it.copy(playback = it.playback.copy(error = null, alert = it.playback.alert?.let { alert -> if (alert.code.startsWith("PLAYBACK")) null else alert })) }
            }
            syncFromController()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // End-of-track sleep timer: Media3 pauses the real player with this
            // exact reason after the armed item finishes; nothing else fires it.
            val pausedAtEndOfItem = !playWhenReady &&
                reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM
            if (sleepTimerEndOfTrackCompleted(_state.value.sleepTimer.mode, pausedAtEndOfItem)) {
                completeSleepTimerAtTrackEnd()
            }
            syncFromController()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncFromController()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Explicit taps and natural next/previous transitions record a play.
            // Rebuilding the queue for cold restore must not count as a new listen.
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                pendingRecentSongId = mediaItem?.mediaId
            }
            syncFromController()
        }

        override fun onPlayerError(error: PlaybackException) {
            val failure = PlaybackSession.error ?: PlaybackFailure(
                "PLAYBACK_INTERRUPTED",
                if (error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) {
                    "音频源暂时不可用，请稍后重试。"
                } else {
                    "播放中断了，请检查网络后重试。"
                },
            )
            _state.update {
                it.copy(
                    playback = it.playback.copy(
                        isPlaying = false,
                        isBuffering = false,
                        error = failure,
                        alert = failure,
                        qualityPendingTarget = null,
                    ),
                )
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _state.update { it.copy(playback = it.playback.copy(shuffle = shuffleModeEnabled)) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _state.update { it.copy(playback = it.playback.copy(repeatMode = repeatMode)) }
        }

        override fun onVolumeChanged(volume: Float) {
            // Fade ramps run on the player's own volume; the listener's real
            // base volume is kept in state/checkpoint instead.
            if (PlaybackSession.isFading) return
            _state.update { it.copy(playback = it.playback.copy(volume = volume.coerceIn(0f, 1f))) }
        }
    }

    init {
        if (initialLibrary != loadedLibrary) store.saveLibrary(initialLibrary)
        PlaybackEqualizer.apply(_state.value.settings)
        _state.value.systemVolume.let { volume ->
            if (volume.audible && !volume.fixed) lastAudibleSystemStep = volume.currentStep
            else if (volume.maxStep > volume.minStep) {
                lastAudibleSystemStep = (volume.minStep + (volume.maxStep - volume.minStep) * 3 / 5)
                    .coerceIn(volume.minStep + 1, volume.maxStep)
            }
        }
        PlaybackSession.isCurrentFavorite = notificationFavoriteState
        PlaybackSession.toggleCurrentFavorite = notificationFavoriteToggle
        PlaybackSession.refreshNotification()
        connectPlayer()
        refreshDaily()
        loadBrowse(silent = true)
        refreshLocalArchive()
        backfillMissingCovers(_state.value.playback.queue)
        backfillMissingCovers(
            _state.value.library.let { library ->
                library.favorites + library.recents.map { it.song } + library.playlists.flatMap { it.songs }
            },
        )
        viewModelScope.launch {
            ListeningArchiveEvents.revision.collect { refreshLocalArchive() }
        }
        checkForUpdates(manual = false)
    }

    // ------------------------------------------------------------------
    // In-app update (public GitHub manifest / releases; no account data)
    // ------------------------------------------------------------------

    fun checkForUpdates(manual: Boolean = true) {
        if (updateCheckJob?.isActive == true) return
        updateCheckJob = viewModelScope.launch { performUpdateCheck(manual) }
    }

    private suspend fun performUpdateCheck(manual: Boolean) {
        _update.update { it.copy(checking = true) }
        val latest = AppUpdateRepository.fetchLatest("WuKu/${BuildConfig.VERSION_NAME}")
        if (latest == null) {
            _update.update { it.copy(checking = false) }
            if (manual) showToast("检查更新失败，请检查网络后重试")
            return
        }
        updatePreferences.lastSuccessfulCheckAtMs = System.currentTimeMillis()
        val currentCode = BuildConfig.VERSION_CODE.toLong()
        val currentName = BuildConfig.VERSION_NAME
        if (!isNewerUpdate(latest, currentCode, currentName)) {
            _update.update {
                it.copy(
                    checking = false,
                    info = null,
                    dialogVisible = false,
                    downloadState = UpdateDownloadState.IDLE,
                    progress = 0f,
                    downloadedBytes = 0L,
                    downloadedPath = null,
                    error = null,
                )
            }
            if (manual) showToast("已是最新版本 v$currentName")
            return
        }
        val skipped = updatePreferences.skippedVersionName == latest.versionName
        _update.update { state ->
            val same = state.info?.versionName == latest.versionName
            state.copy(
                checking = false,
                info = latest,
                dialogVisible = state.dialogVisible || manual || !skipped,
                error = if (same) state.error else null,
                downloadState = if (same) state.downloadState else UpdateDownloadState.IDLE,
                progress = if (same) state.progress else 0f,
                downloadedBytes = if (same) state.downloadedBytes else 0L,
                downloadedPath = if (same) state.downloadedPath else null,
            )
        }
    }

    /** About page entry: re-open the known update or run a manual check. */
    fun openUpdateEntry() {
        val info = _update.value.info
        if (info != null && isNewerUpdate(info, BuildConfig.VERSION_CODE.toLong(), BuildConfig.VERSION_NAME)) {
            _update.update { it.copy(dialogVisible = true) }
        } else {
            checkForUpdates(manual = true)
        }
    }

    fun dismissUpdateDialog() {
        _update.update { it.copy(dialogVisible = false) }
    }

    /** 「稍后 / 后台下载」显式跳过当前版本，不再自动弹出提示。 */
    fun skipUpdateVersion() {
        _update.value.info?.let { updatePreferences.skippedVersionName = it.versionName }
        _update.update { it.copy(dialogVisible = false) }
    }

    fun openUpdateReleasePage() {
        _update.value.info?.let { AppUpdateInstaller.openUrl(getApplication(), it.releasePageUrl) }
    }

    /** Starts the download, or opens the release page when there is no APK asset. */
    fun startUpdate() {
        val current = _update.value
        val info = current.info ?: return
        if (current.downloadState == UpdateDownloadState.READY) {
            installDownloadedUpdate()
            return
        }
        if (updateDownloadJob?.isActive == true) return
        if (info.apkUrl.isNullOrBlank()) {
            AppUpdateInstaller.openUrl(getApplication(), info.releasePageUrl)
            return
        }
        updatePreferences.skippedVersionName = null
        _update.update {
            it.copy(
                downloadState = UpdateDownloadState.DOWNLOADING,
                progress = 0f,
                downloadedBytes = 0L,
                downloadedPath = null,
                error = null,
            )
        }
        updateDownloadJob = viewModelScope.launch {
            val context = getApplication<Application>()
            val result = runCatching {
                AppUpdateInstaller.download(context, info) { progress, downloaded ->
                    _update.update { state ->
                        if (state.info?.versionName == info.versionName) {
                            state.copy(progress = progress, downloadedBytes = downloaded)
                        } else {
                            state
                        }
                    }
                }
            }
            result.onSuccess { file ->
                _update.update {
                    it.copy(
                        downloadState = UpdateDownloadState.READY,
                        progress = 1f,
                        downloadedPath = file.absolutePath,
                        error = null,
                    )
                }
                if (!_update.value.dialogVisible) showToast("更新包已下载，可在设置 → 关于 → 检查更新 安装")
            }.onFailure { error ->
                if (error is CancellationException) throw error
                _update.update {
                    it.copy(
                        downloadState = UpdateDownloadState.FAILED,
                        error = "下载失败：${error.message ?: "网络异常"}",
                    )
                }
            }
        }
    }

    fun installDownloadedUpdate() {
        val current = _update.value
        val file = current.downloadedPath?.let(::File)
        if (file == null || !file.isFile) {
            _update.update {
                it.copy(
                    downloadState = UpdateDownloadState.FAILED,
                    error = "安装包已不存在，请重新下载",
                )
            }
            return
        }
        installUpdateFile(file)
    }

    private fun installUpdateFile(file: File) {
        val context = getApplication<Application>()
        if (!AppUpdateInstaller.canInstallPackages(context)) {
            updateInstallPermissionPending = true
            val opened = AppUpdateInstaller.openInstallPermissionSettings(context)
            if (opened) {
                showToast("请允许本应用安装未知应用，返回后自动继续")
            } else {
                _update.update { it.copy(error = "无法打开安装权限设置，请手动允许安装未知应用") }
            }
            return
        }
        updateInstallPermissionPending = false
        if (!AppUpdateInstaller.installApk(context, file)) {
            _update.update { it.copy(error = "无法调起系统安装器，请稍后重试") }
        }
    }

    private fun resumePendingUpdateInstall() {
        if (!updateInstallPermissionPending) return
        val file = _update.value.downloadedPath?.let(::File) ?: return
        if (file.isFile && AppUpdateInstaller.canInstallPackages(getApplication())) {
            installUpdateFile(file)
        }
    }

    // ------------------------------------------------------------------
    // Playback engine
    // ------------------------------------------------------------------

    private fun connectPlayer() {
        val context = getApplication<Application>()
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener({
            try {
                val connected = future.get()
                controller = connected
                connected.addListener(playerListener)
                applyAudioFocusMode()
                // Re-apply the transient end-of-track arming (a fresh VM starts
                // OFF, which also clears any flag left in a surviving service).
                applyPauseAtEndOfItem(sleepTimerArmsPauseAtEnd(_state.value.sleepTimer.mode))
                val pending = pendingPlay
                if (pending != null) {
                    pendingPlay = null
                    startOnController(connected, pending)
                } else if (connected.mediaItemCount == 0) {
                    // A process kept alive by its MediaSessionService still owns
                    // the real player; never rewind it. Only a fresh, empty
                    // session is rebuilt from the last on-device checkpoint.
                    restoredCheckpoint?.let { checkpoint -> restoreIntoController(connected, checkpoint) }
                }
                // Install the checkpoint before the ticker's first sync. Binding
                // delivers controller commands asynchronously, so polling an
                // empty fresh player first would erase the saved progress.
                tickerJob?.cancel()
                tickerJob = viewModelScope.launch {
                    while (isActive) {
                        syncFromController()
                        delay(300)
                    }
                }
                syncFromController()
            } catch (_: Exception) {
                // The next play request retries the controller binding.
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun syncFromController() {
        val player = controller ?: return
        val snapshot = _state.value.playback
        if (snapshot.queue.isEmpty()) return
        awaitingRestore?.let { pending ->
            // MediaController commands cross a session boundary. Until the
            // rebuilt queue is visible, keep the optimistic restored state so a
            // stale empty/zeroed player snapshot cannot erase saved progress.
            if (player.mediaItemCount != pending.queue.size) return
            awaitingRestore = null
        }
        val index = player.currentMediaItemIndex.takeIf { it in snapshot.queue.indices } ?: snapshot.currentIndex
        val song = snapshot.queue.getOrNull(index) ?: return
        // A paused restored session stays unprepared so opening the app never
        // hits the network until the listener presses play. While it is idle,
        // its checkpoint remains the source of truth for progress and duration.
        val restoredIdle = player.playbackState == Player.STATE_IDLE &&
            player.playerError == null && !player.playWhenReady &&
            player.mediaItemCount == snapshot.queue.size &&
            player.currentMediaItemIndex == snapshot.currentIndex
        val duration = if (restoredIdle) {
            snapshot.durationMs.takeIf { it > 0L } ?: song.durationMs
        } else {
            player.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: song.durationMs
        }
        val position = if (restoredIdle) snapshot.positionMs.coerceAtLeast(0L) else player.currentPosition.coerceAtLeast(0L)
        val buffering = player.playbackState == Player.STATE_BUFFERING && player.playWhenReady
        val resolvedQuality = PlaybackSession.resolvedQualityFor(song.hash)
        val pendingSeek = snapshot.pendingSeekMs
            ?.takeIf { index == snapshot.currentIndex && shouldKeepPendingSeek(position, it) }
        val displayedPosition = pendingSeek ?: position
        _state.update { current ->
            current.copy(
                playback = current.playback.copy(
                    currentIndex = index,
                    durationMs = duration,
                    positionMs = displayedPosition,
                    pendingSeekMs = pendingSeek,
                    isPlaying = player.isPlaying,
                    isBuffering = buffering,
                    shuffle = player.shuffleModeEnabled,
                    repeatMode = player.repeatMode,
                    volume = if (PlaybackSession.isFading) snapshot.volume else player.volume,
                    error = if (player.playerError != null) current.playback.error else current.playback.error,
                    resolvedQuality = resolvedQuality,
                    resolvedQualitySongHash = song.hash.takeIf { resolvedQuality != null },
                ),
            )
        }
        // Only warm neighbours while playback is actually engaged; a cold
        // restored session stays idle until the listener presses play.
        if (player.playWhenReady) prefetchPlayerArtwork(snapshot.queue, index)
        saveCheckpointIfNeeded(song, index, duration, position)
        if (player.isPlaying && pendingRecentSongId == song.id) {
            pendingRecentSongId = null
            recordRecent(song)
        }
        if (_state.value.playback.playerOpen) {
            if (_state.value.lyricsSongId != song.id) ensureLyrics(song)
            if (climaxTargetHash != song.hash) ensureClimax(song)
        }
        if (_state.value.playback.playerOpen) refreshSystemVolume()
        // Keeps the notification's favorite/play-mode keys in step with the
        // track, live queue mode and confirmed favorite list (300ms ticker).
        PlaybackSession.refreshNotification()
    }

    private fun startOnController(player: MediaController, play: PendingPlay) {
        PlaybackSession.clearError()
        val items = play.songs.map(::buildMediaItem)
        player.shuffleModeEnabled = play.shuffle
        player.setMediaItems(items, play.index, 0L)
        player.prepare()
        player.play()
    }

    private fun restoreIntoController(player: MediaController, checkpoint: PlaybackCheckpoint) {
        PlaybackSession.clearError()
        val items = checkpoint.queue.map(::buildMediaItem)
        awaitingRestore = checkpoint
        player.shuffleModeEnabled = checkpoint.shuffle
        player.repeatMode = checkpoint.repeatMode
        player.volume = checkpoint.volume
        player.setMediaItems(items, checkpoint.currentIndex, checkpoint.positionMs)
        // Deliberately stay idle and paused. Reopening the app never starts
        // sound or resolves a stream by itself, even if the session was playing
        // when the process died. The first Play prepares from this position.
    }

    private fun saveCheckpointIfNeeded(
        song: Song,
        index: Int,
        durationMs: Long,
        positionMs: Long,
        force: Boolean = false,
    ) {
        val playback = _state.value.playback
        if (playback.queue.getOrNull(index)?.id != song.id) return
        val safeDuration = durationMs.takeIf { it > 0L } ?: song.durationMs.coerceAtLeast(0L)
        val candidate = PlaybackCheckpoint(
            queue = playback.queue,
            currentIndex = index,
            queueTitle = playback.queueTitle,
            positionMs = PlaybackRestoreRules.normalizePosition(positionMs, safeDuration),
            durationMs = safeDuration,
            shuffle = playback.shuffle,
            repeatMode = playback.repeatMode,
            volume = playback.volume,
        )
        val previous = lastCheckpoint
        val now = SystemClock.elapsedRealtime()
        val sessionChanged = previous == null ||
            previous.queue !== candidate.queue ||
            previous.currentIndex != candidate.currentIndex ||
            previous.queueTitle != candidate.queueTitle ||
            previous.shuffle != candidate.shuffle ||
            previous.repeatMode != candidate.repeatMode ||
            previous.volume != candidate.volume ||
            previous.durationMs != candidate.durationMs
        // Progress ticks only while sound is actually advancing; manual seeks
        // and paused boundary saves are handled below without extra disk churn.
        val moving = playback.isPlaying && now - lastCheckpointAtMs >= CHECKPOINT_INTERVAL_MS &&
            candidate.positionMs != previous?.positionMs
        val pausedMove = previous != null && !playback.isPlaying &&
            candidate.positionMs != previous.positionMs
        if (force || sessionChanged || moving || pausedMove) {
            checkpointStore.save(candidate)
            lastCheckpoint = candidate
            lastCheckpointAtMs = now
        }
    }

    /** Last-chance write when the activity leaves; periodic saves cover force-stop. */
    private fun persistCurrentCheckpoint() {
        val playback = _state.value.playback
        val song = playback.currentSong ?: return
        saveCheckpointIfNeeded(
            song = song,
            index = playback.currentIndex,
            durationMs = playback.durationMs,
            positionMs = playback.positionMs,
            force = true,
        )
    }

    private fun PlaybackCheckpoint.toRestoredPlayback(): PlaybackUi {
        val song = queue.getOrNull(currentIndex) ?: return PlaybackUi()
        val restoredDuration = durationMs.takeIf { it > 0L } ?: song.durationMs
        return PlaybackUi(
            queue = queue,
            currentIndex = currentIndex,
            queueTitle = queueTitle,
            isPlaying = false,
            isBuffering = false,
            positionMs = positionMs,
            durationMs = restoredDuration,
            shuffle = shuffle,
            repeatMode = repeatMode,
            volume = volume,
        )
    }

    fun playQueue(songs: List<Song>, startIndex: Int = 0, title: String = "播放队列", shuffle: Boolean = false) {
        // Any explicit playback action supersedes an on-demand playlist fetch still in flight.
        playbackIntentGeneration += 1
        cancelPendingQualitySwitch()
        val playable = songs.filter { it.hash.isNotBlank() || it.id.isNotBlank() }
        if (playable.isEmpty()) {
            showEvent("这里还没有可以播放的歌曲")
            return
        }
        climaxJob?.cancel()
        climaxJob = null
        climaxTargetHash = null
        val firstIndex = if (shuffle) Random.nextInt(playable.size) else startIndex.coerceIn(0, playable.lastIndex)
        pendingPlay = PendingPlay(playable, firstIndex, title, shuffle)
        pendingRecentSongId = playable[firstIndex].id
        _state.update {
            it.copy(
                playback = it.playback.copy(
                    queue = playable,
                    currentIndex = firstIndex,
                    queueTitle = title,
                    isPlaying = false,
                    isBuffering = true,
                    positionMs = 0L,
                    durationMs = playable[firstIndex].durationMs,
                    shuffle = shuffle,
                    error = null,
                    alert = null,
                    queueOpen = false,
                    climax = null,
                    climaxSongHash = null,
                ),
                queueAnchor = null,
                sleepTimerAnchor = null,
                qualityAnchor = null,
            )
        }
        prefetchedArtworkQueueKey = null
        prefetchPlayerArtwork(playable, firstIndex)
        backfillMissingCovers(playable)
        ensureLyrics(playable[firstIndex])
        val player = controller
        if (player != null) {
            val pending = pendingPlay ?: return
            pendingPlay = null
            startOnController(player, pending)
        }
    }

    fun playShuffled(songs: List<Song>, title: String) = playQueue(songs, 0, title, shuffle = true)

    fun playSingle(song: Song) = playQueue(listOf(song), 0, "单曲播放")

    fun showEmptyPlaybackMessage() {
        showEvent("这里还没有可以播放的歌曲")
    }

    fun playNext(song: Song) {
        val player = controller
        val playback = _state.value.playback
        if (player == null || playback.queue.isEmpty()) {
            playQueue(listOf(song), 0, "接下来播放")
            return
        }
        val insertAt = (playback.currentIndex + 1).coerceIn(0, playback.queue.size)
        player.addMediaItem(insertAt, buildMediaItem(song))
        val nextQueue = playback.queue.toMutableList().apply { add(insertAt, song) }
        _state.update { it.copy(playback = it.playback.copy(queue = nextQueue)) }
        backfillMissingCovers(listOf(song))
        showEvent("已加入下一首播放")
    }

    fun togglePlayPause() {
        val player = controller ?: return
        val playback = _state.value.playback
        if (playback.queue.isEmpty()) return
        if (playback.error != null) {
            retryCurrent()
            return
        }
        if (player.isPlaying) {
            player.pause()
        } else {
            resumeAfterSeek(player)
        }
    }

    /** Starts a session that may be sitting idle from a paused cold restore. */
    private fun resumeAfterSeek(player: MediaController) {
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }

    fun retryCurrent() {
        val player = controller ?: return
        val current = _state.value.playback.currentSong ?: return
        pendingRecentSongId = current.id
        PlaybackSession.clearError()
        _state.update {
            it.copy(playback = it.playback.copy(error = null, alert = null, isBuffering = true, isPlaying = false))
        }
        player.prepare()
        player.play()
    }

    fun next() {
        val player = controller ?: return
        cancelPendingQualitySwitch()
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            resumeAfterSeek(player)
        }
    }

    fun previous() {
        val player = controller ?: return
        cancelPendingQualitySwitch()
        if (player.currentPosition > 3000L) {
            player.seekTo(0L)
        } else if (player.hasPreviousMediaItem()) {
            player.seekToPreviousMediaItem()
            resumeAfterSeek(player)
        } else {
            player.seekTo(0L)
        }
    }

    fun seekTo(positionMs: Long) {
        seekToInternal(positionMs)
    }

    private fun seekToInternal(positionMs: Long) {
        val player = controller ?: return
        val duration = _state.value.playback.durationMs.coerceAtLeast(0L)
        val target = positionMs.coerceAtLeast(0L).let { if (duration > 0L) it.coerceAtMost(duration) else it }
        player.seekTo(target)
        pendingSeekTimeoutJob?.cancel()
        _state.update { it.copy(playback = it.playback.copy(positionMs = target, pendingSeekMs = target)) }
        // A controller that never confirms a seek must not leave the UI frozen
        // on an optimistic time forever; drop the draft and show real position.
        pendingSeekTimeoutJob = viewModelScope.launch {
            delay(2_200L)
            _state.update { current ->
                if (current.playback.pendingSeekMs == target) {
                    current.copy(playback = current.playback.copy(pendingSeekMs = null))
                } else current
            }
        }
    }

    private fun ensureClimax(song: Song) {
        val songHash = song.hash
        val hash = songHash.trim().lowercase(Locale.ROOT)
        if (hash.isEmpty() || climaxTargetHash == songHash) return
        climaxJob?.cancel()
        climaxTargetHash = songHash
        val cached = climaxCache[hash]
        if (cached != null) {
            applyClimax(song, cached)
            return
        }
        _state.update { current ->
            if (current.playback.currentSong?.hash != songHash) current
            else current.copy(playback = current.playback.copy(climax = null, climaxSongHash = null))
        }
        climaxJob = viewModelScope.launch {
            val result = loadClimax(song)
            if (climaxTargetHash != songHash) return@launch
            applyClimax(song, result)
        }
    }

    private fun applyClimax(song: Song, range: SongClimax?) {
        _state.update { current ->
            if (current.playback.currentSong?.hash != song.hash) current
            else current.copy(playback = current.playback.copy(climax = range, climaxSongHash = song.hash))
        }
    }

    private suspend fun loadClimax(song: Song): SongClimax? {
        val hash = song.hash.trim().lowercase(Locale.ROOT)
        if (hash.isEmpty()) return null
        climaxCache[hash]?.let { return it }
        val result = try {
            api.songClimax(song.hash)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            null
        }
        if (result != null && result.isValid) climaxCache[hash] = result
        return result
    }

    /** Cycles the queue playback mode in one tap and applies its real Media3 state. */
    fun cycleQueuePlaybackMode() {
        val player = controller ?: return
        val mode = queuePlaybackMode(player.shuffleModeEnabled, player.repeatMode).next()
        player.shuffleModeEnabled = mode.shuffle
        player.repeatMode = mode.repeatMode
        _state.update {
            it.copy(
                playback = it.playback.copy(
                    shuffle = player.shuffleModeEnabled,
                    repeatMode = player.repeatMode,
                ),
            )
        }
    }

    fun setVolume(value: Float) {
        val volume = value.coerceIn(0f, 1f)
        controller?.volume = volume
        _state.update { it.copy(playback = it.playback.copy(volume = volume)) }
    }

    // ------------------------------------------------------------------
    // Sleep timer (transient; pauses the real player, never fakes state)
    // ------------------------------------------------------------------

    /**
     * Arms a real sleep timer. Minute modes pause the controller when the
     * wall clock elapses; [SleepTimerMode.END_OF_TRACK] toggles Media3's
     * pause-at-end-of-media-item so the current song finishes and the next
     * one never starts. The timer lives only in this process.
     */
    fun setSleepTimer(mode: SleepTimerMode) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        val previous = _state.value.sleepTimer.mode
        if (previous == SleepTimerMode.END_OF_TRACK && mode != SleepTimerMode.END_OF_TRACK) {
            applyPauseAtEndOfItem(false)
        }
        when (mode) {
            SleepTimerMode.OFF -> {
                _state.update { it.copy(sleepTimer = SleepTimerUi()) }
                showEvent("睡眠定时器已关闭")
            }
            SleepTimerMode.END_OF_TRACK -> {
                applyPauseAtEndOfItem(true)
                _state.update { it.copy(sleepTimer = SleepTimerUi(mode = mode)) }
                showEvent("当前曲目播完后将自动暂停")
            }
            else -> {
                val totalMs = sleepTimerDurationMs(mode)
                if (totalMs <= 0L) return
                val deadline = SystemClock.elapsedRealtime() + totalMs
                _state.update { it.copy(sleepTimer = SleepTimerUi(mode = mode, remainingMs = totalMs)) }
                showEvent("已开启睡眠定时：${formatSleepTimerRemaining(totalMs)} 后自动暂停")
                sleepTimerJob = viewModelScope.launch {
                    while (isActive) {
                        val left = deadline - SystemClock.elapsedRealtime()
                        if (left <= 0L) {
                            completeSleepTimerByClock()
                            break
                        }
                        _state.update { current ->
                            if (current.sleepTimer.mode == mode) {
                                current.copy(sleepTimer = current.sleepTimer.copy(remainingMs = left))
                            } else {
                                current
                            }
                        }
                        delay(minOf(left, 1_000L))
                    }
                }
            }
        }
    }

    /** Minute modes expire on the wall clock and issue a real controller pause. */
    private fun completeSleepTimerByClock() {
        sleepTimerJob = null
        controller?.pause()
        _state.update { it.copy(sleepTimer = SleepTimerUi()) }
        showEvent("睡眠定时已到，已暂停播放")
    }

    /** Media3 paused the player at the end of the armed item; disarm and report it. */
    private fun completeSleepTimerAtTrackEnd() {
        applyPauseAtEndOfItem(false)
        _state.update { it.copy(sleepTimer = SleepTimerUi()) }
        showEvent("当前曲目已播完，已暂停播放")
    }

    /** Real Media3 flag on the underlying ExoPlayer, sent through the session. */
    private fun applyPauseAtEndOfItem(enabled: Boolean) {
        val player = controller ?: return
        val command = SessionCommand(PlaybackSession.ACTION_PAUSE_AT_END_OF_ITEM, Bundle.EMPTY)
        val args = Bundle().apply { putBoolean(PlaybackSession.EXTRA_PAUSE_AT_END, enabled) }
        try {
            player.sendCustomCommand(command, args)
        } catch (_: Exception) {
            // A released controller misses the toggle; the next connection re-applies it.
        }
    }

    // ------------------------------------------------------------------
    // Real system media volume (STREAM_MUSIC)
    // ------------------------------------------------------------------

    private fun readSystemVolume(): SystemVolumeState {
        val manager = audioManager ?: return SystemVolumeState(available = false, fixed = true)
        return try {
            val min = manager.getStreamMinVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(0)
            val max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(min + 1)
            val current = manager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(min, max)
            SystemVolumeState(
                available = true,
                fixed = manager.isVolumeFixed,
                currentStep = current,
                minStep = min,
                maxStep = max,
            )
        } catch (_: Exception) {
            SystemVolumeState(available = false, fixed = true)
        }
    }

    private fun refreshSystemVolume() {
        val next = readSystemVolume()
        if (next != _state.value.systemVolume) {
            if (next.audible && !next.fixed) lastAudibleSystemStep = next.currentStep
            _state.update { it.copy(systemVolume = next) }
        }
    }

    private fun writeSystemVolumeStep(step: Int) {
        val manager = audioManager ?: return
        val before = readSystemVolume()
        if (before.fixed || !before.available) {
            _state.update { it.copy(systemVolume = before.copy(fixed = true)) }
            return
        }
        val target = step.coerceIn(before.minStep, before.maxStep)
        try {
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        } catch (_: SecurityException) {
            _state.update { it.copy(systemVolume = readSystemVolume().copy(available = false, fixed = true)) }
            return
        }
        // Always publish what the system actually kept, not the requested step.
        val actual = readSystemVolume()
        if (actual.audible && !actual.fixed) lastAudibleSystemStep = actual.currentStep
        _state.update { it.copy(systemVolume = actual) }
    }

    /** Map the popover's 0..1 track onto Android's discrete STREAM_MUSIC steps. */
    fun setSystemVolumeFraction(fraction: Float) {
        val snapshot = _state.value.systemVolume
        if (!snapshot.available || snapshot.fixed) return
        val span = (snapshot.maxStep - snapshot.minStep).coerceAtLeast(1)
        val step = snapshot.minStep + (fraction.coerceIn(0f, 1f) * span).roundToInt()
        writeSystemVolumeStep(step)
    }

    fun toggleSystemMute() {
        val snapshot = _state.value.systemVolume
        if (!snapshot.available || snapshot.fixed) return
        if (snapshot.audible) {
            writeSystemVolumeStep(snapshot.minStep)
        } else {
            writeSystemVolumeStep(lastAudibleSystemStep.coerceIn(snapshot.minStep, snapshot.maxStep))
        }
    }

    fun maximizeSystemVolume() {
        val snapshot = _state.value.systemVolume
        if (!snapshot.available || snapshot.fixed) return
        writeSystemVolumeStep(snapshot.maxStep)
    }

    private fun cancelPendingQualitySwitch() {
        qualitySwitchJob?.cancel()
        qualitySwitchJob = null
        PlaybackSession.clearStagedResolution()
        if (_state.value.playback.qualityPendingTarget != null) {
            _state.update { it.copy(playback = it.playback.copy(qualityPendingTarget = null)) }
        }
    }

    /**
     * On-demand tier switch from the player. The current stream keeps playing
     * during preflight; only a verified response is committed. The saved
     * default follows the successful choice, and the resolved URL stays in
     * process memory solely until the replacement request consumes it.
     */
    fun switchCurrentQuality(target: PlaybackQuality) {
        val playback = _state.value.playback
        val song = playback.currentSong ?: run {
            setQuality(target)
            return
        }
        val player = controller ?: run {
            setQuality(target)
            return
        }
        if (playback.qualityPendingTarget != null) return
        val previousPreference = _state.value.settings.quality
        val previousReport = PlaybackSession.resolvedQualityFor(song.hash)
        if (previousPreference == target && (previousReport == null || qualitySatisfies(target, previousReport))) {
            return
        }
        _state.update { it.copy(playback = it.playback.copy(qualityPendingTarget = target, error = null)) }
        qualitySwitchJob = viewModelScope.launch {
            var preferenceCommitted = false
            try {
                val resolved = api.songUrl(song, target)
                if (!qualitySatisfies(target, resolved.quality)) {
                    val actual = resolvedQualityLabel(resolved.quality) ?: "其他档位"
                    _state.update { it.copy(playback = it.playback.copy(qualityPendingTarget = null)) }
                    showEvent("当前音源只提供$actual，未更改默认音质")
                    return@launch
                }
                if (controller !== player || _state.value.playback.currentSong?.id != song.id) {
                    _state.update { it.copy(playback = it.playback.copy(qualityPendingTarget = null)) }
                    return@launch
                }
                val nextSettings = _state.value.settings.copy(quality = target)
                store.saveSettings(nextSettings)
                preferenceCommitted = true
                PlaybackSession.stageResolution(song.hash, target, resolved)
                val index = player.currentMediaItemIndex.takeIf { it in playback.queue.indices } ?: playback.currentIndex
                val position = player.currentPosition.takeIf { it >= 0L } ?: playback.positionMs
                val shouldPlay = player.playWhenReady || playback.isPlaying
                _state.update { it.copy(settings = nextSettings) }
                player.replaceMediaItem(index, buildMediaItem(song, target))
                player.seekTo(index, position.coerceAtLeast(0L))
                player.prepare()
                if (shouldPlay) player.play()
                _state.update {
                    it.copy(
                        playback = it.playback.copy(
                            currentIndex = index,
                            positionMs = position.coerceAtLeast(0L),
                            isBuffering = true,
                            isPlaying = shouldPlay,
                            resolvedQuality = resolved.quality,
                            resolvedQualitySongHash = song.hash,
                            qualityPendingTarget = null,
                            error = null,
                        ),
                    )
                }
                val actual = resolvedQualityLabel(resolved.quality) ?: target.label
                showEvent(if (actual == target.label) "已切换为${target.label}音质" else "已按${target.label}请求播放 · 实际为$actual")
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                PlaybackSession.clearStagedResolution()
                _state.update { it.copy(playback = it.playback.copy(qualityPendingTarget = null)) }
                throw cancelled
            } catch (error: Exception) {
                PlaybackSession.clearStagedResolution()
                if (preferenceCommitted) {
                    val rollback = store.loadSettings().copy(quality = previousPreference)
                    store.saveSettings(rollback)
                    _state.update { it.copy(settings = rollback) }
                }
                _state.update { it.copy(playback = it.playback.copy(qualityPendingTarget = null)) }
                showEvent((error as? ApiException)?.message ?: "音质切换失败，已保留原来的播放档位")
            } finally {
                qualitySwitchJob = null
            }
        }
    }

    fun openPlayer() {
        val song = _state.value.playback.currentSong ?: return
        _state.update { it.copy(playback = it.playback.copy(playerOpen = true)) }
        refreshSystemVolume()
        ensureLyrics(song)
        ensureClimax(song)
    }

    /**
     * Handles the media notification's tap intent: brings the full player up
     * over any overlay that would otherwise cover it. No-op without a queue.
     */
    fun handleOpenPlayerIntent(intent: Intent?) {
        if (intent?.action != PlaybackSession.ACTION_OPEN_PLAYER) return
        if (_state.value.playback.currentSong == null) return
        _state.update {
            it.copy(
                settingsOpen = false,
                personal = it.personal.copy(open = false, officialRankingOpen = false),
                selectedSong = null,
                songMenuAnchor = null,
                addToSong = null,
                libraryDialog = null,
                lyricSheetOpen = false,
                queueAnchor = null,
                sleepTimerAnchor = null,
                qualityAnchor = null,
                playback = it.playback.copy(queueOpen = false),
            )
        }
        openPlayer()
    }

    fun closePlayer() {
        _state.update {
            it.copy(
                playback = it.playback.copy(playerOpen = false, queueOpen = false),
                lyricSheetOpen = false,
                queueAnchor = null,
                sleepTimerAnchor = null,
                qualityAnchor = null,
            )
        }
    }

    fun openQueue(anchor: Rect? = null) = _state.update {
        it.copy(
            playback = it.playback.copy(queueOpen = true),
            queueAnchor = anchor,
            lyricSheetOpen = false,
            sleepTimerAnchor = null,
            qualityAnchor = null,
        )
    }

    fun closeQueue() = _state.update {
        it.copy(
            playback = it.playback.copy(queueOpen = false),
            queueAnchor = null,
        )
    }

    /** Opens the anchored sleep-timer popover from its button, or closes it when already open. */
    fun toggleSleepTimerPanel(anchor: Rect? = null) = _state.update {
        if (it.sleepTimerAnchor != null) {
            it.copy(sleepTimerAnchor = null)
        } else {
            it.copy(
                playback = it.playback.copy(queueOpen = false),
                queueAnchor = null,
                lyricSheetOpen = false,
                sleepTimerAnchor = anchor ?: Rect.Zero,
                qualityAnchor = null,
            )
        }
    }

    fun closeSleepTimerPanel() = _state.update { it.copy(sleepTimerAnchor = null) }

    /** Opens the anchored quality popover from the quality badge, or closes it when already open. */
    fun toggleQualityPanel(anchor: Rect? = null) = _state.update {
        if (it.qualityAnchor != null) {
            it.copy(qualityAnchor = null)
        } else {
            it.copy(
                playback = it.playback.copy(queueOpen = false),
                queueAnchor = null,
                lyricSheetOpen = false,
                qualityAnchor = anchor ?: Rect.Zero,
                sleepTimerAnchor = null,
            )
        }
    }

    fun closeQualityPanel() = _state.update { it.copy(qualityAnchor = null) }

    fun jumpToQueueIndex(index: Int) {
        val player = controller ?: return
        val queue = _state.value.playback.queue
        if (index !in queue.indices) return
        cancelPendingQualitySwitch()
        PlaybackSession.clearError()
        pendingRecentSongId = queue[index].id
        player.seekTo(index, 0L)
        resumeAfterSeek(player)
        _state.update {
            it.copy(
                playback = it.playback.copy(
                    currentIndex = index,
                    positionMs = 0L,
                    durationMs = queue[index].durationMs,
                    error = null,
                    alert = null,
                    queueOpen = false,
                ),
                queueAnchor = null,
                sleepTimerAnchor = null,
                qualityAnchor = null,
            )
        }
        ensureLyrics(queue[index])
    }

    /**
     * Moves a queue row up/down. The real MediaController queue is moved in
     * step and the state index is adjusted so the same song stays current.
     */
    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val playback = _state.value.playback
        val queue = playback.queue
        if (fromIndex !in queue.indices || toIndex !in queue.indices || fromIndex == toIndex) return
        val player = controller ?: return
        player.moveMediaItem(fromIndex, toIndex)
        val current = playback.currentIndex
        val newCurrent = queueIndexAfterMove(current, fromIndex, toIndex)
        val newQueue = queue.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
        _state.update { it.copy(playback = it.playback.copy(queue = newQueue, currentIndex = newCurrent)) }
        prefetchedArtworkQueueKey = null
        prefetchPlayerArtwork(newQueue, newCurrent)
        persistCurrentCheckpoint()
    }

    /** Removes one queue row; removing the current row advances to the next real item. */
    fun removeQueueItem(index: Int) {
        val playback = _state.value.playback
        val queue = playback.queue
        if (index !in queue.indices) return
        if (queue.size <= 1) {
            clearQueue()
            return
        }
        val player = controller
        player?.removeMediaItem(index)
        val newQueue = queue.toMutableList().apply { removeAt(index) }
        val oldCurrent = playback.currentIndex
        val removedCurrent = index == oldCurrent
        val newCurrent = queueIndexAfterRemove(oldCurrent, index, newQueue.size)
        val newSong = newQueue.getOrNull(newCurrent)
        if (removedCurrent) {
            cancelPendingQualitySwitch()
            climaxTargetHash = null
            pendingRecentSongId = newSong?.id
        }
        _state.update { current ->
            val p = current.playback
            current.copy(
                playback = p.copy(
                    queue = newQueue,
                    currentIndex = newCurrent,
                    durationMs = if (removedCurrent) newSong?.durationMs ?: 0L else p.durationMs,
                    positionMs = if (removedCurrent) 0L else p.positionMs,
                    pendingSeekMs = if (removedCurrent) null else p.pendingSeekMs,
                    isBuffering = if (removedCurrent) false else p.isBuffering,
                    error = if (removedCurrent) null else p.error,
                    alert = if (removedCurrent) null else p.alert,
                    climax = if (removedCurrent) null else p.climax,
                    climaxSongHash = if (removedCurrent) null else p.climaxSongHash,
                ),
            )
        }
        if (removedCurrent) {
            newSong?.let { song ->
                ensureLyrics(song)
                if (_state.value.playback.playerOpen) ensureClimax(song)
            }
        }
        prefetchedArtworkQueueKey = null
        prefetchPlayerArtwork(newQueue, newCurrent)
        persistCurrentCheckpoint()
    }

    /** Drops every other queue row and keeps only the current song playing. */
    fun keepOnlyCurrentInQueue() {
        val playback = _state.value.playback
        val queue = playback.queue
        val index = playback.currentIndex
        if (index !in queue.indices || queue.size <= 1) return
        val player = controller ?: return
        for (i in queue.indices.reversed()) {
            if (i != index) player.removeMediaItem(i)
        }
        val song = queue[index]
        _state.update { it.copy(playback = it.playback.copy(queue = listOf(song), currentIndex = 0)) }
        prefetchedArtworkQueueKey = null
        prefetchPlayerArtwork(listOf(song), 0)
        persistCurrentCheckpoint()
    }

    /** Stops playback, empties the queue and removes the saved restore checkpoint. */
    fun clearQueue() {
        val player = controller
        val sleepMode = _state.value.sleepTimer.mode
        if (sleepTimerArmsPauseAtEnd(sleepMode)) applyPauseAtEndOfItem(false)
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        playbackIntentGeneration += 1
        pendingPlay = null
        pendingRecentSongId = null
        awaitingRestore = null
        cancelPendingQualitySwitch()
        climaxJob?.cancel()
        climaxJob = null
        climaxTargetHash = null
        player?.clearMediaItems()
        player?.stop()
        PlaybackSession.clearError()
        checkpointStore.clear()
        lastCheckpoint = null
        lastCheckpointAtMs = 0L
        prefetchedArtworkQueueKey = null
        _state.update {
            it.copy(
                playback = PlaybackUi(
                    shuffle = it.playback.shuffle,
                    repeatMode = it.playback.repeatMode,
                    volume = it.playback.volume,
                ),
                sleepTimer = SleepTimerUi(),
                queueAnchor = null,
                sleepTimerAnchor = null,
                qualityAnchor = null,
                lyricSheetOpen = false,
                lyricsSongId = null,
                lyrics = null,
            )
        }
        PlaybackSession.refreshNotification()
    }

    fun dismissPlaybackAlert() = _state.update { it.copy(playback = it.playback.copy(alert = null)) }

    fun toggleLyrics() {
        val opening = !_state.value.playback.lyricsOpen
        _state.update { it.copy(playback = it.playback.copy(lyricsOpen = opening)) }
        if (opening) _state.value.playback.currentSong?.let(::ensureLyrics)
    }

    fun closeLyrics() = _state.update { it.copy(playback = it.playback.copy(lyricsOpen = false)) }

    private fun ensureLyrics(song: Song, force: Boolean = false) {
        if (!force) {
            lyricsCache[song.id]?.let { cached ->
                if (_state.value.lyricsSongId == song.id && _state.value.lyrics == cached) return
                if (!cached.loading) {
                    _state.update { it.copy(lyricsSongId = song.id, lyrics = cached) }
                    return
                }
            }
        }
        lyricsJob?.cancel()
        lyricsCache.remove(song.id)
        val loading = LyricsUi(loading = true)
        _state.update { it.copy(lyricsSongId = song.id, lyrics = loading) }
        lyricsJob = viewModelScope.launch {
            val result = try {
                val response = api.lyrics(song)
                LyricsUi(loading = false, available = response.available, lines = response.lines, reason = response.reason)
            } catch (error: ApiException) {
                LyricsUi(loading = false, error = error.message)
            }
            lyricsCache[song.id] = result
            if (_state.value.playback.currentSong?.id == song.id) {
                _state.update { it.copy(lyricsSongId = song.id, lyrics = result) }
            }
        }
    }

    fun retryLyrics() {
        val song = _state.value.playback.currentSong ?: return
        ensureLyrics(song, force = true)
    }

    // ------------------------------------------------------------------
    // Song comments: real ranked/filtered official reads (read-only)
    // ------------------------------------------------------------------

    // Ranked comment reads need the song's audio hash; the official
    // `mixsongid` can be resolved from that hash when the stored row omitted
    // audioId (e.g. some cloud-playlist rows).
    private fun commentsAvailable(song: Song): Boolean = song.hash.isNotBlank()

    private fun commentQueryKey(sort: CommentSort, filter: CommentFilter): CommentQuery =
        CommentQuery(sort = sort, filter = filter)

    private suspend fun fetchCommentPage(song: Song, query: CommentQuery, page: Int): SongCommentsPage =
        when (val filter = query.filter) {
            CommentFilter.All -> api.songRankedComments(song, query.sort, page, COMMENTS_PAGE_SIZE)
            is CommentFilter.Classify -> api.songClassifiedComments(song, filter.id, query.sort, page, COMMENTS_PAGE_SIZE)
            is CommentFilter.HotWord -> api.songHotWordComments(song, filter.word, page, COMMENTS_PAGE_SIZE)
        }

    private fun launchCommentMeta(song: Song) {
        if (!commentsAvailable(song)) return
        val meta = _state.value.commentMeta
        if (meta.songId == song.id && (meta.loading || meta.loaded)) return
        commentMetaGeneration += 1
        val generation = commentMetaGeneration
        commentMetaJob?.cancel()
        _state.update { it.copy(commentMeta = CommentMetaUi(songId = song.id, loading = true)) }
        commentMetaJob = viewModelScope.launch {
            try {
                val page = api.songCommentMeta(song)
                if (generation != commentMetaGeneration || _state.value.playback.currentSong?.id != song.id) return@launch
                _state.update {
                    it.copy(
                        commentMeta = CommentMetaUi(
                            songId = song.id,
                            loaded = true,
                            classifies = page.classifies,
                            hotWords = page.hotWords,
                        ),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (generation != commentMetaGeneration) return@launch
                // Optional filter metadata failed: hide chips, never fabricate them.
                _state.update { it.copy(commentMeta = CommentMetaUi(songId = song.id)) }
            }
        }
    }

    fun loadComments(song: Song? = _state.value.playback.currentSong, force: Boolean = false) {
        if (song == null) return
        val existing = _state.value.comments
        val sameSong = existing.songId == song.id
        if (!force && sameSong && (existing.loading || existing.loaded || !existing.available)) {
            if (existing.available) launchCommentMeta(song)
            return
        }
        val sort = if (sameSong) existing.sort else CommentSort.HOT
        val filter = if (sameSong && existing.available) existing.filter else CommentFilter.All
        if (!sameSong) {
            commentsByQuery.clear()
            commentMetaGeneration += 1
            commentMetaJob?.cancel()
            _state.update { it.copy(commentMeta = CommentMetaUi()) }
        }
        if (!commentsAvailable(song)) {
            commentsGeneration += 1
            commentsJob?.cancel()
            repliesGeneration += 1
            repliesJob?.cancel()
            commentMetaGeneration += 1
            commentMetaJob?.cancel()
            commentsByQuery.clear()
            _state.update {
                it.copy(
                    comments = CommentsUi(
                        songId = song.id,
                        sort = sort,
                        loaded = true,
                        available = false,
                        unavailableReason = "这首歌缺少可用的评论资源标识。",
                    ),
                    commentReplies = CommentRepliesUi(),
                    commentMeta = CommentMetaUi(),
                )
            }
            return
        }
        launchCommentMeta(song)
        if (force) {
            retryActiveComments()
            return
        }
        commentsGeneration += 1
        val generation = commentsGeneration
        commentsJob?.cancel()
        repliesGeneration += 1
        repliesJob?.cancel()
        val seededTotal = existing.totalCount.takeIf { sameSong && existing.error == null }
        val seededResource = existing.resourceId.takeIf { sameSong }
        val seededResult = existing.resultCount.takeIf { sameSong && filter != CommentFilter.All }
        _state.update {
            it.copy(
                comments = CommentsUi(
                    songId = song.id,
                    sort = sort,
                    filter = filter,
                    loading = true,
                    totalCount = seededTotal,
                    resultCount = seededResult,
                    resourceId = seededResource,
                ),
                commentReplies = CommentRepliesUi(),
            )
        }
        launchCommentQuery(song, sort, filter, generation, seededTotal, seededResource)
    }

    fun selectCommentSort(sort: CommentSort) {
        val state = _state.value
        val song = state.playback.currentSong ?: return
        val existing = state.comments
        if (existing.songId != song.id) return
        // The hot-word endpoint has no hot/newest ordering parameter.
        if (existing.filter is CommentFilter.HotWord) return
        if (existing.sort == sort && (existing.loading || existing.loaded || !existing.available)) return
        if (existing.sort == sort) {
            retryActiveComments()
            return
        }
        switchCommentQuery(song, sort, existing.filter, existing)
    }

    fun selectCommentFilter(filter: CommentFilter) {
        val state = _state.value
        val song = state.playback.currentSong ?: return
        val existing = state.comments
        if (existing.songId != song.id) return
        if (existing.filter == filter && (existing.loading || existing.loaded || !existing.available)) return
        if (existing.filter == filter) {
            retryActiveComments()
            return
        }
        if (!commentsAvailable(song)) return
        switchCommentQuery(song, existing.sort, filter, existing)
    }

    private fun switchCommentQuery(song: Song, sort: CommentSort, filter: CommentFilter, existing: CommentsUi) {
        if (!commentsAvailable(song)) return
        commentsGeneration += 1
        commentsJob?.cancel()
        repliesGeneration += 1
        repliesJob?.cancel()
        val query = commentQueryKey(sort, filter)
        val cached = commentsByQuery[query]?.takeIf {
            it.songId == song.id && it.error == null && (it.loaded || !it.available)
        }
        if (cached != null) {
            _state.update { it.copy(comments = cached, commentReplies = CommentRepliesUi()) }
            return
        }
        val seededTotal = existing.totalCount
            ?: commentsByQuery.values.firstNotNullOfOrNull { if (it.songId == song.id) it.totalCount else null }
        val seededResource = existing.resourceId
            ?: commentsByQuery.values.firstNotNullOfOrNull { if (it.songId == song.id) it.resourceId else null }
        val generation = commentsGeneration
        _state.update {
            it.copy(
                comments = CommentsUi(
                    songId = song.id,
                    sort = sort,
                    filter = filter,
                    loading = true,
                    totalCount = seededTotal,
                    resourceId = seededResource,
                ),
                commentReplies = CommentRepliesUi(),
            )
        }
        launchCommentQuery(song, sort, filter, generation, seededTotal, seededResource)
    }

    private fun retryActiveComments() {
        val state = _state.value
        val song = state.playback.currentSong ?: return
        val existing = state.comments
        if (existing.songId != song.id || !commentsAvailable(song)) return
        commentsGeneration += 1
        val generation = commentsGeneration
        commentsJob?.cancel()
        repliesGeneration += 1
        repliesJob?.cancel()
        val seededTotal = existing.totalCount
        val seededResource = existing.resourceId
        val seededResult = existing.resultCount.takeIf { existing.filter != CommentFilter.All }
        _state.update {
            it.copy(
                comments = CommentsUi(
                    songId = song.id,
                    sort = existing.sort,
                    filter = existing.filter,
                    loading = true,
                    totalCount = seededTotal,
                    resultCount = seededResult,
                    resourceId = seededResource,
                ),
                commentReplies = CommentRepliesUi(),
            )
        }
        launchCommentQuery(song, existing.sort, existing.filter, generation, seededTotal, seededResource)
    }

    private fun launchCommentQuery(
        song: Song,
        sort: CommentSort,
        filter: CommentFilter,
        generation: Int,
        seededTotal: Int?,
        seededResource: String?,
    ) {
        commentsJob = viewModelScope.launch {
            try {
                val page = fetchCommentPage(song, commentQueryKey(sort, filter), 1)
                if (generation != commentsGeneration || _state.value.playback.currentSong?.id != song.id) return@launch
                val isAll = filter == CommentFilter.All
                val activeTotal = page.totalCount
                val overallTotal = if (isAll) activeTotal ?: seededTotal else seededTotal
                val end = page.comments.isEmpty() || page.comments.size < COMMENTS_PAGE_SIZE ||
                    (activeTotal != null && page.comments.size >= activeTotal)
                val ui = CommentsUi(
                    songId = song.id,
                    sort = sort,
                    filter = filter,
                    loaded = true,
                    available = true,
                    comments = page.comments,
                    totalCount = overallTotal,
                    resultCount = if (isAll) null else activeTotal,
                    nextPage = 2,
                    endReached = end,
                    resourceId = page.resourceId ?: seededResource,
                )
                commentsByQuery[commentQueryKey(sort, filter)] = ui
                _state.update { current ->
                    val counts = if (isAll && activeTotal != null) {
                        current.commentCounts + (song.id to activeTotal)
                    } else {
                        current.commentCounts
                    }
                    current.copy(comments = ui, commentCounts = counts)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation != commentsGeneration) return@launch
                _state.update {
                    it.copy(
                        comments = CommentsUi(
                            songId = song.id,
                            sort = sort,
                            filter = filter,
                            loaded = false,
                            available = true,
                            totalCount = seededTotal,
                            resourceId = seededResource,
                            error = (error as? ApiException)?.message ?: "评论加载失败，请稍后重试。",
                        ),
                    )
                }
            }
        }
    }

    fun retryComments() {
        loadComments(force = true)
    }

    fun loadMoreComments() {
        val song = _state.value.playback.currentSong ?: return
        val snapshot = _state.value.comments
        if (snapshot.songId != song.id || snapshot.loading || snapshot.loadingMore ||
            snapshot.endReached || !snapshot.loaded || !snapshot.available || snapshot.error != null
        ) return
        val generation = commentsGeneration
        val sort = snapshot.sort
        val filter = snapshot.filter
        commentsJob?.cancel()
        _state.update {
            it.copy(comments = it.comments.copy(loadingMore = true, appendError = null))
        }
        commentsJob = viewModelScope.launch {
            try {
                val page = fetchCommentPage(song, commentQueryKey(sort, filter), snapshot.nextPage)
                val active = _state.value.comments
                if (generation != commentsGeneration || active.songId != song.id ||
                    active.sort != sort || active.filter != filter
                ) return@launch
                val merged = (snapshot.comments + page.comments).distinctBy(SongCommentUi::id)
                val isAll = filter == CommentFilter.All
                val activeTotal = page.totalCount
                val overallTotal = if (isAll) activeTotal ?: snapshot.totalCount else snapshot.totalCount
                val resultTotal = if (isAll) null else activeTotal ?: snapshot.resultCount
                val end = page.comments.isEmpty() || page.comments.size < COMMENTS_PAGE_SIZE ||
                    (activeTotal != null && merged.size >= activeTotal)
                val next = snapshot.copy(
                    comments = merged,
                    totalCount = overallTotal,
                    resultCount = resultTotal,
                    nextPage = snapshot.nextPage + 1,
                    endReached = end,
                    loadingMore = false,
                    appendError = null,
                    resourceId = page.resourceId ?: snapshot.resourceId,
                )
                commentsByQuery[commentQueryKey(sort, filter)] = next
                _state.update { current ->
                    val counts = if (isAll && activeTotal != null) {
                        current.commentCounts + (song.id to activeTotal)
                    } else {
                        current.commentCounts
                    }
                    current.copy(comments = next, commentCounts = counts)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val active = _state.value.comments
                if (generation != commentsGeneration || active.songId != song.id ||
                    active.sort != sort || active.filter != filter
                ) return@launch
                // Keep every loaded row and its scroll context; only the footer reports the failure.
                _state.update {
                    it.copy(
                        comments = it.comments.copy(
                            loadingMore = false,
                            appendError = (error as? ApiException)?.message ?: "更多评论暂时没有加载出来。",
                        ),
                    )
                }
            }
        }
    }

    /** Lightweight real total for the player comment key; failure keeps the badge hidden. */
    fun ensureCommentCount(song: Song?) {
        if (song == null || !commentsAvailable(song)) return
        val state = _state.value
        if (state.commentCounts.containsKey(song.id)) return
        val active = state.comments
        val activeTotal = active.totalCount
        if (active.songId == song.id && active.loaded && active.error == null && active.available &&
            activeTotal != null
        ) {
            _state.update { it.copy(commentCounts = it.commentCounts + (song.id to activeTotal)) }
            return
        }
        if (!commentCountInFlight.add(song.id)) return
        viewModelScope.launch {
            try {
                val page = api.songComments(song, 1, 1)
                val total = page.totalCount
                if (total != null) {
                    _state.update { it.copy(commentCounts = it.commentCounts + (song.id to total)) }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Silent: an unreachable count must never block playback or invent a number.
            } finally {
                commentCountInFlight.remove(song.id)
            }
        }
    }

    fun openCommentReplies(parent: SongCommentUi) {
        val song = _state.value.playback.currentSong ?: return
        val resourceId = _state.value.comments.resourceId
        repliesGeneration += 1
        val generation = repliesGeneration
        repliesJob?.cancel()
        if (resourceId.isNullOrBlank()) {
            _state.update {
                it.copy(
                    commentReplies = CommentRepliesUi(
                        songId = song.id,
                        parentId = parent.id,
                        error = "这条评论暂时没有可读取的回复资源。",
                    ),
                )
            }
            return
        }
        _state.update {
            it.copy(commentReplies = CommentRepliesUi(songId = song.id, parentId = parent.id, loading = true))
        }
        repliesJob = viewModelScope.launch {
            try {
                val page = api.songCommentReplies(song, resourceId, parent.id, 1, COMMENTS_PAGE_SIZE)
                if (generation != repliesGeneration) return@launch
                val total = page.totalCount
                // Floor replies may expose only a subset count; stop on a short/
                // empty page, never assume the subset total means all replies done.
                val end = page.comments.isEmpty() || page.comments.size < COMMENTS_PAGE_SIZE
                _state.update {
                    it.copy(
                        commentReplies = CommentRepliesUi(
                            songId = song.id,
                            parentId = parent.id,
                            loaded = true,
                            replies = page.comments,
                            totalCount = total,
                            nextPage = 2,
                            endReached = end,
                        ),
                    )
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation != repliesGeneration) return@launch
                _state.update {
                    it.copy(
                        commentReplies = CommentRepliesUi(
                            songId = song.id,
                            parentId = parent.id,
                            error = (error as? ApiException)?.message ?: "回复加载失败，请稍后重试。",
                        ),
                    )
                }
            }
        }
    }

    fun closeCommentReplies() {
        repliesGeneration += 1
        repliesJob?.cancel()
        _state.update { it.copy(commentReplies = CommentRepliesUi()) }
    }

    fun retryCommentReplies() {
        val state = _state.value
        val parent = state.comments.comments.firstOrNull { it.id == state.commentReplies.parentId } ?: return
        openCommentReplies(parent)
    }

    fun loadMoreCommentReplies() {
        val song = _state.value.playback.currentSong ?: return
        val snapshot = _state.value.commentReplies
        val resourceId = _state.value.comments.resourceId
        if (snapshot.songId != song.id || resourceId.isNullOrBlank() || snapshot.loading ||
            snapshot.loadingMore || snapshot.endReached || !snapshot.loaded || snapshot.error != null
        ) return
        val generation = repliesGeneration
        repliesJob?.cancel()
        _state.update { it.copy(commentReplies = it.commentReplies.copy(loadingMore = true, appendError = null)) }
        repliesJob = viewModelScope.launch {
            try {
                val page = api.songCommentReplies(song, resourceId, snapshot.parentId, snapshot.nextPage, COMMENTS_PAGE_SIZE)
                if (generation != repliesGeneration || _state.value.commentReplies.parentId != snapshot.parentId) return@launch
                val merged = (snapshot.replies + page.comments).distinctBy(SongCommentUi::id)
                val total = page.totalCount ?: snapshot.totalCount
                val end = page.comments.isEmpty() || page.comments.size < COMMENTS_PAGE_SIZE
                _state.update {
                    it.copy(
                        commentReplies = snapshot.copy(
                            replies = merged,
                            totalCount = total,
                            nextPage = snapshot.nextPage + 1,
                            endReached = end,
                            loadingMore = false,
                            appendError = null,
                        ),
                    )
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation != repliesGeneration || _state.value.commentReplies.parentId != snapshot.parentId) return@launch
                _state.update {
                    it.copy(
                        commentReplies = it.commentReplies.copy(
                            loadingMore = false,
                            appendError = (error as? ApiException)?.message ?: "更多回复暂时没有加载出来。",
                        ),
                    )
                }
            }
        }
    }

    private fun recordRecent(song: Song) {
        val previousCount = _state.value.library.recents.firstOrNull { it.song.id == song.id }?.playCount ?: 0
        val entry = RecentPlay(song, System.currentTimeMillis(), previousCount + 1)
        val next = _state.value.library.copy(
            recents = (listOf(entry) + _state.value.library.recents.filterNot { it.song.id == song.id }).take(80),
        )
        store.saveLibrary(next)
        _state.update { it.copy(library = next) }
    }

    override fun onCleared() {
        persistCurrentCheckpoint()
        if (PlaybackSession.isCurrentFavorite === notificationFavoriteState) {
            PlaybackSession.isCurrentFavorite = null
        }
        if (PlaybackSession.toggleCurrentFavorite === notificationFavoriteToggle) {
            PlaybackSession.toggleCurrentFavorite = null
        }
        PlaybackSession.refreshNotification()
        tickerJob?.cancel()
        controller?.removeListener(playerListener)
        controller?.release()
        controller = null
        controllerFuture = null
        super.onCleared()
    }

    // ------------------------------------------------------------------
    // Daily recommendations, account and QR login
    // ------------------------------------------------------------------

    fun refreshDaily(
        forceVip: Boolean = _state.value.account != null,
        userInitiated: Boolean = false,
        replaceInFlight: Boolean = false,
    ) {
        if (!replaceInFlight && dailyJob?.isActive == true) return
        if (replaceInFlight) dailyJob?.cancel()
        val hadData = _state.value.daily != null
        _state.update {
            it.copy(
                dailyLoading = !hadData,
                dailyRefreshing = hadData,
                dailyError = if (hadData) null else it.dailyError,
            )
        }
        dailyJob = viewModelScope.launch { loadDaily(forceVip, userInitiated = userInitiated) }
        // The official card is an independent upstream module; start it with
        // the daily request instead of waiting for the daily batch to return.
        loadPopularPicks()
    }

    /**
     * Automatic refresh entry points: called when the app returns to the
     * foreground and once a minute while it stays in the foreground. Keeps
     * existing content on screen during the silent refresh.
     */
    fun onAppForeground() {
        resumePendingUpdateInstall()
        val now = System.currentTimeMillis()
        if (updateCheckJob?.isActive != true &&
            shouldAutoCheckUpdate(updatePreferences.lastSuccessfulCheckAtMs, now)
        ) {
            checkForUpdates(manual = false)
        }
        val current = _state.value
        val dailyInFlight = dailyJob?.isActive == true
        if (!dailyInFlight) {
            val needsDaily = if (current.daily == null) {
                !current.dailyLoading
            } else {
                RefreshPolicy.isDailyStale(lastDailyFetchedAtMs, lastDailyLocalDate, now)
            }
            if (needsDaily) refreshDaily()
        }
        val browseInFlight = browseJob?.isActive == true
        if (!browseInFlight) {
            val browse = current.browse
            when {
                browse == null && !current.browseLoading -> loadBrowse(silent = true)
                browse != null && (browse.partialFailures.isNotEmpty() ||
                    RefreshPolicy.isSectionStale(lastBrowseFetchedAtMs, now)) -> loadBrowse(silent = true)
            }
        }
    }

    fun refreshIfStale() {
        val now = System.currentTimeMillis()
        if (dailyJob?.isActive != true &&
            _state.value.daily != null &&
            RefreshPolicy.isDailyStale(lastDailyFetchedAtMs, lastDailyLocalDate, now)
        ) {
            refreshDaily()
        }
        if (browseJob?.isActive != true &&
            _state.value.browse != null &&
            RefreshPolicy.isSectionStale(lastBrowseFetchedAtMs, now)
        ) {
            loadBrowse(silent = true)
        }
    }

    private suspend fun loadDaily(
        forceVip: Boolean,
        allowSessionRetry: Boolean = true,
        userInitiated: Boolean = false,
    ) {
        try {
            val payload = api.getDaily(refresh = forceVip)
            val succeededAt = System.currentTimeMillis()
            lastDailyFetchedAtMs = succeededAt
            lastDailyLocalDate = RefreshPolicy.localDate(succeededAt)
            val authenticated = payload.account?.authenticated == true
            if (!authenticated) clearCloudBackedLibrary()
            _state.update {
                it.copy(
                    daily = payload,
                    account = payload.account ?: it.account,
                    dailyLoading = false,
                    dailyRefreshing = false,
                    dailyError = null,
                    personal = if (authenticated) {
                        it.personal.copy(sessionExpired = false)
                    } else {
                        it.personal
                    },
                )
            }
            if (authenticated) {
                syncAccountLibrary()
                if (_state.value.personal.official == null) refreshOfficialListening()
            }
        } catch (error: ApiException) {
            if (isSessionExpired(error) && allowSessionRetry) {
                clearCloudBackedLibrary()
                expireAccountSession()
                return
            }
            val hasStaleData = _state.value.daily != null
            _state.update {
                it.copy(
                    dailyLoading = false,
                    dailyRefreshing = false,
                    dailyError = if (hasStaleData) null else error.message,
                )
            }
            if (hasStaleData && userInitiated) showEvent("刷新失败：${error.message}")
        }
    }

    /** True when upstream rejected the stored KuGou session even after the backend token-refresh attempt. */
    private fun isSessionExpired(error: Throwable?): Boolean =
        error is ApiException &&
            (error.code == "SESSION_EXPIRED" || error.code == "UNAUTHENTICATED" || error.httpStatus == 401)

    /**
     * The stored session can no longer be refreshed. Like other clients, drop the
     * cached profile and session instead of presenting a stale "connected" identity:
     * keep the current page open, mark the account expired, and let the UI ask for a
     * fresh QR login. The vault is erased by [reloadDailyAsGuest] before any next request.
     */
    private fun expireAccountSession() {
        if (_state.value.account == null) return
        cachedLikedListId = null
        localFavoriteWrites.clear()
        personalJob?.cancel()
        librarySyncJob?.cancel()
        clearPopularPicks()
        clearCloudBackedLibrary()
        lastDailyFetchedAtMs = 0L
        lastDailyLocalDate = ""
        _state.update {
            it.copy(
                account = null,
                qr = null,
                daily = null,
                dailyLoading = true,
                dailyRefreshing = false,
                dailyError = null,
                personal = it.personal.copy(
                    official = null,
                    officialLoading = false,
                    syncLoading = false,
                    syncError = null,
                    collected = emptyList(),
                    collectedAlbums = emptyList(),
                    officialRankingOpen = false,
                    sessionExpired = true,
                ),
                librarySubPage = it.librarySubPage.takeIf { page -> page == LibrarySubPage.PLAYLISTS },
                followedArtistIds = emptySet(),
                followedArtistsLoaded = false,
                followPendingArtistIds = emptySet(),
            )
        }
        showEvent("登录已过期，请重新扫码登录")
        reloadDailyAsGuest()
    }

    /**
     * Drops favourites and cloud-mirrored playlists cached from the signed-in
     * KuGou account once no session is active. Device-local history, searches
     * and local-only playlists remain; resetting the sync marker lets the next
     * real login treat the remaining guest library as a first sync.
     */
    private fun clearCloudBackedLibrary() {
        val cloudBacked = store.cloudLibrarySyncedAt() > 0L
        val current = _state.value.library
        val next = current.forGuestSession(cloudBacked)
        if (cloudBacked) store.clearCloudLibrarySynced()
        if (next == current) return
        store.saveLibrary(next)
        _state.update { it.copy(library = next) }
    }

    /** Erases the rejected vault session, then reloads the feed as a guest. */
    private fun reloadDailyAsGuest() {
        dailyJob?.cancel()
        dailyJob = viewModelScope.launch {
            runCatching { api.logout() }
            store.clearSession()
            loadDaily(forceVip = false, allowSessionRetry = false)
        }
    }

    /**
     * Loads the real songs of KuGou's official card_id=3 「热门好歌精选」. This is a distinct upstream
     * module, never a relabelled Guess-You-Like/private-FM response. A newer refresh or account
     * switch invalidates an older response; an existing real batch stays visible while refreshing.
     */
    private fun loadPopularPicks() {
        val generation = ++popularPicksGeneration
        popularPicksJob?.cancel()
        _state.update { it.copy(popularPicks = it.popularPicks.copy(loading = true, error = null)) }
        popularPicksJob = viewModelScope.launch {
            try {
                val songs = api.popularPicks()
                if (generation != popularPicksGeneration) return@launch
                _state.update {
                    it.copy(
                        popularPicks = PopularPicksUi(
                            songs = songs,
                            loading = false,
                            error = if (songs.isEmpty()) "暂时没有可用的推荐歌曲" else null,
                        ),
                    )
                }
            } catch (error: ApiException) {
                if (generation != popularPicksGeneration) return@launch
                val reason = error.code.takeIf { Regex("^[A-Z0-9_]+$").matches(it) } ?: "POPULAR_PICKS_UNAVAILABLE"
                Log.w("ClearTunePopularPicks", "popular picks unavailable: $reason")
                _state.update {
                    it.copy(popularPicks = it.popularPicks.copy(loading = false, error = error.message))
                }
            }
        }
    }

    private fun clearPopularPicks() {
        popularPicksGeneration += 1
        popularPicksJob?.cancel()
        popularPicksJob = null
        _state.update { it.copy(popularPicks = PopularPicksUi()) }
    }

    /** Avatars, account strips and the archive card all lead to the single "我的" page. */
    fun openAccount() = openPersonalCenter()

    fun openQrLogin() {
        qrJob?.cancel()
        _state.update { it.copy(qr = AppleQrState()) }
        qrJob = viewModelScope.launch {
            try {
                val started = api.startQr()
                _state.update {
                    it.copy(
                        qr = AppleQrState(
                            loading = false,
                            qrSessionId = started.qrSessionId,
                            imageDataUri = started.imageDataUri,
                            status = "waiting",
                            message = "等待扫码，请使用官方酷狗音乐 App。",
                        ),
                    )
                }
                pollQr(started.qrSessionId)
            } catch (error: ApiException) {
                _state.update {
                    it.copy(qr = AppleQrState(loading = false, status = "error", message = "二维码生成失败", error = error.message))
                }
            }
        }
    }

    private suspend fun pollQr(qrSessionId: String) {
        var networkFailures = 0
        while (viewModelScope.isActive) {
            delay(1600)
            val current = _state.value.qr ?: return
            if (current.qrSessionId != qrSessionId || current.status == "confirmed" || current.error != null) return
            try {
                val result = api.pollQr(qrSessionId)
                networkFailures = 0
                when (result.status) {
                    "confirmed" -> {
                        val token = result.sessionToken
                        if (token.isNullOrBlank()) {
                            _state.update {
                                val latest = it.qr ?: return@update it
                                it.copy(qr = latest.copy(status = "error", message = "登录响应缺少会话凭证", error = "请重新生成二维码后再试。"))
                            }
                            return
                        }
                        store.saveSession(token)
                        cachedLikedListId = null
                        localFavoriteWrites.clear()
                        val nextAccount = result.account ?: _state.value.account
                        _state.update {
                            val latest = it.qr ?: return@update it
                            it.copy(
                                account = nextAccount,
                                personal = it.personal.copy(sessionExpired = false),
                                qr = latest.copy(status = "confirmed", message = "登录成功，正在同步今日推荐…", error = null),
                            )
                        }
                        refreshDaily(forceVip = true, replaceInFlight = true)
                        delay(900)
                        _state.update { it.copy(qr = it.qr?.takeUnless { qr -> qr.status == "confirmed" }) }
                        return
                    }
                    "expired" -> {
                        _state.update {
                            val latest = it.qr ?: return@update it
                            it.copy(qr = latest.copy(status = "expired", message = "二维码已过期，请重新生成。"))
                        }
                        return
                    }
                    else -> {
                        _state.update {
                            val latest = it.qr ?: return@update it
                            it.copy(
                                qr = latest.copy(
                                    status = result.status,
                                    message = result.message.ifBlank {
                                        if (result.status == "scanned") "已扫码，请在手机上确认。" else "等待扫码…"
                                    },
                                ),
                            )
                        }
                    }
                }
            } catch (error: ApiException) {
                networkFailures += 1
                if (networkFailures >= 3) {
                    _state.update {
                        val latest = it.qr ?: return@update it
                        it.copy(qr = latest.copy(status = "error", message = "二维码状态查询失败", error = error.message))
                    }
                    return
                }
            }
        }
    }

    fun closeQrLogin() {
        qrJob?.cancel()
        _state.update { it.copy(qr = null) }
    }

    fun logout() {
        cachedLikedListId = null
        localFavoriteWrites.clear()
        dailyJob?.cancel()
        personalJob?.cancel()
        librarySyncJob?.cancel()
        viewModelScope.launch {
            api.logout()
            store.clearSession()
            clearPopularPicks()
            clearCloudBackedLibrary()
            lastDailyFetchedAtMs = 0L
            lastDailyLocalDate = ""
            _state.update {
                it.copy(
                    account = null,
                    qr = null,
                    daily = null,
                    dailyLoading = true,
                    dailyError = null,
                    personal = it.personal.copy(open = false, official = null, collected = emptyList(), collectedAlbums = emptyList(), officialRankingOpen = false, sessionExpired = false),
                    librarySubPage = null,
                    tab = AppleTab.LISTEN_NOW,
                    followedArtistIds = emptySet(),
                    followedArtistsLoaded = false,
                    followPendingArtistIds = emptySet(),
                )
            }
            showEvent("已退出账号，切回游客模式")
            dailyJob?.cancel()
            loadPopularPicks()
            dailyJob = viewModelScope.launch { loadDaily(forceVip = false, allowSessionRetry = false) }
        }
    }

    // ------------------------------------------------------------------
    // Browse and realtime search
    // ------------------------------------------------------------------

    fun selectTab(tab: AppleTab) {
        _state.update { it.copy(tab = tab) }
        if (tab == AppleTab.BROWSE || tab == AppleTab.SEARCH) loadBrowse(silent = _state.value.browse != null)
    }

    /** [silent] only mutes first-load failure toasts; [userInitiated] bypasses the stale window and toasts refresh failures. */
    fun loadBrowse(silent: Boolean = false, userInitiated: Boolean = false) {
        if (browseJob?.isActive == true) return
        val currentBrowse = _state.value.browse
        val hasData = currentBrowse != null
        // A partially failed browse fetch must be retried on the next foreground
        // or section visit even inside the normal stale window.
        val hasPartialFailure = currentBrowse?.partialFailures?.isNotEmpty() == true
        if (hasData && !userInitiated && !hasPartialFailure &&
            !RefreshPolicy.isSectionStale(lastBrowseFetchedAtMs, System.currentTimeMillis())
        ) {
            return
        }
        _state.update {
            it.copy(
                browseLoading = !hasData,
                browseRefreshing = hasData,
                browseError = if (hasData) it.browseError else null,
            )
        }
        browseJob = viewModelScope.launch {
            try {
                val data = api.browse()
                lastBrowseFetchedAtMs = System.currentTimeMillis()
                _state.update { current ->
                    val merged = BrowseFeedRules.merge(current.browse, data)
                    current.copy(
                        browse = merged,
                        browseLoading = false,
                        browseRefreshing = false,
                        // Hot-search trends may still have loaded for Search; the
                        // rank page itself has content only when charts arrived.
                        browseError = if (merged.charts.isEmpty()) "酷狗排行榜暂时没有返回内容，请稍后重试。" else null,
                    )
                }
            } catch (error: ApiException) {
                val hasStaleData = _state.value.browse != null

                _state.update {
                    it.copy(
                        browseLoading = false,
                        browseRefreshing = false,
                        browseError = if (hasStaleData) null else error.message,
                    )
                }
                if (hasStaleData && userInitiated) showEvent("刷新失败：${error.message}")
                else if (!silent && !hasStaleData) showEvent("加载失败：${error.message}")
            }
        }
    }

    /** Explicit refresh from the list gesture: keep the current boards mounted until the new batch lands. */
    fun refreshBrowse() {
        loadBrowse(silent = false, userInitiated = _state.value.browse != null)
    }

    fun updateSearchQuery(raw: String) {
        val query = raw.take(80)
        searchJob?.cancel()
        searchMoreJob?.cancel()
        searchSuggestJob?.cancel()
        searchSequence += 1
        if (query.isBlank()) {
            _state.update {
                it.copy(
                    searchQuery = "",
                    searchResult = null,
                    searching = false,
                    searchError = null,
                    searchLoadingMore = false,
                    searchLoadMoreError = null,
                    searchNextPage = 2,
                    searchPreparingAll = false,
                    searchSuggestions = emptyList(),
                )
            }
            return
        }
        // Stay on the discovery view while the debounce is pending; only mark
        // `searching` once the request actually fires, so typing never blanks
        // the page with a full-screen spinner.
        _state.update {
            it.copy(
                searchQuery = query,
                searching = false,
                searchResult = null,
                searchError = null,
                searchLoadingMore = false,
                searchLoadMoreError = null,
                searchNextPage = 2,
                searchPreparingAll = false,
                searchSuggestions = emptyList(),
            )
        }
        val sequence = searchSequence
        searchJob = viewModelScope.launch {
            delay(450)
            if (sequence != searchSequence || _state.value.searchQuery != query) return@launch
            _state.update { if (it.searchQuery == query) it.copy(searching = true) else it }
            performSearch(query, sequence, remember = false)
        }
        // Real upstream suggestions arrive before the blind auto-submit fires.
        // When upstream offers hints we keep them on screen and let the user
        // choose one (or tap the explicit Search row / keyboard search) instead
        // of auto-running a search that would hide them after 450ms.
        searchSuggestJob = viewModelScope.launch {
            delay(160)
            if (sequence != searchSequence || _state.value.searchQuery != query) return@launch
            val hints = runCatching { api.searchSuggest(query) }.getOrDefault(emptyList())
            if (sequence != searchSequence || _state.value.searchQuery != query) return@launch
            _state.update { if (it.searchQuery == query) it.copy(searchSuggestions = hints) else it }
            if (hints.isNotEmpty() && !_state.value.searching) searchJob?.cancel()
        }
    }

    fun submitSearch(explicit: String? = null) {
        val query = (explicit ?: _state.value.searchQuery).trim()
        if (query.isBlank()) return
        searchJob?.cancel()
        searchMoreJob?.cancel()
        searchSuggestJob?.cancel()
        searchSequence += 1
        val sequence = searchSequence
        _state.update {
            it.copy(
                searchQuery = query,
                searching = true,
                searchResult = null,
                searchError = null,
                searchLoadingMore = false,
                searchLoadMoreError = null,
                searchNextPage = 2,
                searchPreparingAll = false,
                searchSuggestions = emptyList(),
            )
        }
        searchJob = viewModelScope.launch { performSearch(query, sequence, remember = true) }
    }

    private suspend fun performSearch(query: String, sequence: Int, remember: Boolean) {
        try {
            val result = api.searchExplore(query)
            if (sequence != searchSequence || _state.value.searchQuery != query) return
            if (remember) rememberSearch(query)
            _state.update {
                it.copy(
                    searchResult = result,
                    searching = false,
                    searchError = null,
                    searchLoadingMore = false,
                    searchLoadMoreError = null,
                    searchNextPage = 2,
                    searchPreparingAll = false,
                )
            }
        } catch (error: ApiException) {
            if (sequence != searchSequence) return
            _state.update { it.copy(searchResult = null, searching = false, searchError = error.message) }
        }
    }

    /** Infinite-scroll song paging: append the next real page, or surface a footer retry. */
    fun loadMoreSearchSongs() {
        val state = _state.value
        val current = state.searchResult ?: return
        val query = state.searchQuery.trim()
        if (query.isEmpty() || state.searching || state.searchLoadingMore || state.searchPreparingAll) return
        if (!SearchRules.canLoadMore(current.songs, current.songTotal, state.searchNextPage)) return
        val nextPage = state.searchNextPage
        val sequence = searchSequence
        _state.update { it.copy(searchLoadingMore = true, searchLoadMoreError = null) }
        searchMoreJob = viewModelScope.launch {
            try {
                val page = fetchSearchSongsPage(query, nextPage, paced = false)
                if (sequence != searchSequence || _state.value.searchQuery.trim() != query) return@launch
                val latest = _state.value.searchResult ?: return@launch
                val merged = SearchRules.mergeSongs(latest.songs, page.songs)
                val total = maxOf(latest.songTotal, page.total)
                // Stop when upstream has no more rows, a page adds nothing new, or the cap is reached.
                val exhausted = page.songs.isEmpty() || merged.size == latest.songs.size || merged.size >= total
                _state.update {
                    if (it.searchResult !== latest) it
                    else it.copy(
                        searchResult = latest.copy(songs = merged, songTotal = total),
                        searchLoadingMore = false,
                        searchLoadMoreError = null,
                        searchNextPage = if (exhausted) SearchRules.MAX_SEARCH_PAGES + 1 else nextPage + 1,
                    )
                }
            } catch (error: ApiException) {
                if (sequence != searchSequence) return@launch
                _state.update { it.copy(searchLoadingMore = false, searchLoadMoreError = error.message) }
            }
        }
    }

    /**
     * Fetch one search song page, retrying transient upstream rejections with backoff.
     * [paced] spaces sequential prefetch requests (播放全部) so a burst is not rejected.
     */
    private suspend fun fetchSearchSongsPage(query: String, page: Int, paced: Boolean): SearchSongPage {
        var attempt = 0
        while (true) {
            if (paced && attempt == 0) delay(SearchRules.PREFETCH_PACING_MS)
            try {
                return api.searchSongsPage(query, page)
            } catch (error: ApiException) {
                if (!SearchRules.shouldRetryPageRequest(error.code) || attempt >= SearchRules.PREFETCH_RETRIES) throw error
                attempt++
                delay(SearchRules.PREFETCH_RETRY_BASE_MS * attempt)
            }
        }
    }

    /** 播放全部: prepare the full song list first so the queue is not silently a single page. */
    fun playAllSearch() {
        val state = _state.value
        val current = state.searchResult ?: return
        val query = state.searchQuery.trim()
        if (query.isEmpty() || current.songs.isEmpty() || state.searching || state.searchPreparingAll) return
        rememberCurrentSearch()
        if (!SearchRules.canLoadMore(current.songs, current.songTotal, state.searchNextPage)) {
            playQueue(current.songs, 0, "搜索：$query")
            return
        }
        val sequence = searchSequence
        searchMoreJob?.cancel()
        _state.update { it.copy(searchPreparingAll = true, searchLoadingMore = false, searchLoadMoreError = null) }
        searchMoreJob = viewModelScope.launch {
            var songs = current.songs
            var total = current.songTotal
            var pageNo = state.searchNextPage
            var stalled = false
            fun matches(): Boolean = sequence == searchSequence && _state.value.searchQuery.trim() == query
            try {
                while (SearchRules.canLoadMore(songs, total, pageNo)) {
                    if (!matches()) return@launch
                    val page = fetchSearchSongsPage(query, pageNo, paced = true)
                    if (!matches()) return@launch
                    val merged = SearchRules.mergeSongs(songs, page.songs)
                    val progressed = merged.size > songs.size
                    songs = merged
                    total = maxOf(total, page.total)
                    pageNo++
                    stalled = !progressed || page.songs.isEmpty()
                    val exhaustedNow = stalled || songs.size >= total || pageNo > SearchRules.MAX_SEARCH_PAGES
                    // Publish each page as it lands: the user sees progress and a later
                    // failure never loses pages that were already fetched.
                    _state.update { latest ->
                        val result = latest.searchResult
                        if (result == null || result.query != query) latest
                        else latest.copy(
                            searchResult = result.copy(songs = songs, songTotal = total),
                            searchNextPage = if (exhaustedNow) SearchRules.MAX_SEARCH_PAGES + 1 else pageNo,
                        )
                    }
                    if (exhaustedNow) break
                }
                if (!matches()) return@launch
                val latest = _state.value.searchResult ?: return@launch
                val exhausted = songs.size >= total || pageNo > SearchRules.MAX_SEARCH_PAGES || stalled
                _state.update {
                    it.copy(
                        searchResult = latest.copy(songs = songs, songTotal = total),
                        searchPreparingAll = false,
                        searchLoadingMore = false,
                        searchLoadMoreError = null,
                        searchNextPage = if (exhausted) SearchRules.MAX_SEARCH_PAGES + 1 else pageNo,
                    )
                }
                if (songs.size < total) showEvent("已载入 ${songs.size} / ${total} 首，先播放已载入的歌曲")
                playQueue(songs, 0, "搜索：$query")
            } catch (error: ApiException) {
                if (!matches()) return@launch
                val latest = _state.value.searchResult ?: run {
                    _state.update { it.copy(searchPreparingAll = false) }
                    return@launch
                }
                val reason = error.message.orEmpty().trim().trimEnd('。', '.', '！', '!')
                _state.update {
                    it.copy(
                        searchResult = latest.copy(songs = songs, songTotal = maxOf(total, latest.songTotal)),
                        searchPreparingAll = false,
                        searchLoadingMore = false,
                        searchNextPage = pageNo,
                    )
                }
                showEvent("未能加载全部歌曲（$reason），先播放已载入的 ${songs.size} 首")
                playQueue(songs, 0, "搜索：$query")
            }
        }
    }

    private fun rememberSearch(query: String) {
        val next = _state.value.library.copy(
            searches = (listOf(query) + _state.value.library.searches.filterNot { it.equals(query, ignoreCase = true) }).take(8),
        )
        store.saveLibrary(next)
        _state.update { it.copy(library = next) }
    }

    /** Record the current query once the user actually acts on a search result. */
    fun rememberCurrentSearch() {
        val query = _state.value.searchQuery.trim()
        if (query.isNotEmpty()) rememberSearch(query)
    }

    fun searchFromAnywhere(term: String) {
        _state.update { it.copy(tab = AppleTab.SEARCH) }
        submitSearch(term)
    }

    fun clearSearch() {
        searchJob?.cancel()
        searchMoreJob?.cancel()
        searchSuggestJob?.cancel()
        searchSequence += 1
        _state.update {
            it.copy(
                searchQuery = "",
                searchResult = null,
                searching = false,
                searchError = null,
                searchLoadingMore = false,
                searchLoadMoreError = null,
                searchNextPage = 2,
                searchPreparingAll = false,
                searchSuggestions = emptyList(),
            )
        }
    }

    fun clearSearchHistory() {
        val next = _state.value.library.copy(searches = emptyList())
        store.saveLibrary(next)
        _state.update { it.copy(library = next) }
    }

    fun removeSearchHistory(term: String) {
        val current = _state.value.library
        if (term !in current.searches) return
        val next = current.copy(searches = current.searches.filterNot { it == term })
        store.saveLibrary(next)
        _state.update { it.copy(library = next) }
    }

    // ------------------------------------------------------------------
    // Detail pages: charts, official playlists, local collections
    // ------------------------------------------------------------------

    fun openChart(chart: Chart) {
        setDetail(DetailRoute.Chart(chart.id, chart.title, chart.coverUrl, "排行榜 · ${chart.updateFrequency.ifBlank { "实时更新" }}", chart.description))
    }

    /**
     * Plays a rank from the cover's play button. The feed's `songinfo` rows are
     * display-only, so the playable queue is resolved from the official rank
     * audio endpoint; a newer play intent makes this request stale.
     */
    fun playChart(chart: Chart) {
        val generation = playbackIntentGeneration
        featuredPlaylistJob?.cancel()
        featuredPlaylistJob = viewModelScope.launch {
            try {
                val detail = api.chart(chart.id)
                if (generation != playbackIntentGeneration) return@launch
                if (detail.songs.isEmpty()) {
                    showEvent("这个榜单暂时没有可播放的歌曲")
                    return@launch
                }
                playQueue(detail.songs, 0, chart.title.ifBlank { "排行榜" })
            } catch (error: ApiException) {
                if (generation == playbackIntentGeneration) showEvent("播放榜单失败：${error.message}")
            }
        }
    }

    fun openRemotePlaylist(playlist: Playlist) {
        setDetail(DetailRoute.RemotePlaylist(playlist))
    }

    /**
     * Opens a real artist page. This is navigation, not another search: the
     * query and its results stay untouched underneath the detail layer.
     * [fromPlayer] remembers that the full player was closed for this page so
     * Back returns to the player instead of an unrelated tab.
     */
    fun openArtist(artist: ArtistSummary, fromPlayer: Boolean = false) {
        setDetail(
            DetailRoute.Artist(
                id = artist.id,
                name = artist.name,
                avatarUrl = artist.avatarUrl,
                songCount = artist.songCount,
                albumCount = artist.albumCount,
            ),
            fromPlayer = fromPlayer,
        )
        if (_state.value.account?.authenticated == true) refreshFollowedArtists()
    }

    /**
     * Opens the official artist page for the artist shown on the full player.
     * Uses the artist id carried by the upstream song row when present;
     * older rows without one are resolved through the public artist search by
     * exact name, so a different artist is never substituted. On success the
     * full player closes to reveal the artist's songs, and Back reopens it.
     */
    fun openArtistFromPlayer(song: Song) {
        val artist = song.artist.trim()
        if (artist.isEmpty() || artist == "未知歌手") {
            showEvent("这首歌没有可用的歌手信息")
            return
        }
        val primary = primaryArtistName(artist)
        val knownId = song.artistId.trim()
        if (isNumericArtistId(knownId)) {
            closePlayer()
            openArtist(
                ArtistSummary(
                    id = knownId,
                    name = primary,
                    avatarUrl = "",
                    songCount = 0,
                    albumCount = 0,
                    fansCount = 0,
                ),
                fromPlayer = true,
            )
            return
        }
        artistLookupJob?.cancel()
        artistLookupJob = viewModelScope.launch {
            showEvent("正在查找「$primary」的歌手主页…")
            val candidates = listOf(primary, artist).filter { it.isNotEmpty() }.distinct()
            fun stillWaiting(): Boolean =
                _state.value.playback.playerOpen && _state.value.playback.currentSong?.id == song.id
            try {
                var found: ArtistSummary? = null
                for (candidate in candidates) {
                    if (!stillWaiting()) return@launch
                    found = api.artistByName(candidate)
                    if (found != null) break
                }
                if (!stillWaiting()) return@launch
                if (found != null) {
                    closePlayer()
                    openArtist(found, fromPlayer = true)
                } else {
                    showEvent("未找到「$primary」的官方歌手主页")
                }
            } catch (error: ApiException) {
                if (stillWaiting()) showEvent("打开歌手主页失败：${error.message}")
            }
        }
    }

    /** Opens the selected album's own metadata and track list without re-searching. */
    fun openAlbum(album: AlbumSummary) {
        setDetail(
            DetailRoute.Album(
                id = album.id,
                title = album.title,
                artist = album.artist,
                coverUrl = album.coverUrl,
                songCount = album.songCount,
                publishDate = album.publishDate,
            ),
        )
    }

    /**
     * Starts an official exclusive-recommendation playlist directly from its Home tile.
     * Tracks are resolved on demand; a newer play action makes this request stale.
     */
    fun playRemotePlaylist(playlist: Playlist) {
        val generation = playbackIntentGeneration
        featuredPlaylistJob?.cancel()
        featuredPlaylistJob = viewModelScope.launch {
            try {
                val detail = api.playlist(playlist.id)
                if (generation != playbackIntentGeneration) return@launch
                if (detail.songs.isEmpty()) {
                    showEvent("这个歌单暂时没有可播放的歌曲")
                    return@launch
                }
                playQueue(detail.songs, 0, playlist.title.ifBlank { "专属推荐" })
            } catch (error: ApiException) {
                if (generation == playbackIntentGeneration) showEvent("播放歌单失败：${error.message}")
            }
        }
    }

    fun openLocalFavorites() {
        setDetail(DetailRoute.Local(LocalKind.FAVORITES, title = "喜爱的歌曲"), load = false)
    }

    fun openLocalRecents() {
        setDetail(DetailRoute.Local(LocalKind.RECENTS, title = "最近播放"), load = false)
    }

    fun openLibraryPlaylists() {
        _state.update { it.copy(librarySubPage = LibrarySubPage.PLAYLISTS) }
    }

    fun openLibraryAlbums() {
        _state.update { it.copy(librarySubPage = LibrarySubPage.COLLECTED_ALBUMS) }
    }

    fun closeLibrarySubPage() {
        _state.update { it.copy(librarySubPage = null) }
    }

    fun openLocalPlaylist(playlist: LocalPlaylist) {
        setDetail(DetailRoute.Local(LocalKind.PLAYLIST, playlist.id, playlist.name), load = false)
        val remoteListId = playlist.remoteListId ?: return
        detailJob?.cancel()
        _state.update { it.copy(detailLoading = true, detailError = null) }
        detailJob = viewModelScope.launch {
            try {
                val songs = api.accountPlaylistTracks(remoteListId)
                val now = System.currentTimeMillis()
                val next = _state.value.library.copy(
                    playlists = _state.value.library.playlists.map { item ->
                        if (item.id == playlist.id) item.copy(songs = songs, updatedAt = now, remoteSongCount = maxOf(songs.size, item.remoteSongCount)) else item
                    },
                )
                store.saveLibrary(next)
                _state.update {
                    if ((it.detailRoute as? DetailRoute.Local)?.playlistId != playlist.id) it
                    else it.copy(library = next, detailLoading = false, detailError = null, detailTotal = songs.size)
                }
                backfillMissingCovers(songs)
            } catch (error: ApiException) {
                if (isSessionExpired(error)) expireAccountSession()
                else _state.update { it.copy(detailLoading = false, detailError = error.message) }
            }
        }
    }

    private fun setDetail(route: DetailRoute, load: Boolean = true, fromPlayer: Boolean = false) {
        detailJob?.cancel()
        detailMoreJob?.cancel()
        artistAlbumsJob?.cancel()
        val defaultDescription = when (route) {
            is DetailRoute.Daily -> ""
            is DetailRoute.PopularPicks -> ""
            is DetailRoute.Chart -> route.description
            is DetailRoute.RemotePlaylist -> route.playlist.description
            is DetailRoute.CollectedPlaylist -> ""
            is DetailRoute.Local -> ""
            is DetailRoute.Artist, is DetailRoute.Album -> ""
        }
        val cached = if (load) detailCache.get(route) else null
        _state.update {
            it.copy(
                detailRoute = route,
                detailSongs = cached?.songs.orEmpty(),
                detailMeta = cached?.meta,
                detailArtist = cached?.artist,
                detailAlbum = cached?.album,
                detailTotal = cached?.total ?: 0,
                detailLoading = load && cached == null,
                detailError = null,
                detailLoadingMore = false,
                detailMoreError = null,
                detailHasMore = cached?.hasMore ?: false,
                detailNextPage = cached?.nextPage ?: 1,
                detailDescription = cached?.description?.takeIf { text -> text.isNotBlank() } ?: defaultDescription,
                detailArtistAlbums = cached?.artistAlbums.orEmpty(),
                detailArtistAlbumTotal = cached?.artistAlbumTotal ?: 0,
                detailArtistAlbumsHasMore = cached?.artistAlbumsHasMore ?: false,
                detailArtistAlbumsLoadingMore = false,
                detailArtistAlbumsError = null,
                detailArtistAlbumsNextPage = cached?.artistAlbumsNextPage ?: 2,
                detailFromPlayer = fromPlayer,
            )
        }
        // Reopening a detail page already fetched in this process shows its
        // real cover, counts and songs immediately without another request or
        // a loading placeholder.
        if (load && cached == null) loadDetail(route)
        else if (cached != null) backfillMissingCovers(cached.songs)
    }

    /** Stores the currently displayed detail snapshot so back + reopen is instant. */
    private fun cacheLoadedDetail(route: DetailRoute) {
        val snapshot = _state.value
        if (snapshot.detailRoute != route) return
        detailCache.put(
            route,
            DetailSnapshot(
                songs = snapshot.detailSongs,
                total = snapshot.detailTotal,
                meta = snapshot.detailMeta,
                artist = snapshot.detailArtist,
                album = snapshot.detailAlbum,
                description = snapshot.detailDescription,
                hasMore = snapshot.detailHasMore,
                nextPage = snapshot.detailNextPage,
                artistAlbums = snapshot.detailArtistAlbums,
                artistAlbumTotal = snapshot.detailArtistAlbumTotal,
                artistAlbumsHasMore = snapshot.detailArtistAlbumsHasMore,
                artistAlbumsNextPage = snapshot.detailArtistAlbumsNextPage,
            ),
        )
    }

    /** Next page of the artist page's albums; explicit retry after an error. */
    fun loadMoreArtistAlbums() {
        val state = _state.value
        val route = state.detailRoute as? DetailRoute.Artist ?: return
        val retryInitial = state.detailArtistAlbumsError != null && state.detailArtistAlbums.isEmpty()
        if ((!state.detailArtistAlbumsHasMore && !retryInitial) || state.detailArtistAlbumsLoadingMore) return
        val nextPage = if (retryInitial) 1 else state.detailArtistAlbumsNextPage
        artistAlbumsJob?.cancel()
        _state.update { it.copy(detailArtistAlbumsLoadingMore = true, detailArtistAlbumsError = null) }
        artistAlbumsJob = viewModelScope.launch {
            try {
                val page = api.artistAlbums(route.id, nextPage)
                val current = _state.value
                if ((current.detailRoute as? DetailRoute.Artist)?.id != route.id) return@launch
                val existing = current.detailArtistAlbums.map { it.id }.toHashSet()
                val fresh = page.albums.filterNot { it.id in existing }
                val merged = current.detailArtistAlbums + fresh
                val total = maxOf(page.total, merged.size)
                val hasMore = page.hasMore && page.albums.isNotEmpty()
                _state.update {
                    if ((it.detailRoute as? DetailRoute.Artist)?.id != route.id) it
                    else it.copy(
                        detailArtistAlbums = merged,
                        detailArtistAlbumTotal = total,
                        detailArtistAlbumsHasMore = hasMore,
                        detailArtistAlbumsLoadingMore = false,
                        detailArtistAlbumsError = null,
                        detailArtistAlbumsNextPage = nextPage + 1,
                    )
                }
                cacheLoadedDetail(route)
            } catch (error: ApiException) {
                if ((_state.value.detailRoute as? DetailRoute.Artist)?.id != route.id) return@launch
                _state.update {
                    it.copy(
                        detailArtistAlbumsLoadingMore = false,
                        detailArtistAlbumsError = error.message ?: "专辑加载失败",
                    )
                }
            }
        }
    }

    fun openDaily() {
        val daily = _state.value.daily ?: return
        detailJob?.cancel()
        detailMoreJob?.cancel()
        _state.update {
            it.copy(
                detailRoute = DetailRoute.Daily,
                detailSongs = daily.items,
                detailMeta = null,
                detailArtist = null,
                detailAlbum = null,
                detailTotal = daily.totalCount,
                detailLoading = false,
                detailError = null,
                detailLoadingMore = false,
                detailMoreError = null,
                detailHasMore = false,
                detailNextPage = 1,
                detailDescription = "",
            )
        }
        backfillMissingCovers(daily.items)
    }

    /** Opens the already-fetched 热门好歌精选 batch without issuing another upstream call. */
    fun openPopularPicks() {
        val songs = _state.value.popularPicks.songs
        if (songs.isEmpty()) return
        detailJob?.cancel()
        detailMoreJob?.cancel()
        _state.update {
            it.copy(
                detailRoute = DetailRoute.PopularPicks,
                detailSongs = songs,
                detailMeta = null,
                detailArtist = null,
                detailAlbum = null,
                detailTotal = songs.size,
                detailLoading = false,
                detailError = null,
                detailLoadingMore = false,
                detailMoreError = null,
                detailHasMore = false,
                detailNextPage = 1,
                detailDescription = "",
            )
        }
        backfillMissingCovers(songs)
    }

    fun retryDetail() {
        val route = _state.value.detailRoute ?: return
        if (route is DetailRoute.Local && route.kind == LocalKind.PLAYLIST) {
            val playlist = _state.value.library.playlists.firstOrNull { it.id == route.playlistId }
            if (playlist != null) {
                openLocalPlaylist(playlist)
                return
            }
        }
        loadDetail(route)
    }

    private fun loadDetail(route: DetailRoute) {
        detailJob?.cancel()
        detailMoreJob?.cancel()
        _state.update {
            it.copy(
                detailLoading = true,
                detailError = null,
                detailLoadingMore = false,
                detailMoreError = null,
                detailHasMore = false,
                detailNextPage = 1,
            )
        }
        detailJob = viewModelScope.launch {
            try {
                when (route) {
                    is DetailRoute.Daily -> {
                        val daily = _state.value.daily
                        val songs = daily?.items.orEmpty()
                        _state.update {
                            it.copy(
                                detailSongs = songs,
                                detailTotal = songs.size,
                                detailLoading = false,
                                detailError = if (songs.isEmpty()) "今日推荐尚未就绪，请稍后重试。" else null,
                            )
                        }
                    }
                    is DetailRoute.PopularPicks -> {
                        val songs = _state.value.popularPicks.songs
                        _state.update {
                            it.copy(
                                detailSongs = songs,
                                detailTotal = songs.size,
                                detailLoading = false,
                                detailError = if (songs.isEmpty()) "热门好歌精选暂时没有可用歌曲，请稍后重试。" else null,
                            )
                        }
                    }
                    is DetailRoute.Chart -> {
                        val detail = api.chart(route.id)
                        _state.update {
                            if ((it.detailRoute as? DetailRoute.Chart)?.id != route.id) it
                            else it.copy(
                                detailSongs = detail.songs,
                                detailTotal = detail.total.takeIf { total -> total > 0 } ?: detail.songs.size,
                                detailLoading = false,
                                detailError = null,
                                detailLoadingMore = false,
                                detailMoreError = null,
                                detailHasMore = detail.hasMore && detail.songs.isNotEmpty(),
                                detailNextPage = 2,
                            )
                        }
                        cacheLoadedDetail(route)
                    }
                    is DetailRoute.RemotePlaylist -> {
                        val detail = api.playlist(route.playlist.id)
                        _state.update {
                            if (it.detailRoute != route) it
                            else it.copy(
                                detailSongs = detail.songs,
                                detailTotal = detail.total.takeIf { total -> total > 0 } ?: detail.songs.size,
                                detailMeta = detail.playlist,
                                detailDescription = detail.playlist?.description?.takeIf { text -> text.isNotBlank() } ?: it.detailDescription,
                                detailLoading = false,
                                detailError = null,
                                detailLoadingMore = false,
                                detailMoreError = null,
                                detailHasMore = detail.hasMore && detail.songs.isNotEmpty(),
                                detailNextPage = 2,
                            )
                        }
                        cacheLoadedDetail(route)
                    }
                    is DetailRoute.Artist -> {
                        val catalog = api.artist(route.id)
                        _state.update {
                            if ((it.detailRoute as? DetailRoute.Artist)?.id != route.id) it
                            else it.copy(
                                detailArtist = catalog.artist,
                                detailSongs = catalog.songs,
                                detailTotal = maxOf(catalog.total, catalog.songs.size),
                                detailDescription = catalog.artist.description.takeIf { text -> text.isNotBlank() } ?: it.detailDescription,
                                detailArtistAlbums = catalog.albums,
                                detailArtistAlbumTotal = maxOf(catalog.albumTotal, catalog.albums.size),
                                detailArtistAlbumsHasMore = catalog.albumsHasMore && catalog.albums.isNotEmpty(),
                                detailArtistAlbumsLoadingMore = false,
                                detailArtistAlbumsError = if (catalog.albumsFailed) "专辑列表暂时不可用" else null,
                                detailArtistAlbumsNextPage = if (catalog.albumsFailed) 1 else 2,
                                detailLoading = false,
                                detailError = null,
                                detailLoadingMore = false,
                                detailMoreError = null,
                                detailHasMore = catalog.hasMore && catalog.songs.isNotEmpty(),
                                detailNextPage = 2,
                            )
                        }
                        if (_state.value.account?.authenticated == true) refreshFollowedArtists()
                        cacheLoadedDetail(route)
                    }
                    is DetailRoute.Album -> {
                        val catalog = api.album(route.id)
                        _state.update {
                            if ((it.detailRoute as? DetailRoute.Album)?.id != route.id) it
                            else it.copy(
                                detailAlbum = catalog.album,
                                detailSongs = catalog.songs,
                                detailTotal = maxOf(catalog.total, catalog.songs.size),
                                detailDescription = catalog.album.description.takeIf { text -> text.isNotBlank() } ?: it.detailDescription,
                                detailLoading = false,
                                detailError = null,
                                detailLoadingMore = false,
                                detailMoreError = null,
                                detailHasMore = catalog.hasMore && catalog.songs.isNotEmpty(),
                                detailNextPage = 2,
                            )
                        }
                        cacheLoadedDetail(route)
                    }
                    is DetailRoute.CollectedPlaylist -> {
                        val songs = api.accountPlaylistTracks(route.playlist.listId)
                        _state.update {
                            if (it.detailRoute != route) it
                            else it.copy(
                                detailSongs = songs,
                                detailTotal = songs.size,
                                detailLoading = false,
                                detailError = null,
                                detailLoadingMore = false,
                                detailMoreError = null,
                                detailHasMore = false,
                                detailNextPage = 1,
                            )
                        }
                        cacheLoadedDetail(route)
                    }
                    is DetailRoute.Local -> _state.update { it.copy(detailLoading = false) }
                }
                if (_state.value.detailRoute == route) backfillMissingCovers(_state.value.detailSongs)
            } catch (error: ApiException) {
                _state.update { it.copy(detailLoading = false, detailError = error.message) }
            }
        }
    }

    /**
     * Appends the next real upstream page for every incrementally paged detail:
     * charts, remote playlists, artists and albums. The page number only
     * advances after a successful response; retries reuse the same page and a
     * stale response never touches a different detail route.
     */
    fun loadMoreDetail() {
        val snapshot = _state.value
        val route = snapshot.detailRoute
        if (route == null || !route.supportsIncrementalPaging) return
        if (snapshot.detailLoading || snapshot.detailLoadingMore || !snapshot.detailHasMore) return
        val page = snapshot.detailNextPage
        if (page < 2) return
        _state.update { it.copy(detailLoadingMore = true, detailMoreError = null) }
        detailMoreJob?.cancel()
        detailMoreJob = viewModelScope.launch {
            try {
                val result = when (route) {
                    is DetailRoute.Artist -> api.artistSongs(route.id, page)
                    is DetailRoute.Album -> api.albumTracks(route.id, page)
                    is DetailRoute.Chart -> api.chart(route.id, page).let {
                        CatalogSongPage(it.songs, it.total, it.hasMore, it.page)
                    }
                    is DetailRoute.RemotePlaylist -> api.playlist(route.playlist.id, page).let {
                        CatalogSongPage(it.songs, it.total, it.hasMore, it.page)
                    }
                    else -> return@launch
                }
                _state.update { current ->
                    if (current.detailRoute != route) current
                    else {
                        val seen = current.detailSongs.mapTo(HashSet()) { it.id }
                        val appended = result.songs.filter { seen.add(it.id) }
                        val merged = current.detailSongs + appended
                        current.copy(
                            detailSongs = merged,
                            detailTotal = maxOf(current.detailTotal, result.total, merged.size),
                            detailLoadingMore = false,
                            detailMoreError = null,
                            detailHasMore = result.hasMore && result.songs.isNotEmpty(),
                            detailNextPage = page + 1,
                        )
                    }
                }
                cacheLoadedDetail(route)
                if (_state.value.detailRoute == route) backfillMissingCovers(_state.value.detailSongs)
            } catch (error: ApiException) {
                _state.update {
                    if (it.detailRoute != route) it
                    else it.copy(detailLoadingMore = false, detailMoreError = error.message)
                }
            }
        }
    }

    fun backFromDetail() {
        detailJob?.cancel()
        detailMoreJob?.cancel()
        artistAlbumsJob?.cancel()
        val reopenPlayer = _state.value.detailFromPlayer && _state.value.playback.currentSong != null
        _state.update {
            it.copy(
                detailRoute = null,
                detailSongs = emptyList(),
                detailMeta = null,
                detailArtist = null,
                detailAlbum = null,
                detailTotal = 0,
                detailLoading = false,
                detailError = null,
                detailLoadingMore = false,
                detailMoreError = null,
                detailHasMore = false,
                detailNextPage = 1,
                detailDescription = "",
                detailArtistAlbums = emptyList(),
                detailArtistAlbumTotal = 0,
                detailArtistAlbumsHasMore = false,
                detailArtistAlbumsLoadingMore = false,
                detailArtistAlbumsError = null,
                detailArtistAlbumsNextPage = 2,
                detailFromPlayer = false,
                playback = if (reopenPlayer) it.playback.copy(playerOpen = true) else it.playback,
            )
        }
    }

    // ------------------------------------------------------------------
    // Local library: favorites, playlists, song actions
    // ------------------------------------------------------------------

    fun isFavorite(song: Song): Boolean = isFavoriteSong(_state.value.library.favorites, song)

    /** Looks up and caches the real 「我喜欢」 list id so each like costs one write. */
    private suspend fun resolveLikedListId(forceRefresh: Boolean = false): String {
        if (!forceRefresh) cachedLikedListId?.takeIf { it.isNotBlank() }?.let { return it }
        val liked = api.accountPlaylists().firstOrNull { it.isLiked && it.listId.isNotBlank() }
            ?: throw ApiException("酷狗账号中未找到「我喜欢」歌单，请尝试重新登录。", "LIKED_PLAYLIST_MISSING", 404)
        cachedLikedListId = liked.listId
        return liked.listId
    }

    /**
     * Single-song favorite. The heart flips (and persists) immediately; for a
     * signed-in account the real 「我喜欢」 cloud write runs in the background
     * and rolls the optimistic state back only if upstream rejects it.
     */
    fun toggleFavorite(song: Song) {
        changeFavorite(song, targetLiked = !isFavorite(song), fromUndo = false)
    }

    /**
     * Undo always restores an explicit target state instead of toggling again.
     * A stale cloud sync may have flipped the local heart in between, so a
     * toggle would repeat the opposite write (and repeat the same toast).
     */
    private fun restoreFavorite(song: Song, liked: Boolean) {
        changeFavorite(song, targetLiked = liked, fromUndo = true)
    }

    private fun changeFavorite(song: Song, targetLiked: Boolean, fromUndo: Boolean) {
        val songKey = favoriteSongKey(song)
        if (!canStartFavoriteToggle(songKey, _state.value.favoritePendingIds)) return
        val library = _state.value.library
        val currentlyLiked = isFavoriteSong(library.favorites, song)
        val originalMatches = library.favorites.filter { sameFavoriteSong(it, song) }
        fun favoritesWith(favorites: List<Song>, liked: Boolean): List<Song> =
            if (liked) dedupeFavoriteSongs(listOf(song) + favorites.filterNot { sameFavoriteSong(it, song) })
            else favorites.filterNot { sameFavoriteSong(it, song) }
        fun restoredFavorites(favorites: List<Song>): List<Song> {
            val others = favorites.filterNot { sameFavoriteSong(it, song) }
            return if (currentlyLiked) dedupeFavoriteSongs(originalMatches + others) else others
        }
        if (_state.value.account?.authenticated == true) {
            val next = library.copy(favorites = favoritesWith(library.favorites, targetLiked))
            store.saveLibrary(next)
            recordFavoriteLocalWrite(song, targetLiked, pending = true)
            _state.update { it.copy(library = next, favoritePendingIds = it.favoritePendingIds + songKey) }
            PlaybackSession.refreshNotification()
            viewModelScope.launch {
                try {
                    val likedListId = resolveLikedListId()
                    if (targetLiked) api.cloudAddTrackToPlaylist(likedListId, song)
                    else api.cloudRemoveTrackFromPlaylist(likedListId, song)
                    recordFavoriteLocalWrite(song, targetLiked, pending = false)
                    _state.update { it.copy(favoritePendingIds = it.favoritePendingIds - songKey) }
                    val message = if (targetLiked) "已同步到酷狗「我喜欢」" else "已从酷狗「我喜欢」移除"
                    if (fromUndo) {
                        showToast(if (targetLiked) "已恢复到酷狗「我喜欢」" else message)
                    } else {
                        showUndoToast(message) {
                            restoreFavorite(song, !targetLiked)
                        }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    cachedLikedListId = null
                    if (localFavoriteWrites[songKey]?.pending == true) localFavoriteWrites.remove(songKey)
                    val current = _state.value.library
                    val reverted = current.copy(favorites = restoredFavorites(current.favorites))
                    store.saveLibrary(reverted)
                    _state.update { it.copy(library = reverted, favoritePendingIds = it.favoritePendingIds - songKey) }
                    PlaybackSession.refreshNotification()
                    if (isSessionExpired(error)) expireAccountSession()
                    else showEvent("红心同步失败：${(error as? ApiException)?.message ?: "请稍后重试"}")
                }
            }
            return
        }
        val next = library.copy(favorites = favoritesWith(library.favorites, targetLiked))
        store.saveLibrary(next)
        _state.update { it.copy(library = next) }
        PlaybackSession.refreshNotification()
        val message = if (targetLiked) "已添加到喜爱的歌曲" else "已从喜爱的歌曲中移除"
        if (fromUndo) {
            showToast(message)
        } else {
            showUndoToast(message) {
                restoreFavorite(song, !targetLiked)
            }
        }
    }

    private fun recordFavoriteLocalWrite(song: Song, liked: Boolean, pending: Boolean) {
        val now = System.currentTimeMillis()
        localFavoriteWrites[favoriteSongKey(song)] = LocalFavoriteWrite(song, liked, now, pending)
        localFavoriteWrites.entries.removeAll { !it.value.pending && now - it.value.atMs > FAVORITE_WRITE_MEMORY_MS }
    }

    /**
     * Merges a cloud 「我喜欢」 fetch with local writes that are still in
     * flight or landed after the upstream read (Kugou cloud lists take several
     * seconds to propagate a write). Without this the sync's stale snapshot
     * flips the heart back and a following undo would repeat the same write.
     */
    private fun mergeSyncedFavorites(cloudFavorites: List<Song>, syncStartedAt: Long): List<Song> {
        val now = System.currentTimeMillis()
        val merged = mergeSyncedFavorites(
            cloudFavorites = cloudFavorites,
            localWrites = localFavoriteWrites.values,
            syncStartedAt = syncStartedAt,
            now = now,
        )
        localFavoriteWrites.entries.removeAll { !it.value.pending && now - it.value.atMs > FAVORITE_WRITE_MEMORY_MS }
        return merged
    }

    private fun applyFavoriteState(songs: List<Song>, favorite: Boolean) {
        val keys = songs.map(::favoriteSongKey).filter { it.isNotEmpty() }.toSet()
        val library = _state.value.library
        val nextFavorites = if (favorite) {
            dedupeFavoriteSongs(songs + library.favorites)
        } else {
            library.favorites.filterNot { favoriteSongKey(it) in keys }
        }
        if (nextFavorites == library.favorites) return
        val next = library.copy(favorites = nextFavorites)
        store.saveLibrary(next)
        _state.update { it.copy(library = next) }
        PlaybackSession.refreshNotification()
    }

    /**
     * Batch favorite keeps the same truth as the single toggle: guests update
     * local favorites, signed-in accounts apply the selection immediately and
     * then write each changed track to the official 「我喜欢」 playlist,
     * rolling back only the tracks upstream did not confirm.
     */
    fun setFavoriteForSongs(songs: List<Song>, favorite: Boolean) {
        val unique = dedupeFavoriteSongs(songs)
        if (unique.isEmpty()) return
        val favorites = _state.value.library.favorites
        val targets = unique.filter { song -> isFavoriteSong(favorites, song) != favorite }
        if (targets.isEmpty()) {
            showToast(if (favorite) "所选歌曲均已收藏" else "所选歌曲均未收藏")
            return
        }
        applyFavoriteState(targets, favorite)
        if (_state.value.account?.authenticated != true) {
            showToast(if (favorite) "已收藏 ${targets.size} 首" else "已取消收藏 ${targets.size} 首")
            return
        }
        val keys = targets.map(::favoriteSongKey).filter { it.isNotEmpty() }.toSet()
        _state.update { it.copy(favoritePendingIds = it.favoritePendingIds + keys) }
        viewModelScope.launch {
            val done = mutableListOf<Song>()
            var firstError: Exception? = null
            try {
                val likedListId = resolveLikedListId()
                for (song in targets) {
                    try {
                        if (favorite) api.cloudAddTrackToPlaylist(likedListId, song)
                        else api.cloudRemoveTrackFromPlaylist(likedListId, song)
                        done += song
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        if (isSessionExpired(error)) throw error
                        if (firstError == null) firstError = error
                    }
                }
                val failed = targets.filter { song -> done.none { sameFavoriteSong(it, song) } }
                if (failed.isNotEmpty()) applyFavoriteState(failed, !favorite)
                if (done.isNotEmpty()) {
                    showToast(if (favorite) "已同步 ${done.size} 首到酷狗「我喜欢」" else "已从酷狗「我喜欢」移除 ${done.size} 首")
                }
                if (failed.isNotEmpty()) {
                    showEvent("有 ${failed.size} 首同步失败：${(firstError as? ApiException)?.message ?: "请稍后重试"}")
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                cachedLikedListId = null
                val notDone = targets.filter { song -> done.none { sameFavoriteSong(it, song) } }
                if (notDone.isNotEmpty()) applyFavoriteState(notDone, !favorite)
                if (isSessionExpired(error)) expireAccountSession()
                else showEvent("批量收藏同步失败：${(error as? ApiException)?.message ?: "请稍后重试"}")
            } finally {
                _state.update { it.copy(favoritePendingIds = it.favoritePendingIds - keys) }
            }
        }
    }

    /** Removes one entry from the local "最近播放" history, with undo. */
    fun removeRecent(song: Song) {
        val recents = _state.value.library.recents
        val index = recents.indexOfFirst { it.song.id == song.id }
        if (index < 0) return
        val removed = recents[index]
        val next = _state.value.library.copy(recents = recents.filterNot { it.song.id == song.id })
        store.saveLibrary(next)
        _state.update { it.copy(library = next) }
        showUndoToast("已从最近播放移除") {
            val current = _state.value.library
            if (current.recents.any { it.song.id == removed.song.id }) return@showUndoToast
            val restored = current.recents.toMutableList().apply { add(index.coerceIn(0, size), removed) }
            val restoredLibrary = current.copy(recents = restored)
            store.saveLibrary(restoredLibrary)
            _state.update { it.copy(library = restoredLibrary) }
            showToast("已恢复最近播放记录")
        }
    }

    /** Clears the local "最近播放" history, with undo. */
    fun clearRecents() {
        val previous = _state.value.library.recents
        if (previous.isEmpty()) return
        val next = _state.value.library.copy(recents = emptyList())
        store.saveLibrary(next)
        _state.update { it.copy(library = next) }
        showUndoToast("已清空最近播放") {
            val current = _state.value.library
            if (current.recents.isNotEmpty()) return@showUndoToast
            val restoredLibrary = current.copy(recents = previous)
            store.saveLibrary(restoredLibrary)
            _state.update { it.copy(library = restoredLibrary) }
            showToast("已恢复最近播放记录")
        }
    }

    fun openSongMenu(song: Song, fromPlaylistId: String? = null, anchor: Rect? = null) {
        _state.update {
            it.copy(
                selectedSong = song,
                selectedSongPlaylistId = fromPlaylistId,
                songMenuAnchor = anchor,
                addToSong = null,
            )
        }
    }

    fun dismissSongMenu() = _state.update {
        it.copy(selectedSong = null, selectedSongPlaylistId = null, songMenuAnchor = null)
    }

    fun requestAddToPlaylist(song: Song) {
        _state.update {
            it.copy(
                selectedSong = null,
                selectedSongPlaylistId = null,
                songMenuAnchor = null,
                addToSong = song,
                addToSongs = emptyList(),
                libraryDialog = null,
            )
        }
    }

    fun requestAddSongsToPlaylist(songs: List<Song>) {
        val unique = songs.distinctBy { it.id }
        if (unique.isEmpty()) return
        _state.update {
            it.copy(
                selectedSong = null,
                selectedSongPlaylistId = null,
                songMenuAnchor = null,
                addToSong = null,
                addToSongs = unique,
                libraryDialog = null,
            )
        }
    }

    fun dismissAddToPlaylist() = _state.update { it.copy(addToSong = null, addToSongs = emptyList()) }

    fun createPlaylistFromAddSheet() {
        val single = _state.value.addToSong
        val songs = _state.value.addToSongs.ifEmpty { listOfNotNull(single) }
        _state.update {
            it.copy(
                addToSong = null,
                addToSongs = emptyList(),
                libraryDialog = LibraryDialog.Create(songs.firstOrNull(), songs.drop(1)),
            )
        }
    }

    fun openCreatePlaylistDialog() {
        _state.update { it.copy(libraryDialog = LibraryDialog.Create(null)) }
    }

    fun openRenamePlaylistDialog(id: String) {
        val playlist = _state.value.library.playlists.firstOrNull { it.id == id }
        if (playlist?.remoteListId != null && _state.value.account?.authenticated != true) {
            showEvent("请先登录酷狗账号，再重命名云歌单")
            return
        }
        _state.update { it.copy(selectedSong = null, songMenuAnchor = null, libraryDialog = LibraryDialog.Rename(id)) }
    }

    fun openDeletePlaylistDialog(id: String) {
        val playlist = _state.value.library.playlists.firstOrNull { it.id == id }
        if (playlist?.remoteListId != null && _state.value.account?.authenticated != true) {
            showEvent("请先登录酷狗账号，再删除云歌单")
            return
        }
        _state.update { it.copy(selectedSong = null, songMenuAnchor = null, libraryDialog = LibraryDialog.Delete(id)) }
    }

    fun dismissLibraryDialog() = _state.update { it.copy(libraryDialog = null) }

    fun confirmLibraryDialog(name: String? = null) {
        val dialog = _state.value.libraryDialog ?: return
        val library = _state.value.library
        val now = System.currentTimeMillis()
        when (dialog) {
            is LibraryDialog.Create -> {
                val title = name.orEmpty().trim().take(40)
                if (title.isBlank()) {
                    showEvent("请输入歌单名称")
                    return
                }
                val createSongs = (listOfNotNull(dialog.addSong) + dialog.addSongs).distinctBy { it.id }
                if (_state.value.account?.authenticated == true) {
                    _state.update { it.copy(libraryDialog = null) }
                    createCloudPlaylist(title, createSongs)
                    return
                }
                val playlist = LocalPlaylist(
                    id = UUID.randomUUID().toString(),
                    name = title,
                    songs = createSongs,
                    createdAt = now,
                    updatedAt = now,
                )
                val next = library.copy(playlists = library.playlists + playlist)
                store.saveLibrary(next)
                _state.update { it.copy(library = next, libraryDialog = null) }
                showEvent(
                    when {
                        createSongs.isEmpty() -> "已创建歌单「$title」"
                        createSongs.size == 1 -> "已创建「$title」并添加歌曲"
                        else -> "已创建「$title」并添加 ${createSongs.size} 首歌曲"
                    },
                )
            }
            is LibraryDialog.Rename -> {
                val title = name.orEmpty().trim().take(40)
                if (title.isBlank()) {
                    showEvent("歌单名称不能为空")
                    return
                }
                val renaming = library.playlists.firstOrNull { it.id == dialog.id }
                if (renaming?.remoteListId != null) {
                    if (_state.value.account?.authenticated == true) {
                        _state.update { it.copy(libraryDialog = null) }
                        renameCloudPlaylist(renaming, title)
                    } else {
                        _state.update { it.copy(libraryDialog = null) }
                        showEvent("请先登录酷狗账号，再重命名云歌单")
                    }
                    return
                }
                val next = library.copy(playlists = library.playlists.map { if (it.id == dialog.id) it.copy(name = title, updatedAt = now) else it })
                store.saveLibrary(next)
                val route = _state.value.detailRoute
                if (route is DetailRoute.Local && route.playlistId == dialog.id) {
                    _state.update { it.copy(library = next, libraryDialog = null, detailRoute = route.copy(title = title)) }
                } else {
                    _state.update { it.copy(library = next, libraryDialog = null) }
                }
                showEvent("歌单已重命名")
            }
            is LibraryDialog.Delete -> {
                val target = library.playlists.firstOrNull { it.id == dialog.id }
                if (target?.remoteListId != null) {
                    _state.update { it.copy(libraryDialog = null) }
                    if (_state.value.account?.authenticated == true) {
                        deleteCloudPlaylist(target)
                    } else {
                        // Never drop only the local mirror of a cloud playlist: that
                        // would leave the real playlist untouched and let the next
                        // account sync resurrect it.
                        showEvent("请先登录酷狗账号，再删除云歌单")
                    }
                    return
                }
                val next = library.copy(playlists = library.playlists.filterNot { it.id == dialog.id })
                store.saveLibrary(next)
                val route = _state.value.detailRoute
                val leaveDetail = route is DetailRoute.Local && route.playlistId == dialog.id
                _state.update {
                    it.copy(
                        library = next,
                        libraryDialog = null,
                        detailRoute = if (leaveDetail) null else it.detailRoute,
                        detailSongs = if (leaveDetail) emptyList() else it.detailSongs,
                    )
                }
                showEvent(if (target != null) "已删除歌单「${target.name}」" else "歌单已删除")
            }
        }
    }

    fun addSongToPlaylist(playlistId: String, song: Song) = addSongsToPlaylist(playlistId, listOf(song))

    /**
     * Adds one or many songs in one operation. Local playlists update in one
     * state write; signed-in cloud playlists add sequentially and mirror only
     * the tracks upstream confirmed.
     */
    fun addSongsToPlaylist(playlistId: String, songs: List<Song>) {
        val unique = songs.distinctBy { it.id }
        if (unique.isEmpty()) return
        val target = _state.value.library.playlists.firstOrNull { it.id == playlistId }
        if (target == null) {
            _state.update { it.copy(addToSong = null, addToSongs = emptyList()) }
            return
        }
        val existingIds = target.songs.map { it.id }.toSet()
        val toAdd = unique.filterNot { it.id in existingIds }
        val skipped = unique.size - toAdd.size
        if (toAdd.isEmpty()) {
            _state.update { it.copy(addToSong = null, addToSongs = emptyList()) }
            showToast("「${target.name}」中已有${if (unique.size == 1) "这首" else "所选"}歌曲")
            return
        }
        if (target.remoteListId != null && _state.value.account?.authenticated == true) {
            viewModelScope.launch {
                val remoteListId = target.remoteListId ?: return@launch
                val added = mutableListOf<Song>()
                try {
                    for (song in toAdd) {
                        api.cloudAddTrackToPlaylist(remoteListId, song)
                        added += song
                    }
                    val now = System.currentTimeMillis()
                    val next = _state.value.library.copy(
                        playlists = _state.value.library.playlists.map { playlist ->
                            if (playlist.id == playlistId) playlist.copy(
                                songs = playlist.songs + added.filterNot { song -> playlist.songs.any { it.id == song.id } },
                                updatedAt = now,
                                remoteSongCount = maxOf(playlist.remoteSongCount, playlist.songs.size + added.size),
                            ) else playlist
                        },
                    )
                    store.saveLibrary(next)
                    _state.update { it.copy(library = next, addToSong = null, addToSongs = emptyList()) }
                    showToast(playlistAddToast(target.name, added.size, skipped, cloud = true))
                } catch (error: Exception) {
                    if (added.isNotEmpty()) {
                        val now = System.currentTimeMillis()
                        val next = _state.value.library.copy(
                            playlists = _state.value.library.playlists.map { playlist ->
                                if (playlist.id == playlistId) playlist.copy(
                                    songs = playlist.songs + added.filterNot { song -> playlist.songs.any { it.id == song.id } },
                                    updatedAt = now,
                                    remoteSongCount = maxOf(playlist.remoteSongCount, playlist.songs.size + added.size),
                                ) else playlist
                            },
                        )
                        store.saveLibrary(next)
                        _state.update { it.copy(library = next) }
                    }
                    _state.update { it.copy(addToSong = null, addToSongs = emptyList()) }
                    if (isSessionExpired(error)) expireAccountSession()
                    else showEvent("添加失败：${(error as? ApiException)?.message ?: "请稍后重试"}")
                }
            }
            return
        }
        val now = System.currentTimeMillis()
        val next = _state.value.library.copy(
            playlists = _state.value.library.playlists.map { playlist ->
                if (playlist.id == playlistId) playlist.copy(songs = playlist.songs + toAdd, updatedAt = now) else playlist
            },
        )
        store.saveLibrary(next)
        _state.update { it.copy(library = next, addToSong = null, addToSongs = emptyList()) }
        showToast(playlistAddToast(target.name, toAdd.size, skipped, cloud = false))
    }

    private fun playlistAddToast(name: String, added: Int, skipped: Int, cloud: Boolean): String {
        val targetLabel = if (cloud) "酷狗歌单「$name」" else "「$name」"
        val base = if (added == 1) "已添加到$targetLabel" else "已添加 $added 首到$targetLabel"
        return if (skipped > 0) "$base，跳过 $skipped 首已存在歌曲" else base
    }

    /** Batch removal from a local or cloud playlist; undo restores the same songs. */
    fun removeSongsFromPlaylist(playlistId: String, songs: List<Song>) {
        val unique = songs.distinctBy { it.id }
        if (unique.isEmpty()) return
        val ids = unique.map { it.id }.toSet()
        val target = _state.value.library.playlists.firstOrNull { it.id == playlistId } ?: return
        if (target.remoteListId != null && _state.value.account?.authenticated == true) {
            viewModelScope.launch {
                val remoteListId = target.remoteListId ?: return@launch
                val removed = mutableListOf<Song>()
                try {
                    for (song in unique.filter { candidate -> target.songs.any { it.id == candidate.id } }) {
                        api.cloudRemoveTrackFromPlaylist(remoteListId, song)
                        removed += song
                    }
                    applyCloudPlaylistRemoval(playlistId, removed)
                    if (removed.isNotEmpty()) {
                        showUndoToast("已从酷狗歌单「${target.name}」移除 ${removed.size} 首") {
                            addSongsToPlaylist(playlistId, removed)
                        }
                    }
                } catch (error: Exception) {
                    if (removed.isNotEmpty()) applyCloudPlaylistRemoval(playlistId, removed)
                    if (isSessionExpired(error)) expireAccountSession()
                    else showEvent("移除失败：${(error as? ApiException)?.message ?: "请稍后重试"}")
                }
            }
            return
        }
        val removed = target.songs.filter { it.id in ids }
        if (removed.isEmpty()) return
        val now = System.currentTimeMillis()
        val next = _state.value.library.copy(
            playlists = _state.value.library.playlists.map { playlist ->
                if (playlist.id == playlistId) playlist.copy(songs = playlist.songs.filterNot { it.id in ids }, updatedAt = now) else playlist
            },
        )
        store.saveLibrary(next)
        _state.update { it.copy(library = next) }
        showUndoToast("已从歌单中移除 ${removed.size} 首") {
            addSongsToPlaylist(playlistId, removed)
        }
    }

    private fun applyCloudPlaylistRemoval(playlistId: String, removed: List<Song>) {
        if (removed.isEmpty()) return
        val removedIds = removed.map { it.id }.toSet()
        val now = System.currentTimeMillis()
        val next = _state.value.library.copy(
            playlists = _state.value.library.playlists.map { playlist ->
                if (playlist.id == playlistId) playlist.copy(
                    songs = playlist.songs.filterNot { it.id in removedIds },
                    updatedAt = now,
                    remoteSongCount = (playlist.remoteSongCount - removed.size).coerceAtLeast(playlist.songs.count { it.id !in removedIds }),
                ) else playlist
            },
        )
        store.saveLibrary(next)
        _state.update { it.copy(library = next) }
    }

    fun removeSongFromPlaylist(playlistId: String, song: Song) {
        val target = _state.value.library.playlists.firstOrNull { it.id == playlistId }
        if (target?.remoteListId != null && _state.value.account?.authenticated == true) {
            viewModelScope.launch {
                try {
                    val remoteListId = target.remoteListId ?: return@launch
                    api.cloudRemoveTrackFromPlaylist(remoteListId, song)
                    val now = System.currentTimeMillis()
                    val next = _state.value.library.copy(
                        playlists = _state.value.library.playlists.map { playlist ->
                            if (playlist.id == playlistId) playlist.copy(
                                songs = playlist.songs.filterNot { it.id == song.id },
                                updatedAt = now,
                                remoteSongCount = (playlist.remoteSongCount - 1).coerceAtLeast(playlist.songs.count { it.id != song.id }),
                            ) else playlist
                        },
                    )
                    store.saveLibrary(next)
                    _state.update { it.copy(library = next, selectedSong = null, selectedSongPlaylistId = null, songMenuAnchor = null) }
                    showUndoToast("已从酷狗歌单「${target.name}」移除") {
                        addSongToPlaylist(playlistId, song)
                    }
                } catch (error: Exception) {
                    _state.update { it.copy(selectedSong = null, selectedSongPlaylistId = null, songMenuAnchor = null) }
                    if (isSessionExpired(error)) expireAccountSession()
                    else showEvent("移除失败：${(error as? ApiException)?.message ?: "请稍后重试"}")
                }
            }
            return
        }
        val now = System.currentTimeMillis()
        val originalIndex = _state.value.library.playlists
            .firstOrNull { it.id == playlistId }
            ?.songs
            ?.indexOfFirst { it.id == song.id }
            ?.takeIf { it >= 0 }
            ?: 0
        val next = _state.value.library.copy(
            playlists = _state.value.library.playlists.map { playlist ->
                if (playlist.id == playlistId) playlist.copy(songs = playlist.songs.filterNot { it.id == song.id }, updatedAt = now) else playlist
            },
        )
        store.saveLibrary(next)
        _state.update { it.copy(library = next, selectedSong = null, selectedSongPlaylistId = null, songMenuAnchor = null) }
        showUndoToast("已从歌单中移除") {
            val currentPlaylist = _state.value.library.playlists.firstOrNull { it.id == playlistId } ?: return@showUndoToast
            if (currentPlaylist.songs.any { it.id == song.id }) return@showUndoToast
            val restored = currentPlaylist.songs.toMutableList().apply {
                add(originalIndex.coerceIn(0, size), song)
            }
            val restoreNow = System.currentTimeMillis()
            val restoredLibrary = _state.value.library.copy(
                playlists = _state.value.library.playlists.map { playlist ->
                    if (playlist.id == playlistId) playlist.copy(songs = restored, updatedAt = restoreNow) else playlist
                },
            )
            store.saveLibrary(restoredLibrary)
            _state.update { it.copy(library = restoredLibrary) }
            showToast("已恢复到歌单")
        }
    }

    private fun createCloudPlaylist(title: String, songs: List<Song>) {
        viewModelScope.launch {
            try {
                val beforeIds = api.accountPlaylists().filter { it.isOwnedEditable }.map { it.listId }.toSet()
                api.cloudCreatePlaylistOnly(title)
                var created: AccountPlaylist? = null
                var attempts = 0
                while (created == null && attempts < 15) {
                    attempts++
                    delay(800)
                    created = api.accountPlaylists().firstOrNull { it.isOwnedEditable && it.name == title && it.listId !in beforeIds }
                }
                val remote = created
                if (remote == null) {
                    showEvent("已提交创建请求，歌单可能仍在云端同步中，请稍后刷新账号资料库")
                    return@launch
                }
                val added = mutableListOf<Song>()
                var addError: String? = null
                if (songs.isNotEmpty()) {
                    try {
                        for (song in songs) {
                            api.cloudAddTrackToPlaylist(remote.listId, song)
                            added += song
                        }
                    } catch (error: Exception) {
                        addError = (error as? ApiException)?.message ?: "歌曲添加失败"
                    }
                }
                val now = System.currentTimeMillis()
                val mirror = LocalPlaylist(
                    id = "cloud:${remote.listId}",
                    name = title,
                    songs = added.toList(),
                    createdAt = now,
                    updatedAt = now,
                    remoteListId = remote.listId,
                    remoteType = 0,
                    remoteSource = remote.source,
                    remoteSongCount = added.size,
                    remoteListVer = remote.listVer,
                    remoteCoverUrl = remote.coverUrl,
                )
                val next = _state.value.library.copy(playlists = _state.value.library.playlists.filterNot { it.id == mirror.id } + mirror)
                store.saveLibrary(next)
                _state.update { it.copy(library = next) }
                showEvent(
                    when {
                        songs.isEmpty() -> "已在酷狗账号创建私有歌单「$title」"
                        added.size == songs.size -> if (songs.size == 1) "已创建云歌单「$title」并添加歌曲" else "已创建云歌单「$title」并添加 ${added.size} 首歌曲"
                        added.isNotEmpty() -> "已创建云歌单「$title」，已添加 ${added.size}/${songs.size} 首：${addError ?: "部分歌曲未加入"}"
                        else -> "已创建云歌单「$title」，但歌曲未加入：${addError ?: "请稍后手动添加"}"
                    },
                )
            } catch (error: Exception) {
                if (isSessionExpired(error)) expireAccountSession()
                else showEvent("创建云歌单失败：${(error as? ApiException)?.message ?: "请稍后重试"}")
            }
        }
    }

    private fun deleteCloudPlaylist(target: LocalPlaylist) {
        val remoteId = target.remoteListId ?: return
        viewModelScope.launch {
            try {
                api.cloudDeletePlaylist(remoteId, 0)
                val next = _state.value.library.copy(playlists = _state.value.library.playlists.filterNot { it.id == target.id })
                store.saveLibrary(next)
                val route = _state.value.detailRoute
                val leaveDetail = route is DetailRoute.Local && route.playlistId == target.id
                _state.update {
                    it.copy(
                        library = next,
                        detailRoute = if (leaveDetail) null else it.detailRoute,
                        detailSongs = if (leaveDetail) emptyList() else it.detailSongs,
                        detailLoading = if (leaveDetail) false else it.detailLoading,
                        detailError = if (leaveDetail) null else it.detailError,
                    )
                }
                showEvent("已从酷狗账号删除歌单「${target.name}」")
            } catch (error: Exception) {
                if (isSessionExpired(error)) expireAccountSession()
                else showEvent("删除云歌单失败：${(error as? ApiException)?.message ?: "请稍后重试"}")
            }
        }
    }

    /** Renames a cloud playlist through the verified modify_list write, then mirrors the real name. */
    private fun renameCloudPlaylist(target: LocalPlaylist, title: String) {
        val remoteId = target.remoteListId ?: return
        viewModelScope.launch {
            try {
                val fresh = runCatching { api.accountPlaylists().firstOrNull { it.listId == remoteId } }.getOrNull()
                val ver = fresh?.listVer ?: target.remoteListVer
                api.cloudRenamePlaylist(remoteId, ver, title)
                val now = System.currentTimeMillis()
                val next = _state.value.library.copy(
                    playlists = _state.value.library.playlists.map {
                        if (it.id == target.id) {
                            it.copy(name = title, updatedAt = now, remoteListVer = fresh?.listVer ?: it.remoteListVer)
                        } else {
                            it
                        }
                    },
                )
                store.saveLibrary(next)
                val route = _state.value.detailRoute
                _state.update {
                    it.copy(
                        library = next,
                        detailRoute = if (route is DetailRoute.Local && route.playlistId == target.id) route.copy(title = title) else it.detailRoute,
                    )
                }
                showEvent("云歌单已重命名为「$title」")
            } catch (error: Exception) {
                if (isSessionExpired(error)) expireAccountSession()
                else showEvent("云歌单重命名失败：${(error as? ApiException)?.message ?: "请稍后重试"}")
            }
        }
    }

    /**
     * Moves a track up/down/to-top inside a playlist. Local playlists reorder
     * in place; cloud playlists write ascending sorts upstream first and only
     * update the mirror from the refreshed server order.
     */
    fun moveSongInPlaylist(playlistId: String, song: Song, move: String) {
        val playlist = _state.value.library.playlists.firstOrNull { it.id == playlistId } ?: return
        val songs = playlist.songs
        val index = songs.indexOfFirst { it.id == song.id }
        if (index < 0) return
        val targetIndex = when (move) {
            "up" -> index - 1
            "down" -> index + 1
            "top" -> 0
            else -> index
        }
        if (targetIndex !in songs.indices || targetIndex == index) {
            showEvent(
                when (move) {
                    "top", "up" -> "已经是第一首了"
                    "down" -> "已经是最后一首了"
                    else -> "无法移动"
                },
            )
            return
        }
        val reordered = songs.toMutableList().apply { add(targetIndex, removeAt(index)) }
        val now = System.currentTimeMillis()
        val remoteId = playlist.remoteListId
        if (remoteId == null) {
            val next = _state.value.library.copy(
                playlists = _state.value.library.playlists.map {
                    if (it.id == playlistId) it.copy(songs = reordered, updatedAt = now) else it
                },
            )
            store.saveLibrary(next)
            _state.update { it.copy(library = next) }
            showEvent(
                when (move) {
                    "top" -> "已置顶"
                    "up" -> "已上移"
                    else -> "已下移"
                },
            )
            return
        }
        if (_state.value.account?.authenticated != true) {
            showEvent("请先登录酷狗账号，再调整云歌单顺序")
            return
        }
        viewModelScope.launch {
            try {
                val after = api.cloudMovePlaylistTrack(remoteId, song.hash, move, playlist.remoteType)
                val freshSongs = after.ifEmpty { reordered }
                val next = _state.value.library.copy(
                    playlists = _state.value.library.playlists.map {
                        if (it.id == playlistId) {
                            it.copy(
                                songs = freshSongs,
                                updatedAt = now,
                                remoteSongCount = maxOf(it.remoteSongCount, freshSongs.size),
                            )
                        } else {
                            it
                        }
                    },
                )
                store.saveLibrary(next)
                _state.update { it.copy(library = next) }
                showEvent(
                    when (move) {
                        "top" -> "已置顶"
                        "up" -> "已上移"
                        else -> "已下移"
                    },
                )
            } catch (error: Exception) {
                if (isSessionExpired(error)) expireAccountSession()
                else showEvent("调整顺序失败：${(error as? ApiException)?.message ?: "请稍后重试"}")
            }
        }
    }

    // ------------------------------------------------------------------
    // Personal listening archive and official account library
    // ------------------------------------------------------------------

    private fun refreshLocalArchive() {
        val summary = runCatching {
            val raw = LocalListeningAggregator.summarize(listeningArchive.rows())
            LocalListeningAggregator.attachCovers(raw, localCoverLookup())
        }.getOrDefault(LocalArchiveSummary())
        _state.update { it.copy(personal = it.personal.copy(local = summary)) }
        backfillLocalArchiveCovers(summary.topSongs)
    }

    /**
     * Older local rows may have been recorded without artwork. Resolve those
     * through the same strict official-search matcher used for library rows,
     * persist only real HTTPS covers back onto the local archive rows and
     * refresh the visible summary once they land.
     */
    private fun backfillLocalArchiveCovers(stats: List<LocalSongStat>) {
        val missing = stats.filter {
            !it.coverUrl.startsWith("https://") &&
                it.hash.isNotBlank() &&
                it.title.isNotBlank() &&
                it.artist.isNotBlank() &&
                it.artist != "未知歌手"
        }.distinctBy { it.hash.uppercase(Locale.ROOT) }
            .filter { localArchiveCoverInFlight.add(it.hash.uppercase(Locale.ROOT)) }
        if (missing.isEmpty()) return
        val targets = missing.map { stat ->
            val key = stat.hash.uppercase(Locale.ROOT)
            Song(
                id = "local_$key",
                title = stat.title,
                artist = stat.artist,
                album = "",
                hash = stat.hash,
                coverUrl = "",
                durationMs = 0L,
                audioId = "",
                albumId = "",
            )
        }
        viewModelScope.launch {
            try {
                val resolved = runCatching { api.resolveMissingCovers(targets) }.getOrDefault(emptyMap())
                var changed = false
                for (stat in missing) {
                    val key = stat.hash.uppercase(Locale.ROOT)
                    val cover = resolved[key] ?: resolved["local_$key"] ?: continue
                    if (cover.startsWith("https://")) {
                        listeningArchive.updateCover(stat.songId, cover)
                        changed = true
                    }
                }
                if (changed) {
                    refreshLocalArchive()
                    val urls = resolved.values.filter { it.startsWith("https://") }.distinct()
                    if (urls.isNotEmpty()) AppleArtLoader.prefetch(urls, AppleArtLoader.PREFETCH_SMALL_SIZE)
                }
            } finally {
                missing.forEach { localArchiveCoverInFlight.remove(it.hash.uppercase(Locale.ROOT)) }
            }
        }
    }

    /** Public artwork lookup from the device library only; never hits the network. */
    private fun localCoverLookup(): Map<String, String> {
        val library = runCatching { store.loadLibrary() }.getOrNull() ?: return emptyMap()
        val covers = HashMap<String, String>()
        fun add(song: Song) {
            val cover = song.coverUrl
            if (cover.startsWith("http") && song.hash.isNotBlank()) {
                covers.putIfAbsent(song.hash.uppercase(Locale.ROOT), cover)
            }
        }
        library.recents.forEach { add(it.song) }
        library.favorites.forEach(::add)
        library.playlists.forEach { playlist -> playlist.songs.forEach(::add) }
        return covers
    }

    fun openPersonalCenter() {
        _state.update { it.copy(personal = it.personal.copy(open = true, notice = null)) }
        refreshLocalArchive()
        if (_state.value.account?.authenticated == true) {
            refreshOfficialListening()
            if (!_state.value.personal.syncLoading) syncAccountLibrary()
        }
    }

    fun closePersonalCenter() {
        personalJob?.cancel()
        _state.update {
            it.copy(
                personal = it.personal.copy(
                    open = false,
                    officialRankingOpen = false,
                    officialLoading = false,
                ),
            )
        }
    }

    /** Opens the complete cumulative board already loaded by the profile. No extra request or invented rows. */
    fun openOfficialRanking() {
        if (_state.value.personal.official?.allTime?.songs.isNullOrEmpty()) return
        _state.update { it.copy(personal = it.personal.copy(officialRankingOpen = true)) }
    }

    fun closeOfficialRanking() {
        _state.update { it.copy(personal = it.personal.copy(officialRankingOpen = false)) }
    }

    fun refreshPersonalCenter() {
        refreshLocalArchive()
        if (_state.value.account?.authenticated == true) {
            refreshOfficialListening()
            syncAccountLibrary()
        }
    }

    fun refreshOfficialListening() {
        if (_state.value.account?.authenticated != true) return
        personalJob?.cancel()
        _state.update { it.copy(personal = it.personal.copy(officialLoading = true)) }
        personalJob = viewModelScope.launch {
            var grade: OfficialGrade? = null
            var gradeError: String? = null
            var weekly: OfficialRanking? = null
            var allTime: OfficialRanking? = null
            var rankingError: String? = null
            try {
                grade = api.officialGrade()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (isSessionExpired(error)) {
                    expireAccountSession()
                    return@launch
                }
                gradeError = (error as? ApiException)?.message ?: "官方听歌等级暂时不可用"
            }
            try {
                weekly = api.officialListenRanking(0)
                allTime = api.officialListenRanking(1)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (isSessionExpired(error)) {
                    expireAccountSession()
                    return@launch
                }
                rankingError = (error as? ApiException)?.message ?: "官方听歌排行暂时不可用"
            }
            val snapshot = OfficialListening(grade, gradeError, weekly, allTime, rankingError, System.currentTimeMillis())
            _state.update { it.copy(personal = it.personal.copy(official = snapshot, officialLoading = false)) }
        }
    }

    /**
     * Reads the real account's playlists and likes. On the first sync, likes and
     * playlists that only existed in WuKu's local library are uploaded to
     * the signed-in account; after that, the official lists are authoritative.
     */
    fun syncAccountLibrary() {
        if (_state.value.account?.authenticated != true) return
        if (librarySyncJob?.isActive == true) return
        librarySyncJob = viewModelScope.launch {
            val syncStartedAt = System.currentTimeMillis()
            _state.update { it.copy(personal = it.personal.copy(syncLoading = true, syncError = null)) }
            var uploadedFavorites = 0
            var uploadedPlaylists = 0
            try {
                val hadOfficialCache = store.cloudLibrarySyncedAt() > 0L
                var lists = api.accountPlaylists()
                val likedId = lists.firstOrNull { it.isLiked }?.listId
                if (!likedId.isNullOrBlank()) cachedLikedListId = likedId
                var favorites = if (likedId != null) api.accountPlaylistTracks(likedId) else emptyList()
                val failedFavorites = mutableListOf<Song>()
                if (!hadOfficialCache) {
                    val officialKeys = favorites.map(::favoriteSongKey).toHashSet()
                    for (song in _state.value.library.favorites) {
                        if (favoriteSongKey(song) in officialKeys) continue
                        try {
                            if (likedId == null) throw ApiException("账号中未找到「我喜欢」歌单", "LIKED_PLAYLIST_MISSING", 404)
                            api.cloudAddTrackToPlaylist(likedId, song)
                            favorites = listOf(song) + favorites
                            officialKeys += favoriteSongKey(song)
                            uploadedFavorites++
                        } catch (_: Exception) {
                            failedFavorites += song
                        }
                    }
                }
                var working = _state.value.library
                val knownOfficialIds = lists.filter { it.isOwnedEditable }.map { it.listId }.toMutableSet()
                for (local in working.playlists.filter { it.remoteListId == null }) {
                    // Only migrate when every track carries the identity needed by the write API.
                    val identitiesReady = local.songs.all { song ->
                        song.hash.isNotBlank() && (song.albumId.toLongOrNull() ?: 0L) > 0L && (song.audioId.toLongOrNull() ?: 0L) > 0L
                    }
                    if (!identitiesReady) continue
                    var created: AccountPlaylist? = null
                    try {
                        api.cloudCreatePlaylistOnly(local.name)
                        var attempts = 0
                        while (created == null && attempts < 12) {
                            attempts++
                            delay(800)
                            val fresh = api.accountPlaylists()
                            created = fresh.firstOrNull { it.isOwnedEditable && it.name == local.name && it.listId !in knownOfficialIds }
                        }
                        val newList = created ?: continue
                        knownOfficialIds += newList.listId
                        val added = mutableListOf<Song>()
                        for (song in local.songs) {
                            runCatching { api.cloudAddTrackToPlaylist(newList.listId, song) }.onSuccess { added += song }
                        }
                        val mirrored = LocalPlaylist(
                            id = "cloud:${newList.listId}",
                            name = local.name,
                            songs = added,
                            createdAt = local.createdAt,
                            updatedAt = System.currentTimeMillis(),
                            remoteListId = newList.listId,
                            remoteType = 0,
                            remoteSource = newList.source,
                            remoteSongCount = added.size,
                            remoteListVer = newList.listVer,
                            remoteCoverUrl = newList.coverUrl,
                        )
                        working = working.copy(playlists = working.playlists.map { if (it.id == local.id) mirrored else it })
                        store.saveLibrary(working)
                        _state.update { it.copy(library = working) }
                        uploadedPlaylists++
                    } catch (_: Exception) {
                        // Leave the local-only copy intact; a later refresh retries it.
                    }
                }
                lists = api.accountPlaylists()
                val owned = lists.filter { it.isOwnedEditable }
                val cachedByRemote = working.playlists.filter { it.remoteListId != null }.associateBy { it.remoteListId }
                val now = System.currentTimeMillis()
                val mirroredOwned = owned.map { remote ->
                    val cached = cachedByRemote[remote.listId]
                    LocalPlaylist(
                        id = "cloud:${remote.listId}",
                        name = remote.name,
                        songs = cached?.songs.orEmpty(),
                        createdAt = cached?.createdAt ?: now,
                        updatedAt = now,
                        remoteListId = remote.listId,
                        remoteType = remote.type,
                        remoteSource = remote.source,
                        remoteSongCount = maxOf(remote.songCount, cached?.songs?.size ?: 0),
                        remoteListVer = remote.listVer,
                        remoteCoverUrl = remote.coverUrl,
                    )
                }
                // A logout/expiry can land while the last network read was in
                // flight; never write the old account's library back afterwards.
                if (_state.value.account?.authenticated != true) return@launch
                val latestLibrary = _state.value.library
                val pendingLocal = latestLibrary.playlists.filter { it.remoteListId == null }
                val mergedFavorites = mergeSyncedFavorites(favorites + failedFavorites, syncStartedAt)
                val nextLibrary = latestLibrary.copy(
                    favorites = mergedFavorites,
                    playlists = mirroredOwned + pendingLocal,
                )
                store.saveLibrary(nextLibrary)
                store.markCloudLibrarySynced(now)
                _state.update {
                    it.copy(
                        library = nextLibrary,
                        personal = it.personal.copy(
                            syncLoading = false,
                            syncError = null,
                            lastLibrarySyncAt = now,
                            collected = lists.filter { entry -> entry.isCollectedPlaylist },
                            collectedAlbums = lists.filter { entry -> entry.isCollectedAlbum },
                            lastSyncUploadedFavorites = uploadedFavorites,
                            lastSyncUploadedPlaylists = uploadedPlaylists,
                        ),
                    )
                }
                if (uploadedFavorites > 0 || uploadedPlaylists > 0) {
                    showEvent("已同步本机资料：喜爱 $uploadedFavorites 首、歌单 $uploadedPlaylists 张")
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (isSessionExpired(error)) {
                    expireAccountSession()
                    return@launch
                }
                val message = (error as? ApiException)?.message ?: "账号资料库同步失败，请稍后重试"
                _state.update { it.copy(personal = it.personal.copy(syncLoading = false, syncError = message)) }
            }
        }
    }

    /** Opens a collected account playlist in the same unified detail page as every other playlist. */
    fun openCollectedPlaylist(playlist: AccountPlaylist) {
        setDetail(DetailRoute.CollectedPlaylist(playlist))
    }

    /** Opens a collected album through the shared album detail page using its real album id. */
    fun openCollectedAlbum(album: AccountPlaylist) {
        val albumId = album.collectedAlbumId.trim()
        if (albumId.isBlank() || albumId.toLongOrNull() == null) {
            showEvent("这张收藏专辑缺少有效的专辑标识，请稍后刷新收藏后重试")
            return
        }
        openAlbum(
            AlbumSummary(
                id = albumId,
                title = album.name,
                artist = "",
                coverUrl = album.coverUrl,
                songCount = album.songCount,
                publishDate = "",
            ),
        )
    }

    fun playCollectedPlaylist(title: String, songs: List<Song>, index: Int = 0, shuffle: Boolean = false) {
        if (songs.isEmpty()) return
        if (shuffle) playShuffled(songs, title) else playQueue(songs, index, title)
    }

    /**
     * Saves the complete real daily batch as one private playlist.
     *
     * Guest: a normal local playlist. Signed in: a private KuGou cloud playlist
     * plus WuKu's local mirror, using the same verified single-track write
     * primitives as ordinary playlist creation. A partial cloud failure keeps
     * the created playlist and its successfully added songs; the same 收藏
     * action retries only the missing tracks. This never fabricates a remote
     * playlist id and never removes tracks that were already saved.
     */
    fun collectDailyPlaylist() {
        val snapshot = _state.value
        val songs = snapshot.detailSongs.ifEmpty { snapshot.daily?.items.orEmpty() }.distinctBy { it.id }
        if (songs.isEmpty()) {
            showEvent("今日推荐还没有可收藏的歌曲")
            return
        }
        if (snapshot.dailyCollecting) return
        val title = dailyCollectionTitle(snapshot.daily?.date.orEmpty())
        val existing = dailyCollectionPlaylist(snapshot.daily?.date.orEmpty(), snapshot.library.playlists)
        if (dailyCollectionComplete(songs, existing)) {
            showEvent("本期每日推荐已收藏在歌单「${existing?.name ?: title}」")
            return
        }
        if (existing != null && (existing.remoteListId == null || snapshot.account?.authenticated != true)) {
            showEvent("已有同名歌单「${existing.name}」，请先处理原歌单后再收藏")
            return
        }
        _state.update { it.copy(dailyCollecting = true) }
        viewModelScope.launch {
            try {
                if (_state.value.account?.authenticated == true) {
                    if (existing?.remoteListId != null) {
                        resumeDailyPlaylistInCloud(existing, songs)
                    } else {
                        createDailyPlaylistInCloud(title, songs)
                    }
                } else {
                    val now = System.currentTimeMillis()
                    val playlist = LocalPlaylist(
                        id = UUID.randomUUID().toString(),
                        name = title,
                        songs = songs,
                        createdAt = now,
                        updatedAt = now,
                    )
                    val latest = _state.value.library
                    val next = latest.copy(playlists = latest.playlists + playlist)
                    store.saveLibrary(next)
                    _state.update { it.copy(library = next) }
                    showEvent("已收藏到本机歌单「$title」，共 ${songs.size} 首")
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (isSessionExpired(error)) expireAccountSession()
                else showEvent("收藏每日推荐失败：${(error as? ApiException)?.message ?: "请稍后重试"}")
            } finally {
                _state.update { it.copy(dailyCollecting = false) }
            }
        }
    }

    /**
     * Cancels a complete daily collection: guests remove the local playlist,
     * signed-in accounts delete the private cloud playlist created for this
     * batch and its local mirror through the verified delete write. State only
     * changes after the cloud delete succeeds.
     */
    fun uncollectDailyPlaylist() {
        val snapshot = _state.value
        val songs = snapshot.detailSongs.ifEmpty { snapshot.daily?.items.orEmpty() }.distinctBy { it.id }
        val existing = dailyCollectionPlaylist(snapshot.daily?.date.orEmpty(), snapshot.library.playlists)
        val title = existing?.name ?: dailyCollectionTitle(snapshot.daily?.date.orEmpty())
        if (existing == null || !dailyCollectionComplete(songs, existing)) {
            showEvent("当前每日推荐还没有收藏")
            return
        }
        if (snapshot.dailyCollecting) return
        val remoteListId = existing.remoteListId
        if (remoteListId != null) {
            if (snapshot.account?.authenticated != true) {
                showEvent("请先登录酷狗账号，再取消收藏云歌单")
                return
            }
            _state.update { it.copy(dailyCollecting = true) }
            viewModelScope.launch {
                try {
                    api.cloudDeletePlaylist(remoteListId, 0)
                    val next = _state.value.library.copy(
                        playlists = _state.value.library.playlists.filterNot { it.id == existing.id },
                    )
                    store.saveLibrary(next)
                    _state.update { it.copy(library = next) }
                    showEvent("已取消收藏「$title」")
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    if (isSessionExpired(error)) expireAccountSession()
                    else showEvent("取消收藏失败：${(error as? ApiException)?.message ?: "请稍后重试"}")
                } finally {
                    _state.update { it.copy(dailyCollecting = false) }
                }
            }
            return
        }
        val next = snapshot.library.copy(playlists = snapshot.library.playlists.filterNot { it.id == existing.id })
        store.saveLibrary(next)
        _state.update { it.copy(library = next) }
        showEvent("已取消收藏「$title」")
    }

    private suspend fun createDailyPlaylistInCloud(title: String, songs: List<Song>) {
        showEvent("正在把本期 ${songs.size} 首收藏为私有云歌单…")
        val beforeIds = api.accountPlaylists().filter { it.isOwnedEditable }.map { it.listId }.toSet()
        api.cloudCreatePlaylistOnly(title)
        var created: AccountPlaylist? = null
        var attempts = 0
        while (created == null && attempts < 15) {
            attempts++
            delay(if (attempts == 1) 300L else 600L)
            created = api.accountPlaylists().firstOrNull {
                it.isOwnedEditable && it.name == title && it.listId !in beforeIds
            }
        }
        val remote = created
        if (remote == null) {
            showEvent("已提交收藏请求，云歌单可能仍在同步中，请稍后刷新资料库")
            return
        }
        val added = addDailyTracks(remote.listId, songs)
        val now = System.currentTimeMillis()
        val mirror = LocalPlaylist(
            id = "cloud:${remote.listId}",
            name = title,
            songs = added,
            createdAt = now,
            updatedAt = now,
            remoteListId = remote.listId,
            remoteType = 0,
            remoteSource = remote.source,
            remoteSongCount = added.size,
            remoteListVer = remote.listVer,
            remoteCoverUrl = remote.coverUrl,
        )
        saveDailyMirror(mirror)
        showDailyCloudResult(title, added.size, songs.size)
    }

    private suspend fun resumeDailyPlaylistInCloud(target: LocalPlaylist, songs: List<Song>) {
        val remoteListId = target.remoteListId ?: return
        showEvent("正在继续收藏本期歌曲到「${target.name}」…")
        val pending = songs.filterNot { song -> target.songs.any { it.id == song.id } }
        val added = addDailyTracks(remoteListId, pending)
        val merged = (target.songs + added).distinctBy { it.id }
        saveDailyMirror(
            target.copy(
                songs = merged,
                updatedAt = System.currentTimeMillis(),
                remoteSongCount = maxOf(target.remoteSongCount, merged.size),
            ),
        )
        showDailyCloudResult(target.name, merged.count { saved -> songs.any { it.id == saved.id } }, songs.size)
    }

    /**
     * One real upstream add per missing track, at most [DAILY_ADD_CONCURRENCY]
     * requests in flight at once so a 60-song batch no longer takes 60 serial
     * round trips; failures stay missing for an explicit retry.
     */
    private suspend fun addDailyTracks(listId: String, songs: List<Song>): List<Song> = coroutineScope {
        if (songs.isEmpty()) return@coroutineScope emptyList()
        val confirmed = BooleanArray(songs.size)
        val nextIndex = AtomicInteger(0)
        val workers = List(minOf(DAILY_ADD_CONCURRENCY, songs.size)) {
            launch(Dispatchers.IO) {
                while (true) {
                    val index = nextIndex.getAndIncrement()
                    if (index >= songs.size) break
                    confirmed[index] = try {
                        api.cloudAddTrackToPlaylist(listId, songs[index])
                        true
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        // Continue with the remaining real tracks; report the exact partial total below.
                        false
                    }
                }
            }
        }
        workers.joinAll()
        songs.filterIndexed { index, _ -> confirmed[index] }
    }

    private fun saveDailyMirror(mirror: LocalPlaylist) {
        val latest = _state.value.library
        val next = latest.copy(playlists = latest.playlists.filterNot { it.id == mirror.id } + mirror)
        store.saveLibrary(next)
        _state.update { it.copy(library = next) }
    }

    private fun showDailyCloudResult(title: String, saved: Int, total: Int) {
        showEvent(
            when {
                saved >= total -> "已收藏整期到酷狗私有云歌单「$title」，共 $saved 首"
                saved == 0 -> "云歌单「$title」已创建，歌曲暂未加入，可再次点收藏重试"
                else -> "已收藏 $saved/$total 首到云歌单「$title」，再次点收藏可补齐其余 ${total - saved} 首"
            },
        )
    }

    fun collectRemotePlaylist(playlist: Playlist) {
        if (_state.value.account?.authenticated != true) {
            showEvent("请先登录酷狗账号，再收藏歌单")
            return
        }
        val gid = playlist.id
        if (gid in _state.value.collectPendingGids) return
        _state.update { it.copy(collectPendingGids = it.collectPendingGids + gid) }
        viewModelScope.launch {
            try {
                api.cloudCollectPlaylist(playlist)
                // Reflect the confirmed upstream write as soon as the account
                // list shows it; short backoff replaces the fixed 1.2s wait
                // plus a full library sync that made the button look stuck.
                var confirmed = false
                var attempts = 0
                while (!confirmed && attempts < 5) {
                    if (attempts > 0) delay(350L * attempts)
                    attempts++
                    val lists = runCatching { api.accountPlaylists() }.getOrNull() ?: continue
                    if (lists.any { it.gid == gid || it.sourceGid == gid }) {
                        _state.update { state ->
                            state.copy(
                                personal = state.personal.copy(
                                    collected = lists.filter { entry -> entry.isCollectedPlaylist },
                                    collectedAlbums = lists.filter { entry -> entry.isCollectedAlbum },
                                ),
                            )
                        }
                        confirmed = true
                    }
                }
                if (confirmed) {
                    showEvent("已收藏到酷狗账号")
                } else {
                    runCatching { refreshAccountCollections() }
                    showEvent("已提交收藏请求，正在刷新资料库…")
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (isSessionExpired(error)) expireAccountSession()
                else showEvent((error as? ApiException)?.message ?: "收藏歌单失败")
            } finally {
                _state.update { it.copy(collectPendingGids = it.collectPendingGids - gid) }
            }
        }
    }

    /** Cancels a remote playlist collection using its real account list entry. */
    fun uncollectRemotePlaylist(playlist: Playlist) {
        if (_state.value.account?.authenticated != true) {
            showEvent("请先登录酷狗账号，再取消收藏歌单")
            return
        }
        val entry = _state.value.personal.collected.firstOrNull { it.gid == playlist.id || it.sourceGid == playlist.id }
        if (entry == null) {
            showEvent("当前账号收藏中未找到这张歌单，正在刷新…")
            viewModelScope.launch { runCatching { refreshAccountCollections() } }
            return
        }
        uncollectAccountList(entry, leaveDetail = false)
    }

    /** Cancels a collection opened from the account's collected list; leaves the now-empty detail page. */
    fun uncollectCollectedPlaylist(entry: AccountPlaylist) {
        if (_state.value.account?.authenticated != true) {
            showEvent("请先登录酷狗账号，再取消收藏歌单")
            return
        }
        uncollectAccountList(entry, leaveDetail = true)
    }

    /** Collects an album into the signed-in account; state refreshes only after upstream succeeds. */
    fun collectAlbum(album: AlbumSummary) {
        if (_state.value.account?.authenticated != true) {
            showEvent("请先登录酷狗账号，再收藏专辑")
            return
        }
        viewModelScope.launch {
            try {
                api.cloudCollectAlbum(album)
                showEvent("已收藏专辑「${album.title}」到酷狗账号")
                refreshAccountCollections()
            } catch (error: Exception) {
                if (isSessionExpired(error)) expireAccountSession()
                else showEvent("收藏专辑失败：${(error as? ApiException)?.message ?: "请稍后重试"}")
            }
        }
    }

    /** Cancels album collection using the matched account entry (source=2). */
    fun uncollectAlbum(album: AlbumSummary) {
        if (_state.value.account?.authenticated != true) {
            showEvent("请先登录酷狗账号，再取消收藏专辑")
            return
        }
        val entry = _state.value.personal.collectedAlbums.firstOrNull { it.collectedAlbumId == album.id }
        if (entry == null) {
            showEvent("当前账号收藏中未找到这张专辑，正在刷新…")
            viewModelScope.launch { runCatching { refreshAccountCollections() } }
            return
        }
        uncollectAccountList(entry, leaveDetail = false)
    }

    private fun uncollectAccountList(entry: AccountPlaylist, leaveDetail: Boolean) {
        viewModelScope.launch {
            try {
                api.cloudDeletePlaylist(entry.listId, entry.type)
                showEvent(if (entry.isCollectedAlbum) "已取消收藏专辑「${entry.name}」" else "已取消收藏歌单「${entry.name}」")
                runCatching { refreshAccountCollections() }
                if (leaveDetail) backFromDetail()
            } catch (error: Exception) {
                if (isSessionExpired(error)) expireAccountSession()
                else showEvent("取消收藏失败：${(error as? ApiException)?.message ?: "请稍后重试"}")
            }
        }
    }

    /** Re-reads the account's collected playlists/albums after a collection write. */
    private suspend fun refreshAccountCollections() {
        val lists = api.accountPlaylists()
        lists.firstOrNull { it.isLiked && it.listId.isNotBlank() }?.let { cachedLikedListId = it.listId }
        _state.update {
            it.copy(
                personal = it.personal.copy(
                    collected = lists.filter { entry -> entry.isCollectedPlaylist },
                    collectedAlbums = lists.filter { entry -> entry.isCollectedAlbum },
                ),
            )
        }
    }

    /** Loads the account's followed-artist ids so the artist page can show the real follow state. */
    private fun refreshFollowedArtists() {
        if (_state.value.account?.authenticated != true) return
        followArtistsJob?.cancel()
        followArtistsJob = viewModelScope.launch {
            try {
                val ids = api.cloudFollowedArtistIds()
                _state.update { it.copy(followedArtistIds = ids, followedArtistsLoaded = true) }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (isSessionExpired(error)) expireAccountSession()
            }
        }
    }

    /** Follows/unfollows the artist page's artist; the UI updates only after the write succeeds. */
    fun toggleArtistFollow(artistId: String) {
        val id = artistId.trim()
        if (id.isEmpty()) return
        if (_state.value.account?.authenticated != true) {
            showEvent("请先登录酷狗账号，再关注歌手")
            return
        }
        if (id in _state.value.followPendingArtistIds) return
        val currentlyFollowed = id in _state.value.followedArtistIds
        _state.update { it.copy(followPendingArtistIds = it.followPendingArtistIds + id) }
        viewModelScope.launch {
            try {
                api.cloudSetArtistFollow(id, !currentlyFollowed)
                _state.update {
                    it.copy(
                        followedArtistIds = if (currentlyFollowed) it.followedArtistIds - id else it.followedArtistIds + id,
                        followPendingArtistIds = it.followPendingArtistIds - id,
                    )
                }
                showEvent(if (currentlyFollowed) "已取消关注歌手" else "已关注歌手")
            } catch (error: Exception) {
                _state.update { it.copy(followPendingArtistIds = it.followPendingArtistIds - id) }
                if (isSessionExpired(error)) expireAccountSession()
                else showEvent("关注操作失败：${(error as? ApiException)?.message ?: "请稍后重试"}")
            }
        }
    }

    fun setCloudSync(enabled: Boolean) {
        val next = _state.value.settings.copy(cloudSync = enabled)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
        showEvent(if (enabled) "云同步已开启" else "云同步已关闭")
    }

    fun clearLocalListeningArchive() {
        listeningArchive.clear()
        refreshLocalArchive()
        showEvent("已清空本机收听记录")
    }

    fun remindClearLocalLongPress() = showEvent("长按 5 秒清空本机记录")

    // ------------------------------------------------------------------
    // Settings and transient messages
    // ------------------------------------------------------------------

    fun openSettings() {
        _state.update { it.copy(settingsOpen = true, settingsTab = 0) }
        refreshArtworkCacheStats()
    }
    fun closeSettings() = _state.update { it.copy(settingsOpen = false) }

    /** Measures the real on-disk cover cache; never fabricates a size. */
    fun refreshArtworkCacheStats() {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) { ArtworkCacheManager.diskBytes(getApplication()) }
            _state.update { current ->
                current.copy(artworkCache = current.artworkCache.copy(diskBytes = bytes, loaded = true))
            }
        }
    }

    /** Clears only the public cover caches (memory + disk); no credential or archive is touched. */
    fun clearArtworkCache() {
        if (_state.value.artworkCache.clearing) return
        _state.update { it.copy(artworkCache = it.artworkCache.copy(clearing = true)) }
        viewModelScope.launch {
            val app = getApplication<Application>()
            val (before, remaining) = withContext(Dispatchers.IO) {
                val before = ArtworkCacheManager.diskBytes(app)
                ArtworkCacheManager.clear(app)
                before to ArtworkCacheManager.diskBytes(app)
            }
            _state.update {
                it.copy(
                    artworkCache = it.artworkCache.copy(diskBytes = remaining, loaded = true, clearing = false),
                )
            }
            val freed = (before - remaining).coerceAtLeast(0L)
            showEvent(
                if (freed > 0L) "已清除封面缓存，释放 ${formatCacheBytes(freed)}" else "已清除封面缓存",
            )
        }
    }
    fun selectSettingsTab(index: Int) = _state.update { if (it.settingsTab == index) it else it.copy(settingsTab = index) }

    /** Quick panel from the player's Aa pill; the lyrics stay visible behind it. */
    fun openLyricAppearance() = _state.update {
        it.copy(
            lyricSheetOpen = true,
            playback = it.playback.copy(queueOpen = false),
            queueAnchor = null,
            sleepTimerAnchor = null,
            qualityAnchor = null,
        )
    }

    fun closeLyricAppearance() = _state.update {
        it.copy(lyricSheetOpen = false)
    }

    fun resetLyricAppearance() {
        val next = _state.value.settings.copy(
            lyricSize = LyricSize.STANDARD,
            lyricWeight = LyricWeight.BOLD,
            lyricAlignment = LyricAlignment.CENTER,
            lyricMotionStyle = LyricMotionStyle.WORD,
            lyricTranslation = true,
            lyricOffsetMs = 0L,
        )
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
    }

    fun setQuality(quality: PlaybackQuality) {
        cancelPendingQualitySwitch()
        val next = _state.value.settings.copy(quality = quality)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
        showEvent("已设为「${quality.label}」音质")
    }

    fun setAppearance(appearance: AppleAppearance) {
        val next = _state.value.settings.copy(appearance = appearance)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
    }

    fun setLiveMotion(enabled: Boolean) {
        val next = _state.value.settings.copy(liveMotion = enabled)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
        showEvent(if (enabled) "动态氛围已开启" else "动态氛围已关闭")
    }

    fun setGlassBlur(enabled: Boolean) {
        val next = _state.value.settings.copy(glassBlur = enabled)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
        showEvent(if (enabled) "液态玻璃已开启" else "液态玻璃已关闭")
    }

    fun setLyricSize(size: LyricSize) {
        val next = _state.value.settings.copy(lyricSize = size)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
    }

    fun setLyricWeight(weight: LyricWeight) {
        val next = _state.value.settings.copy(lyricWeight = weight)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
    }

    fun setLyricAlignment(alignment: LyricAlignment) {
        val next = _state.value.settings.copy(lyricAlignment = alignment)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
    }

    fun setLyricMotionStyle(style: LyricMotionStyle) {
        val next = _state.value.settings.copy(lyricMotionStyle = style)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
    }

    fun setLyricTranslation(enabled: Boolean) {
        val next = _state.value.settings.copy(lyricTranslation = enabled)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
    }

    /** Local display calibration only; official lyric timestamps are never rewritten. */
    fun setLyricOffsetMs(offsetMs: Long) {
        val normalized = normalizeLyricOffsetMs(offsetMs)
        val next = _state.value.settings.copy(lyricOffsetMs = normalized)
        if (next.lyricOffsetMs == _state.value.settings.lyricOffsetMs) return
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
    }

    fun setPlayWithOtherApps(enabled: Boolean) {
        val next = _state.value.settings.copy(playWithOtherApps = enabled)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
        applyAudioFocusMode()
        showEvent(if (enabled) "同时播放已开启" else "同时播放已关闭")
    }

    /** Applies the real ExoPlayer audio-focus mode to the live session. */
    private fun applyAudioFocusMode() {
        val player = controller ?: return
        player.setAudioAttributes(cleartuneAudioAttributes(), !_state.value.settings.playWithOtherApps)
    }

    fun setKeepScreenOn(enabled: Boolean) {
        val next = _state.value.settings.copy(keepScreenOn = enabled)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
        showEvent(if (enabled) "播放页常亮已开启" else "播放页常亮已关闭")
    }

    fun setAudioFade(enabled: Boolean) {
        val next = _state.value.settings.copy(audioFade = enabled)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
        showEvent(if (enabled) "淡入淡出已开启" else "淡入淡出已关闭")
    }

    fun setShowQualityBadge(enabled: Boolean) {
        val next = _state.value.settings.copy(showQualityBadge = enabled)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
    }

    fun setEqualizerPreset(preset: EqualizerPreset) {
        val next = _state.value.settings.withEqualizerPreset(preset)
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
        PlaybackEqualizer.apply(next)
        showEvent(if (next.equalizerEnabled) "均衡器已切到「${preset.label}」" else "均衡器已关闭 · 原声")
    }

    fun setEqualizerBand(index: Int, gainDb: Float) {
        if (index !in 0 until EQUALIZER_BAND_COUNT) return
        val current = _state.value.settings
        val base = EqualizerCurve.effectiveGains(current).toMutableList()
        val quantized = (sanitizeEqualizerGain(gainDb) * 2f).roundToInt() / 2f
        if (current.equalizerEnabled && current.equalizerPreset == EqualizerPreset.CUSTOM &&
            abs(base.getOrElse(index) { 0f } - quantized) < 0.01f
        ) return
        base[index] = quantized
        val next = current.copy(
            equalizerPreset = EqualizerPreset.CUSTOM,
            equalizerBands = base,
            equalizerEnabled = true,
        )
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
        PlaybackEqualizer.apply(next)
    }

    fun resetEqualizerBands() {
        val next = _state.value.settings.copy(
            equalizerPreset = EqualizerPreset.CUSTOM,
            equalizerBands = List(EQUALIZER_BAND_COUNT) { 0f },
            equalizerEnabled = true,
        )
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
        PlaybackEqualizer.apply(next)
        showEvent("频段已重置为 0 dB")
    }

    fun setAmbientIntensity(value: Float) {
        val next = _state.value.settings.copy(ambientIntensity = snapAmbientIntensity(value))
        store.saveSettings(next)
        _state.update { it.copy(settings = next) }
    }

    private fun showEvent(message: String) = showToast(message)

    private fun showToast(title: String, durationMillis: Long = 2200L) {
        showToastInternal(title = title, actionLabel = null, durationMillis = durationMillis, onAction = null)
    }

    private fun showUndoToast(
        title: String,
        actionLabel: String = "撤销",
        durationMillis: Long = 5000L,
        onAction: () -> Unit,
    ) {
        showToastInternal(title = title, actionLabel = actionLabel, durationMillis = durationMillis, onAction = onAction)
    }

    /**
     * The toast host owns the on-screen countdown (it starts once the capsule
     * settles, pauses while held and dismisses itself when the ring finishes),
     * so the ViewModel only publishes the toast and never races it with a
     * second timer. [AppleToast.createdAtMs] lets a re-created bridge resume
     * the remaining time or drop an already-expired toast.
     */
    private fun showToastInternal(
        title: String,
        actionLabel: String?,
        durationMillis: Long,
        onAction: (() -> Unit)?,
    ) {
        val id = ++toastSeq
        toastUndo = onAction
        _state.update {
            it.copy(
                toast = AppleToast(
                    id = id,
                    title = title,
                    actionLabel = actionLabel,
                    durationMillis = durationMillis.coerceAtLeast(1L),
                    createdAtMs = SystemClock.elapsedRealtime(),
                ),
            )
        }
    }

    /** Called by the host once the time is up or the bridge re-enters after expiry. */
    fun dismissToast() {
        toastUndo = null
        _state.update { if (it.toast != null) it.copy(toast = null) else it }
    }

    fun performToastAction() {
        val action = toastUndo
        val id = _state.value.toast?.id
        toastUndo = null
        _state.update { if (it.toast?.id == id) it.copy(toast = null) else it }
        action?.invoke()
    }
}

/** How often a sounding track checkpoints its progress while no other state changes. */
private const val CHECKPOINT_INTERVAL_MS = 1500L
private const val COMMENTS_PAGE_SIZE = 20

/** Kugou cloud lists take several seconds to expose a write; keep local heart writes authoritative that long. */
private const val FAVORITE_SYNC_SETTLE_MS = 15_000L
private const val FAVORITE_WRITE_MEMORY_MS = 60_000L

/** A local heart write that a cloud library sync must not overwrite while fresh. */
internal data class LocalFavoriteWrite(
    val song: Song,
    val liked: Boolean,
    val atMs: Long,
    val pending: Boolean,
)

/**
 * Cloud 「我喜欢」 rows plus the local heart writes that are still in flight,
 * started after the sync read, or newer than the upstream propagation window.
 */
internal fun mergeSyncedFavorites(
    cloudFavorites: List<Song>,
    localWrites: Collection<LocalFavoriteWrite>,
    syncStartedAt: Long,
    now: Long,
): List<Song> {
    val merged = dedupeFavoriteSongs(cloudFavorites).toMutableList()
    val guarding = localWrites.filter { write ->
        write.pending || write.atMs >= syncStartedAt || now - write.atMs < FAVORITE_SYNC_SETTLE_MS
    }
    for (write in guarding.sortedByDescending { it.atMs }) {
        if (write.liked) {
            val existingIndex = merged.indexOfFirst { sameFavoriteSong(it, write.song) }
            if (existingIndex < 0) {
                merged.add(0, write.song)
            } else {
                merged[existingIndex] = preferFavoriteEntry(merged[existingIndex], write.song)
            }
        } else {
            merged.removeAll { sameFavoriteSong(it, write.song) }
        }
    }
    return merged
}

/** True when a stored artist id is a positive numeric upstream id. */
internal fun isNumericArtistId(value: String): Boolean =
    value.isNotEmpty() && value.length <= 20 && value.all { it in '0'..'9' } && value.any { it != '0' }

/** Upstream joins multi-artist rows with " / "; the row's primary artist id belongs to the first name. */
internal fun primaryArtistName(artist: String): String = artist.trim().substringBefore(" / ").trim()

/** A cloud like write is single-flight per song and never starts for a blank id. */
internal fun canStartFavoriteToggle(songId: String, pendingIds: Set<String>): Boolean =
    songId.isNotBlank() && songId !in pendingIds

/** Parallel upstream add_song requests used when saving a daily batch to a cloud playlist. */
private const val DAILY_ADD_CONCURRENCY = 4
