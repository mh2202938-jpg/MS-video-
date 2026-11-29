package com.example.subtitle

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

object UniversalSubtitleParser {

    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val ASS_OVERRIDE_REGEX = Regex("\\{[^}]*\\}")
    private val NUMERIC_ENTITY_REGEX = Regex("&#(x?[0-9a-fA-F]+);")
    private val SRT_TIME_REGEX = Regex(
        "(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})\\s*-->\\s*(\\d{1,2}):(\\d{2}):(\\d{2})[,.](\\d{1,3})"
    )
    private val VTT_SHORT_TIME_REGEX = Regex(
        "(?:(\\d{1,2}):)?(\\d{2}):(\\d{2})[.,](\\d{1,3})\\s*-->\\s*(?:(\\d{1,2}):)?(\\d{2}):(\\d{2})[.,](\\d{1,3})"
    )
    private val SBV_SUBVIEWER_TIME_REGEX = Regex(
        "(\\d{1,2}):(\\d{2}):(\\d{2})[.,](\\d{1,3})\\s*,\\s*(\\d{1,2}):(\\d{2}):(\\d{2})[.,](\\d{1,3})"
    )
    private val MICRODVD_LINE_REGEX = Regex("^\\{(\\d+)\\}\\{(\\d+)\\}(.+)$")
    private val TTML_P_REGEX = Regex(
        "<p\\b([^>]*)>(.*?)</p>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val XML_ATTR_REGEX = Regex("([a-zA-Z0-9:_-]+)\\s*=\\s*[\"']([^\"']*)[\"']")

    private val LEGACY_CHARSETS = listOf(
        "GB18030",
        "Shift_JIS",
        "EUC-KR",
        "windows-1256",
        "windows-1251",
        "windows-1254",
        "windows-1255",
        "windows-1253",
        "windows-874",
        "TIS-620",
        "windows-1250",
        "windows-1252",
        "ISO-8859-1"
    )

    suspend fun loadFromUri(context: Context, uri: Uri): ParsedSubtitleTrack =
        withContext(Dispatchers.IO) {
            val fileName = resolveDisplayName(context, uri) ?: "subtitle.srt"
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Unable to read subtitle file")
            val content = decodeBytesSmart(rawBytes)
            parse(content = content, fileName = fileName, sourceUri = uri.toString())
        }

    fun parse(content: String, fileName: String, sourceUri: String? = null): ParsedSubtitleTrack {
        val cleaned = content.removePrefix("\uFEFF").replace("\r\n", "\n").replace("\r", "\n")
        val format = detectFormat(fileName, cleaned)
        val rawCues = when (format) {
            SubtitleFormat.ASS, SubtitleFormat.SSA -> parseAssOrSsa(cleaned)
            SubtitleFormat.VTT -> parseVtt(cleaned)
            SubtitleFormat.SBV -> parseSbvOrSubViewer(cleaned)
            SubtitleFormat.SUB -> parseSubUniversal(cleaned)
            SubtitleFormat.TTML -> parseTtml(cleaned)
            SubtitleFormat.SRT, SubtitleFormat.EMBEDDED -> {
                val srtCues = parseSrt(cleaned)
                when {
                    srtCues.isNotEmpty() -> srtCues
                    SBV_SUBVIEWER_TIME_REGEX.containsMatchIn(cleaned) -> parseSbvOrSubViewer(cleaned)
                    MICRODVD_LINE_REGEX.containsMatchIn(cleaned) -> parseMicroDvd(cleaned)
                    TTML_P_REGEX.containsMatchIn(cleaned) -> parseTtml(cleaned)
                    else -> emptyList()
                }
            }
        }.sortedBy { it.startMs }

        val indexedCues = rawCues.mapIndexed { idx, cue ->
            cue.copy(index = idx)
        }
        return ParsedSubtitleTrack(
            title = fileName,
            sourceUri = sourceUri,
            format = format,
            cues = indexedCues
        )
    }

    private fun detectFormat(fileName: String, content: String): SubtitleFormat {
        val lower = fileName.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".ass") -> SubtitleFormat.ASS
            lower.endsWith(".ssa") -> SubtitleFormat.SSA
            lower.endsWith(".vtt") -> SubtitleFormat.VTT
            lower.endsWith(".sbv") -> SubtitleFormat.SBV
            lower.endsWith(".sub") -> SubtitleFormat.SUB
            lower.endsWith(".ttml") || lower.endsWith(".dfxp") || lower.endsWith(".xml") -> SubtitleFormat.TTML
            lower.endsWith(".srt") -> SubtitleFormat.SRT
            content.trimStart().startsWith("WEBVTT", ignoreCase = true) -> SubtitleFormat.VTT
            content.contains("[Events]", ignoreCase = true) && content.contains("Dialogue:", ignoreCase = true) -> SubtitleFormat.ASS
            content.contains("<tt", ignoreCase = true) && TTML_P_REGEX.containsMatchIn(content) -> SubtitleFormat.TTML
            SBV_SUBVIEWER_TIME_REGEX.containsMatchIn(content) && !SRT_TIME_REGEX.containsMatchIn(content) -> SubtitleFormat.SBV
            MICRODVD_LINE_REGEX.containsMatchIn(content) -> SubtitleFormat.SUB
            else -> SubtitleFormat.SRT
        }
    }

    private fun parseSrt(content: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        val blocks = content.split(Regex("\n\\s*\n+"))
        for (block in blocks) {
            val lines = block.trim().lines().map { it.trimEnd() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            val timeLineIndex = lines.indexOfFirst { SRT_TIME_REGEX.containsMatchIn(it) || VTT_SHORT_TIME_REGEX.containsMatchIn(it) }
            if (timeLineIndex < 0) continue

            val match = SRT_TIME_REGEX.find(lines[timeLineIndex])
            val (startMs, endMs) = if (match != null) {
                val s = toMillis(
                    match.groupValues[1].toLong(),
                    match.groupValues[2].toLong(),
                    match.groupValues[3].toLong(),
                    padMillis(match.groupValues[4])
                )
                val e = toMillis(
                    match.groupValues[5].toLong(),
                    match.groupValues[6].toLong(),
                    match.groupValues[7].toLong(),
                    padMillis(match.groupValues[8])
                )
                s to e
            } else {
                val shortMatch = VTT_SHORT_TIME_REGEX.find(lines[timeLineIndex]) ?: continue
                parseVttMatch(shortMatch)
            }

            val textLines = lines.drop(timeLineIndex + 1)
            val cleanText = cleanCueText(textLines.joinToString("\n"))
            if (cleanText.isNotBlank() && endMs >= startMs) {
                cues.add(buildCue(cues.size, startMs, endMs.coerceAtLeast(startMs + 250L), cleanText))
            }
        }
        return cues
    }

    private fun parseVtt(content: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        val blocks = content.split(Regex("\n\\s*\n+"))
        for (block in blocks) {
            val trimmed = block.trim()
            if (trimmed.isEmpty() ||
                trimmed.startsWith("WEBVTT", ignoreCase = true) ||
                trimmed.startsWith("NOTE", ignoreCase = true) ||
                trimmed.startsWith("STYLE", ignoreCase = true) ||
                trimmed.startsWith("REGION", ignoreCase = true)
            ) {
                continue
            }
            val lines = trimmed.lines().filter { it.isNotEmpty() }
            val timeLineIndex = lines.indexOfFirst { VTT_SHORT_TIME_REGEX.containsMatchIn(it) }
            if (timeLineIndex < 0) continue
            val match = VTT_SHORT_TIME_REGEX.find(lines[timeLineIndex]) ?: continue
            val (startMs, endMs) = parseVttMatch(match)
            val cleanText = cleanCueText(lines.drop(timeLineIndex + 1).joinToString("\n"))
            if (cleanText.isNotBlank() && endMs >= startMs) {
                cues.add(buildCue(cues.size, startMs, endMs.coerceAtLeast(startMs + 250L), cleanText))
            }
        }
        return cues
    }

    private fun parseSbvOrSubViewer(content: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        val blocks = content.split(Regex("\n\\s*\n+"))
        for (block in blocks) {
            val lines = block.trim().lines().map { it.trimEnd() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) continue
            val timeIdx = lines.indexOfFirst { SBV_SUBVIEWER_TIME_REGEX.containsMatchIn(it) }
            if (timeIdx < 0) continue
            val m = SBV_SUBVIEWER_TIME_REGEX.find(lines[timeIdx]) ?: continue
            val startMs = toMillis(
                m.groupValues[1].toLong(),
                m.groupValues[2].toLong(),
                m.groupValues[3].toLong(),
                padMillis(m.groupValues[4])
            )
            val endMs = toMillis(
                m.groupValues[5].toLong(),
                m.groupValues[6].toLong(),
                m.groupValues[7].toLong(),
                padMillis(m.groupValues[8])
            )
            val rawText = lines.drop(timeIdx + 1)
                .joinToString("\n")
                .replace("[br]", "\n", ignoreCase = true)
            val cleanText = cleanCueText(rawText)
            if (cleanText.isNotBlank() && endMs >= startMs) {
                cues.add(buildCue(cues.size, startMs, endMs.coerceAtLeast(startMs + 250L), cleanText))
            }
        }
        return cues
    }

    private fun parseSubUniversal(content: String): List<SubtitleCue> {
        val subViewer = parseSbvOrSubViewer(content)
        if (subViewer.isNotEmpty()) return subViewer
        val microDvd = parseMicroDvd(content)
        if (microDvd.isNotEmpty()) return microDvd
        return parseSrt(content)
    }

    private fun parseMicroDvd(content: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        var fps = 23.976
        for (rawLine in content.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            val m = MICRODVD_LINE_REGEX.matchEntire(line) ?: continue
            val startFrame = m.groupValues[1].toLongOrNull() ?: continue
            val endFrame = m.groupValues[2].toLongOrNull() ?: continue
            val payload = m.groupValues[3].trim()
            // MicroDVD optional FPS header: {1}{1}25.000
            if (startFrame <= 1L && endFrame <= 1L) {
                payload.toDoubleOrNull()?.takeIf { it in 10.0..120.0 }?.let { fps = it }
                continue
            }
            val startMs = ((startFrame / fps) * 1000.0).toLong().coerceAtLeast(0L)
            val endMs = ((endFrame / fps) * 1000.0).toLong().coerceAtLeast(startMs + 250L)
            val cleanText = cleanCueText(payload.replace("|", "\n"))
            if (cleanText.isNotBlank()) {
                cues.add(buildCue(cues.size, startMs, endMs, cleanText))
            }
        }
        return cues
    }

    private fun parseTtml(content: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        for (match in TTML_P_REGEX.findAll(content)) {
            val attrsRaw = match.groupValues[1]
            val bodyRaw = match.groupValues[2]
                .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            val attrs = mutableMapOf<String, String>()
            for (attr in XML_ATTR_REGEX.findAll(attrsRaw)) {
                attrs[attr.groupValues[1].lowercase(Locale.ROOT)] = attr.groupValues[2].trim()
            }
            val startMs = parseTtmlTime(attrs["begin"]) ?: continue
            val endMs = parseTtmlTime(attrs["end"])
                ?: parseTtmlTime(attrs["dur"])?.let { startMs + it }
                ?: (startMs + 2_500L)
            val cleanText = cleanCueText(bodyRaw)
            if (cleanText.isNotBlank() && endMs >= startMs) {
                cues.add(buildCue(cues.size, startMs, endMs.coerceAtLeast(startMs + 250L), cleanText))
            }
        }
        return cues
    }

    private fun parseTtmlTime(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val t = raw.trim()
        if (t.endsWith("ms", ignoreCase = true)) {
            return t.dropLast(2).toDoubleOrNull()?.toLong()
        }
        if (t.endsWith("s", ignoreCase = true)) {
            return t.dropLast(1).toDoubleOrNull()?.times(1000.0)?.toLong()
        }
        if (t.endsWith("t", ignoreCase = true)) {
            // Default TTML tickRate = 10,000,000 ticks/sec (Netflix/W3C standard)
            return t.dropLast(1).toLongOrNull()?.div(10_000L)
        }
        val parts = t.split(":")
        if (parts.size == 3) {
            val h = parts[0].toLongOrNull() ?: return null
            val m = parts[1].toLongOrNull() ?: return null
            val secParts = parts[2].split(".", ",")
            val s = secParts.getOrNull(0)?.toLongOrNull() ?: return null
            val ms = secParts.getOrNull(1)?.let { padMillis(it) } ?: 0L
            return toMillis(h, m, s, ms)
        }
        return null
    }

    private fun parseVttMatch(match: MatchResult): Pair<Long, Long> {
        val sH = match.groupValues[1].toLongOrNull() ?: 0L
        val sM = match.groupValues[2].toLong()
        val sS = match.groupValues[3].toLong()
        val sMs = padMillis(match.groupValues[4])
        val eH = match.groupValues[5].toLongOrNull() ?: 0L
        val eM = match.groupValues[6].toLong()
        val eS = match.groupValues[7].toLong()
        val eMs = padMillis(match.groupValues[8])
        return toMillis(sH, sM, sS, sMs) to toMillis(eH, eM, eS, eMs)
    }

    private fun parseAssOrSsa(content: String): List<SubtitleCue> {
        val cues = mutableListOf<SubtitleCue>()
        var inEvents = false
        var startIdx = 1
        var endIdx = 2
        var textIdx = 9
        var columnCount = 10

        for (rawLine in content.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith(";")) continue
            if (line.startsWith("[") && line.endsWith("]")) {
                inEvents = line.equals("[Events]", ignoreCase = true)
                continue
            }
            if (!inEvents) continue

            if (line.startsWith("Format:", ignoreCase = true)) {
                val fields = line.substringAfter(":").split(",").map { it.trim().lowercase(Locale.ROOT) }
                columnCount = fields.size
                fields.indexOf("start").takeIf { it >= 0 }?.let { startIdx = it }
                fields.indexOf("end").takeIf { it >= 0 }?.let { endIdx = it }
                fields.indexOf("text").takeIf { it >= 0 }?.let { textIdx = it }
            } else if (line.startsWith("Dialogue:", ignoreCase = true)) {
                val payload = line.substringAfter(":").trimStart()
                val parts = payload.split(",", limit = columnCount.coerceAtLeast(textIdx + 1))
                if (parts.size <= maxOf(startIdx, endIdx, textIdx)) continue
                val startMs = parseAssTimestamp(parts[startIdx].trim()) ?: continue
                val endMs = parseAssTimestamp(parts[endIdx].trim()) ?: continue
                val rawText = parts[textIdx]
                    .replace("\\N", "\n")
                    .replace("\\n", "\n")
                    .replace("\\h", " ")
                val cleanText = cleanCueText(rawText)
                if (cleanText.isNotBlank() && endMs >= startMs) {
                    cues.add(buildCue(cues.size, startMs, endMs.coerceAtLeast(startMs + 250L), cleanText))
                }
            }
        }
        return cues
    }

    private fun parseAssTimestamp(ts: String): Long? {
        val parts = ts.split(":")
        if (parts.size != 3) return null
        val h = parts[0].toLongOrNull() ?: return null
        val m = parts[1].toLongOrNull() ?: return null
        val secParts = parts[2].split(".")
        val s = secParts.getOrNull(0)?.toLongOrNull() ?: return null
        val cs = secParts.getOrNull(1)?.let {
            when (it.length) {
                1 -> it.toLongOrNull()?.times(100)
                2 -> it.toLongOrNull()?.times(10)
                else -> it.take(3).toLongOrNull()
            }
        } ?: 0L
        return toMillis(h, m, s, cs)
    }

    private fun cleanCueText(raw: String): String {
        val stripped = raw
            .replace(ASS_OVERRIDE_REGEX, "")
            .replace(HTML_TAG_REGEX, "")
        val decoded = decodeHtmlEntities(stripped)
        return decoded
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
            .trim()
    }

    private fun decodeHtmlEntities(input: String): String {
        if (!input.contains('&')) return input
        var out = input
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
        if (out.contains("&#")) {
            out = NUMERIC_ENTITY_REGEX.replace(out) { match ->
                val raw = match.groupValues[1]
                val codePoint = if (raw.startsWith("x", ignoreCase = true)) {
                    raw.substring(1).toIntOrNull(16)
                } else {
                    raw.toIntOrNull(10)
                }
                if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                    String(Character.toChars(codePoint))
                } else {
                    match.value
                }
            }
        }
        return out
    }

    fun buildCue(index: Int, startMs: Long, endMs: Long, cleanText: String): SubtitleCue {
        val tokens = tokenizeUniversalWords(cleanText)

        val duration = (endMs - startMs).coerceAtLeast(1L)
        val totalChars = tokens.sumOf { it.length }.coerceAtLeast(1)
        var consumedChars = 0

        val words = tokens.mapIndexed { wordIndex, word ->
            // Estimate word midpoint proportionally across cue duration for accurate Tap-to-Sync
            val wordCenter = consumedChars + (word.length * 0.35)
            val fraction = (wordCenter / totalChars.toDouble()).coerceIn(0.0, 0.95)
            val estimatedMs = startMs + (duration * fraction).toLong()
            consumedChars += word.length
            SubtitleWord(
                wordIndex = wordIndex,
                text = word,
                estimatedTimeMs = estimatedMs
            )
        }
        return SubtitleCue(
            index = index,
            startMs = startMs,
            endMs = endMs,
            cleanText = cleanText,
            words = words
        )
    }

    /**
     * Returns true when a subtitle cue is predominantly in a Right-to-Left (RTL) script
     * (Arabic, Urdu, Persian/Farsi, Hebrew, Syriac, Thaana, etc.) so the player lays out
     * lines and word tokens naturally Right-to-Left.
     */
    fun isRtlSubtitleText(text: String): Boolean {
        var rtlCount = 0
        var ltrCount = 0
        for (ch in text) {
            when (Character.getDirectionality(ch)) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> rtlCount++
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> ltrCount++
            }
        }
        return rtlCount > 0 && rtlCount >= ltrCount
    }

    /**
     * Returns true when subtitle text contains Bengali script characters (`U+0980..U+09FF`)
     * so Bengali cues use the crisp bundled Bengali font while all other scripts (Hindi,
     * Arabic, Urdu, Japanese, Korean, Chinese, Thai, Russian, Greek, Tamil, etc.) use
     * Android's full universal system Noto fallback font stack.
     */
    fun containsBengaliScript(text: String): Boolean =
        text.any { it in '\u0980'..'\u09FF' }

    /**
     * Universal word/phrase tokenizer supporting ALL world scripts:
     * - Space-delimited scripts (English, Bengali, Hindi, Arabic, Urdu, European, Korean, Cyrillic, Greek, etc.)
     * - Non-space scripts (Japanese, Chinese, Thai, Lao, Khmer, Myanmar/Burmese, Tibetan):
     *   splits on punctuation and short readable chunks so users can tap any part of any subtitle line.
     */
    private fun tokenizeUniversalWords(text: String): List<String> {
        val rawWhitespaceTokens = text
            .replace("\n", " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }

        val result = mutableListOf<String>()
        for (token in rawWhitespaceTokens) {
            if (token.length > 6 && containsUnspacedScript(token)) {
                val clauses = token.split(Regex("(?<=[、。！？,.!?؟؛،।])")).filter { it.isNotBlank() }
                for (clause in clauses) {
                    if (clause.length <= 5) {
                        result.add(clause)
                    } else {
                        val step = if (containsCjkScript(clause)) 3 else 5
                        var i = 0
                        while (i < clause.length) {
                            val end = (i + step).coerceAtMost(clause.length)
                            result.add(clause.substring(i, end))
                            i = end
                        }
                    }
                }
            } else {
                result.add(token)
            }
        }
        return result.ifEmpty { listOf(text.trim()) }
    }

    private fun containsCjkScript(s: String): Boolean {
        return s.any { ch ->
            val block = Character.UnicodeBlock.of(ch)
            block == Character.UnicodeBlock.HIRAGANA ||
                block == Character.UnicodeBlock.KATAKANA ||
                block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
                block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS
        }
    }

    private fun containsUnspacedScript(s: String): Boolean {
        if (containsCjkScript(s)) return true
        return s.any { ch ->
            val block = Character.UnicodeBlock.of(ch)
            block == Character.UnicodeBlock.THAI ||
                block == Character.UnicodeBlock.LAO ||
                block == Character.UnicodeBlock.KHMER ||
                block == Character.UnicodeBlock.MYANMAR ||
                block == Character.UnicodeBlock.TIBETAN
        }
    }

    private fun padMillis(raw: String): Long = when (raw.length) {
        1 -> raw.toLong() * 100L
        2 -> raw.toLong() * 10L
        else -> raw.take(3).toLong()
    }

    private fun toMillis(hours: Long, minutes: Long, seconds: Long, millis: Long): Long {
        return ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L + millis
    }

    /**
     * Universal multi-encoding subtitle decoder for ANY language worldwide.
     * Supports UTF-8 (with or without BOM), UTF-16LE/BE, UTF-32, and automatically detects
     * legacy non-UTF-8 encodings (Chinese GB18030, Japanese Shift_JIS, Korean EUC-KR,
     * Arabic/Urdu/Persian Windows-1256, Cyrillic Windows-1251, Turkish Windows-1254,
     * Hebrew Windows-1255, Greek Windows-1253, Thai TIS-620/Windows-874, Central European
     * Windows-1250, and Western European Windows-1252).
     */
    fun decodeBytesSmart(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""

        // 1. Explicit Unicode BOM detection
        if (bytes.size >= 4) {
            if (bytes[0] == 0x00.toByte() && bytes[1] == 0x00.toByte() &&
                bytes[2] == 0xFE.toByte() && bytes[3] == 0xFF.toByte()
            ) {
                return runCatching { String(bytes, 4, bytes.size - 4, Charset.forName("UTF-32BE")) }
                    .getOrElse { String(bytes, Charsets.UTF_8) }
            }
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() &&
                bytes[2] == 0x00.toByte() && bytes[3] == 0x00.toByte()
            ) {
                return runCatching { String(bytes, 4, bytes.size - 4, Charset.forName("UTF-32LE")) }
                    .getOrElse { String(bytes, Charsets.UTF_8) }
            }
        }
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            }
        }

        // 2. Strict UTF-8 validation — fastest & exact for all modern international subtitles
        runCatching {
            val strictUtf8 = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
            return strictUtf8
        }

        // 3. Legacy non-UTF-8 subtitle auto-detection across major world encodings
        val sampleLen = bytes.size.coerceAtMost(24 * 1024)
        var bestCharset: Charset? = null
        var bestScore = Int.MIN_VALUE

        for (charsetName in LEGACY_CHARSETS) {
            val cs = runCatching { Charset.forName(charsetName) }.getOrNull() ?: continue
            val sampleText = runCatching {
                cs.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, 0, sampleLen))
                    .toString()
            }.getOrNull() ?: continue

            val score = scoreDecodedSubtitleSample(sampleText, charsetName)
            if (score > bestScore) {
                bestScore = score
                bestCharset = cs
            }
        }

        return if (bestCharset != null) {
            String(bytes, bestCharset)
        } else {
            String(bytes, Charsets.UTF_8)
        }
    }

    private fun scoreDecodedSubtitleSample(text: String, charsetName: String): Int {
        var score = 0
        var nonAsciiLetters = 0
        var cjkOrKana = 0
        var hangul = 0
        var arabic = 0
        var cyrillic = 0
        var turkishSpecific = 0
        var hebrew = 0
        var greek = 0
        var thai = 0
        var badChars = 0

        for (ch in text) {
            val code = ch.code
            when {
                ch == '\uFFFD' -> badChars += 5
                code in 0x00..0x08 || code in 0x0E..0x1F || code in 0x7F..0x9F -> badChars += 3
                code in 0x20..0x7E || ch == '\n' || ch == '\r' || ch == '\t' -> score += 1
                ch in '\u3040'..'\u30FF' || ch in '\u4E00'..'\u9FFF' -> {
                    cjkOrKana++
                    nonAsciiLetters++
                }
                ch in '\uAC00'..'\uD7AF' -> {
                    hangul++
                    nonAsciiLetters++
                }
                ch in '\u0600'..'\u06FF' -> {
                    arabic++
                    nonAsciiLetters++
                }
                ch in '\u0400'..'\u04FF' -> {
                    cyrillic++
                    nonAsciiLetters++
                }
                ch in '\u0590'..'\u05FF' -> {
                    hebrew++
                    nonAsciiLetters++
                }
                ch in '\u0370'..'\u03FF' -> {
                    greek++
                    nonAsciiLetters++
                }
                ch in '\u0E00'..'\u0E7F' -> {
                    thai++
                    nonAsciiLetters++
                }
                ch in "ğĞıİşŞçÇöÖüÜ" -> {
                    turkishSpecific++
                    nonAsciiLetters++
                }
                Character.isLetter(ch) -> nonAsciiLetters++
                else -> badChars += 1
            }
        }

        // Strongly reward coherent native scripts decoded cleanly by their matching charset
        score += nonAsciiLetters * 4
        if (charsetName == "Shift_JIS" && cjkOrKana > 0) score += cjkOrKana * 6
        if (charsetName == "GB18030" && cjkOrKana > 0) score += cjkOrKana * 5
        if (charsetName == "EUC-KR" && hangul > 0) score += hangul * 7
        if (charsetName == "windows-1256" && arabic > 0) score += arabic * 5
        if (charsetName == "windows-1251" && cyrillic > 0) score += cyrillic * 5
        if (charsetName == "windows-1255" && hebrew > 0) score += hebrew * 4
        if (charsetName == "windows-1253" && greek > 0) score += greek * 4
        if ((charsetName == "windows-874" || charsetName == "TIS-620") && thai > 0) score += thai * 5
        if (charsetName == "windows-1254" && turkishSpecific > 0) score += turkishSpecific * 3
        score -= badChars * 12
        return score
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? {
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        return cursor.getString(idx)
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}

object SubtitleExporter {

    fun exportToSrtString(cues: List<SubtitleCue>, offsetMs: Long): String {
        val sb = StringBuilder()
        var seq = 1
        for (cue in cues) {
            val shiftedStart = (cue.startMs + offsetMs).coerceAtLeast(0L)
            val shiftedEnd = (cue.endMs + offsetMs).coerceAtLeast(shiftedStart + 200L)
            sb.append(seq++).append("\n")
            sb.append(formatSrtTime(shiftedStart))
                .append(" --> ")
                .append(formatSrtTime(shiftedEnd))
                .append("\n")
            sb.append(cue.cleanText).append("\n\n")
        }
        return sb.toString()
    }

    suspend fun writeSyncedCopyToUri(
        context: Context,
        targetUri: Uri,
        cues: List<SubtitleCue>,
        offsetMs: Long
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val content = exportToSrtString(cues, offsetMs)
            context.contentResolver.openOutputStream(targetUri, "wt")?.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: return@withContext false
            true
        }.getOrDefault(false)
    }

    private fun formatSrtTime(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val minutes = (clamped % 3_600_000L) / 60_000L
        val seconds = (clamped % 60_000L) / 1_000L
        val millis = clamped % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }
}
