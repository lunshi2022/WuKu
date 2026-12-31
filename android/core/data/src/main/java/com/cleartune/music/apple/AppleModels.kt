package com.cleartune.music.apple

import androidx.compose.ui.geometry.Rect
import com.cleartune.music.data.Song

enum class AppleTab(val label: String) {
    LISTEN_NOW("主页"),
    BROWSE("榜单"),
    LIBRARY("资料库"),
    SEARCH("搜索"),
}

enum class AppleAppearance(val label: String) {
    FLUID("浅色"),
    DUSK("深色"),
    SYSTEM("跟随系统"),
}

enum class PlaybackQuality(val value: String, val label: String, val detail: String) {
    STANDARD("128", "标准", "128 kbps · 节省流量"),
    HIGH("320", "高品质", "320 kbps · 细节更丰富"),
    LOSSLESS("flac", "无损", "FLAC · 需无损权益"),
}

enum class LyricSize(val label: String, val scale: Float) {
    SMALL("小", 0.88f),
    STANDARD("标准", 1f),
    LARGE("大", 1.15f),
}

enum class LyricWeight(val label: String) {
    REGULAR("常规"),
    BOLD("加粗"),
}

enum class LyricAlignment(val label: String) {
    CENTER("居中"),
    START("左对齐"),
}

/**
 * How the current lyric line lights up. [WORD] keeps the real KRC token
 * timing (grapheme interpolation inside each word, sentence sweep for LRC);
 * [LINE] lights the whole line at once. Neither changes the line timeline.
 */
enum class LyricMotionStyle(val label: String) {
    WORD("逐字"),
    LINE("整行"),
}

/** Local ten-band equalizer presets rendered on-device; not KuGou's cloud VPER effects. */
enum class EqualizerPreset(val label: String, val detail: String) {
    FLAT("原声", "关闭均衡器，保持原声"),
    POP("流行", "增强低频与中高频，声音更明快"),
    ROCK("摇滚", "增强低频冲击与高频亮度"),
    CLASSICAL("古典", "温和提亮高低频，保留动态"),
    VOCAL("人声", "突出人声，减少低频轰鸣"),
    ELECTRONIC("电子", "增强低频律动与高频通透感"),
    BASS("低音增强", "增强低频下潜与量感"),
    TREBLE("高音增强", "突出高频细节与通透感"),
    CUSTOM("自定义", "手动调节十个频段"),
}

const val EQUALIZER_BAND_COUNT = 10
const val EQUALIZER_MAX_GAIN_DB = 12f

fun sanitizeEqualizerGain(gainDb: Float): Float =
    if (gainDb.isFinite()) gainDb.coerceIn(-EQUALIZER_MAX_GAIN_DB, EQUALIZER_MAX_GAIN_DB) else 0f

fun sanitizeEqualizerBands(bands: List<Float>): List<Float> =
    List(EQUALIZER_BAND_COUNT) { index -> sanitizeEqualizerGain(bands.getOrNull(index) ?: 0f) }

internal fun parseEqualizerBands(raw: String?): List<Float> {
    val values = raw.orEmpty().split(',').mapNotNull { it.trim().toFloatOrNull() }
    return sanitizeEqualizerBands(values)
}

internal fun formatEqualizerBands(bands: List<Float>): String =
    sanitizeEqualizerBands(bands).joinToString(",") { it.toString() }

/**
 * Real sleep-timer choices. Minute modes pause the player when the wall
 * clock elapses; [END_OF_TRACK] arms Media3's pause-at-end-of-media-item so
 * the current track finishes and the next one never starts. Transient only.
 */
enum class SleepTimerMode(val label: String, val detail: String) {
    OFF("关闭", "不使用定时器"),
    MIN_15("15 分钟", "15 分钟后自动暂停"),
    MIN_30("30 分钟", "30 分钟后自动暂停"),
    MIN_60("60 分钟", "60 分钟后自动暂停"),
    END_OF_TRACK("播完当前曲目", "播完当前曲目后暂停，不进下一首"),
}

data class SleepTimerUi(
    val mode: SleepTimerMode = SleepTimerMode.OFF,
    /** Wall-clock milliseconds left for the minute modes; 0 when off or end-of-track. */
    val remainingMs: Long = 0L,
) {
    val active: Boolean get() = mode != SleepTimerMode.OFF
}

data class AppleSettings(
    val quality: PlaybackQuality = PlaybackQuality.STANDARD,
    val appearance: AppleAppearance = AppleAppearance.SYSTEM,
    /** Enables the slow cover atmosphere and decorative lyric motion. */
    val liveMotion: Boolean = true,
    /** Real local backdrop blur for the dock and mini player on Android 12+. */
    val glassBlur: Boolean = true,
    /** When signed in, sync likes/playlists and report qualified plays to the KuGou account. */
    val cloudSync: Boolean = true,
    /** Page-lyrics presentation only; never touches playback or lyric timing. */
    val lyricSize: LyricSize = LyricSize.STANDARD,
    val lyricWeight: LyricWeight = LyricWeight.BOLD,
    val lyricAlignment: LyricAlignment = LyricAlignment.CENTER,
    val lyricMotionStyle: LyricMotionStyle = LyricMotionStyle.WORD,
    /** Show the official translation attached to KuGou lyrics; never machine-translated. */
    val lyricTranslation: Boolean = true,
    /** Local lyric display offset in ms (0.5 s steps, ±1.0 s); never alters official timestamps. */
    val lyricOffsetMs: Long = 0L,
    /** Keep the screen awake while the full player is sounding or buffering. */
    val keepScreenOn: Boolean = true,
    /** Fade audio in/out on play, pause and track changes. */
    val audioFade: Boolean = true,
    /** Show the observable stream-quality pill in the player's progress row. */
    val showQualityBadge: Boolean = true,
    /** Keep playing when another app takes audio focus instead of pausing. */
    val playWithOtherApps: Boolean = false,
    /** 0.4–1.4 multiplier for the cover atmosphere's drift, breathing and rotation. */
    val ambientIntensity: Float = 1f,
    /** Local software ten-band equalizer; bypassed when false. */
    val equalizerEnabled: Boolean = false,
    val equalizerPreset: EqualizerPreset = EqualizerPreset.FLAT,
    /** Saved custom band gains in dB (one per band, each in −12..+12). */
    val equalizerBands: List<Float> = List(EQUALIZER_BAND_COUNT) { 0f },
)

/** 「原声」 is the single off state; any other preset enables the local equalizer. */
fun AppleSettings.withEqualizerPreset(preset: EqualizerPreset): AppleSettings =
    copy(equalizerPreset = preset, equalizerEnabled = preset != EqualizerPreset.FLAT)

/**
 * On-device cover cache footprint. Only public artwork bytes live here; no
 * signed stream URL, playback checkpoint or credential is part of this cache.
 */
data class ArtworkCacheStats(
    val diskBytes: Long = 0L,
    val maxBytes: Long = 160L * 1024L * 1024L,
    val loaded: Boolean = false,
    val clearing: Boolean = false,
)

/**
 * One of the three display-only preview rows that KuGou sends with a rank
 * (`songinfo`). The feed carries no playable hash for these rows; playback
 * always resolves the full chart through [AppleApi.chart].
 */
data class ChartPreviewSong(
    val title: String,
    val artist: String,
    val coverUrl: String = "",
)

data class Chart(
    val id: String,
    val title: String,
    val coverUrl: String,
    val updateFrequency: String,
    val description: String,
    val playCount: Long,
    /** Upstream `classify`: 1 热门/星曜, 2 地区, 3 特色, 4 公信, 5 曲风. */
    val category: Int = 0,
    /** Upstream `extra.resp.rank_tag[].desc`, e.g. 「有13首上新」; blank when absent. */
    val newBadge: String = "",
    /** Upstream first three `songinfo` rows, in official order. */
    val previewSongs: List<ChartPreviewSong> = emptyList(),
)

data class Playlist(
    val id: String,
    val title: String,
    val coverUrl: String,
    val creator: String,
    val description: String,
    val playCount: Long,
    val trackCount: Int,
    val tags: List<String>,
)

data class HotGroup(val name: String, val keywords: List<String>)

data class BrowseData(
    /** Full KuGou rank feed for the 新发现 → 排行榜 page. */
    val charts: List<Chart>,
    /** Retained for the historical payload shape; the rank page no longer fetches playlists. */
    val playlists: List<Playlist>,
    /** Hot-search groups remain the data source of the 搜索 page's trend list. */
    val hotGroups: List<HotGroup>,
)

/**
 * Real songs from KuGou's official 「热门好歌精选」 recommendation card (card_id=3).
 * Home memory state only; never persisted and never relabelled as the unresolved Guess-You-Like hero.
 */
data class PopularPicksUi(
    val songs: List<Song> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
)

data class ArtistSummary(
    val id: String,
    val name: String,
    val avatarUrl: String,
    val songCount: Int,
    val albumCount: Int,
    val fansCount: Long,
    val description: String = "",
)

data class AlbumSummary(
    val id: String,
    val title: String,
    val artist: String,
    val coverUrl: String,
    val songCount: Int,
    val publishDate: String,
    val description: String = "",
    /** Album artist id when upstream supplied it; used for album collection. */
    val artistId: String = "",
)

data class ExploreSearch(
    /** Query string that produced this result; stable while later song pages append. */
    val query: String = "",
    val songs: List<Song>,
    val artists: List<ArtistSummary>,
    val albums: List<AlbumSummary>,
    val partialFailures: List<String>,
    /** Full upstream match count; [songs] grows as later song pages load. */
    val songTotal: Int = songs.size,
)

/** One paged song search result; [total] is the full upstream count for the query. */
data class SearchSongPage(
    val songs: List<Song>,
    val total: Int = songs.size,
    val page: Int = 1,
)

data class ChartDetail(
    val id: String,
    val total: Int,
    val songs: List<Song>,
    val hasMore: Boolean = false,
    val page: Int = 1,
)

data class PlaylistDetail(
    val id: String,
    val total: Int,
    val songs: List<Song>,
    val playlist: Playlist?,
    val hasMore: Boolean = false,
    val page: Int = 1,
)

/** Real artist profile plus the first page of upstream hot songs; [total] is upstream's full count. */
data class ArtistCatalog(
    val artist: ArtistSummary,
    val songs: List<Song>,
    val total: Int,
    val hasMore: Boolean = false,
    /** First page of the artist's albums; empty when the album call failed or returned none. */
    val albums: List<AlbumSummary> = emptyList(),
    val albumTotal: Int = 0,
    val albumsHasMore: Boolean = false,
    val albumsFailed: Boolean = false,
)

/** One paged album list for an artist. */
data class ArtistAlbumsPage(
    val albums: List<AlbumSummary>,
    val total: Int,
    val hasMore: Boolean = false,
    val page: Int = 1,
)

/** One official-account play-history entry; timestamp and count are real upstream values. */
data class OfficialPlayHistoryEntry(
    val song: Song,
    /** Upstream `ot`: play start time in Unix seconds; 0 when absent. */
    val playedAtSec: Long,
    /** Upstream `pc`: play count; at least 1 when upstream omits it. */
    val playCount: Int,
)

/** One cursor page of official account play history. */
data class OfficialPlayHistoryPage(
    val entries: List<OfficialPlayHistoryEntry>,
    val bp: String = "",
    val hasMore: Boolean = false,
    val total: Int = entries.size,
)

/** Real album metadata plus the first page of its ordered tracks; [total] is upstream's count. */
data class AlbumCatalog(val album: AlbumSummary, val songs: List<Song>, val total: Int, val hasMore: Boolean = false)

/** One paged catalogue response. [hasMore] follows upstream's raw page, not the filtered song count. */
data class CatalogSongPage(
    val songs: List<Song>,
    val total: Int,
    val hasMore: Boolean,
    val page: Int,
)

/** One timed token from a KRC lyric. [startMs]/[endMs] are absolute track time. */
data class LyricWord(val startMs: Long, val endMs: Long, val text: String)

/**
 * A lyric line. [words] is non-empty only when the gateway matched real
 * word-timed KRC; line-synced LRC keeps the same line model with no words.
 */
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val endMs: Long = 0L,
    val words: List<LyricWord> = emptyList(),
    /** Official upstream translation for this line, present only when supplied by KuGou. */
    val translation: String? = null,
)

data class LyricsResponse(
    val available: Boolean,
    val lines: List<LyricLine>,
    val reason: String,
    val lyricId: String,
    val format: String = "",
)

/**
 * Official upstream chorus/climax range in milliseconds (`/song/climax`).
 * Displayed only as the upstream start point; never estimated on device.
 */
data class SongClimax(
    val startMs: Long,
    val endMs: Long,
) {
    val isValid: Boolean get() = startMs >= 0L && endMs > startMs
}

data class LyricsUi(
    val loading: Boolean = false,
    val available: Boolean = false,
    val lines: List<LyricLine> = emptyList(),
    val error: String? = null,
    val reason: String = "",
) {
    /** True only when the upstream lyric actually carried translated rows. */
    val hasTranslation: Boolean get() = lines.any { !it.translation.isNullOrBlank() }
}

/** One real provider-supplied comment image; only HTTPS CDN URLs are kept. */
data class CommentImageUi(
    val url: String,
    val width: Int = 0,
    val height: Int = 0,
)

/** A real inline reply summary returned inside a ranked comment row. */
data class CommentReplyPreviewUi(
    val id: String,
    val authorName: String,
    val content: String,
    val replyToName: String? = null,
)

/** One real top-level song comment. Hidden/unpublished rows are filtered upstream of the UI. */
data class SongCommentUi(
    val id: String,
    val authorName: String,
    val avatarUrl: String?,
    val content: String,
    val timeText: String,
    val likeCount: Int,
    val replyCount: Int,
    /** Present only on floor replies addressed to another user. */
    val replyToName: String? = null,
    /** Real images from upstream `images[]`; plain-HTTP entries are skipped. */
    val images: List<CommentImageUi> = emptyList(),
    /** Real weak location label from upstream `location`, when supplied. */
    val location: String? = null,
    /** True only when upstream `vipinfo.vip_type` / `vip_type` is positive. */
    val vip: Boolean = false,
    /** Official `udetail.word_v3` medal/称号, when supplied. */
    val medal: String? = null,
    /** At most two real inline reply previews from ranked rows. */
    val replyPreviews: List<CommentReplyPreviewUi> = emptyList(),
)

/** Provider-backed comment ordering; each tab maps to its own official endpoint. */
enum class CommentSort { HOT, LATEST }

/** Official classify filter entry from the legacy comment list root. */
data class CommentClassifyUi(
    val id: String,
    val label: String,
    val count: Int,
)

/** Official hot word entry from the legacy comment list root. */
data class CommentHotWordUi(
    val content: String,
    val count: Int,
)

/** Metadata carried once per song for filter chips; absent fields stay empty. */
data class CommentMetaUi(
    val songId: String = "",
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val classifies: List<CommentClassifyUi> = emptyList(),
    val hotWords: List<CommentHotWordUi> = emptyList(),
)

data class SongCommentMetaPage(
    val classifies: List<CommentClassifyUi>,
    val hotWords: List<CommentHotWordUi>,
    val totalCount: Int? = null,
)

/** Real provider filter; `All` uses the ranked 热门/最新 endpoints. */
sealed interface CommentFilter {
    data object All : CommentFilter
    data class Classify(val id: String, val label: String) : CommentFilter
    data class HotWord(val word: String) : CommentFilter
}

data class SongCommentsPage(
    val comments: List<SongCommentUi>,
    val totalCount: Int?,
    val resourceId: String? = null,
)

/**
 * Generation-guarded read-only comment state. Unknown totals stay null; an
 * empty list never invents a count or a placeholder comment.
 */
data class CommentsUi(
    val songId: String = "",
    val sort: CommentSort = CommentSort.HOT,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val loaded: Boolean = false,
    val available: Boolean = true,
    val comments: List<SongCommentUi> = emptyList(),
    /** Overall song comment total from the unfiltered list; header/badge only. */
    val totalCount: Int? = null,
    /** Active filter's own real total; null for the unfiltered ranked list. */
    val resultCount: Int? = null,
    val nextPage: Int = 1,
    val endReached: Boolean = false,
    val error: String? = null,
    val appendError: String? = null,
    val unavailableReason: String? = null,
    /** Official childrenid used only for the floor-replies endpoint. */
    val resourceId: String? = null,
    /** Current provider list/filter selected for this comment sheet. */
    val filter: CommentFilter = CommentFilter.All,
)

data class CommentRepliesUi(
    val songId: String = "",
    val parentId: String = "",
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val loaded: Boolean = false,
    val replies: List<SongCommentUi> = emptyList(),
    val totalCount: Int? = null,
    val nextPage: Int = 1,
    val endReached: Boolean = false,
    val error: String? = null,
    val appendError: String? = null,
)

data class StreamResponse(
    val url: String,
    val quality: String,
    val format: String?,
    val source: String,
)

data class PlaybackFailure(val code: String, val message: String)

data class LocalPlaylist(
    val id: String,
    val name: String,
    val songs: List<Song>,
    val createdAt: Long,
    val updatedAt: Long,
    /** Non-null when this row mirrors a real KuGou cloud playlist. */
    val remoteListId: String? = null,
    val remoteType: Int = 0,
    val remoteSource: Int = 0,
    val remoteSongCount: Int = 0,
    val remoteListVer: Int = 0,
    val remoteCoverUrl: String = "",
)

data class RecentPlay(
    val song: Song,
    val playedAt: Long,
    val playCount: Int = 1,
)

data class LibraryData(
    val favorites: List<Song> = emptyList(),
    val recents: List<RecentPlay> = emptyList(),
    val playlists: List<LocalPlaylist> = emptyList(),
    val searches: List<String> = emptyList(),
)

enum class LocalKind { FAVORITES, RECENTS, PLAYLIST }

sealed interface DetailRoute {
    data object Daily : DetailRoute
    data object PopularPicks : DetailRoute
    data class Chart(val id: String, val title: String, val coverUrl: String, val subtitle: String, val description: String = "") : DetailRoute
    data class RemotePlaylist(val playlist: Playlist) : DetailRoute
    /** A playlist collected (favorited) in the KuGou account; loaded from the account endpoint. */
    data class CollectedPlaylist(val playlist: AccountPlaylist) : DetailRoute
    data class Local(val kind: LocalKind, val playlistId: String = "", val title: String = "") : DetailRoute
    data class Artist(
        val id: String,
        val name: String,
        val avatarUrl: String,
        val songCount: Int = 0,
        val albumCount: Int = 0,
    ) : DetailRoute
    data class Album(
        val id: String,
        val title: String,
        val artist: String,
        val coverUrl: String,
        val songCount: Int = 0,
        val publishDate: String = "",
    ) : DetailRoute
}

/** Detail destinations whose upstream track list is read page by page. */
val DetailRoute.supportsIncrementalPaging: Boolean
    get() = this is DetailRoute.Chart ||
        this is DetailRoute.RemotePlaylist ||
        this is DetailRoute.Artist ||
        this is DetailRoute.Album

data class AppleQrState(
    val loading: Boolean = true,
    val qrSessionId: String = "",
    val imageDataUri: String = "",
    val status: String = "loading",
    val message: String = "正在生成官方二维码…",
    val error: String? = null,
)

sealed interface LibraryDialog {
    data class Create(val addSong: Song? = null, val addSongs: List<Song> = emptyList()) : LibraryDialog
    data class Rename(val id: String) : LibraryDialog
    data class Delete(val id: String) : LibraryDialog
}

/** Full-page library collections opened from the Library tab's entry rows. */
enum class LibrarySubPage { PLAYLISTS, COLLECTED_ALBUMS }

data class PlaybackUi(
    val queue: List<Song> = emptyList(),
    val currentIndex: Int = -1,
    val queueTitle: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    /** Optimistic target retained until the controller confirms it (or times out). */
    val pendingSeekMs: Long? = null,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: Int = 0,
    val volume: Float = 1f,
    val error: PlaybackFailure? = null,
    val alert: PlaybackFailure? = null,
    val playerOpen: Boolean = false,
    val lyricsOpen: Boolean = false,
    val queueOpen: Boolean = false,
    /** Runtime-reported quality of the resolved stream, never the requested preference. */
    val resolvedQuality: String? = null,
    val resolvedQualitySongHash: String? = null,
    /** A verified on-demand tier switch for the current track is in flight. */
    val qualityPendingTarget: PlaybackQuality? = null,
    /** Official chorus range for [climaxSongHash]; null when absent or not loaded. */
    val climax: SongClimax? = null,
    /** Hash the [climax] range belongs to, so a track switch never paints a stale marker. */
    val climaxSongHash: String? = null,
) {
    val currentSong: Song? get() = queue.getOrNull(currentIndex)
}

/**
 * Real Android media-stream volume. [currentStep] is the system's discrete
 * value, never a cosmetic app slider. [fixed] is true when the active route
 * does not allow the app to change its volume.
 */
data class SystemVolumeState(
    val available: Boolean = true,
    val fixed: Boolean = false,
    val currentStep: Int = 0,
    val minStep: Int = 0,
    val maxStep: Int = 15,
) {
    val fraction: Float
        get() {
            val span = (maxStep - minStep).coerceAtLeast(1)
            return ((currentStep - minStep).toFloat() / span.toFloat()).coerceIn(0f, 1f)
        }

    val audible: Boolean get() = currentStep > minStep
}

/** One transient capsule toast; [actionLabel] turns it into an undo toast. */
data class AppleToast(
    val id: Long,
    val title: String,
    val actionLabel: String? = null,
    val durationMillis: Long = 2200L,
)

data class AppleUiState(
    val settings: AppleSettings = AppleSettings(),
    val tab: AppleTab = AppleTab.LISTEN_NOW,
    val daily: com.cleartune.music.data.DailyPayload? = null,
    val dailyLoading: Boolean = true,
    val dailyRefreshing: Boolean = false,
    val dailyError: String? = null,
    val account: com.cleartune.music.data.Account? = null,
    val browse: BrowseData? = null,
    val browseLoading: Boolean = true,
    val browseRefreshing: Boolean = false,
    val browseError: String? = null,
    val popularPicks: PopularPicksUi = PopularPicksUi(),
    val searchQuery: String = "",
    val searchResult: ExploreSearch? = null,
    val searching: Boolean = false,
    val searchError: String? = null,
    /** Later song-search pages: infinite scroll state and 播放全部 preparation. */
    val searchLoadingMore: Boolean = false,
    val searchLoadMoreError: String? = null,
    val searchNextPage: Int = 2,
    val searchPreparingAll: Boolean = false,
    /** Real upstream search suggestions for the current input; empty when blank/unavailable. */
    val searchSuggestions: List<String> = emptyList(),
    val library: LibraryData = LibraryData(),
    /** Transient sub-page opened from a Library entry row; null shows the Library tab. */
    val librarySubPage: LibrarySubPage? = null,
    /** Cloud favorite writes in flight; transient only, never persisted. */
    val favoritePendingIds: Set<String> = emptySet(),
    /** Saving today's real recommendation as one private playlist; transient only. */
    val dailyCollecting: Boolean = false,
    val detailRoute: DetailRoute? = null,
    val detailSongs: List<Song> = emptyList(),
    val detailMeta: Playlist? = null,
    val detailArtist: ArtistSummary? = null,
    val detailAlbum: AlbumSummary? = null,
    val detailTotal: Int = 0,
    val detailLoading: Boolean = false,
    val detailError: String? = null,
    val detailLoadingMore: Boolean = false,
    val detailMoreError: String? = null,
    val detailHasMore: Boolean = false,
    /** Next page to request for paged artist/album details; 1 before the first page arrives. */
    val detailNextPage: Int = 1,
    val detailDescription: String = "",
    /** Artist page albums (newest first): first upstream page then explicit load-more. */
    val detailArtistAlbums: List<AlbumSummary> = emptyList(),
    val detailArtistAlbumTotal: Int = 0,
    val detailArtistAlbumsHasMore: Boolean = false,
    val detailArtistAlbumsLoadingMore: Boolean = false,
    val detailArtistAlbumsError: String? = null,
    val detailArtistAlbumsNextPage: Int = 2,
    /** Detail opened by tapping the artist on the full player; Back reopens the player. */
    val detailFromPlayer: Boolean = false,
    /** Official account followed-artist ids; loaded only while signed in. */
    val followedArtistIds: Set<String> = emptySet(),
    val followedArtistsLoaded: Boolean = false,
    val followPendingArtistIds: Set<String> = emptySet(),
    val playback: PlaybackUi = PlaybackUi(),
    /** Player sleep timer; transient, never persisted across process death. */
    val sleepTimer: SleepTimerUi = SleepTimerUi(),
    /** Live STREAM_MUSIC volume from AudioManager; read back after every write. */
    val systemVolume: SystemVolumeState = SystemVolumeState(),
    val lyricsSongId: String? = null,
    val lyrics: LyricsUi? = null,
    val comments: CommentsUi = CommentsUi(),
    val commentReplies: CommentRepliesUi = CommentRepliesUi(),
    /** Official classify/hot-word chips for the open comment sheet. */
    val commentMeta: CommentMetaUi = CommentMetaUi(),
    /** Real official song comment totals for the player entry badge; never synthesized. */
    val commentCounts: Map<String, Int> = emptyMap(),
    val settingsOpen: Boolean = false,
    /** Selected Settings category; kept so a lyrics-panel round trip returns to the same page. */
    val settingsTab: Int = 0,
    /** Real on-disk cover cache footprint shown on the storage page. */
    val artworkCache: ArtworkCacheStats = ArtworkCacheStats(),
    /** Player-local lyric appearance quick panel; transient, never persisted. */
    val lyricSheetOpen: Boolean = false,
    val qr: AppleQrState? = null,
    val selectedSong: Song? = null,
    val selectedSongPlaylistId: String? = null,
    /** Measured viewport rect of the control that opened the song menu; null → bottom sheet. */
    val songMenuAnchor: Rect? = null,
    /** Measured viewport rect of the queue button; null → bottom sheet. */
    val queueAnchor: Rect? = null,
    /** Measured viewport rect of the sleep-timer button while its anchored popover is open; null → closed. */
    val sleepTimerAnchor: Rect? = null,
    /** Measured viewport rect of the quality badge while its anchored popover is open; null → closed. */
    val qualityAnchor: Rect? = null,
    val addToSong: Song? = null,
    /** Multi-select batch add-to-playlist; empty when the single-song sheet is used. */
    val addToSongs: List<Song> = emptyList(),
    val libraryDialog: LibraryDialog? = null,
    val personal: PersonalUiState = PersonalUiState(),
    val eventMessage: String? = null,
    /** Root toast capsule (plain or undo); replaces the legacy eventMessage pill. */
    val toast: AppleToast? = null,
)
