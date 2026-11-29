package com.example.subtitle

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.Locale
import java.util.zip.Inflater

data class ExtractedEmbeddedTrack(
    val trackIndex: Int,
    val trackNumber: Long,
    val label: String,
    val language: String?,
    val parsedTrack: ParsedSubtitleTrack
)

/**
 * Fast, 100% native embedded subtitle extractor for MKV / WebM / MP4 / MOV videos.
 *
 * Extracts ALL text subtitle tracks (including zlib-compressed and header-stripped MKV tracks,
 * multi-language tracks, laced blocks, and Tracks-after-Cluster files) from 00:00 to the very end:
 * 1. Switching between ANY embedded subtitle language works accurately (never stuck on English).
 * 2. AI Sub reads ANY embedded track immediately with zero "No subtitle found" false errors.
 * 3. CloudStream-style Subtitle Sync displays the full script for every embedded track.
 */
object EmbeddedSubtitleExtractor {

    private const val EBML_MAGIC = 0x1A45DFA3L
    private const val ID_SEGMENT = 0x18538067L
    private const val ID_INFO = 0x1549A966L
    private const val ID_TIMECODE_SCALE = 0x2AD7B1L
    private const val ID_TRACKS = 0x1654AE6BL
    private const val ID_TRACK_ENTRY = 0xAEL
    private const val ID_TRACK_NUMBER = 0xD7L
    private const val ID_TRACK_TYPE = 0x83L
    private const val ID_CODEC_ID = 0x86L
    private const val ID_LANGUAGE = 0x22B59CL
    private const val ID_LANGUAGE_BCP47 = 0x22B59DL
    private const val ID_TRACK_NAME = 0x536EL
    private const val ID_CONTENT_ENCODINGS = 0x6D80L
    private const val ID_CONTENT_ENCODING = 0x6240L
    private const val ID_CONTENT_COMPRESSION = 0x5034L
    private const val ID_CONTENT_COMP_ALGO = 0x4254L
    private const val ID_CONTENT_COMP_SETTINGS = 0x4255L
    private const val ID_CLUSTER = 0x1F43B675L
    private const val ID_CLUSTER_TIMECODE = 0xE7L
    private const val ID_BLOCK_GROUP = 0xA0L
    private const val ID_BLOCK = 0xA1L
    private const val ID_BLOCK_DURATION = 0x9BL
    private const val ID_SIMPLE_BLOCK = 0xA3L

    private const val MKV_TRACK_TYPE_SUBTITLE = 0x11L
    private const val COMP_ALGO_ZLIB = 0L
    private const val COMP_ALGO_HEADER_STRIP = 3L

    suspend fun extractAllTextTracks(
        context: Context,
        uriString: String
    ): List<ExtractedEmbeddedTrack> = withContext(Dispatchers.IO) {
        if (uriString.startsWith("http://", true) ||
            uriString.startsWith("https://", true) ||
            uriString.startsWith("msvault://", true)
        ) {
            return@withContext emptyList()
        }

        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return@withContext emptyList()

        // 1. Try fast native EBML/MKV channel scanner (supports zlib-compressed & header-stripped tracks!)
        val mkvTracks = runCatching {
            val pfd: ParcelFileDescriptor? = runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")
            }.getOrNull()
            if (pfd != null) {
                pfd.use { descriptor ->
                    FileInputStream(descriptor.fileDescriptor).use { fis ->
                        val channel = fis.channel
                        if (isEbmlHeader(channel)) extractFromMkvChannel(channel) else emptyList()
                    }
                }
            } else if (uri.scheme.equals("file", ignoreCase = true) || uriString.startsWith("/")) {
                val path = uri.path ?: uriString
                val f = File(path)
                if (f.exists() && f.canRead()) {
                    FileInputStream(f).use { fis ->
                        val channel = fis.channel
                        if (isEbmlHeader(channel)) extractFromMkvChannel(channel) else emptyList()
                    }
                } else {
                    emptyList()
                }
            } else {
                emptyList()
            }
        }.getOrDefault(emptyList())

        if (mkvTracks.isNotEmpty()) {
            return@withContext mkvTracks
        }

        // 2. Fallback: Android native MediaExtractor (MP4 tx3g, wvtt, WebM, 3GP, or other containers)
        runCatching { extractViaMediaExtractor(context, uri) }.getOrDefault(emptyList())
    }

    private fun isEbmlHeader(channel: FileChannel): Boolean {
        if (channel.size() < 16L) return false
        channel.position(0L)
        val buf = ByteBuffer.allocate(4)
        if (readFully(channel, buf) < 4) return false
        buf.flip()
        val magic = ((buf.get().toLong() and 0xFF) shl 24) or
            ((buf.get().toLong() and 0xFF) shl 16) or
            ((buf.get().toLong() and 0xFF) shl 8) or
            (buf.get().toLong() and 0xFF)
        channel.position(0L)
        return magic == EBML_MAGIC
    }

    private data class MkvSubTrackMeta(
        val trackNumber: Long,
        val codecId: String,
        val language: String?,
        val name: String?,
        val compressionAlgo: Long = -1L,
        val headerStripBytes: ByteArray? = null
    )

    private data class RawMkvCue(
        val startMs: Long,
        val durationMs: Long,
        val rawPayload: String
    )

    /**
     * Pure-Kotlin EBML/Matroska subtitle extractor exposed internally for unit testing.
     * Supports uncompressed, zlib-compressed (ContentCompAlgo=0), header-stripped (ContentCompAlgo=3),
     * laced blocks, and files where Tracks appears after Clusters.
     */
    internal fun extractFromMkvChannel(channel: FileChannel): List<ExtractedEmbeddedTrack> {
        val fileSize = channel.size()
        if (fileSize < 16L) return emptyList()
        channel.position(0L)

        // Skip top-level EBML header element
        val firstHeader = readElementHeader(channel, fileSize) ?: return emptyList()
        if (firstHeader.id != EBML_MAGIC) return emptyList()
        val afterEbml = firstHeader.dataStart + firstHeader.dataSize
        if (afterEbml > fileSize) return emptyList()
        channel.position(afterEbml)

        // Find Segment element
        var segStart = -1L
        var segEnd = fileSize
        while (channel.position() < fileSize) {
            val h = readElementHeader(channel, fileSize) ?: break
            if (h.id == ID_SEGMENT) {
                segStart = h.dataStart
                segEnd = if (h.isUnknownSize) fileSize else (h.dataStart + h.dataSize).coerceAtMost(fileSize)
                break
            }
            if (h.isUnknownSize) break
            channel.position((h.dataStart + h.dataSize).coerceAtMost(fileSize))
        }
        if (segStart < 0L) return emptyList()

        var timecodeScaleNs = 1_000_000L // default 1ms per tick
        val subtitleTracks = LinkedHashMap<Long, MkvSubTrackMeta>()
        val rawCuesByTrack = LinkedHashMap<Long, MutableList<RawMkvCue>>()
        var skippedClusterOffset = -1L
        var tracksFoundAfterCluster = false

        // Pass 1 through Segment children: Info, Tracks, and Clusters
        channel.position(segStart)
        while (channel.position() < segEnd) {
            val elemStart = channel.position()
            val h = readElementHeader(channel, segEnd) ?: break
            val elemEnd = if (h.isUnknownSize) segEnd else (h.dataStart + h.dataSize).coerceAtMost(segEnd)
            when (h.id) {
                ID_INFO -> {
                    timecodeScaleNs = parseInfoTimecodeScale(channel, elemEnd) ?: timecodeScaleNs
                }
                ID_TRACKS -> {
                    parseSubtitleTracks(channel, elemEnd).forEach { meta ->
                        subtitleTracks[meta.trackNumber] = meta
                        rawCuesByTrack.putIfAbsent(meta.trackNumber, mutableListOf())
                    }
                    if (skippedClusterOffset >= 0L && subtitleTracks.isNotEmpty()) {
                        tracksFoundAfterCluster = true
                    }
                }
                ID_CLUSTER -> {
                    if (subtitleTracks.isNotEmpty()) {
                        parseClusterSubtitles(
                            channel = channel,
                            clusterEnd = elemEnd,
                            timecodeScaleNs = timecodeScaleNs,
                            subtitleTracks = subtitleTracks,
                            rawCuesByTrack = rawCuesByTrack
                        )
                    } else if (skippedClusterOffset < 0L) {
                        skippedClusterOffset = elemStart
                    }
                }
            }
            if (h.isUnknownSize) break
            channel.position(elemEnd)
        }

        // Pass 2 if Tracks appeared at the end of the MKV after Clusters
        if (tracksFoundAfterCluster && skippedClusterOffset >= 0L && subtitleTracks.isNotEmpty()) {
            channel.position(skippedClusterOffset)
            while (channel.position() < segEnd) {
                val h = readElementHeader(channel, segEnd) ?: break
                val elemEnd = if (h.isUnknownSize) segEnd else (h.dataStart + h.dataSize).coerceAtMost(segEnd)
                if (h.id == ID_CLUSTER) {
                    parseClusterSubtitles(
                        channel = channel,
                        clusterEnd = elemEnd,
                        timecodeScaleNs = timecodeScaleNs,
                        subtitleTracks = subtitleTracks,
                        rawCuesByTrack = rawCuesByTrack
                    )
                }
                if (h.isUnknownSize) break
                channel.position(elemEnd)
            }
        }

        if (subtitleTracks.isEmpty()) return emptyList()

        val result = mutableListOf<ExtractedEmbeddedTrack>()
        var idx = 0
        for ((trackNum, meta) in subtitleTracks) {
            val rawList = rawCuesByTrack[trackNum].orEmpty().sortedBy { it.startMs }
            if (rawList.isEmpty()) continue
            val isAss = meta.codecId.contains("ASS", ignoreCase = true) ||
                meta.codecId.contains("SSA", ignoreCase = true)
            val cues = mutableListOf<SubtitleCue>()
            for (i in rawList.indices) {
                val item = rawList[i]
                val stripped = if (isAss) stripMkvAssBlockPrefix(item.rawPayload) else item.rawPayload
                val cleaned = cleanSubtitleMarkup(stripped)
                if (cleaned.isEmpty()) continue
                val computedEndMs = when {
                    item.durationMs > 0L -> item.startMs + item.durationMs
                    i + 1 < rawList.size && rawList[i + 1].startMs > item.startMs ->
                        minOf(rawList[i + 1].startMs - 50L, item.startMs + 5_000L).coerceAtLeast(item.startMs + 800L)
                    else -> item.startMs + 3_500L
                }
                cues.add(
                    UniversalSubtitleParser.buildCue(
                        index = cues.size,
                        startMs = item.startMs,
                        endMs = computedEndMs,
                        cleanText = cleaned
                    )
                )
            }
            if (cues.isEmpty()) continue
            val langDisplay = meta.language?.takeIf { it.isNotBlank() && it != "und" }?.let {
                runCatching { Locale.forLanguageTag(it).displayLanguage }.getOrNull()?.takeIf { d -> d.isNotBlank() } ?: it
            }
            val label = listOfNotNull(
                meta.name?.takeIf { it.isNotBlank() },
                langDisplay
            ).distinct().joinToString(" • ").ifBlank { "Subtitle ${idx + 1}" }

            val format = when {
                meta.codecId.contains("ASS", true) -> SubtitleFormat.ASS
                meta.codecId.contains("SSA", true) -> SubtitleFormat.SSA
                meta.codecId.contains("WEBVTT", true) || meta.codecId.contains("VTT", true) -> SubtitleFormat.VTT
                else -> SubtitleFormat.SRT
            }

            result.add(
                ExtractedEmbeddedTrack(
                    trackIndex = idx,
                    trackNumber = trackNum,
                    label = label,
                    language = meta.language,
                    parsedTrack = ParsedSubtitleTrack(
                        title = label,
                        format = format,
                        cues = cues,
                        sourceUri = null
                    )
                )
            )
            idx++
        }
        return result
    }

    private fun parseInfoTimecodeScale(channel: FileChannel, infoEnd: Long): Long? {
        while (channel.position() < infoEnd) {
            val h = readElementHeader(channel, infoEnd) ?: break
            val elemEnd = (h.dataStart + h.dataSize).coerceAtMost(infoEnd)
            if (h.id == ID_TIMECODE_SCALE && h.dataSize in 1..8) {
                return readUnsignedInt(channel, h.dataSize.toInt())
            }
            channel.position(elemEnd)
        }
        return null
    }

    private fun parseSubtitleTracks(channel: FileChannel, tracksEnd: Long): List<MkvSubTrackMeta> {
        val list = mutableListOf<MkvSubTrackMeta>()
        while (channel.position() < tracksEnd) {
            val h = readElementHeader(channel, tracksEnd) ?: break
            val elemEnd = (h.dataStart + h.dataSize).coerceAtMost(tracksEnd)
            if (h.id == ID_TRACK_ENTRY) {
                var trackNumber = -1L
                var trackType = -1L
                var codecId = ""
                var language: String? = null
                var name: String? = null
                var compAlgo = -1L
                var headerStripBytes: ByteArray? = null

                while (channel.position() < elemEnd) {
                    val sub = readElementHeader(channel, elemEnd) ?: break
                    val subEnd = (sub.dataStart + sub.dataSize).coerceAtMost(elemEnd)
                    when (sub.id) {
                        ID_TRACK_NUMBER -> if (sub.dataSize in 1..8) trackNumber = readUnsignedInt(channel, sub.dataSize.toInt())
                        ID_TRACK_TYPE -> if (sub.dataSize in 1..8) trackType = readUnsignedInt(channel, sub.dataSize.toInt())
                        ID_CODEC_ID -> if (sub.dataSize in 1..128) codecId = readUtf8String(channel, sub.dataSize.toInt())
                        ID_LANGUAGE -> if (language == null && sub.dataSize in 1..64) language = readUtf8String(channel, sub.dataSize.toInt())
                        ID_LANGUAGE_BCP47 -> if (sub.dataSize in 1..64) language = readUtf8String(channel, sub.dataSize.toInt())
                        ID_TRACK_NAME -> if (sub.dataSize in 1..256) name = readUtf8String(channel, sub.dataSize.toInt())
                        ID_CONTENT_ENCODINGS -> {
                            val (algo, settings) = parseContentEncodings(channel, subEnd)
                            if (algo >= 0L) {
                                compAlgo = algo
                                headerStripBytes = settings
                            }
                        }
                    }
                    channel.position(subEnd)
                }

                val isSupportedText = codecId.startsWith("S_TEXT/", ignoreCase = true) ||
                    codecId.equals("S_UTF8", ignoreCase = true) ||
                    codecId.equals("S_ASS", ignoreCase = true) ||
                    codecId.equals("S_SSA", ignoreCase = true) ||
                    codecId.equals("S_WEBVTT", ignoreCase = true) ||
                    codecId.equals("S_TEXT/USF", ignoreCase = true)
                if (trackType == MKV_TRACK_TYPE_SUBTITLE && trackNumber > 0L && isSupportedText) {
                    list.add(
                        MkvSubTrackMeta(
                            trackNumber = trackNumber,
                            codecId = codecId,
                            language = language,
                            name = name,
                            compressionAlgo = compAlgo,
                            headerStripBytes = headerStripBytes
                        )
                    )
                }
            }
            channel.position(elemEnd)
        }
        return list
    }

    private fun parseContentEncodings(channel: FileChannel, end: Long): Pair<Long, ByteArray?> {
        var algo = -1L
        var settings: ByteArray? = null
        while (channel.position() < end) {
            val h = readElementHeader(channel, end) ?: break
            val hEnd = (h.dataStart + h.dataSize).coerceAtMost(end)
            if (h.id == ID_CONTENT_ENCODING) {
                while (channel.position() < hEnd) {
                    val enc = readElementHeader(channel, hEnd) ?: break
                    val encEnd = (enc.dataStart + enc.dataSize).coerceAtMost(hEnd)
                    if (enc.id == ID_CONTENT_COMPRESSION) {
                        // Matroska spec default for ContentCompAlgo inside ContentCompression is 0 (zlib)
                        algo = COMP_ALGO_ZLIB
                        while (channel.position() < encEnd) {
                            val comp = readElementHeader(channel, encEnd) ?: break
                            val compEnd = (comp.dataStart + comp.dataSize).coerceAtMost(encEnd)
                            when (comp.id) {
                                ID_CONTENT_COMP_ALGO -> if (comp.dataSize in 1..8) {
                                    algo = readUnsignedInt(channel, comp.dataSize.toInt())
                                }
                                ID_CONTENT_COMP_SETTINGS -> if (comp.dataSize in 1..1024) {
                                    settings = readRawBytes(channel, comp.dataSize.toInt())
                                }
                            }
                            channel.position(compEnd)
                        }
                    }
                    channel.position(encEnd)
                }
            }
            channel.position(hEnd)
        }
        return algo to settings
    }

    private fun parseClusterSubtitles(
        channel: FileChannel,
        clusterEnd: Long,
        timecodeScaleNs: Long,
        subtitleTracks: Map<Long, MkvSubTrackMeta>,
        rawCuesByTrack: MutableMap<Long, MutableList<RawMkvCue>>
    ) {
        var clusterTimecode = 0L
        while (channel.position() < clusterEnd) {
            val h = readElementHeader(channel, clusterEnd) ?: break
            val elemEnd = if (h.isUnknownSize) clusterEnd else (h.dataStart + h.dataSize).coerceAtMost(clusterEnd)
            when (h.id) {
                ID_CLUSTER_TIMECODE -> {
                    if (h.dataSize in 1..8) {
                        clusterTimecode = readUnsignedInt(channel, h.dataSize.toInt())
                    }
                }
                ID_SIMPLE_BLOCK -> {
                    val trackNum = readDataSizeVint(channel)?.value
                    val meta = if (trackNum != null) subtitleTracks[trackNum] else null
                    if (trackNum != null && meta != null) {
                        val relTime = readSignedInt16(channel)
                        val flags = readSingleByte(channel)
                        if (relTime != null && flags >= 0) {
                            val payloadLen = (elemEnd - channel.position()).toInt()
                            if (payloadLen in 1..131_072) {
                                val text = decodeBlockPayload(channel, payloadLen, flags, meta)
                                val startMs = ((clusterTimecode + relTime) * timecodeScaleNs) / 1_000_000L
                                if (startMs >= 0L && text.isNotBlank()) {
                                    rawCuesByTrack[trackNum]?.add(RawMkvCue(startMs, 0L, text))
                                }
                            }
                        }
                    }
                }
                ID_BLOCK_GROUP -> {
                    var blockTrackNum = -1L
                    var blockStartMs = -1L
                    var blockText: String? = null
                    var blockDurationTicks = 0L

                    while (channel.position() < elemEnd) {
                        val sub = readElementHeader(channel, elemEnd) ?: break
                        val subEnd = (sub.dataStart + sub.dataSize).coerceAtMost(elemEnd)
                        when (sub.id) {
                            ID_BLOCK -> {
                                val trackNum = readDataSizeVint(channel)?.value
                                val meta = if (trackNum != null) subtitleTracks[trackNum] else null
                                if (trackNum != null && meta != null) {
                                    val relTime = readSignedInt16(channel)
                                    val flags = readSingleByte(channel)
                                    if (relTime != null && flags >= 0) {
                                        val payloadLen = (subEnd - channel.position()).toInt()
                                        if (payloadLen in 1..131_072) {
                                            blockTrackNum = trackNum
                                            blockStartMs = ((clusterTimecode + relTime) * timecodeScaleNs) / 1_000_000L
                                            blockText = decodeBlockPayload(channel, payloadLen, flags, meta)
                                        }
                                    }
                                }
                            }
                            ID_BLOCK_DURATION -> {
                                if (sub.dataSize in 1..8) {
                                    blockDurationTicks = readUnsignedInt(channel, sub.dataSize.toInt())
                                }
                            }
                        }
                        channel.position(subEnd)
                    }

                    if (blockTrackNum > 0L && blockStartMs >= 0L && !blockText.isNullOrBlank()) {
                        val durMs = (blockDurationTicks * timecodeScaleNs) / 1_000_000L
                        rawCuesByTrack[blockTrackNum]?.add(RawMkvCue(blockStartMs, durMs, blockText))
                    }
                }
            }
            if (h.isUnknownSize) break
            channel.position(elemEnd)
        }
    }

    private fun decodeBlockPayload(
        channel: FileChannel,
        payloadLen: Int,
        flags: Int,
        meta: MkvSubTrackMeta
    ): String {
        val raw = readRawBytes(channel, payloadLen)
        if (raw.isEmpty()) return ""

        // Handle Matroska lacing if present (rare on subtitles, but supported for full compatibility)
        val lacing = (flags ushr 1) and 0x03
        val frames: List<ByteArray> = if (lacing == 0) {
            listOf(raw)
        } else {
            unpackLacedFrames(raw, lacing)
        }

        val decodedParts = frames.mapNotNull { frameBytes ->
            val decompressed = decompressTrackFrame(frameBytes, meta)
            val str = UniversalSubtitleParser.decodeBytesSmart(decompressed).trimEnd('\u0000').trim()
            str.takeIf { it.isNotEmpty() }
        }
        return decodedParts.joinToString("\n")
    }

    private fun decompressTrackFrame(rawBytes: ByteArray, meta: MkvSubTrackMeta): ByteArray {
        return when (meta.compressionAlgo) {
            COMP_ALGO_ZLIB -> inflateZlib(rawBytes) ?: rawBytes
            COMP_ALGO_HEADER_STRIP -> {
                val prefix = meta.headerStripBytes
                if (prefix != null && prefix.isNotEmpty()) {
                    ByteArray(prefix.size + rawBytes.size).apply {
                        System.arraycopy(prefix, 0, this, 0, prefix.size)
                        System.arraycopy(rawBytes, 0, this, prefix.size, rawBytes.size)
                    }
                } else {
                    rawBytes
                }
            }
            else -> {
                // Opportunistic zlib fallback if header starts with standard zlib magic (0x78 0x9C / 0x78 0xDA / 0x78 0x01)
                if (rawBytes.size >= 6 &&
                    rawBytes[0] == 0x78.toByte() &&
                    (rawBytes[1] == 0x9C.toByte() || rawBytes[1] == 0xDA.toByte() || rawBytes[1] == 0x01.toByte())
                ) {
                    inflateZlib(rawBytes) ?: rawBytes
                } else {
                    rawBytes
                }
            }
        }
    }

    private fun inflateZlib(compressed: ByteArray): ByteArray? {
        val inflater = Inflater()
        return try {
            inflater.setInput(compressed)
            val out = ByteArrayOutputStream(compressed.size * 3)
            val tmp = ByteArray(4096)
            var guard = 0
            while (!inflater.finished() && guard < 128) {
                val count = inflater.inflate(tmp)
                if (count > 0) {
                    out.write(tmp, 0, count)
                } else if (inflater.needsInput() || inflater.needsDictionary()) {
                    break
                }
                guard++
            }
            val result = out.toByteArray()
            if (result.isNotEmpty()) result else null
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { inflater.end() }
        }
    }

    private fun unpackLacedFrames(raw: ByteArray, lacingType: Int): List<ByteArray> {
        if (raw.size < 2) return listOf(raw)
        val frameCount = (raw[0].toInt() and 0xFF) + 1
        var offset = 1
        val sizes = IntArray(frameCount)
        when (lacingType) {
            1 -> { // Xiph lacing
                var sum = 0
                for (i in 0 until frameCount - 1) {
                    var s = 0
                    while (offset < raw.size) {
                        val b = raw[offset++].toInt() and 0xFF
                        s += b
                        if (b < 255) break
                    }
                    sizes[i] = s
                    sum += s
                }
                sizes[frameCount - 1] = (raw.size - offset - sum).coerceAtLeast(0)
            }
            2 -> { // Fixed-size lacing
                val each = ((raw.size - offset) / frameCount).coerceAtLeast(0)
                for (i in 0 until frameCount) sizes[i] = each
            }
            else -> return listOf(raw)
        }
        val frames = mutableListOf<ByteArray>()
        for (sz in sizes) {
            if (sz > 0 && offset + sz <= raw.size) {
                frames.add(raw.copyOfRange(offset, offset + sz))
                offset += sz
            }
        }
        return frames.ifEmpty { listOf(raw) }
    }

    /**
     * In Matroska S_TEXT/ASS and S_TEXT/SSA blocks, each block payload has 8 comma-separated header fields
     * before the actual dialogue text:
     * `ReadOrder,Layer,Style,Name,MarginL,MarginR,MarginV,Effect,Text`
     */
    internal fun stripMkvAssBlockPrefix(payload: String): String {
        var commas = 0
        for (i in payload.indices) {
            if (payload[i] == ',') {
                commas++
                if (commas == 8) {
                    return payload.substring(i + 1)
                }
            }
        }
        return payload
    }

    private fun extractViaMediaExtractor(context: Context, uri: Uri): List<ExtractedEmbeddedTrack> {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            val trackCount = extractor.trackCount
            val textTrackIndices = mutableListOf<Pair<Int, MediaFormat>>()
            for (i in 0 until trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty().lowercase(Locale.US)
                if (mime.startsWith("text/") ||
                    mime.contains("subrip") ||
                    mime.contains("ssa") ||
                    mime.contains("ass") ||
                    mime.contains("vtt") ||
                    mime.contains("tx3g") ||
                    mime.contains("ttml")
                ) {
                    textTrackIndices.add(i to fmt)
                }
            }
            if (textTrackIndices.isEmpty()) return emptyList()

            val results = mutableListOf<ExtractedEmbeddedTrack>()
            val buffer = ByteBuffer.allocate(128 * 1024)

            textTrackIndices.forEachIndexed { outIdx, (trackIdx, fmt) ->
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty().lowercase(Locale.US)
                val isAss = mime.contains("ssa") || mime.contains("ass")
                val isTx3g = mime.contains("tx3g") || mime.contains("3gpp-tt")
                val lang = runCatching { fmt.getString(MediaFormat.KEY_LANGUAGE) }.getOrNull()

                val rawItems = mutableListOf<Pair<Long, String>>()
                extractor.selectTrack(trackIdx)
                extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                while (true) {
                    buffer.clear()
                    val sampleSize = extractor.readSampleData(buffer, 0)
                    if (sampleSize < 0) break
                    val timeUs = extractor.sampleTime
                    if (sampleSize > 0 && timeUs >= 0L) {
                        val bytes = ByteArray(sampleSize)
                        buffer.position(0)
                        buffer.get(bytes)
                        val rawStr = if (isTx3g && sampleSize >= 2) {
                            val strLen = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
                            val safeLen = strLen.coerceIn(0, sampleSize - 2)
                            if (safeLen > 0) UniversalSubtitleParser.decodeBytesSmart(bytes.copyOfRange(2, 2 + safeLen)) else ""
                        } else {
                            UniversalSubtitleParser.decodeBytesSmart(bytes)
                        }
                        if (rawStr.isNotBlank()) {
                            rawItems.add((timeUs / 1000L) to rawStr)
                        }
                    }
                    if (!extractor.advance()) break
                }
                extractor.unselectTrack(trackIdx)

                val cues = mutableListOf<SubtitleCue>()
                val sorted = rawItems.sortedBy { it.first }
                for (i in sorted.indices) {
                    val (startMs, rawText) = sorted[i]
                    val stripped = if (isAss) stripMkvAssBlockPrefix(rawText) else rawText
                    val clean = cleanSubtitleMarkup(stripped)
                    if (clean.isEmpty()) continue
                    val endMs = if (i + 1 < sorted.size && sorted[i + 1].first > startMs) {
                        minOf(sorted[i + 1].first - 50L, startMs + 5_000L).coerceAtLeast(startMs + 800L)
                    } else {
                        startMs + 3_500L
                    }
                    cues.add(
                        UniversalSubtitleParser.buildCue(
                            index = cues.size,
                            startMs = startMs,
                            endMs = endMs,
                            cleanText = clean
                        )
                    )
                }

                if (cues.isNotEmpty()) {
                    val langDisplay = lang?.takeIf { it.isNotBlank() && it != "und" }?.let {
                        runCatching { Locale.forLanguageTag(it).displayLanguage }.getOrNull()?.takeIf { d -> d.isNotBlank() } ?: it
                    }
                    val label = langDisplay ?: "Subtitle ${outIdx + 1}"
                    val format = when {
                        isAss -> SubtitleFormat.ASS
                        mime.contains("vtt") -> SubtitleFormat.VTT
                        else -> SubtitleFormat.SRT
                    }
                    results.add(
                        ExtractedEmbeddedTrack(
                            trackIndex = outIdx,
                            trackNumber = trackIdx.toLong(),
                            label = label,
                            language = lang,
                            parsedTrack = ParsedSubtitleTrack(
                                title = label,
                                format = format,
                                cues = cues,
                                sourceUri = null
                            )
                        )
                    )
                }
            }
            results
        } catch (_: Throwable) {
            emptyList()
        } finally {
            runCatching { extractor.release() }
        }
    }

    // --- Low-level EBML VINT Helpers ---

    private data class EbmlHeader(
        val id: Long,
        val dataStart: Long,
        val dataSize: Long,
        val isUnknownSize: Boolean
    )

    private data class VintValue(
        val value: Long,
        val length: Int,
        val isAllOnes: Boolean
    )

    private fun readElementHeader(channel: FileChannel, limit: Long): EbmlHeader? {
        if (channel.position() >= limit) return null
        val id = readElementIdVint(channel) ?: return null
        val sizeVint = readDataSizeVint(channel) ?: return null
        val dataStart = channel.position()
        return EbmlHeader(
            id = id,
            dataStart = dataStart,
            dataSize = if (sizeVint.isAllOnes) (limit - dataStart).coerceAtLeast(0L) else sizeVint.value,
            isUnknownSize = sizeVint.isAllOnes
        )
    }

    private fun readElementIdVint(channel: FileChannel): Long? {
        val first = readSingleByte(channel)
        if (first <= 0) return null
        var mask = 0x80
        var len = 1
        while (len <= 4 && (first and mask) == 0) {
            mask = mask ushr 1
            len++
        }
        if (len > 4) return null
        var value = first.toLong()
        for (i in 1 until len) {
            val b = readSingleByte(channel)
            if (b < 0) return null
            value = (value shl 8) or b.toLong()
        }
        return value
    }

    private fun readDataSizeVint(channel: FileChannel): VintValue? {
        val first = readSingleByte(channel)
        if (first <= 0) return null
        var mask = 0x80
        var len = 1
        while (len <= 8 && (first and mask) == 0) {
            mask = mask ushr 1
            len++
        }
        if (len > 8) return null
        val firstData = first and (mask - 1)
        var value = firstData.toLong()
        var allOnes = (firstData == (mask - 1))
        for (i in 1 until len) {
            val b = readSingleByte(channel)
            if (b < 0) return null
            if (b != 0xFF) allOnes = false
            value = (value shl 8) or b.toLong()
        }
        return VintValue(value, len, allOnes)
    }

    private fun readUnsignedInt(channel: FileChannel, byteCount: Int): Long {
        val buf = ByteBuffer.allocate(byteCount)
        if (readFully(channel, buf) < byteCount) return 0L
        buf.flip()
        var value = 0L
        repeat(byteCount) {
            value = (value shl 8) or (buf.get().toLong() and 0xFFL)
        }
        return value
    }

    private fun readSignedInt16(channel: FileChannel): Int? {
        val b0 = readSingleByte(channel)
        val b1 = readSingleByte(channel)
        if (b0 < 0 || b1 < 0) return null
        return ((b0 shl 8) or b1).toShort().toInt()
    }

    private fun readRawBytes(channel: FileChannel, byteCount: Int): ByteArray {
        val buf = ByteBuffer.allocate(byteCount)
        val read = readFully(channel, buf)
        if (read <= 0) return ByteArray(0)
        return if (read == byteCount) buf.array() else buf.array().copyOf(read)
    }

    private fun readUtf8String(channel: FileChannel, byteCount: Int): String {
        val bytes = readRawBytes(channel, byteCount)
        if (bytes.isEmpty()) return ""
        return UniversalSubtitleParser.decodeBytesSmart(bytes).trimEnd('\u0000')
    }

    private fun readSingleByte(channel: FileChannel): Int {
        val buf = ByteBuffer.allocate(1)
        val n = channel.read(buf)
        if (n <= 0) return -1
        return buf.get(0).toInt() and 0xFF
    }

    private fun readFully(channel: FileChannel, buf: ByteBuffer): Int {
        var total = 0
        while (buf.hasRemaining()) {
            val n = channel.read(buf)
            if (n < 0) break
            total += n
        }
        return total
    }

    private fun cleanSubtitleMarkup(raw: String): String {
        return raw
            .replace("\\N", "\n")
            .replace("\\n", "\n")
            .replace("\\h", " ")
            .replace(Regex("\\{[^}]*\\}"), "")
            .replace(Regex("<[^>]*>"), "")
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
            .trim()
    }
}
