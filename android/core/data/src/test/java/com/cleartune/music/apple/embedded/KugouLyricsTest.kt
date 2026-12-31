package com.cleartune.music.apple.embedded

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class KugouLyricsTest {
    private fun krcChars(startMs: Long, text: String, stepMs: Long = 100L): String {
        val tokens = text.mapIndexed { index, ch ->
            "<${index * stepMs},$stepMs,0>$ch"
        }.joinToString("")
        return "[$startMs,${text.length * stepMs}]$tokens"
    }

    @Test
    fun halfTownRainTitleCardIsDroppedBeforeCreditsAndRealLyrics() {
        val raw = listOf(
            "[id:\$00000000]",
            "[ti:半场烟雨 (《一伞烟雨》影视剧插曲)]",
            "[ar:于朦胧/李子璇]",
            "[al:一伞烟雨]",
            "[offset:0]",
            krcChars(149L, "半场烟雨 (《一伞烟雨》影视剧插曲) - 于朦胧/李子璇"),
            krcChars(4341L, "词：刘凤瑶/王健美/马力遥"),
            krcChars(6301L, "曲：刘凤瑶"),
            krcChars(32100L, "风不忍凌乱 紧锁的眉间"),
            krcChars(39020L, "雨不忍连绵 伞下的泪眼"),
        ).joinToString("\n")

        val parsed = KugouLyrics.parseKrc(raw)
        assertEquals(5, parsed.size)
        assertEquals("半场烟雨 (《一伞烟雨》影视剧插曲) - 于朦胧/李子璇", parsed.first().text)
        assertTrue(parsed.drop(1).all { it.words.isNotEmpty() })

        val kept = KugouLyrics.displayableForTrack(parsed, title = "半场烟雨", artist = "于朦胧、李子璇")
        assertEquals(
            listOf("风不忍凌乱 紧锁的眉间", "雨不忍连绵 伞下的泪眼"),
            kept.map { it.text },
        )
    }

    @Test
    fun leadingMetadataRuleCoversSeparatorAndPunctuationVariants() {
        val cases = listOf(
            "半场烟雨 - 于朦胧/李子璇" to "于朦胧、李子璇",
            "半场烟雨（《一伞烟雨》影视剧插曲） - 于朦胧 / 李子璇" to "于朦胧、李子璇",
            "半场烟雨 (《一伞烟雨》影视剧插曲) - 于朦胧、李子璇" to "于朦胧、李子璇",
            "半场烟雨 - 李子璇 / 于朦胧" to "于朦胧、李子璇",
            "Sea Wide Sky (Original TV Series Soundtrack) - Right Artist" to "Right Artist",
            "Sea Wide Sky - Right Artist" to "Right Artist",
            "Sea Wide Sky (Live) - Right/Artist" to "Right、Artist",
        )
        for ((line, artists) in cases) {
            val title = if (line.startsWith("Sea Wide")) "Sea Wide Sky" else "半场烟雨"
            assertTrue(line, KugouLyrics.isLeadingMetadataLine(TimedLine(149L, 3000L, line), title, artists))
        }
        // A title plus an explicit film/TV/OST descriptor is metadata even when
        // the artist portion is omitted.
        assertTrue(
            KugouLyrics.isLeadingMetadataLine(
                TimedLine(0L, 2000L, "半场烟雨（《一伞烟雨》影视剧插曲）"),
                "半场烟雨",
                "于朦胧、李子璇",
            ),
        )
    }

    @Test
    fun ordinaryLyricsThatMentionTitleArtistOrMediaWordsArePreserved() {
        val title = "半场烟雨"
        val artist = "于朦胧、李子璇"
        val kept = listOf(
            TimedLine(0L, 1000L, "半场烟雨里 我又想起你"),
            TimedLine(0L, 1000L, "半场烟雨"),
            TimedLine(0L, 1000L, "半场烟雨 (Live)"),
            TimedLine(0L, 1000L, "半场烟雨 - 另一个歌手"),
            TimedLine(0L, 1000L, "半场烟雨-于朦胧/李子璇"),
            TimedLine(0L, 1000L, "于朦胧的雨 - 李子璇"),
            TimedLine(0L, 1000L, "我在雨里想着你 - 于朦胧/李子璇"),
            TimedLine(5_500L, 1000L, "半场烟雨 (《一伞烟雨》影视剧插曲) - 于朦胧/李子璇"),
            TimedLine(-1L, 1000L, "半场烟雨 - 于朦胧/李子璇"),
        )
        for (line in kept) {
            assertFalse(line.toString(), KugouLyrics.isLeadingMetadataLine(line, title, artist))
        }

        // Only the leading timed line is considered; the same text later is
        // never dropped by this rule.
        val lines = listOf(
            TimedLine(6000L, 1000L, "第一句真正的歌词"),
            TimedLine(7000L, 1000L, "半场烟雨 - 于朦胧/李子璇"),
        )
        assertEquals(lines, KugouLyrics.withoutLeadingMetadataLine(lines, title, artist))
        // Missing track metadata also means we cannot prove it is a title card.
        assertFalse(
            KugouLyrics.isLeadingMetadataLine(
                TimedLine(0L, 1000L, "半场烟雨 - 于朦胧/李子璇"),
                "",
                "",
            ),
        )
    }

    @Test
    fun krcWordTimingStaysCharacterExactForChinesePunctuation() {
        val text = "风不忍凌乱，紧锁的眉间！"
        val line = KugouLyrics.parseKrcLine(krcChars(32100L, text))
        requireNotNull(line)
        assertEquals(text, line.text)
        assertEquals(text, line.words.joinToString("") { it.text })
        assertEquals(32100L, line.words.first().startMs)
        assertEquals(32100L + text.length * 100L, line.words.last().endMs)
    }

    @Test
    fun englishLongLineKeepsWordsSpacesAndPunctuation() {
        val text = "When the long winding road keeps calling out your name, I will still be singing through the rain tonight!"
        val tokens = listOf(
            "When", " ", "the", " ", "long", " ", "winding", " ", "road", " ", "keeps", " ",
            "calling", " ", "out", " ", "your", " ", "name,", " ", "I", " ", "will", " ", "still", " ",
            "be", " ", "singing", " ", "through", " ", "the", " ", "rain", " ", "tonight!",
        )
        val body = tokens.mapIndexed { index, token ->
            val start = index * 80L
            "<$start,80,0>$token"
        }.joinToString("")
        val line = KugouLyrics.parseKrcLine("[1000,6000]$body")
        requireNotNull(line)
        assertEquals(text, line.text)
        assertEquals(text, line.words.joinToString("") { it.text })
        assertTrue(line.words.any { it.text == " " })
        assertTrue(line.words.any { it.text == "name," })
        assertTrue(line.words.any { it.text == "tonight!" })
        assertEquals(
            listOf("When the long winding road keeps calling out your name, I will still be singing through the rain tonight!"),
            KugouLyrics.displayableForTrack(
                listOf(line),
                title = "Sea Wide Sky",
                artist = "Right Artist",
            ).map { it.text },
        )
    }

    @Test
    fun englishKrcTokensWithTrailingSpacesAndApostrophesStayWrappableAndExact() {
        // Real English KRC returns short word tokens with trailing spaces (for
        // example "And ", "you'd ") rather than separate whitespace tokens.
        val tokens = listOf(
            "And ", "that ", "you'd ", "be ", "reminded ", "that ", "for ", "me ", "it ", "isn't ", "over.",
        )
        val text = tokens.joinToString("")
        val body = tokens.mapIndexed { index, token ->
            val start = index * 120L
            "<$start,120,0>$token"
        }.joinToString("")
        val line = KugouLyrics.parseKrcLine("[66236,4500]$body")
        requireNotNull(line)
        assertEquals("And that you'd be reminded that for me it isn't over.", line.text)
        assertEquals(tokens, line.words.map { it.text })
        assertEquals(text, line.words.joinToString("") { it.text })
        assertTrue(line.words.all { it.text.length <= 10 })
        assertEquals(
            listOf(line.text),
            KugouLyrics.displayableForTrack(
                listOf(line),
                title = "Someone Like You",
                artist = "Adele",
            ).map { it.text },
        )
    }

    @Test
    fun japaneseAndKoreanLyricsAreParsedAndNeverMistakenForMetadata() {
        val japanese = "君の名前を呼ぶ声が、遠い空の向こうまで届く。"
        val korean = "너의 이름을 부르면, 내 마음이 조용히 녹아내려."
        val lines = listOf(
            KugouLyrics.parseKrcLine(krcChars(8000L, japanese)),
            KugouLyrics.parseKrcLine(krcChars(12000L, korean)),
        ).map { requireNotNull(it) }

        assertEquals(japanese, lines[0].text)
        assertEquals(japanese, lines[0].words.joinToString("") { it.text })
        assertTrue(lines[0].words.any { it.text == "、" })
        assertEquals(korean, lines[1].text)
        assertEquals(korean, lines[1].words.joinToString("") { it.text })
        assertTrue(lines[1].words.any { it.text == "," })
        assertTrue(lines[1].words.any { it.text == "." })

        val kept = KugouLyrics.displayableForTrack(lines, title = "君の名前", artist = "テスト歌手")
        assertEquals(listOf(japanese, korean), kept.map { it.text })
    }

    @Test
    fun lrcOnlyFallbackKeepsLineSyncedMultilingualLyricsAfterMetadataFilter() {
        val raw = listOf(
            "[ti:半场烟雨 (《一伞烟雨》影视剧插曲)]",
            "[ar:于朦胧/李子璇]",
            "[00:00.15]半场烟雨 (《一伞烟雨》影视剧插曲) - 于朦胧/李子璇",
            "[00:04.34]词：刘凤瑶/王健美/马力遥",
            "[00:05.50]风不忍凌乱，紧锁的眉间！",
            "[00:10.00]I'm singing in the rain, I'm singing in the rain — what a glorious feeling tonight!",
            "[00:15.00]君の名前を呼ぶ声が聞こえる。",
            "[00:20.00]너의 이름을 부르면 내 마음이 녹아내려.",
        ).joinToString("\n")

        val parsed = KugouLyrics.parseLrc(raw)
        assertEquals(6, parsed.size)
        assertTrue(parsed.all { it.words.isEmpty() })
        val kept = KugouLyrics.displayableForTrack(parsed, title = "半场烟雨", artist = "于朦胧、李子璇")
        assertEquals(
            listOf(
                "风不忍凌乱，紧锁的眉间！",
                "I'm singing in the rain, I'm singing in the rain — what a glorious feeling tonight!",
                "君の名前を呼ぶ声が聞こえる。",
                "너의 이름을 부르면 내 마음이 녹아내려.",
            ),
            kept.map { it.text },
        )
        assertTrue(kept.all { it.words.isEmpty() })
    }

    @Test
    fun existingCreditAndPromoFilteringStillLeavesOrdinaryDialogues() {
        val rejected = listOf(
            "作词：苏瓦",
            "作曲: 罗嘉娴",
            "编曲：森森",
            "和音/人声录音指导：示例老师",
            "推广协力：示例团队",
            "后期：郑硕/祁隆",
            "后期制作：示例工作室",
            "「本歌曲翻唱由某某提供生产能力 一键翻唱如此简单！",
            "下载酷狗音乐客户端收听更多好听歌曲",
        )
        for (line in rejected) assertFalse(line, KugouLyrics.isDisplayableLyricLine(line))
        val accepted = listOf(
            "今天的风很温柔",
            "Hello world",
            "作曲系的同学",
            "OP",
            "可是你对我说：别回头",
            "我在唱一首歌：关于青春",
            "妈妈：今天吃什么",
        )
        for (line in accepted) assertTrue(line, KugouLyrics.isDisplayableLyricLine(line))
    }

    private fun languageTag(rows: List<Any?>, type: Int = 1, urlSafe: Boolean = true): String {
        val lyricContent = JSONArray()
        for (row in rows) {
            when (row) {
                null -> lyricContent.put(JSONObject.NULL)
                is List<*> -> lyricContent.put(JSONArray().apply { row.forEach { put(it) } })
                else -> lyricContent.put(row)
            }
        }
        val content = JSONArray()
            .put(JSONObject().put("type", 0).put("lyricContent", JSONArray().put(JSONArray().put("ignored romanization"))))
            .put(JSONObject().put("type", type).put("lyricContent", lyricContent))
        val bytes = JSONObject().put("content", content).toString().toByteArray(Charsets.UTF_8)
        val encoded = if (urlSafe) {
            Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        } else {
            Base64.getEncoder().encodeToString(bytes)
        }
        return "[language:$encoded]"
    }

    @Test
    fun krcLanguageTrackAlignsTranslationsToRawTimedRowsIncludingBlankLines() {
        val raw = listOf(
            "[id:\$00000000]",
            "[ti:Hello World]",
            krcChars(1000L, "Hello"),
            // Blank timed row: parseKrcLine returns null, but the language
            // track still owns a slot for it.
            "[2000,1000]",
            krcChars(3000L, "World"),
            languageTag(listOf(listOf("你好"), null, listOf("世界"))),
        ).joinToString("\n")

        val parsed = KugouLyrics.parseKrc(raw)
        assertEquals(2, parsed.size)
        assertEquals("Hello", parsed[0].text)
        assertEquals("你好", parsed[0].translation)
        assertEquals("World", parsed[1].text)
        assertEquals("世界", parsed[1].translation)
    }

    @Test
    fun krcTranslationToleratesTrailingBlankRowsButDiscardsMismatch() {
        val base = listOf(
            "[ti:Hello]",
            krcChars(1000L, "Hello"),
            krcChars(2000L, "World"),
            krcChars(3000L, "Again"),
        )
        val padded = (base + languageTag(listOf(listOf("你好"), listOf("世界"), listOf("再一次"), "", null, ""))).joinToString("\n")
        val parsedPadded = KugouLyrics.parseKrc(padded)
        assertEquals(listOf("你好", "世界", "再一次"), parsedPadded.map { it.translation })

        val mismatched = (base + languageTag(listOf(listOf("你好"), listOf("世界")))).joinToString("\n")
        val parsedMismatch = KugouLyrics.parseKrc(mismatched)
        assertEquals(3, parsedMismatch.size)
        assertTrue(parsedMismatch.all { it.translation == null })

        val malformed = (base + "[language:not-valid-base64!!]").joinToString("\n")
        val parsedMalformed = KugouLyrics.parseKrc(malformed)
        assertEquals(3, parsedMalformed.size)
        assertTrue(parsedMalformed.all { it.translation == null })

        val wrongType = (base + languageTag(listOf(listOf("roman"), listOf("roman"), listOf("roman")), type = 0)).joinToString("\n")
        assertTrue(KugouLyrics.parseKrc(wrongType).all { it.translation == null })
    }

    @Test
    fun krcTranslationDropsSameTextVariantHeadersAndJoinsMultipleCells() {
        val raw = listOf(
            "[ti:Test]",
            krcChars(1000L, "Hello, World!"),
            krcChars(2000L, "Line two"),
            krcChars(3000L, "Line three"),
            krcChars(4000L, "Line four"),
            krcChars(5000L, "Line five"),
            languageTag(
                listOf(
                    listOf("hello world"),
                    listOf("谐音标注：Line two"),
                    listOf("本歌词著作权归原作者享有"),
                    listOf("译文甲", "译文甲", "译文乙"),
                    listOf("  ", null),
                ),
            ),
        ).joinToString("\n")

        val parsed = KugouLyrics.parseKrc(raw)
        assertEquals(5, parsed.size)
        assertNull(parsed[0].translation)
        assertNull(parsed[1].translation)
        assertNull(parsed[2].translation)
        assertEquals("译文甲\n译文乙", parsed[3].translation)
        assertNull(parsed[4].translation)

        val json = KugouLyrics.lineToJson(parsed[3])
        assertEquals("译文甲\n译文乙", json.optString("translation"))
        assertFalse(KugouLyrics.lineToJson(parsed[0]).has("translation"))
    }

    @Test
    fun krcTranslationFiltersCopyrightHeaderInPlaceOrDropsAnInsertedHeaderRow() {
        val main = listOf(
            "[ti:Test]",
            krcChars(1000L, "Because of You - Kelly Clarkson"),
            krcChars(2000L, "Ooh"),
            krcChars(3000L, "Hello"),
            krcChars(4000L, "World"),
        )
        // Structure 1: the disclaimer owns slot 0 (1:1 length); filtering it
        // must not shift the following translations.
        val inPlace = (main + languageTag(listOf(
            listOf("腾讯享有本翻译作品的著作权"),
            listOf(""),
            listOf("你好"),
            listOf("世界"),
        ))).joinToString("\n")
        assertEquals(
            listOf(null, null, "你好", "世界"),
            KugouLyrics.parseKrc(inPlace).map { it.translation },
        )

        // Structure 2: the disclaimer is an extra inserted row (rows = main + 1);
        // removing only that header row restores 1:1 alignment.
        val inserted = (main + languageTag(listOf(
            listOf(""),
            listOf(""),
            listOf("腾讯享有本翻译作品的著作权"),
            listOf("你好"),
            listOf("世界"),
        ))).joinToString("\n")
        assertEquals(
            listOf(null, null, "你好", "世界"),
            KugouLyrics.parseKrc(inserted).map { it.translation },
        )
    }

    @Test
    fun krcTranslationSupportsTimedRowsAndTrailingBlankMainLines() {
        val timedMain = listOf(
            "[ti:Test]",
            krcChars(1000L, "First"),
            krcChars(4000L, "Second"),
        )
        val allTimed = (timedMain + languageTag(listOf(listOf(1000, "时间戳译文一"), listOf(4000, "时间戳译文二")))).joinToString("\n")
        assertEquals(listOf("时间戳译文一", "时间戳译文二"), KugouLyrics.parseKrc(allTimed).map { it.translation })

        val mixed = (timedMain + languageTag(listOf(listOf(1000, "时间戳译文"), listOf("索引译文")))).joinToString("\n")
        assertEquals(listOf("时间戳译文", "索引译文"), KugouLyrics.parseKrc(mixed).map { it.translation })

        val trailingBlankMain = listOf(
            "[ti:Test]",
            krcChars(1000L, "First"),
            "[2000,1000]",
        )
        val shorter = (trailingBlankMain + languageTag(listOf(listOf("第一句译文")))).joinToString("\n")
        val parsed = KugouLyrics.parseKrc(shorter)
        assertEquals(1, parsed.size)
        assertEquals("第一句译文", parsed[0].translation)
    }

    @Test
    fun lrcSameTimestampSecondLineBecomesOfficialTranslation() {
        val raw = listOf(
            "[ti:Hello]",
            "[00:10.00]Hello",
            "[00:10.00]你好",
            "[00:20.00]World",
            "[00:20.00]World",
            "[00:30.00]Again",
            "[00:30.00]本歌词著作权归原作者享有",
        ).joinToString("\n")

        val parsed = KugouLyrics.parseLrc(raw)
        assertEquals(4, parsed.size)
        assertEquals("Hello", parsed[0].text)
        assertEquals("你好", parsed[0].translation)
        assertEquals("World", parsed[1].text)
        assertNull(parsed[1].translation)
        assertEquals("World", parsed[2].text)
        assertNull(parsed[2].translation)
        assertEquals("Again", parsed[3].text)
        assertNull(parsed[3].translation)
    }
}
