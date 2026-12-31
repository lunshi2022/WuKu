package com.cleartune.music.apple.embedded

import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64
import java.util.Locale

internal data class TimedWord(val startMs: Long, val endMs: Long, val text: String)

internal data class TimedLine(
    val timeMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<TimedWord> = emptyList(),
    /** Official translation from the KRC `[language:]` payload or bilingual LRC; null when absent. */
    val translation: String? = null,
)

/** KRC / LRC decoding and non-lyric filtering, ported from the former gateway. */
internal object KugouLyrics {
    private val header = Regex("^\\[(\\d{1,9}),(\\d{1,9})\\](.*)$")
    private val token = Regex("<(\\d+),(\\d+),-?\\d+>([^<]*)")
    private val anyTag = Regex("<[^>]+>")
    private val lrcStamp = Regex("^\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]")
    private const val LANGUAGE_PREFIX = "[language:"
    private const val LANGUAGE_TYPE_TRANSLATION = 1

    private val creditKeywords = Regex(
        "(作词|作曲|填词|谱曲|编曲|制作|后期|监制|出品|发行|混音|母带|录音|配唱|和声|和音|合声|人声|指导|统筹|企划|策划|营销|推广|协力|经纪|版权|词曲|OP|SP|吉他|贝斯|鼓手|键盘|弦乐|钢琴|封面|设计|鸣谢|感谢|导演|摄影|美术|宣发|宣传|演唱|原唱)",
        RegexOption.IGNORE_CASE,
    )
    private val promoMarkers = listOf(
        Regex("本歌曲翻唱由"),
        Regex("一键翻唱如此简单"),
        Regex("更多好听(的)?(歌曲|音乐).*(酷狗|客户端|下载)"),
        Regex("(下载|打开).*(酷狗音乐?|客户端).*(听歌|收听|发现更多)"),
    )

    // Some KRC/LRC feeds start with a timed title card copied from the file
    // headers, e.g. "半场烟雨 (《一伞烟雨》影视剧插曲) - 于朦胧/李子璇".
    // It is only metadata when it is the very first timed line, starts in the
    // first five seconds, and matches the known title plus artist (or a media
    // descriptor attached to the exact title). Ordinary lyrics that merely
    // mention the title or artist are left untouched.
    private const val METADATA_LEAD_MAX_MS = 5_000L
    private val metadataDash = Regex("""\s+[-–—－]\s+""")
    private val trailingBracketNote = Regex("""^(.+?)\s*[（(【\[]\s*([^（()）【】\[\]]+?)\s*[）)】\]]\s*$""")
    private val metadataIdentityNoise = Regex("""[^\p{L}\p{N}]+""")
    private val artistDelimiters = Regex("""\s*(?:、|,|，|/|／|&|＆|;|；|\||\+)\s*""")
    private val mediaDescriptorMarkers = Regex(
        """(影视剧|电视剧|电影|网剧|短剧|微电影|动画|动漫|番剧|剧集|纪录片|综艺|广播剧|游戏|主题曲|片头曲|片尾曲|插曲|推广曲|宣传曲|概念曲|角色曲|人物曲|定情曲|原声|OST|soundtrack|theme\s*song|original\s+(?:motion\s+picture|series|soundtrack)|TV\s+series|motion\s+picture|film|drama|anime)""",
        RegexOption.IGNORE_CASE,
    )

    fun parseKrcLine(rawLine: String): TimedLine? {
        val line = rawLine.trim()
        val match = header.find(line) ?: return null
        val lineStart = match.groupValues[1].toLong()
        val lineDuration = match.groupValues[2].toLong()
        val body = match.groupValues[3]
        val words = mutableListOf<TimedWord>()
        for (entry in token.findAll(body)) {
            val text = entry.groupValues[3]
            if (text.isEmpty()) continue
            val start = lineStart + entry.groupValues[1].toLong()
            val duration = entry.groupValues[2].toLong()
            words += TimedWord(start, maxOf(start, start + duration), text)
        }
        if (words.isEmpty()) {
            val plain = body.replace(anyTag, "").trim()
            if (plain.isEmpty()) return null
            return TimedLine(lineStart, lineStart + lineDuration, plain, emptyList())
        }
        while (words.isNotEmpty() && words.first().text.isBlank()) words.removeAt(0)
        while (words.isNotEmpty() && words.last().text.isBlank()) words.removeAt(words.lastIndex)
        if (words.isEmpty()) return null
        words[0] = words[0].copy(text = words[0].text.replace(Regex("^\\s+"), ""))
        words[words.lastIndex] = words[words.lastIndex].copy(text = words[words.lastIndex].text.replace(Regex("\\s+$"), ""))
        val text = words.joinToString("") { it.text }
        if (text.isBlank()) return null
        return TimedLine(lineStart, lineStart + maxOf(0L, lineDuration), text, words.toList())
    }

    fun parseKrc(raw: String): List<TimedLine> {
        val content = raw.removePrefix("\uFEFF")
        val rawLines = content.split(Regex("\\r?\\n"))
        // The KRC `[language:]` variant track aligns 1:1 with raw timed lines,
        // including blank/instrumental rows; never align it to filtered lines.
        val rawTimed = rawLines.mapNotNull { rawLine ->
            val trimmed = rawLine.trim()
            val match = header.find(trimmed) ?: return@mapNotNull null
            match.groupValues[1].toLong() to parseKrcLine(trimmed)
        }
        val translations = alignTranslations(rawTimed, parseKrcTranslationRows(content))
        val lines = mutableListOf<TimedLine>()
        for ((index, entry) in rawTimed.withIndex()) {
            val parsed = entry.second ?: continue
            val translation = cleanTranslation(translations?.getOrNull(index), parsed.text)
            lines += parsed.copy(translation = translation)
        }
        return lines.sortedBy { it.timeMs }
    }

    fun parseLrc(raw: String): List<TimedLine> {
        val lines = mutableListOf<TimedLine>()
        for (rawLine in raw.removePrefix("\uFEFF").split(Regex("\\r?\\n"))) {
            val stamps = mutableListOf<Long>()
            var rest = rawLine.trim()
            while (true) {
                val match = lrcStamp.find(rest) ?: break
                val minutes = match.groupValues[1].toLong()
                val seconds = match.groupValues[2].toLong()
                val fractionRaw = match.groupValues[3]
                val fraction = if (fractionRaw.isNotEmpty()) fractionRaw.padEnd(3, '0').take(3).toLong() else 0L
                stamps += minutes * 60000L + seconds * 1000L + fraction
                rest = rest.substring(match.range.last + 1).trimStart()
            }
            if (stamps.isEmpty()) continue
            val text = rest.replace(anyTag, "").trim()
            if (text.isEmpty()) continue
            for (time in stamps) lines += TimedLine(time, 0L, text, emptyList())
        }
        return mergeSameTimeTranslations(lines.sortedBy { it.timeMs })
    }

    private fun mergeSameTimeTranslations(lines: List<TimedLine>): List<TimedLine> {
        if (lines.size < 2) return lines
        val merged = ArrayList<TimedLine>(lines.size)
        for (line in lines) {
            val last = merged.lastOrNull()
            // Same-timestamp disclaimer / variant header rows are metadata,
            // not a second sung line; drop them instead of rendering them.
            if (last != null &&
                last.words.isEmpty() &&
                line.words.isEmpty() &&
                line.timeMs == last.timeMs &&
                isVariantHeaderRow(line.text)
            ) {
                continue
            }
            if (last != null &&
                last.translation == null &&
                last.words.isEmpty() &&
                line.words.isEmpty() &&
                line.timeMs == last.timeMs &&
                isDisplayableLyricLine(last.text) &&
                isDisplayableLyricLine(line.text) &&
                !sameLyricText(last.text, line.text)
            ) {
                val translation = cleanTranslation(line.text, last.text)
                if (translation != null) {
                    merged[merged.lastIndex] = last.copy(translation = translation)
                    continue
                }
            }
            merged += line
        }
        return merged
    }

    private fun extractLanguagePayload(raw: String): String? {
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.startsWith(LANGUAGE_PREFIX) && trimmed.endsWith("]")) {
                val payload = trimmed.substring(LANGUAGE_PREFIX.length, trimmed.length - 1).trim()
                if (payload.isNotEmpty()) return payload
            }
        }
        return null
    }

    private fun decodeBase64Flexible(encoded: String): ByteArray? {
        val normalized = encoded.replace('-', '+').replace('_', '/').filterNot { it.isWhitespace() }
        if (normalized.isEmpty()) return null
        val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
        return runCatching { Base64.getDecoder().decode(padded) }.getOrNull()
    }

    /** One row of the KRC `[language:]` translation track. */
    private data class LanguageRow(
        /** Present only for rare `[timeMs, text]` rows; null for index-aligned rows. */
        val timeMs: Long? = null,
        val text: String = "",
    )

    private fun parseKrcTranslationRows(raw: String): List<LanguageRow>? {
        val payload = extractLanguagePayload(raw) ?: return null
        val bytes = decodeBase64Flexible(payload) ?: return null
        val json = runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull() ?: return null
        val content = json.optJSONArray("content") ?: return null
        for (trackIndex in 0 until content.length()) {
            val track = content.optJSONObject(trackIndex) ?: continue
            if (KugouNormalize.toSafeInt(track.opt("type"), -1) != LANGUAGE_TYPE_TRANSLATION) continue
            val rows = track.optJSONArray("lyricContent") ?: continue
            val result = ArrayList<LanguageRow>(rows.length())
            for (rowIndex in 0 until rows.length()) {
                result += parseLanguageRow(rows.optJSONArray(rowIndex))
            }
            if (result.isNotEmpty()) return result
        }
        return null
    }

    private fun parseLanguageRow(row: JSONArray?): LanguageRow {
        if (row == null) return LanguageRow(text = "")
        // Only a strict [number, text] pair is a timed row; multi-column rows
        // whose first cell merely looks like a number stay index-aligned.
        if (row.length() == 2 && row.opt(0) is Number && row.opt(1) is String) {
            return LanguageRow(timeMs = (row.opt(0) as Number).toLong(), text = (row.opt(1) as String).trim())
        }
        val cells = ArrayList<String>()
        for (cellIndex in 0 until row.length()) {
            val text = (row.opt(cellIndex) as? String)?.trim().orEmpty()
            if (text.isNotEmpty() && cells.none { it == text }) cells += text
        }
        return LanguageRow(text = cells.joinToString("\n"))
    }

    private fun alignTranslations(
        rawTimed: List<Pair<Long, TimedLine?>>,
        rows: List<LanguageRow>?,
    ): List<String?>? {
        if (rows == null || rawTimed.isEmpty()) return null
        if (rows.any { it.timeMs != null }) {
            val timedByStart = HashMap<Long, String>()
            val untimed = ArrayList<String>()
            for (row in rows) {
                val start = row.timeMs
                if (start != null) {
                    if (row.text.isNotEmpty()) timedByStart[start] = row.text
                } else {
                    untimed += row.text
                }
            }
            var nextUntimed = 0
            return rawTimed.map { (start, _) ->
                timedByStart[start] ?: untimed.getOrNull(nextUntimed++) ?: ""
            }
        }
        val indexed = rows.map { it.text }
        alignIndexedTranslations(indexed, rawTimed.map { it.second })?.let { return it }
        // Some tracks insert a disclaimer/harmony header row that owns no main
        // lyric line; drop only such header rows and retry alignment.
        val withoutHeaders = indexed.filter { !isVariantHeaderRow(it) }
        if (withoutHeaders.size != indexed.size) {
            alignIndexedTranslations(withoutHeaders, rawTimed.map { it.second })?.let { return it }
        }
        return null
    }

    private fun alignIndexedTranslations(rows: List<String>, rawTimed: List<TimedLine?>): List<String?>? {
        if (rows.isEmpty()) return null
        val count = rawTimed.size
        if (rows.size == count) return rows
        if (rows.size > count && rows.drop(count).all { it.isBlank() }) return rows.take(count)
        if (rows.size < count && rawTimed.drop(rows.size).all { it == null || it.text.isBlank() }) {
            // Missing trailing rows are only acceptable when the remaining main
            // lines are blank placeholders; a non-blank row may not land on a
            // blank main line (that would indicate a shifted track).
            val landsOnBlank = rows.indices.any { index ->
                val line = rawTimed.getOrNull(index)
                (line == null || line.text.isBlank()) && rows[index].isNotBlank()
            }
            if (!landsOnBlank) return rows + List(count - rows.size) { "" }
        }
        return null
    }

    private fun cleanTranslation(candidate: String?, original: String): String? {
        val text = candidate?.trim().orEmpty()
        if (text.isEmpty()) return null
        if (isVariantHeaderRow(text)) return null
        if (sameLyricText(original, text)) return null
        return text
    }

    private fun isVariantHeaderRow(text: String): Boolean =
        text.contains("谐音标注") || (text.contains("著作权") && text.contains("享有"))

    private fun sameLyricText(a: String, b: String): Boolean = compactLyricText(a) == compactLyricText(b)

    private fun compactLyricText(text: String): String =
        text.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    /**
     * Feeds occasionally prepend production credits or timed promotional copy.
     * Only clearly non-lyric lines are removed; everything else is verbatim.
     */
    fun isDisplayableLyricLine(text: String?): Boolean {
        val normalized = (text ?: "").replace(Regex("""^[\s"'“”‘’「」『』（）()【】]+"""), "").trim()
        if (normalized.isEmpty()) return false
        val label = Regex("^([^：:]{1,20})[：:]").find(normalized)?.groupValues?.get(1)?.trim().orEmpty()
        if (label.isNotEmpty() && Regex("^[\\u4e00-\\u9fffA-Za-z&/、·•\\s]+\$").matches(label)) {
            if (label == "词" || label == "曲" || creditKeywords.containsMatchIn(label)) return false
        }
        return promoMarkers.none { it.containsMatchIn(normalized) }
    }

    private data class TitleParts(val core: String, val note: String?)

    private fun splitTitleAndNote(raw: String): TitleParts {
        val trimmed = raw.trim()
        val match = trailingBracketNote.matchEntire(trimmed)
        return if (match != null) {
            TitleParts(match.groupValues[1].trim(), match.groupValues[2].trim())
        } else {
            TitleParts(trimmed, null)
        }
    }

    private fun identity(value: String): String =
        value.lowercase(Locale.ROOT).replace(metadataIdentityNoise, "")

    private fun artistTokens(value: String): Set<String> =
        value.split(artistDelimiters).map(::identity).filter { it.isNotEmpty() }.toSet()

    private fun artistsMatch(lineArtist: String, trackArtist: String): Boolean {
        val lineIdentity = identity(lineArtist)
        val trackIdentity = identity(trackArtist)
        if (lineIdentity.isEmpty() || trackIdentity.isEmpty()) return false
        if (lineIdentity == trackIdentity) return true
        val lineTokens = artistTokens(lineArtist)
        val trackTokens = artistTokens(trackArtist)
        if (lineTokens.isEmpty() || trackTokens.isEmpty()) return false
        return lineTokens == trackTokens ||
            lineTokens.all { it in trackTokens } ||
            trackTokens.all { it in lineTokens }
    }

    private fun titleMatches(trackTitle: String, candidateLeft: String): Boolean {
        val trackCore = identity(splitTitleAndNote(trackTitle).core)
        val candidateCore = identity(splitTitleAndNote(candidateLeft).core)
        if (trackCore.isEmpty() || candidateCore.isEmpty()) return false
        return candidateCore == trackCore || candidateCore == identity(trackTitle)
    }

    /**
     * Explainable first-line rule for the timed title card that Kugou KRC files
     * sometimes copy from `[ti:]` / `[ar:]`:
     * 1. Only the first timed line and only when it starts within 5 s.
     * 2. `title [（bracketed note）] <space-dash-space> artist-list`, where
     *    the title part matches the track title and the artist list matches
     *    the track artist (punctuation and 、/& separators are normalized).
     *    This covers e.g. `半场烟雨 (《一伞烟雨》影视剧插曲) - 于朦胧/李子璇`.
     * 3. Or `title (media descriptor)` without an artist, where the bracketed
     *    note explicitly names a film/TV/game/OST/theme/insert-song context.
     * Anything else (lyrics that quote the title, a similar line later in the
     * song, a different artist, or an unstyled title mention) is preserved.
     */
    internal fun isLeadingMetadataLine(line: TimedLine, title: String, artist: String): Boolean {
        if (title.isBlank() || line.timeMs !in 0L..METADATA_LEAD_MAX_MS) return false
        val raw = line.text.replace(Regex("""\s+"""), " ").trim()
        if (raw.isEmpty()) return false
        val dash = metadataDash.find(raw)
        if (dash != null) {
            val left = raw.substring(0, dash.range.first).trim()
            val right = raw.substring(dash.range.last + 1).trim()
            if (left.isEmpty() || right.isEmpty()) return false
            if (!titleMatches(title, left)) return false
            if (artist.isBlank() || !artistsMatch(right, artist)) return false
            val note = splitTitleAndNote(left).note
            if (note != null && note.length > 80) return false
            return true
        }
        val parts = splitTitleAndNote(raw)
        val note = parts.note ?: return false
        if (note.length > 80 || !mediaDescriptorMarkers.containsMatchIn(note)) return false
        return titleMatches(title, parts.core)
    }

    internal fun withoutLeadingMetadataLine(lines: List<TimedLine>, title: String, artist: String): List<TimedLine> {
        if (lines.isEmpty()) return lines
        return if (isLeadingMetadataLine(lines.first(), title, artist)) lines.drop(1) else lines
    }

    fun displayable(lines: List<TimedLine>): List<TimedLine> = lines.filter { isDisplayableLyricLine(it.text) }

    fun displayableForTrack(lines: List<TimedLine>, title: String, artist: String): List<TimedLine> =
        displayable(withoutLeadingMetadataLine(lines, title, artist))

    fun lineToJson(line: TimedLine): JSONObject = JSONObject().apply {
        put("timeMs", line.timeMs)
        put("endMs", line.endMs)
        put("text", line.text)
        val wordArray = JSONArray()
        for (word in line.words) {
            wordArray.put(
                JSONObject().apply {
                    put("startMs", word.startMs)
                    put("endMs", word.endMs)
                    put("text", word.text)
                },
            )
        }
        put("words", wordArray)
        line.translation?.let { put("translation", it) }
    }
}
