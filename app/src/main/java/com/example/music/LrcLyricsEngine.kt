package com.example.music

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File
import java.util.Locale

data class LyricLine(
    val timestampMs: Long,
    val text: String
)

data class ParsedLyrics(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val offsetMs: Long = 0L,
    val lines: List<LyricLine> = emptyList(),
    val sourceLabel: String = "Local LRC"
) {
    val isEmpty: Boolean get() = lines.isEmpty()
}

/**
 * Pure, standards-compliant Synchronized Lyrics (.LRC) engine for MS Player Music.
 *
 * Supports:
 * - Standard `[mm:ss.xx]`, `[mm:ss.xxx]`, `[mm:ss]` timestamps
 * - Multi-timestamp lines like `[00:14.20][01:28.40]Chorus line`
 * - Metadata headers `[ti:]`, `[ar:]`, `[al:]`, `[offset:]`
 * - Live active line synchronization with timing offset
 * - Manual line editing, timing shifting, and clean `.lrc` serialization for saving
 */
object LrcLyricsEngine {

    private val TIMESTAMP_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val META_TAG_REGEX = Regex("""^\[(ti|ar|al|offset):(.*)]$""", RegexOption.IGNORE_CASE)

    fun parseLrc(rawContent: String, sourceLabel: String = "LRC File"): ParsedLyrics {
        var title: String? = null
        var artist: String? = null
        var album: String? = null
        var offsetMs = 0L
        val collected = mutableListOf<LyricLine>()

        val normalizedLines = rawContent
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')

        for (rawLine in normalizedLines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue

            val matches = TIMESTAMP_REGEX.findAll(trimmed).toList()
            if (matches.isNotEmpty()) {
                val lyricText = TIMESTAMP_REGEX.replace(trimmed, "").trim()
                for (m in matches) {
                    val minutes = m.groupValues[1].toLongOrNull() ?: continue
                    val seconds = m.groupValues[2].toLongOrNull() ?: continue
                    val fracStr = m.groupValues[3]
                    val millis = when (fracStr.length) {
                        0 -> 0L
                        1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                        2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                        else -> fracStr.take(3).toLongOrNull() ?: 0L
                    }
                    val totalMs = (minutes * 60_000L) + (seconds * 1_000L) + millis
                    if (lyricText.isNotEmpty()) {
                        collected.add(LyricLine(timestampMs = totalMs, text = lyricText))
                    }
                }
            } else {
                val metaMatch = META_TAG_REGEX.matchEntire(trimmed)
                if (metaMatch != null) {
                    val key = metaMatch.groupValues[1].lowercase(Locale.US)
                    val value = metaMatch.groupValues[2].trim()
                    when (key) {
                        "ti" -> if (value.isNotEmpty()) title = value
                        "ar" -> if (value.isNotEmpty()) artist = value
                        "al" -> if (value.isNotEmpty()) album = value
                        "offset" -> offsetMs = value.toLongOrNull() ?: 0L
                    }
                }
            }
        }

        val sorted = collected.sortedBy { it.timestampMs }
        return ParsedLyrics(
            title = title,
            artist = artist,
            album = album,
            offsetMs = offsetMs,
            lines = sorted,
            sourceLabel = sourceLabel
        )
    }

    /**
     * Universal Paste-Lyrics parser:
     * - If [rawContent] contains standard `[mm:ss]` LRC timestamps, parses them with exact timing.
     * - If [rawContent] is plain copied lyrics (e.g., pasted from Google/browser without timestamps),
     *   auto-distributes timestamps proportionally across the song's real [trackDurationMs] so the
     *   lyrics immediately scroll and highlight smoothly in sync with audio playback!
     */
    fun parsePlainOrLrc(
        rawContent: String,
        trackDurationMs: Long,
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        sourceLabel: String = "Pasted Lyrics"
    ): ParsedLyrics {
        val lrcAttempt = parseLrc(rawContent, sourceLabel = sourceLabel)
        if (lrcAttempt.lines.isNotEmpty()) {
            return lrcAttempt.copy(
                title = lrcAttempt.title ?: title,
                artist = lrcAttempt.artist ?: artist,
                album = lrcAttempt.album ?: album
            )
        }

        val plainLines = rawContent
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (plainLines.isEmpty()) {
            return ParsedLyrics(title = title, artist = artist, album = album, sourceLabel = sourceLabel)
        }

        // Estimate safe total duration (default 3m30s if track duration metadata is unavailable)
        val safeDuration = if (trackDurationMs > 10_000L) trackDurationMs else (plainLines.size * 3_500L).coerceAtLeast(60_000L)
        val introPadMs = (safeDuration * 0.04).toLong().coerceIn(1_500L, 12_000L)
        val outroPadMs = (safeDuration * 0.06).toLong().coerceIn(2_000L, 15_000L)
        val usableSpanMs = (safeDuration - introPadMs - outroPadMs).coerceAtLeast(plainLines.size * 1_000L)

        // Weight each line's slot slightly by character length so longer verses stay highlighted longer
        val weights = plainLines.map { line -> (line.length.coerceIn(8, 80)).toDouble() }
        val totalWeight = weights.sum().coerceAtLeast(1.0)

        var cursorMs = introPadMs.toDouble()
        val timedLines = plainLines.mapIndexed { idx, lineText ->
            val ts = cursorMs.toLong().coerceAtLeast(0L)
            cursorMs += (weights[idx] / totalWeight) * usableSpanMs
            LyricLine(timestampMs = ts, text = lineText)
        }

        return ParsedLyrics(
            title = title,
            artist = artist,
            album = album,
            offsetMs = 0L,
            lines = timedLines,
            sourceLabel = "Auto-Synced Lyrics"
        )
    }

    /**
     * Finds the currently active lyric line index for [playbackPositionMs] given [timingOffsetMs].
     * A positive [timingOffsetMs] delays lyrics (lyrics appear later); negative advances lyrics.
     */
    fun findActiveLineIndex(
        lines: List<LyricLine>,
        playbackPositionMs: Long,
        timingOffsetMs: Long = 0L
    ): Int {
        if (lines.isEmpty()) return -1
        // Effective cue time = line.timestampMs + timingOffsetMs
        // Find greatest index i where (lines[i].timestampMs + timingOffsetMs) <= playbackPositionMs
        var lo = 0
        var hi = lines.lastIndex
        var best = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val effectiveTime = (lines[mid].timestampMs + timingOffsetMs).coerceAtLeast(0L)
            if (effectiveTime <= playbackPositionMs) {
                best = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return best
    }

    /**
     * Applies [deltaMs] to every line's timestamp (clamped >= 0) and returns a new sorted list.
     */
    fun shiftAllTimestamps(lines: List<LyricLine>, deltaMs: Long): List<LyricLine> {
        return lines
            .map { it.copy(timestampMs = (it.timestampMs + deltaMs).coerceAtLeast(0L)) }
            .sortedBy { it.timestampMs }
    }

    /**
     * Re-anchors lyrics so that the very first line begins running at [startSecondMs]
     * while preserving all relative spacing between subsequent lines cleanly.
     */
    fun reanchorStartTime(lines: List<LyricLine>, startSecondMs: Long): List<LyricLine> {
        if (lines.isEmpty()) return emptyList()
        val sorted = lines.sortedBy { it.timestampMs }
        val safeStart = startSecondMs.coerceAtLeast(0L)
        val firstTs = sorted.first().timestampMs
        val delta = safeStart - firstTs
        return sorted.map { line ->
            line.copy(timestampMs = (line.timestampMs + delta).coerceAtLeast(0L))
        }
    }

    /**
     * Serializes lyrics back to a clean, standard `.lrc` file string (preserving metadata if provided).
     */
    fun serializeToLrc(
        lines: List<LyricLine>,
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        offsetMs: Long = 0L
    ): String = buildString {
        if (!title.isNullOrBlank()) appendLine("[ti:$title]")
        if (!artist.isNullOrBlank()) appendLine("[ar:$artist]")
        if (!album.isNullOrBlank()) appendLine("[al:$album]")
        if (offsetMs != 0L) appendLine("[offset:$offsetMs]")
        for (line in lines.sortedBy { it.timestampMs }) {
            val clean = line.text.replace('\n', ' ').trim()
            if (clean.isEmpty()) continue
            appendLine("[${formatLrcTimestamp(line.timestampMs)}]$clean")
        }
    }

    fun formatLrcTimestamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalSeconds = safe / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        val centis = (safe % 1000L) / 10L
        return String.format(Locale.US, "%02d:%02d.%02d", minutes, seconds, centis)
    }

    fun readRawTextFromUri(context: Context, uri: Uri): Pair<String, String>? {
        return runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val raw = com.example.subtitle.UniversalSubtitleParser.decodeBytesSmart(bytes)
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "Loaded Lyrics"
            raw to name
        }.getOrNull()
    }

    fun loadFromUri(context: Context, uri: Uri): ParsedLyrics? {
        val (raw, name) = readRawTextFromUri(context, uri) ?: return null
        val lrc = parseLrc(raw, sourceLabel = name)
        if (lrc.lines.isNotEmpty()) return lrc
        // Also support .srt / .vtt / .sbv / .ass subtitle files loaded as song lyrics!
        val subTrack = com.example.subtitle.UniversalSubtitleParser.parse(raw, name)
        if (subTrack.cues.isNotEmpty()) {
            return ParsedLyrics(
                lines = subTrack.cues.map { LyricLine(timestampMs = it.startMs, text = it.cleanText.replace('\n', ' ').trim()) }
                    .filter { it.text.isNotEmpty() },
                sourceLabel = name
            )
        }
        return null
    }

    fun writeToUri(context: Context, uri: Uri, lrcContent: String): Boolean {
        return runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use {
                it.write(lrcContent)
            } != null
        }.getOrDefault(false)
    }

    /**
     * Best-effort sidecar `.lrc` auto-discovery for a local audio track (looks for `<song_name>.lrc`
     * in the same folder when accessible on storage). Returns null if none exists.
     */
    fun findMatchingLocalSidecarLrc(context: Context, audioUriString: String): ParsedLyrics? {
        return runCatching {
            val uri = Uri.parse(audioUriString)
            val filePath: String? = when (uri.scheme?.lowercase(Locale.US)) {
                "file" -> uri.path
                "content" -> {
                    @Suppress("DEPRECATION")
                    val projection = arrayOf(MediaStore.Audio.Media.DATA)
                    context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getString(0) else null
                    }
                }
                else -> null
            }
            if (filePath.isNullOrBlank()) return null
            val audioFile = File(filePath)
            val baseName = audioFile.nameWithoutExtension
            val parent = audioFile.parentFile ?: return null
            val sidecar = File(parent, "$baseName.lrc")
            if (sidecar.exists() && sidecar.isFile && sidecar.canRead()) {
                val raw = com.example.subtitle.UniversalSubtitleParser.decodeBytesSmart(sidecar.readBytes())
                val parsed = parseLrc(raw, sourceLabel = sidecar.name)
                if (parsed.lines.isNotEmpty()) return parsed
            }
            null
        }.getOrNull()
    }

    /**
     * Extracts embedded ID3v2 USLT (Unsynchronised Lyrics) tag directly from MP3 files when present.
     */
    fun extractEmbeddedId3Lyrics(context: Context, audioUriString: String): String? {
        return runCatching {
            val uri = Uri.parse(audioUriString)
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = ByteArray(10)
                if (stream.read(header) != 10) return null
                if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) {
                    return null
                }
                val version = header[3].toInt() and 0xFF
                val tagSize = ((header[6].toInt() and 0x7F) shl 21) or
                    ((header[7].toInt() and 0x7F) shl 14) or
                    ((header[8].toInt() and 0x7F) shl 7) or
                    (header[9].toInt() and 0x7F)
                if (tagSize <= 0 || tagSize > 2_000_000) return null
                val data = ByteArray(tagSize)
                var readTotal = 0
                while (readTotal < tagSize) {
                    val n = stream.read(data, readTotal, tagSize - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
                var pos = 0
                while (pos + 10 <= readTotal) {
                    val frameId = String(data, pos, 4, Charsets.ISO_8859_1)
                    if (frameId.all { it == '\u0000' }) break
                    val frameSize = if (version >= 4) {
                        ((data[pos + 4].toInt() and 0x7F) shl 21) or
                            ((data[pos + 5].toInt() and 0x7F) shl 14) or
                            ((data[pos + 6].toInt() and 0x7F) shl 7) or
                            (data[pos + 7].toInt() and 0x7F)
                    } else {
                        ((data[pos + 4].toInt() and 0xFF) shl 24) or
                            ((data[pos + 5].toInt() and 0xFF) shl 16) or
                            ((data[pos + 6].toInt() and 0xFF) shl 8) or
                            (data[pos + 7].toInt() and 0xFF)
                    }
                    pos += 10
                    if (frameSize <= 0 || pos + frameSize > readTotal) break
                    if (frameId == "USLT" && frameSize > 5) {
                        val enc = data[pos].toInt() and 0xFF
                        // Skip encoding byte (1) + language (3)
                        var idx = pos + 4
                        val end = pos + frameSize
                        val text = when (enc) {
                            1, 2 -> {
                                // UTF-16: skip null-terminated content descriptor (2 zero bytes)
                                while (idx + 1 < end && !(data[idx] == 0.toByte() && data[idx + 1] == 0.toByte())) {
                                    idx += 2
                                }
                                idx = (idx + 2).coerceAtMost(end)
                                val cs = if (enc == 2) Charsets.UTF_16BE else Charsets.UTF_16
                                String(data, idx, (end - idx).coerceAtLeast(0), cs)
                            }
                            else -> {
                                // ISO-8859-1 (0) or UTF-8 (3): skip 1 zero byte descriptor terminator
                                while (idx < end && data[idx] != 0.toByte()) idx++
                                idx = (idx + 1).coerceAtMost(end)
                                val cs = if (enc == 3) Charsets.UTF_8 else Charsets.ISO_8859_1
                                String(data, idx, (end - idx).coerceAtLeast(0), cs)
                            }
                        }.trim()
                        if (text.length >= 12) return text
                    }
                    pos += frameSize
                }
                null
            }
        }.getOrNull()
    }
}
