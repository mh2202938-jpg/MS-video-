package com.example.data

/**
 * Clean, human-readable display metadata parsed from noisy downloaded video filenames
 * (e.g. `MovieNestBD.Com - [Erai-raws] One Piece - 1102 [1080p][HEVC][BB3B0AFD]MNBD.NET.mkv`).
 */
data class FormattedVideoMeta(
    val rawTitle: String,
    val displayTitle: String,
    val seriesName: String,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeBadge: String? = null,
    val qualityBadge: String? = null
)

/**
 * Smart filename cleaner, episode detector, and natural episode-by-episode sorter.
 *
 * Strips website/app prefixes & suffixes (`MovieNestBD.Com`, `MNBD.NET`, `MLWBD.com`,
 * `[Erai-raws]`, `[SubsPlease]`, `[1080p]`, `[HEVC]`, `[BB3B0AFD]`, `1DM_`, etc.)
 * so users immediately see the clean video name and exact episode number (`EP 1102`, `S02 E09`)
 * in both the video list and inside the Video Player, and Sort by Name orders episodes
 * strictly 1 -> 2 -> 3 -> ... -> 10 -> ... -> 1102.
 */
object VideoTitleFormatter {

    private val videoExtensionRegex = Regex(
        "\\.(mkv|mp4|m4v|webm|avi|mov|flv|wmv|ts|m2ts|3gp|mpg|mpeg|ogv)$",
        RegexOption.IGNORE_CASE
    )

    private val qualityRegex = Regex(
        "(?i)(?:^|[\\s.\\-_\\[\\(])(2160p|4k|uhd|1440p|1080p|720p|480p|360p)(?:$|[\\s.\\-_\\]\\)])"
    )

    // Website domains like MovieNestBD.Com, MNBD.NET, MLWBD.com, Vegamovies.to, www.site.xyz
    private val domainRegex = Regex(
        "(?i)(?:https?://)?(?:www\\.)?[a-z0-9][a-z0-9\\-]{1,40}\\.(?:com|net|org|xyz|info|me|io|cc|tv|bd|in|pk|to|co|club|site|pro|fun|top|vip|online|live|shop|mov|hd|pw|ws|bz|sx|lol|gg|wtf|icu|store|world|tech|app)(?:\\.[a-z]{2,4})?"
    )

    // Common downloader app prefixes & watermark handles
    private val downloaderPrefixRegex = Regex(
        "(?i)^(?:1dm|adm|vidmate|snaptube|savefrom|y2mate|ssyoutube|tubemate|telegram|tg|mnbd|mlwbd|movienestbd|movienest|vegamovies|bollyflix|hdhub4u|katmoviehd|filmyzilla|animepahe|hianime|gogoanime|zorox|crunchyroll)[\\s._\\-]+",
    )

    private val handleRegex = Regex("(?i)@[a-z0-9_]{3,32}")

    // Bracketed chunks like [Erai-raws], [1080p], [HEVC], [BB3B0AFD], [Multiple Subtitle]
    private val squareBracketRegex = Regex("\\[([^\\]]+)]")
    private val parenTagRegex = Regex(
        "(?i)\\((?:[^)]*(?:1080p|720p|480p|2160p|4k|hevc|x265|x264|h264|h265|10bit|8bit|web-?dl|webrip|bluray|bdrip|dual|multi|sub|dub|aac|ac3|flac|raws|esub|hc|rip|com|net|org)[^)]*)\\)"
    )

    // Season + Episode patterns (highest priority)
    private val seasonEpisodeRegex = Regex(
        "(?i)(?:^|[\\s.\\-_\\[\\(])(?:s|season[\\s._\\-]*)(\\d{1,2})[\\s._\\-]*(?:e|ep|episode[\\s._\\-]*)(\\d{1,4})(?:v\\d)?(?:$|[\\s.\\-_\\]\\)])"
    )
    private val seasonXEpisodeRegex = Regex(
        "(?i)(?:^|[\\s.\\-_\\[\\(])(\\d{1,2})x(\\d{1,4})(?:v\\d)?(?:$|[\\s.\\-_\\]\\)])"
    )

    // Explicit Episode patterns: Episode 1102, Ep. 1102, EP1102, E1102, পর্ব 12
    private val explicitEpisodeRegex = Regex(
        "(?i)(?:^|[\\s.\\-_\\[\\(])(?:episode|ep|e|পর্ব)[\\s._\\-#]*(\\d{1,4})(?:v\\d)?(?:$|[\\s.\\-_\\]\\)])"
    )

    // Anime/series dash or hash episode pattern: "One Piece - 1102", "Naruto #45", "Bleach - 012v2"
    private val dashEpisodeRegex = Regex(
        "(?:\\s+-\\s+|\\s+#|\\s+–\\s+|\\s+—\\s+)(\\d{1,4})(?:v\\d)?(?=\\s|$|[\\[\\(._\\-])"
    )

    // Trailing standalone episode number after release tags are removed: "One Piece 1102"
    private val trailingEpisodeRegex = Regex(
        "(?:^|\\s)(\\d{1,4})(?:v\\d)?$"
    )

    // Known technical/release tags to trim from the tail of a video title
    private val releaseTagRegex = Regex(
        "(?i)(?:^|[\\s.\\-_])(?:2160p|1440p|1080p|720p|480p|360p|4k|uhd|fhd|hd|hdr10\\+?|hdr|dv|dolby\\s*vision|hevc|avc|h\\.?265|h\\.?264|x265|x264|av1|vp9|10bit|10-bit|8bit|8-bit|web-?dl|webrip|web|blu-?ray|bdrip|brrip|hdrip|dvdrip|camrip|hdtc|hdts|dual\\s*audio|multi\\s*audio|multi\\s*sub(?:title)?s?|multiple\\s*sub(?:title)?s?|esubs?|msubs?|hardsub|softsub|uncensored|repack|proper|remux|aac\\d?(?:\\.\\d)?|ac3|eac3|ddp?5\\.1|dd5\\.1|flac|dts(?:-hd)?|opus|60fps|30fps|mnbd|mlwbd|movienestbd|erai-?raws|subsplease|judas|ember|yts|rarbg|psa|pahe|mkvcage|yify)(?=$|[\\s.\\-_])"
    )

    // 8-char hex CRC hashes like BB3B0AFD
    private val crcHexRegex = Regex("(?i)(?:^|[\\s.\\-_])[0-9a-f]{8}(?=$|[\\s.\\-_])")

    private val resolutionNumbers = setOf(240, 360, 480, 540, 720, 1080, 1440, 2160, 4320)
    private val bracketEpisodeHintRegex = Regex("(?i)^(?:s\\d{1,2}\\s*e\\d{1,4}|ep\\.?\\s*\\d{1,4}|episode\\s*\\d{1,4}|\\d{1,4})$")
    private val naturalChunkRegex = Regex("(\\d+|\\D+)")
    private val multiSpaceRegex = Regex("\\s+")
    private val dotSeparatorRegex = Regex("(?<=[^0-9])\\.|\\.(?=[^0-9])")
    private val nonWordSeriesRegex = Regex("[^\\p{L}\\p{N}\\s]")
    private val leadingEdgeNoiseRegex = Regex("^[\\s\\-–—|~:,•]+")
    private val trailingEdgeNoiseRegex = Regex("[\\s\\-–—|~:,•]+$")

    private class BoundedCache<K, V>(private val maxEntries: Int) {
        private val map = object : LinkedHashMap<K, V>(128, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean {
                return size > maxEntries
            }
        }

        @Synchronized
        fun get(key: K): V? = map[key]

        @Synchronized
        fun put(key: K, value: V) {
            map[key] = value
        }
    }

    private val parseCache = BoundedCache<String, FormattedVideoMeta>(2048)
    private val normalizedSeriesCache = BoundedCache<String, String>(2048)
    private val naturalChunksCache = BoundedCache<String, List<String>>(4096)

    /**
     * Parses any local or online filename into clean display title, series name, and episode badge.
     */
    fun parse(rawTitle: String): FormattedVideoMeta {
        parseCache.get(rawTitle)?.let { return it }

        val trimmed = rawTitle.trim()
        if (trimmed.isEmpty()) {
            return FormattedVideoMeta(rawTitle = rawTitle, displayTitle = "Video", seriesName = "Video").also {
                parseCache.put(rawTitle, it)
            }
        }

        val withoutExt = videoExtensionRegex.replace(trimmed, "").trim()
        val qualityBadge = extractQualityBadge(withoutExt)

        // Step 1: Strip URLs/website domains & watermark handles
        var cleaned = domainRegex.replace(withoutExt, " ")
        cleaned = handleRegex.replace(cleaned, " ")
        cleaned = downloaderPrefixRegex.replace(cleaned, "")

        // Step 2: Strip bracketed release groups / codecs / hashes, keeping bracketed episode markers if any
        cleaned = squareBracketRegex.replace(cleaned) { match ->
            val inner = match.groupValues[1].trim()
            if (bracketEpisodeHintRegex.matches(inner)) " $inner " else " "
        }
        cleaned = parenTagRegex.replace(cleaned, " ")

        // Step 3: Normalize underscores and dot-separated filenames ("One.Piece.1102.1080p")
        cleaned = cleaned.replace('_', ' ')
        if (!cleaned.contains(' ') && cleaned.count { it == '.' } >= 2) {
            cleaned = cleaned.replace('.', ' ')
        } else {
            // Replace dots not part of decimal numbers (e.g. "Movie.Name" -> "Movie Name")
            cleaned = cleaned.replace(dotSeparatorRegex, " ")
        }
        cleaned = cleaned.replace(multiSpaceRegex, " ").trim()

        // Step 4: Detect Season & Episode before trimming remaining release tags
        var season: Int? = null
        var episode: Int? = null
        var matchRangeToStrip: IntRange? = null

        val seMatch = seasonEpisodeRegex.find(cleaned)
        if (seMatch != null) {
            season = seMatch.groupValues[1].toIntOrNull()
            episode = seMatch.groupValues[2].toIntOrNull()
            matchRangeToStrip = seMatch.range
        } else {
            val sxMatch = seasonXEpisodeRegex.find(cleaned)
            if (sxMatch != null) {
                val s = sxMatch.groupValues[1].toIntOrNull()
                val e = sxMatch.groupValues[2].toIntOrNull()
                if (s != null && e != null && s in 1..50 && e in 0..9999 && e !in resolutionNumbers) {
                    season = s
                    episode = e
                    matchRangeToStrip = sxMatch.range
                }
            }
        }

        if (episode == null) {
            val epMatch = explicitEpisodeRegex.find(cleaned)
            if (epMatch != null) {
                val e = epMatch.groupValues[1].toIntOrNull()
                if (e != null && e in 0..9999 && e !in resolutionNumbers) {
                    episode = e
                    matchRangeToStrip = epMatch.range
                }
            }
        }

        if (episode == null) {
            // Prefer the last dash-episode match (e.g. "One Piece - 1102" or "Show - Part - 12")
            var candidate: MatchResult? = null
            for (m in dashEpisodeRegex.findAll(cleaned)) {
                val num = m.groupValues[1].toIntOrNull() ?: continue
                if (num !in resolutionNumbers && num in 0..9999) {
                    candidate = m
                }
            }
            if (candidate != null) {
                episode = candidate.groupValues[1].toIntOrNull()
                matchRangeToStrip = candidate.range
            }
        }

        // Remove known release/codec/site tags from series name candidate
        var seriesCandidate = if (matchRangeToStrip != null) {
            // Keep everything before the episode marker as the series name
            val before = cleaned.substring(0, matchRangeToStrip.first)
            if (before.trim().length >= 2) before else cleaned.removeRange(matchRangeToStrip)
        } else {
            cleaned
        }

        seriesCandidate = stripReleaseNoise(seriesCandidate)

        // Fallback: if still no episode detected, check trailing standalone number ("One Piece 1102")
        if (episode == null) {
            val trailMatch = trailingEpisodeRegex.find(seriesCandidate)
            if (trailMatch != null) {
                val num = trailMatch.groupValues[1].toIntOrNull()
                val beforeNum = seriesCandidate.substring(0, trailMatch.range.first).trim()
                val isLikelyYear = num != null && num in 1950..2035
                if (num != null && num !in resolutionNumbers && !isLikelyYear && beforeNum.length >= 2) {
                    episode = num
                    seriesCandidate = beforeNum
                }
            }
        }

        val cleanSeries = cleanTitleEdges(seriesCandidate)
            .ifEmpty { cleanTitleEdges(stripReleaseNoise(cleaned)) }
            .ifEmpty { withoutExt }

        val episodeBadge = when {
            season != null && episode != null -> {
                val sStr = season.toString().padStart(2, '0')
                val eStr = if (episode < 100) episode.toString().padStart(2, '0') else episode.toString()
                "S$sStr E$eStr"
            }
            episode != null -> {
                val eStr = if (episode < 10) episode.toString().padStart(2, '0') else episode.toString()
                "EP $eStr"
            }
            else -> null
        }

        val displayTitle = when {
            episodeBadge != null && cleanSeries.isNotBlank() -> "$cleanSeries • $episodeBadge"
            episodeBadge != null -> episodeBadge
            else -> cleanSeries
        }

        return FormattedVideoMeta(
            rawTitle = rawTitle,
            displayTitle = displayTitle,
            seriesName = cleanSeries,
            seasonNumber = season,
            episodeNumber = episode,
            episodeBadge = episodeBadge,
            qualityBadge = qualityBadge
        ).also {
            parseCache.put(rawTitle, it)
        }
    }

    /**
     * Natural episode-by-episode comparator for Sort by Name and Video Player Next/Previous queues.
     *
     * Groups episodes of the same series together (ignoring website prefixes like `MovieNestBD.Com`
     * or release groups like `[Erai-raws]`) and sorts seasons & episodes strictly numerically
     * (`1, 2, 3, ..., 10, ..., 1089, 1090, 1102`).
     */
    val naturalEpisodeComparator: Comparator<VideoRecordEntity> = Comparator { a, b ->
        compareVideoNamesNaturally(a.title, b.title).let { cmp ->
            if (cmp != 0) cmp else a.addedAt.compareTo(b.addedAt)
        }
    }

    fun compareVideoNamesNaturally(titleA: String, titleB: String): Int {
        if (titleA == titleB) return 0
        val metaA = parse(titleA)
        val metaB = parse(titleB)

        val seriesCmp = compareNaturalStrings(
            normalizeForSeriesMatch(metaA.seriesName),
            normalizeForSeriesMatch(metaB.seriesName)
        )
        if (seriesCmp != 0) return seriesCmp

        // Same series: compare season first, then episode strictly numerically
        val seasonA = metaA.seasonNumber ?: 0
        val seasonB = metaB.seasonNumber ?: 0
        if (seasonA != seasonB) return seasonA.compareTo(seasonB)

        val epA = metaA.episodeNumber
        val epB = metaB.episodeNumber
        if (epA != null && epB != null && epA != epB) {
            return epA.compareTo(epB)
        }
        if (epA != null && epB == null) return -1
        if (epA == null && epB != null) return 1

        // Fallback: natural numeric comparison on cleaned displayTitle then raw title
        val displayCmp = compareNaturalStrings(
            metaA.displayTitle.lowercase(),
            metaB.displayTitle.lowercase()
        )
        if (displayCmp != 0) return displayCmp
        return compareNaturalStrings(titleA.lowercase(), titleB.lowercase())
    }

    /**
     * Natural alphanumeric string comparator ("Episode 2" < "Episode 10", "Ep 99" < "Ep 100").
     */
    fun compareNaturalStrings(a: String, b: String): Int {
        if (a == b) return 0
        val chunksA = cachedNaturalChunks(a)
        val chunksB = cachedNaturalChunks(b)
        val minLen = minOf(chunksA.size, chunksB.size)
        for (i in 0 until minLen) {
            val ca = chunksA[i]
            val cb = chunksB[i]
            if (ca == cb) continue
            val na = ca.toLongOrNull()
            val nb = cb.toLongOrNull()
            val cmp = if (na != null && nb != null) {
                val numCmp = na.compareTo(nb)
                if (numCmp != 0) numCmp else ca.length.compareTo(cb.length)
            } else {
                ca.compareTo(cb)
            }
            if (cmp != 0) return cmp
        }
        return chunksA.size.compareTo(chunksB.size)
    }

    private fun cachedNaturalChunks(input: String): List<String> {
        naturalChunksCache.get(input)?.let { return it }
        val chunks = naturalChunkRegex.findAll(input).map { it.value }.toList()
        naturalChunksCache.put(input, chunks)
        return chunks
    }

    private fun normalizeForSeriesMatch(seriesName: String): String {
        normalizedSeriesCache.get(seriesName)?.let { return it }
        return seriesName
            .lowercase()
            .replace(nonWordSeriesRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
            .also { normalizedSeriesCache.put(seriesName, it) }
    }

    private fun extractQualityBadge(text: String): String? {
        val raw = qualityRegex.find(text)?.groupValues?.getOrNull(1)?.uppercase() ?: return null
        return when (raw) {
            "2160P", "UHD", "4K" -> "4K"
            "1440P" -> "2K"
            "1080P" -> "1080p"
            "720P" -> "720p"
            "480P" -> "480p"
            "360P" -> "360p"
            else -> null
        }
    }

    private fun stripReleaseNoise(input: String): String {
        var result = input
        result = releaseTagRegex.replace(result, " ")
        result = crcHexRegex.replace(result, " ")
        result = result.replace(multiSpaceRegex, " ").trim()
        return result
    }

    private fun cleanTitleEdges(input: String): String {
        return input
            .replace(leadingEdgeNoiseRegex, "")
            .replace(trailingEdgeNoiseRegex, "")
            .replace(multiSpaceRegex, " ")
            .trim()
    }
}
