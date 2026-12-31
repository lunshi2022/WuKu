package com.cleartune.music.apple

import com.cleartune.music.data.Song

/**
 * Display-text rules for songs whose upstream label is really the collected
 * audio file name (KuGou cloud playlists: `name` = "歌手 - 歌名.mp3").
 *
 * The same rules heal metadata written to disk by builds before the parser
 * understood that shape: playback checkpoints, the cached library and the
 * on-device listening archive only get their display strings cleaned here.
 */
object SongDisplayText {
    const val UNKNOWN_ARTIST = "未知歌手"

    private val audioFileExtension = Regex(
        "\\.(mp3|flac|m4a|aac|wav|ogg|oga|ape|wma|wv|opus|aiff?|dsf|dff|alac)$",
        RegexOption.IGNORE_CASE,
    )
    private val artistSeparators = Regex(
        "\\s*(?:/|、|,|，|&|＆|;|；|\\+|＋|×|\\band\\b|\\bfeat\\b\\.?)\\s*",
        RegexOption.IGNORE_CASE,
    )
    private val ignorableArtistCharacters = Regex("[\\s·•.。'\"\\-–—_()（）\\[\\]【】]")

    /** Compare artist names across the separator styles used by files ("、" vs " / "). */
    private fun artistTokens(value: String): List<String> =
        value.split(artistSeparators)
            .map { token -> token.lowercase().replace(ignorableArtistCharacters, "") }
            .filter { it.isNotEmpty() }

    private fun prefixMatchesArtist(prefix: String, artist: String): Boolean {
        val artistTokens = artistTokens(artist)
        return artistTokens(prefix).any { it in artistTokens }
    }

    private fun isUnknown(artist: String): Boolean = artist.isBlank() || artist == UNKNOWN_ARTIST

    data class Parsed(val title: String, val artistFromFile: String?)

    data class Clean(val title: String, val artist: String)

    /**
     * Interprets [rawTitle] as a collected audio file name. Returns null when it
     * does not end in a known audio extension, so ordinary song titles are untouched.
     *
     * A "prefix - rest" name only loses its prefix when [knownArtist] is unknown
     * (the prefix then becomes the artist) or when the prefix names the known
     * artist(s); a title such as "Love - Story.mp3" survives intact.
     */
    fun parseFileName(rawTitle: String, knownArtist: String): Parsed? {
        if (!audioFileExtension.containsMatchIn(rawTitle)) return null
        val base = rawTitle.replace(audioFileExtension, "").trim()
        if (base.isEmpty()) return Parsed(rawTitle, null)
        val separator = base.indexOf(" - ")
        if (separator <= 0) return Parsed(base, null)
        val prefix = base.substring(0, separator).trim()
        val rest = base.substring(separator + 3).trim()
        if (prefix.isEmpty() || rest.isEmpty()) return Parsed(base, null)
        return when {
            isUnknown(knownArtist) -> Parsed(rest, prefix)
            prefixMatchesArtist(prefix, knownArtist) -> Parsed(rest, null)
            else -> Parsed(base, null)
        }
    }

    fun clean(title: String, artist: String): Clean {
        val parsed = parseFileName(title, artist) ?: return Clean(title, artist)
        return Clean(
            title = parsed.title.ifEmpty { title },
            artist = parsed.artistFromFile ?: artist,
        )
    }

    fun sanitize(song: Song): Song {
        if (!audioFileExtension.containsMatchIn(song.title)) return song
        val cleaned = clean(song.title, song.artist)
        if (cleaned.title == song.title && cleaned.artist == song.artist) return song
        return song.copy(title = cleaned.title, artist = cleaned.artist)
    }
}
