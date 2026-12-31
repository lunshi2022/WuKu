package com.cleartune.music.apple

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.cleartune.music.MainActivity
import com.cleartune.music.R
import com.cleartune.music.data.ApiException
import com.cleartune.music.data.Song
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.runBlocking
import java.io.IOException

/**
 * Process-wide bridge from the resolver thread back to the UI. It contains only
 * a public-facing code/message, never an upstream URL or credential.
 */
object PlaybackSession {
    /** Session custom command: arm/disarm Media3's real pause-at-end-of-item flag. */
    internal const val ACTION_PAUSE_AT_END_OF_ITEM = "com.cleartune.music.PAUSE_AT_END_OF_ITEM"
    internal const val EXTRA_PAUSE_AT_END = "enabled"

    /** MediaSession custom commands sent by the notification action buttons. */
    internal const val ACTION_NOTIFICATION_FAVORITE = "com.cleartune.music.NOTIFICATION_FAVORITE"
    internal const val ACTION_NOTIFICATION_PLAY_MODE = "com.cleartune.music.NOTIFICATION_PLAY_MODE"

    /** Launches MainActivity on the full player when the media notification is tapped. */
    const val ACTION_OPEN_PLAYER = "com.cleartune.music.OPEN_PLAYER"

    /** Dedicated low-importance playback channel; never the Media3 default English one. */
    internal const val NOTIFICATION_CHANNEL_ID = "cleartune_playback"

    /**
     * ViewModel-owned favorite bridge. The service asks these only while the UI
     * process is alive; without them the notification hides the favorite key
     * instead of guessing a state or bypassing the official account-sync path.
     */
    @Volatile
    internal var isCurrentFavorite: (() -> Boolean)? = null

    @Volatile
    internal var toggleCurrentFavorite: (() -> Unit)? = null

    @Volatile
    private var notificationRefresher: (() -> Unit)? = null

    internal fun installNotificationRefresher(refresher: (() -> Unit)?) {
        notificationRefresher = refresher
    }

    /** Rebuilds the notification action buttons after UI-owned state changes. */
    fun refreshNotification() {
        notificationRefresher?.invoke()
    }

    @Volatile
    var error: PlaybackFailure? = null

    /**
     * True while the playback service is ramping the player volume for a fade.
     * The ViewModel ignores these transitional volume reports so the persisted
     * playback checkpoint always keeps the listener's real base volume.
     */
    @Volatile
    var isFading: Boolean = false

    /**
     * Per-track runtime reports. ExoPlayer may resolve/preload the next queue
     * item while the current one is still playing; a single global slot would
     * erase the current song's observed quality in that case.
     */
    private val resolvedQualities = java.util.concurrent.ConcurrentHashMap<String, String>()

    internal data class StagedResolution(
        val hash: String,
        val requested: String,
        val url: String,
        val actualQuality: String,
        val format: String?,
        val source: String,
    )

    @Volatile
    private var stagedResolution: StagedResolution? = null

    /**
     * Keep one already-verified stream in process memory only for the immediate
     * on-demand tier replacement. It is never logged, checkpointed or persisted.
     */
    internal fun stageResolution(hash: String, requested: PlaybackQuality, resolved: StreamResponse) {
        stagedResolution = StagedResolution(
            hash = hash.trim().uppercase(),
            requested = requested.value,
            url = resolved.url,
            actualQuality = resolved.quality,
            format = resolved.format,
            source = resolved.source,
        )
    }

    internal fun clearStagedResolution() {
        stagedResolution = null
    }

    internal fun consumeStagedResolution(hash: String, requested: String?): StagedResolution? {
        val staged = stagedResolution ?: return null
        if (staged.hash != hash.trim().uppercase() || staged.requested != requested) return null
        stagedResolution = null
        return staged
    }

    fun clearError() {
        error = null
    }

    /** Drop any previous stream's report before a new resolve starts. */
    fun clearResolvedQuality(songHash: String? = null) {
        if (songHash == null) resolvedQualities.clear()
        else resolvedQualities.remove(songHash.trim().uppercase())
    }

    fun recordResolvedQuality(songHash: String, quality: String) {
        val key = songHash.trim().uppercase()
        if (key.isBlank()) return
        val value = quality.takeIf { it.isNotBlank() }
        if (value == null) resolvedQualities.remove(key) else resolvedQualities[key] = value
    }

    /** Only the current song's stream report counts; never leaks across tracks. */
    fun resolvedQualityFor(songHash: String): String? =
        songHash.takeIf { it.isNotBlank() }?.let { resolvedQualities[it.trim().uppercase()] }

    fun trackUri(song: Song, qualityOverride: PlaybackQuality? = null): Uri = Uri.Builder()
        .scheme("cleartune")
        .authority("track")
        .appendQueryParameter("hash", song.hash)
        .appendQueryParameter("audioId", song.audioId)
        .appendQueryParameter("albumId", song.albumId)
        .apply { if (qualityOverride != null) appendQueryParameter("quality", qualityOverride.value) }
        .build()
}

@OptIn(UnstableApi::class)
class PlaybackResolver(private val store: AppleStore) : ResolvingDataSource.Resolver {
    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        val uri = dataSpec.uri
        if (uri.scheme != "cleartune") return dataSpec
        val hash = uri.getQueryParameter("hash").orEmpty()
        val song = Song(
            id = hash,
            title = "",
            artist = "",
            album = "",
            hash = hash,
            coverUrl = "",
            durationMs = 0L,
            audioId = uri.getQueryParameter("audioId").orEmpty(),
            albumId = uri.getQueryParameter("albumId").orEmpty(),
        )
        PlaybackSession.clearResolvedQuality(hash)
        val requestedOverride = uri.getQueryParameter("quality")
        val staged = PlaybackSession.consumeStagedResolution(hash, requestedOverride)
        if (staged != null) {
            PlaybackSession.clearError()
            PlaybackSession.recordResolvedQuality(hash, staged.actualQuality)
            return dataSpec.withUri(Uri.parse(staged.url))
        }
        try {
            val settings = store.loadSettings()
            val requested = requestedOverride?.let { value ->
                PlaybackQuality.entries.firstOrNull { it.value == value }
            } ?: settings.quality
            val resolved = runBlocking { AppleApi(store).songUrl(song, requested) }
            PlaybackSession.clearError()
            PlaybackSession.recordResolvedQuality(hash, resolved.quality)
            return dataSpec.withUri(Uri.parse(resolved.url))
        } catch (error: ApiException) {
            val failure = PlaybackFailure(error.code, error.message)
            PlaybackSession.clearResolvedQuality(hash)
            PlaybackSession.error = failure
            throw IOException(failure.message, error)
        } catch (error: Exception) {
            val failure = PlaybackFailure(
                "PLAYBACK_UNAVAILABLE",
                error.message?.takeIf { it.isNotBlank() } ?: "暂时无法播放这首歌，请稍后再试。",
            )
            PlaybackSession.clearResolvedQuality(hash)
            PlaybackSession.error = failure
            throw IOException(failure.message, error)
        }
    }
}

@OptIn(UnstableApi::class)
internal fun cleartuneAudioAttributes(): AudioAttributes = AudioAttributes.Builder()
    .setUsage(C.USAGE_MEDIA)
    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
    .build()

/** Smoothstep fade curve: gentle at both ends, linear in the middle. */
internal fun fadeVolume(from: Float, to: Float, progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    val eased = t * t * (3f - 2f * t)
    return (from + (to - from) * eased).coerceIn(0f, 1f)
}

/**
 * Player wrapper that ramps the stream volume on play, pause and natural track
 * changes when the "声效淡入淡出" preference is on. It only touches the
 * underlying player's own volume, which 无酷 reserves for fades: the
 * user-facing loudness is the real system STREAM_MUSIC volume.
 */
@OptIn(UnstableApi::class)
internal class FadingPlayer(
    private val raw: ExoPlayer,
    private val fadeEnabled: () -> Boolean,
) : ForwardingPlayer(raw) {
    private val handler = Handler(Looper.getMainLooper())
    private var ramp: Runnable? = null
    private var baseVolume = 1f

    init {
        raw.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (!fadeEnabled()) {
                    cancelRamp(restoreBase = true)
                    return
                }
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) return
                if (!raw.playWhenReady || raw.playbackState == Player.STATE_IDLE || raw.playbackState == Player.STATE_ENDED) return
                // Natural next/auto-advance keeps playing; fade the new track in.
                beginFadeIn()
            }
        })
    }

    override fun play() {
        if (!fadeEnabled()) {
            cancelRamp(restoreBase = true)
            raw.play()
            return
        }
        if (raw.playWhenReady && raw.isPlaying && ramp == null && raw.volume >= baseVolume - 0.001f) {
            raw.play()
            return
        }
        beginFadeIn()
    }

    override fun pause() {
        if (!fadeEnabled() || !raw.isPlaying) {
            cancelRamp(restoreBase = true)
            raw.pause()
            return
        }
        cancelRamp(restoreBase = false)
        PlaybackSession.isFading = true
        startRamp(to = 0f, durationMs = FADE_OUT_MS) {
            raw.pause()
            raw.volume = baseVolume
            PlaybackSession.isFading = false
        }
    }

    override fun setVolume(volume: Float) {
        baseVolume = volume.coerceIn(0f, 1f)
        if (ramp == null) raw.volume = baseVolume
    }

    /** Real ExoPlayer pause-at-end flag; the player pauses (not advances) at the item end. */
    fun setPauseAtEndOfMediaItems(enabled: Boolean) {
        raw.setPauseAtEndOfMediaItems(enabled)
    }

    private fun beginFadeIn() {
        cancelRamp(restoreBase = false)
        PlaybackSession.isFading = true
        raw.volume = 0f
        raw.play()
        startRamp(to = baseVolume, durationMs = FADE_IN_MS) {
            raw.volume = baseVolume
            PlaybackSession.isFading = false
        }
    }

    private fun cancelRamp(restoreBase: Boolean) {
        ramp?.let { handler.removeCallbacks(it) }
        ramp = null
        if (restoreBase) raw.volume = baseVolume
        PlaybackSession.isFading = false
    }

    private fun startRamp(to: Float, durationMs: Long, onDone: () -> Unit) {
        val from = raw.volume
        val startAt = SystemClock.uptimeMillis()
        lateinit var run: Runnable
        run = Runnable {
            val elapsed = SystemClock.uptimeMillis() - startAt
            val progress = (elapsed.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            raw.volume = fadeVolume(from, to, progress)
            if (progress >= 1f) {
                if (ramp === run) ramp = null
                raw.volume = to
                onDone()
            } else {
                handler.postDelayed(run, FADE_STEP_MS)
            }
        }
        ramp = run
        handler.postDelayed(run, FADE_STEP_MS)
    }

    private companion object {
        const val FADE_IN_MS = 220L
        const val FADE_OUT_MS = 160L
        const val FADE_STEP_MS = 16L
    }
}

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var listeningTracker: ListeningPlaybackTracker? = null
    private var fadingPlayer: FadingPlayer? = null
    private var notificationButtons: List<PlaybackNotificationButtonSpec> = emptyList()

    override fun onCreate() {
        super.onCreate()
        createPlaybackNotificationChannel()
        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(PlaybackSession.NOTIFICATION_CHANNEL_ID)
            .setChannelName(R.string.notification_channel_name)
            .build()
            .apply { setSmallIcon(R.drawable.ic_music) }
        setMediaNotificationProvider(notificationProvider)

        val store = AppleStore(this)
        val httpFactory = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
            .setAllowCrossProtocolRedirects(true)
            .setUserAgent("WuKu/${com.cleartune.music.BuildConfig.VERSION_NAME} (Android; unofficial KuGou client)")
        val dataSourceFactory = ResolvingDataSource.Factory(httpFactory, PlaybackResolver(store))
        val settings = store.loadSettings()
        PlaybackEqualizer.apply(settings)
        val equalizerProcessor = EqualizerAudioProcessor()
        val player = ExoPlayer.Builder(this, EqualizerRenderersFactory(this, equalizerProcessor))
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(cleartuneAudioAttributes(), !settings.playWithOtherApps)
            .setHandleAudioBecomingNoisy(true)
            .build()
        listeningTracker = ListeningPlaybackTracker(applicationContext, player, store).also { player.addListener(it) }
        val fading = FadingPlayer(player) { store.loadSettings().audioFade }
        fadingPlayer = fading
        val openPlayerIntent = Intent(this, MainActivity::class.java).apply {
            action = PlaybackSession.ACTION_OPEN_PLAYER
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPlayerPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openPlayerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                refreshNotificationButtons()
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                refreshNotificationButtons()
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                refreshNotificationButtons()
            }
        })
        mediaSession = MediaSession.Builder(this, fading)
            .setSessionActivity(openPlayerPendingIntent)
            .setCallback(object : MediaSession.Callback {
                /**
                 * The sleep timer's end-of-track flag and the notification action
                 * buttons travel as custom session commands, which controllers may
                 * only send when they are declared for that connection.
                 */
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): MediaSession.ConnectionResult {
                    val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                        .buildUpon()
                        .add(SessionCommand(PlaybackSession.ACTION_PAUSE_AT_END_OF_ITEM, Bundle.EMPTY))
                        .add(SessionCommand(PlaybackSession.ACTION_NOTIFICATION_FAVORITE, Bundle.EMPTY))
                        .add(SessionCommand(PlaybackSession.ACTION_NOTIFICATION_PLAY_MODE, Bundle.EMPTY))
                        .build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(commands)
                        .build()
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    when (customCommand.customAction) {
                        PlaybackSession.ACTION_PAUSE_AT_END_OF_ITEM -> {
                            fading.setPauseAtEndOfMediaItems(
                                args.getBoolean(PlaybackSession.EXTRA_PAUSE_AT_END, false),
                            )
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        PlaybackSession.ACTION_NOTIFICATION_FAVORITE -> {
                            val toggle = PlaybackSession.toggleCurrentFavorite
                                ?: return Futures.immediateFuture(
                                    SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED),
                                )
                            toggle()
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                        PlaybackSession.ACTION_NOTIFICATION_PLAY_MODE -> {
                            val mode = queuePlaybackMode(fading.shuffleModeEnabled, fading.repeatMode).next()
                            fading.shuffleModeEnabled = mode.shuffle
                            fading.repeatMode = mode.repeatMode
                            refreshNotificationButtons()
                            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                        }
                    }
                    return super.onCustomCommand(session, controller, customCommand, args)
                }
            })
            .build()
        PlaybackSession.installNotificationRefresher { refreshNotificationButtons() }
        refreshNotificationButtons()
    }

    private fun createPlaybackNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        // Older builds used Media3's default channel; remove it so system
        // settings never lists a duplicate "正在播放" entry after upgrade.
        if (manager.getNotificationChannel(DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID) != null) {
            manager.deleteNotificationChannel(DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID)
        }
        if (manager.getNotificationChannel(PlaybackSession.NOTIFICATION_CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            PlaybackSession.NOTIFICATION_CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.notification_channel_description)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * Publishes the play-mode and favorite keys to the system media controls.
     * Only real player state and the UI's confirmed favorite state are shown;
     * when no UI bridge is alive the favorite key is omitted rather than faked.
     */
    private fun refreshNotificationButtons() {
        val session = mediaSession ?: return
        val active = fadingPlayer ?: return
        val favoriteAvailable = PlaybackSession.toggleCurrentFavorite != null &&
            PlaybackSession.isCurrentFavorite != null
        val specs = playbackNotificationButtons(
            hasCurrentItem = active.currentMediaItem != null,
            favoriteAvailable = favoriteAvailable,
            isFavorite = PlaybackSession.isCurrentFavorite?.invoke() == true,
            mode = queuePlaybackMode(active.shuffleModeEnabled, active.repeatMode),
        )
        if (specs == notificationButtons) return
        notificationButtons = specs
        val buttons = specs.map { spec ->
            playbackNotificationIconBuilder(spec.icon)
                .setDisplayName(spec.label)
                .setSessionCommand(
                    SessionCommand(
                        when (spec.action) {
                            PlaybackNotificationAction.PlayMode -> PlaybackSession.ACTION_NOTIFICATION_PLAY_MODE
                            PlaybackNotificationAction.Favorite -> PlaybackSession.ACTION_NOTIFICATION_FAVORITE
                        },
                        Bundle.EMPTY,
                    ),
                )
                .setEnabled(true)
                .setSlots(
                    when (spec.action) {
                        PlaybackNotificationAction.PlayMode -> CommandButton.SLOT_BACK_SECONDARY
                        PlaybackNotificationAction.Favorite -> CommandButton.SLOT_FORWARD_SECONDARY
                    },
                    CommandButton.SLOT_OVERFLOW,
                )
                .build()
        }
        runCatching { session.setMediaButtonPreferences(buttons) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        PlaybackSession.isFading = false
        PlaybackSession.installNotificationRefresher(null)
        notificationButtons = emptyList()
        listeningTracker?.release()
        listeningTracker = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        fadingPlayer = null
        super.onDestroy()
    }
}

/**
 * Maps our button icons onto Media3's built-in glyphs, except "顺序播放".
 * Media3's ICON_REPEAT_OFF is drawn at 30% alpha by design (a dimmed "off"
 * state), which reads as a disabled key when it is actually the active mode.
 * Our own full-opacity order glyph avoids that.
 */
private fun playbackNotificationIconBuilder(icon: PlaybackNotificationButtonIcon): CommandButton.Builder = when (icon) {
    PlaybackNotificationButtonIcon.Order -> CommandButton.Builder(CommandButton.ICON_UNDEFINED)
        .setCustomIconResId(R.drawable.ic_notification_order)
    PlaybackNotificationButtonIcon.Shuffle -> CommandButton.Builder(CommandButton.ICON_SHUFFLE_ON)
    PlaybackNotificationButtonIcon.RepeatAll -> CommandButton.Builder(CommandButton.ICON_REPEAT_ALL)
    PlaybackNotificationButtonIcon.RepeatOne -> CommandButton.Builder(CommandButton.ICON_REPEAT_ONE)
    PlaybackNotificationButtonIcon.FavoriteFilled -> CommandButton.Builder(CommandButton.ICON_HEART_FILLED)
    PlaybackNotificationButtonIcon.FavoriteOutline -> CommandButton.Builder(CommandButton.ICON_HEART_UNFILLED)
}

fun buildMediaItem(song: Song, qualityOverride: PlaybackQuality? = null): MediaItem {
    val extras = Bundle().apply {
        putString(ListeningPlaybackTracker.EXTRA_AUDIO_ID, song.audioId)
        putString(ListeningPlaybackTracker.EXTRA_HASH, song.hash)
        putLong(ListeningPlaybackTracker.EXTRA_DURATION_MS, song.durationMs)
        if (song.coverUrl.startsWith("http")) putString(ListeningPlaybackTracker.EXTRA_COVER_URL, song.coverUrl)
    }
    val metadata = MediaMetadata.Builder()
        .setTitle(song.title)
        .setArtist(song.artist)
        .setAlbumTitle(song.album)
        .setExtras(extras)
        .setIsBrowsable(false)
        .setIsPlayable(true)
    if (song.coverUrl.startsWith("http")) metadata.setArtworkUri(Uri.parse(song.coverUrl))
    return MediaItem.Builder()
        .setMediaId(song.id.ifBlank { song.hash })
        .setUri(PlaybackSession.trackUri(song, qualityOverride))
        .setMediaMetadata(metadata.build())
        .build()
}

@Suppress("unused")
private fun playbackFailureFor(code: Int, name: String?): PlaybackFailure =
    PlaybackFailure(name ?: "PLAYBACK_ERROR_$code", "播放中断，请点击重试。")

@Suppress("unused")
private val idleState = Player.STATE_IDLE
