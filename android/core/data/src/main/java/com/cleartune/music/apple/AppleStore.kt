package com.cleartune.music.apple

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.cleartune.music.data.PreferencesStore
import com.cleartune.music.data.Song
import com.cleartune.music.apple.embedded.EmbeddedBackend
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Isolated preferences for the Apple-Music-inspired client. Catalogue data
 * comes from the in-process backend; the logged-in upstream session lives in
 * the Keystore-encrypted `cleartune_upstream_vault` below, never in a server.
 */
class AppleStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("cleartune_apple_v2", Context.MODE_PRIVATE)
    private val sessionPrefs = appContext.getSharedPreferences("cleartune_session", Context.MODE_PRIVATE)
    private val vaultPrefs = appContext.getSharedPreferences("cleartune_upstream_vault", Context.MODE_PRIVATE)
    private val legacyPreferences = PreferencesStore(appContext)

    val installId: String get() = legacyPreferences.installId

    fun loadSettings(): AppleSettings {
        val quality = runCatching { PlaybackQuality.valueOf(prefs.getString("quality", PlaybackQuality.STANDARD.name)!!) }
            .getOrDefault(PlaybackQuality.STANDARD)
        // New installs follow the system appearance like Apple Music; an
        // explicit saved choice (including the legacy FLUID default) is kept.
        val appearance = runCatching { AppleAppearance.valueOf(prefs.getString("appearance", AppleAppearance.SYSTEM.name)!!) }
            .getOrDefault(AppleAppearance.SYSTEM)
        val liveMotion = prefs.getBoolean("live_motion", true)
        val glassBlur = prefs.getBoolean("glass_blur", true)
        val cloudSync = prefs.getBoolean("cloud_sync", true)
        val lyricSize = runCatching { LyricSize.valueOf(prefs.getString("lyric_size", LyricSize.STANDARD.name)!!) }
            .getOrDefault(LyricSize.STANDARD)
        val lyricWeight = runCatching { LyricWeight.valueOf(prefs.getString("lyric_weight", LyricWeight.BOLD.name)!!) }
            .getOrDefault(LyricWeight.BOLD)
        val lyricAlignment = runCatching { LyricAlignment.valueOf(prefs.getString("lyric_alignment", LyricAlignment.CENTER.name)!!) }
            .getOrDefault(LyricAlignment.CENTER)
        val lyricMotionStyle = runCatching { LyricMotionStyle.valueOf(prefs.getString("lyric_style", LyricMotionStyle.WORD.name)!!) }
            .getOrDefault(LyricMotionStyle.WORD)
        val lyricTranslation = prefs.getBoolean("lyric_translation", true)
        val lyricOffsetMs = normalizeLyricOffsetMs(prefs.getLong("lyric_offset_ms", 0L))
        val keepScreenOn = prefs.getBoolean("keep_screen_on", true)
        val audioFade = prefs.getBoolean("audio_fade", true)
        val showQualityBadge = prefs.getBoolean("show_quality_badge", true)
        val playWithOtherApps = prefs.getBoolean("play_with_other_apps", false)
        val ambientIntensity = prefs.getFloat("ambient_intensity", 1f).coerceIn(0.4f, 1.4f)
        val equalizerEnabled = prefs.getBoolean("equalizer_enabled", false)
        val savedEqualizerPreset = runCatching {
            EqualizerPreset.valueOf(prefs.getString("equalizer_preset", EqualizerPreset.FLAT.name)!!)
        }.getOrDefault(EqualizerPreset.FLAT)
        // Legacy builds could save equalizer_enabled=false with a non-flat
        // preset from the old master switch; show the single off state instead.
        val equalizerPreset = if (equalizerEnabled) savedEqualizerPreset else EqualizerPreset.FLAT
        val equalizerBands = parseEqualizerBands(prefs.getString("equalizer_bands", null))
        return AppleSettings(
            quality = quality,
            appearance = appearance,
            liveMotion = liveMotion,
            glassBlur = glassBlur,
            cloudSync = cloudSync,
            lyricSize = lyricSize,
            lyricWeight = lyricWeight,
            lyricAlignment = lyricAlignment,
            lyricMotionStyle = lyricMotionStyle,
            lyricTranslation = lyricTranslation,
            lyricOffsetMs = lyricOffsetMs,
            keepScreenOn = keepScreenOn,
            audioFade = audioFade,
            showQualityBadge = showQualityBadge,
            playWithOtherApps = playWithOtherApps,
            ambientIntensity = ambientIntensity,
            equalizerEnabled = equalizerEnabled,
            equalizerPreset = equalizerPreset,
            equalizerBands = equalizerBands,
        )
    }

    fun saveSettings(settings: AppleSettings) {
        prefs.edit()
            .putString("quality", settings.quality.name)
            .putString("appearance", settings.appearance.name)
            .putBoolean("live_motion", settings.liveMotion)
            .putBoolean("glass_blur", settings.glassBlur)
            .putBoolean("cloud_sync", settings.cloudSync)
            .putString("lyric_size", settings.lyricSize.name)
            .putString("lyric_weight", settings.lyricWeight.name)
            .putString("lyric_alignment", settings.lyricAlignment.name)
            .putString("lyric_style", settings.lyricMotionStyle.name)
            .putBoolean("lyric_translation", settings.lyricTranslation)
            .putLong("lyric_offset_ms", normalizeLyricOffsetMs(settings.lyricOffsetMs))
            .putBoolean("keep_screen_on", settings.keepScreenOn)
            .putBoolean("audio_fade", settings.audioFade)
            .putBoolean("show_quality_badge", settings.showQualityBadge)
            .putBoolean("play_with_other_apps", settings.playWithOtherApps)
            .putFloat("ambient_intensity", settings.ambientIntensity.coerceIn(0.4f, 1.4f))
            .putBoolean("equalizer_enabled", settings.equalizerEnabled)
            .putString("equalizer_preset", settings.equalizerPreset.name)
            .putString("equalizer_bands", formatEqualizerBands(settings.equalizerBands))
            .apply()
    }

    fun sessionToken(): String = sessionPrefs.getString("session_token", "") ?: ""

    fun saveSession(token: String) {
        sessionPrefs.edit().putString("session_token", token).apply()
    }

    fun clearSession() {
        sessionPrefs.edit().remove("session_token").apply()
        eraseUpstreamSession()
        EmbeddedBackend.forget()
    }

    // ------------------------------------------------------------------
    // On-device encrypted upstream session (no gateway holds the cookie)
    // ------------------------------------------------------------------

    private fun vaultKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(VAULT_KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(VAULT_KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }

    fun saveUpstreamSession(json: String) {
        runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, vaultKey())
            val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val sealed = Base64.encodeToString(cipher.doFinal(json.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
            vaultPrefs.edit().putString("blob", "$iv.$sealed").commit()
        }.onFailure { vaultPrefs.edit().remove("blob").apply() }
    }

    fun loadUpstreamSession(): String? = runCatching {
        val blob = vaultPrefs.getString("blob", null) ?: return null
        val parts = blob.split(".")
        if (parts.size != 2) return null
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val sealed = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = keyStore.getKey(VAULT_KEY_ALIAS, null) as? SecretKey ?: return null
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        String(cipher.doFinal(sealed), Charsets.UTF_8)
    }.getOrNull()

    fun eraseUpstreamSession() {
        runCatching { vaultPrefs.edit().remove("blob").commit() }
    }

    fun loadLibrary(): LibraryData {
        val raw = prefs.getString("library_v1", null) ?: return LibraryData()
        return runCatching { libraryFromJson(JSONObject(raw)) }.getOrDefault(LibraryData())
    }

    fun saveLibrary(library: LibraryData) {
        prefs.edit().putString("library_v1", libraryToJson(library).toString()).apply()
    }

    /** Non-zero once the persisted library has been hydrated from a real account sync. */
    fun cloudLibrarySyncedAt(): Long = prefs.getLong("cloud_library_synced_at_v1", 0L)

    fun markCloudLibrarySynced(at: Long = System.currentTimeMillis()) {
        prefs.edit().putLong("cloud_library_synced_at_v1", at).apply()
    }

    fun clearCloudLibrarySynced() {
        prefs.edit().remove("cloud_library_synced_at_v1").apply()
    }

    private fun libraryToJson(library: LibraryData): JSONObject = JSONObject().apply {
        put("favorites", JSONArray().apply { library.favorites.forEach { put(songToJson(it)) } })
        put("recents", JSONArray().apply {
            library.recents.forEach { entry ->
                put(JSONObject().apply {
                    put("song", songToJson(entry.song))
                    put("playedAt", entry.playedAt)
                    put("playCount", entry.playCount)
                })
            }
        })
        put("playlists", JSONArray().apply {
            library.playlists.forEach { playlist ->
                put(JSONObject().apply {
                    put("id", playlist.id)
                    put("name", playlist.name)
                    put("createdAt", playlist.createdAt)
                    put("updatedAt", playlist.updatedAt)
                    playlist.remoteListId?.let { put("remoteListId", it) }
                    put("remoteType", playlist.remoteType)
                    put("remoteSource", playlist.remoteSource)
                    put("remoteSongCount", playlist.remoteSongCount)
                    put("remoteListVer", playlist.remoteListVer)
                    put("remoteCoverUrl", playlist.remoteCoverUrl)
                    put("songs", JSONArray().apply { playlist.songs.forEach { put(songToJson(it)) } })
                })
            }
        })
        put("searches", JSONArray(library.searches))
    }

    private fun libraryFromJson(json: JSONObject): LibraryData {
        val favorites = json.optJSONArray("favorites").songsToObjects()
        val recents = buildList {
            val array = json.optJSONArray("recents") ?: JSONArray()
            for (index in 0 until array.length()) {
                val entry = array.optJSONObject(index) ?: continue
                val song = entry.optJSONObject("song")?.toSong()?.let(SongDisplayText::sanitize) ?: continue
                add(RecentPlay(song, entry.optLong("playedAt", 0L), entry.optInt("playCount", 1).coerceAtLeast(1)))
            }
        }
        val playlists = buildList {
            val array = json.optJSONArray("playlists") ?: JSONArray()
            for (index in 0 until array.length()) {
                val entry = array.optJSONObject(index) ?: continue
                val id = entry.optString("id")
                val name = entry.optString("name")
                if (id.isBlank() || name.isBlank()) continue
                add(
                    LocalPlaylist(
                        id = id,
                        name = name,
                        songs = entry.optJSONArray("songs").songsToObjects(),
                        createdAt = entry.optLong("createdAt", 0L),
                        updatedAt = entry.optLong("updatedAt", 0L),
                        remoteListId = entry.optString("remoteListId").takeIf { it.isNotBlank() },
                        remoteType = entry.optInt("remoteType", 0),
                        remoteSource = entry.optInt("remoteSource", 0),
                        remoteSongCount = entry.optInt("remoteSongCount", 0),
                        remoteListVer = entry.optInt("remoteListVer", 0),
                        remoteCoverUrl = entry.optString("remoteCoverUrl", ""),
                    ),
                )
            }
        }
        val searches = buildList {
            val array = json.optJSONArray("searches") ?: JSONArray()
            for (index in 0 until array.length()) {
                val value = array.optString(index, "").trim()
                if (value.isNotBlank()) add(value)
            }
        }
        return LibraryData(favorites, recents, playlists, searches)
    }

    private fun JSONArray?.songsToObjects(): List<Song> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                val obj = optJSONObject(index) ?: continue
                runCatching { SongDisplayText.sanitize(obj.toSong()) }.getOrNull()?.let(::add)
            }
        }
    }

    private fun songToJson(song: Song): JSONObject = JSONObject().apply {
        put("id", song.id)
        put("title", song.title)
        put("artist", song.artist)
        put("album", song.album)
        put("hash", song.hash)
        put("coverUrl", song.coverUrl)
        put("durationMs", song.durationMs)
        put("audioId", song.audioId)
        put("albumId", song.albumId)
        if (song.artistId.isNotBlank()) put("artistId", song.artistId)
    }

    private fun JSONObject.toSong(): Song = Song(
        id = optString("id"),
        title = optString("title"),
        artist = optString("artist"),
        album = optString("album"),
        hash = optString("hash"),
        coverUrl = optString("coverUrl"),
        durationMs = optLong("durationMs", 0L),
        audioId = optString("audioId"),
        albumId = optString("albumId"),
        artistId = optString("artistId"),
    )

    companion object {
        private const val VAULT_KEY_ALIAS = "cleartune_upstream_session_key"
    }
}
