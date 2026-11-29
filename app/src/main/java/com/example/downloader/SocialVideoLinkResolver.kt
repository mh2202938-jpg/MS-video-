package com.example.downloader

import com.example.data.VideoUrlNormalizer
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

enum class VideoPlatform(
    val displayName: String,
    val badge: String,
    val accentColorHex: Long
) {
    FACEBOOK("Facebook", "Facebook", 0xFF1877F2),
    TIKTOK("TikTok", "TikTok", 0xFFFE2C55),
    INSTAGRAM("Instagram", "Instagram", 0xFFE1306C),
    YOUTUBE("YouTube", "YouTube", 0xFFFF0000),
    X_TWITTER("X / Twitter", "X", 0xFF38BDF8),
    REDDIT("Reddit", "Reddit", 0xFFFF4500),
    VIMEO("Vimeo", "Vimeo", 0xFF1AB7EA),
    DAILYMOTION("Dailymotion", "Dailymotion", 0xFF00AAFF),
    PINTEREST("Pinterest", "Pinterest", 0xFFE60023),
    GOOGLE_DRIVE("Google Drive", "Drive", 0xFF34A853),
    DROPBOX("Dropbox", "Dropbox", 0xFF0061FF),
    DIRECT_VIDEO("Direct Video", "Direct", 0xFF00E5FF),
    WEB_LINK("Web Video", "Web", 0xFF9333EA)
}

data class DownloadQualityOption(
    val id: String,
    val label: String,
    val resolutionHeight: Int,
    val mediaUrl: String,
    val referer: String? = null,
    val mimeType: String = "video/mp4",
    val fileSizeBytes: Long = -1L,
    val bitrateKbps: Int = 0,
    val badge: String? = null,
    val isDirectServerVariant: Boolean = true,
    val targetTranscodeHeight: Int? = null,
    val isAudioOnly: Boolean = false
)

sealed class VideoResolutionResult {
    data class DirectMedia(
        val mediaUrl: String,
        val title: String?,
        val platform: VideoPlatform,
        val referer: String? = null,
        val mimeType: String = "video/mp4",
        val qualityOptions: List<DownloadQualityOption> = emptyList()
    ) : VideoResolutionResult()

    data class RestrictedOrUnsupported(
        val platform: VideoPlatform,
        val reason: String,
        val openInBrowserUrl: String
    ) : VideoResolutionResult()
}

/**
 * Policy-compliant multi-platform public video URL resolver for MS Player.
 *
 * - Detects links from Facebook, TikTok, Instagram, YouTube, X/Twitter, Reddit, Vimeo,
 *   Dailymotion, Pinterest, Google Drive, Dropbox, and direct MP4/MKV/WebM/MOV media links.
 * - Expands common short share links (fb.watch, vt.tiktok.com, vm.tiktok.com, t.co, redd.it, pin.it).
 * - Resolves publicly accessible, non-DRM progressive MP4/WebM streams from standard metadata
 *   (Open Graph og:video, JSON-LD VideoObject, public oEmbed/JSON feeds, and HTML5 <video> tags).
 * - Never bypasses DRM, login walls, or platform download restrictions (e.g., YouTube policy).
 */
object SocialVideoLinkResolver {

    private const val MAX_REDIRECTS = 6
    private const val MAX_HTML_BYTES = 1_200_000
    private const val MOBILE_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    private const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    private val DIRECT_VIDEO_EXTS = setOf("mp4", "mkv", "webm", "mov", "m4v", "avi", "3gp", "ts")

    fun detectPlatform(rawUrl: String): VideoPlatform {
        val normalized = VideoUrlNormalizer.extractAndNormalize(rawUrl)?.playableUrl ?: rawUrl.trim()
        val lower = normalized.lowercase(Locale.US)
        val pathOnly = lower.substringBefore('?').substringBefore('#')
        val ext = pathOnly.substringAfterLast('.', "")
        val host = runCatching { URI(normalized).host.orEmpty().lowercase(Locale.US) }.getOrDefault("")

        return when {
            host.contains("drive.google.com") || host.contains("googleusercontent.com") -> VideoPlatform.GOOGLE_DRIVE
            host.contains("dropbox.com") || host.contains("dropboxusercontent.com") -> VideoPlatform.DROPBOX
            host.contains("facebook.com") || host.contains("fb.watch") || host.contains("fb.com") || host == "fb.gg" -> VideoPlatform.FACEBOOK
            host.contains("tiktok.com") -> VideoPlatform.TIKTOK
            host.contains("instagram.com") || host.contains("instagr.am") -> VideoPlatform.INSTAGRAM
            host.contains("youtube.com") || host.contains("youtu.be") -> VideoPlatform.YOUTUBE
            host.contains("twitter.com") || host == "x.com" || host.endsWith(".x.com") || host == "t.co" ||
                host.contains("fxtwitter.com") || host.contains("vxtwitter.com") -> VideoPlatform.X_TWITTER
            host.contains("reddit.com") || host.contains("redd.it") -> VideoPlatform.REDDIT
            host.contains("vimeo.com") -> VideoPlatform.VIMEO
            host.contains("dailymotion.com") || host == "dai.ly" -> VideoPlatform.DAILYMOTION
            host.contains("pinterest.") || host == "pin.it" -> VideoPlatform.PINTEREST
            ext in DIRECT_VIDEO_EXTS -> VideoPlatform.DIRECT_VIDEO
            else -> VideoPlatform.WEB_LINK
        }
    }

    fun isDirectMediaUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        val pathOnly = lower.substringBefore('?').substringBefore('#')
        val ext = pathOnly.substringAfterLast('.', "")
        if (ext in DIRECT_VIDEO_EXTS) return true
        if (lower.contains("drive.google.com/uc?") && lower.contains("export=download")) return true
        if (lower.contains("dropbox.com") && (lower.contains("dl=1") || lower.contains("raw=1"))) return true
        return false
    }

    fun resolve(rawUrl: String, customReferer: String? = null): VideoResolutionResult {
        val normalized = VideoUrlNormalizer.extractAndNormalize(rawUrl)
            ?: return VideoResolutionResult.RestrictedOrUnsupported(
                platform = VideoPlatform.WEB_LINK,
                reason = "Invalid video link. Please paste a valid http:// or https:// URL.",
                openInBrowserUrl = rawUrl.trim()
            )

        val initialUrl = normalized.playableUrl
        val initialPlatform = detectPlatform(initialUrl)

        // Direct MP4/MKV/WebM/MOV/Drive/Dropbox files need no HTML parsing
        if (isDirectMediaUrl(initialUrl) &&
            initialPlatform !in setOf(
                VideoPlatform.FACEBOOK,
                VideoPlatform.TIKTOK,
                VideoPlatform.INSTAGRAM,
                VideoPlatform.YOUTUBE,
                VideoPlatform.X_TWITTER,
                VideoPlatform.REDDIT
            )
        ) {
            val inferredH = inferResolutionHeightFromUrl(initialUrl)
            return VideoResolutionResult.DirectMedia(
                mediaUrl = initialUrl,
                title = normalized.suggestedTitle,
                platform = initialPlatform,
                referer = customReferer,
                qualityOptions = listOf(
                    DownloadQualityOption(
                        id = "original",
                        label = if (inferredH > 0) "${qualityLabelForHeight(inferredH)} (Original)" else "Original Quality",
                        resolutionHeight = inferredH,
                        mediaUrl = initialUrl,
                        referer = customReferer,
                        badge = qualityBadgeForHeight(inferredH) ?: "ORIGINAL",
                        isDirectServerVariant = true
                    )
                )
            )
        }

        // Expand shortened URLs (fb.watch, vt.tiktok.com, t.co, redd.it, pin.it, youtu.be)
        val expandedUrl = expandRedirectUrl(initialUrl) ?: initialUrl
        val platform = detectPlatform(expandedUrl)

        if (isDirectMediaUrl(expandedUrl)) {
            val inferredH = inferResolutionHeightFromUrl(expandedUrl)
            return VideoResolutionResult.DirectMedia(
                mediaUrl = expandedUrl,
                title = normalized.suggestedTitle,
                platform = platform,
                referer = customReferer,
                qualityOptions = listOf(
                    DownloadQualityOption(
                        id = "original",
                        label = if (inferredH > 0) "${qualityLabelForHeight(inferredH)} (Original)" else "Original Quality",
                        resolutionHeight = inferredH,
                        mediaUrl = expandedUrl,
                        referer = customReferer,
                        badge = qualityBadgeForHeight(inferredH) ?: "ORIGINAL",
                        isDirectServerVariant = true
                    )
                )
            )
        }

        return when (platform) {
            VideoPlatform.YOUTUBE -> handleYouTube(expandedUrl)
            VideoPlatform.REDDIT -> resolveReddit(expandedUrl)
            VideoPlatform.X_TWITTER -> resolveTwitterX(expandedUrl)
            VideoPlatform.FACEBOOK -> resolveFacebook(expandedUrl, customReferer)
            VideoPlatform.TIKTOK -> resolveTikTok(expandedUrl, customReferer)
            VideoPlatform.INSTAGRAM -> resolveInstagram(expandedUrl, customReferer)
            VideoPlatform.VIMEO -> resolveVimeo(expandedUrl, customReferer)
            else -> resolveGenericPublicPage(expandedUrl, platform, customReferer)
        }
    }

    private fun handleYouTube(url: String): VideoResolutionResult {
        val oembedTitle = runCatching {
            val encoded = URLEncoder.encode(url, "UTF-8")
            val json = fetchText("https://www.youtube.com/oembed?url=$encoded&format=json", DESKTOP_USER_AGENT)
            json?.let { JSONObject(it).optString("title").takeIf { t -> t.isNotBlank() } }
        }.getOrNull()
        val label = oembedTitle?.let { "\"$it\"" } ?: "This YouTube video"
        return VideoResolutionResult.RestrictedOrUnsupported(
            platform = VideoPlatform.YOUTUBE,
            reason = "$label cannot be directly downloaded due to YouTube policy & DRM restrictions. Open it in YouTube instead.",
            openInBrowserUrl = url
        )
    }

    private fun resolveReddit(url: String): VideoResolutionResult {
        val clean = url.substringBefore('?').trimEnd('/')
        val jsonUrl = if (clean.endsWith(".json", ignoreCase = true)) clean else "$clean.json"
        val body = fetchText(jsonUrl, DESKTOP_USER_AGENT)
        if (!body.isNullOrBlank()) {
            val extracted = extractRedditQualitiesFromJson(body)
            if (extracted != null && extracted.first.isNotEmpty()) {
                val options = extracted.first.map { it.copy(referer = "https://www.reddit.com/") }
                return VideoResolutionResult.DirectMedia(
                    mediaUrl = options.first().mediaUrl,
                    title = extracted.second ?: "Reddit Video",
                    platform = VideoPlatform.REDDIT,
                    referer = "https://www.reddit.com/",
                    qualityOptions = options
                )
            }
        }
        return resolveGenericPublicPage(url, VideoPlatform.REDDIT, "https://www.reddit.com/")
    }

    private fun resolveTwitterX(url: String): VideoResolutionResult {
        val tweetId = Regex("/status/(\\d+)").find(url)?.groupValues?.getOrNull(1)
        if (!tweetId.isNullOrBlank()) {
            val syndicationUrl = "https://cdn.syndication.twimg.com/tweet-result?id=$tweetId&lang=en&token=a"
            val json = fetchText(syndicationUrl, DESKTOP_USER_AGENT)
            if (!json.isNullOrBlank()) {
                val extracted = extractTwitterQualitiesFromJson(json)
                if (extracted != null && extracted.first.isNotEmpty()) {
                    val options = extracted.first.map { it.copy(referer = "https://x.com/") }
                    return VideoResolutionResult.DirectMedia(
                        mediaUrl = options.first().mediaUrl,
                        title = extracted.second ?: "X_Video_$tweetId",
                        platform = VideoPlatform.X_TWITTER,
                        referer = "https://x.com/",
                        qualityOptions = options
                    )
                }
            }
        }
        return resolveGenericPublicPage(url, VideoPlatform.X_TWITTER, "https://x.com/")
    }

    private fun resolveFacebook(url: String, customReferer: String?): VideoResolutionResult {
        val candidates = listOf(
            url,
            url.replace("://m.facebook.com", "://www.facebook.com", ignoreCase = true),
            url.replace("://www.facebook.com", "://mbasic.facebook.com", ignoreCase = true)
        ).distinct()

        for (candidate in candidates) {
            val html = fetchText(
                url = candidate,
                userAgent = DESKTOP_USER_AGENT,
                extraHeaders = mapOf(
                    "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                    "Accept-Language" to "en-US,en;q=0.9",
                    "Sec-Fetch-Mode" to "navigate"
                )
            ) ?: continue

            val ref = customReferer ?: "https://www.facebook.com/"
            val options = extractQualityOptionsFromHtml(html, VideoPlatform.FACEBOOK, ref)
            if (options.isNotEmpty()) {
                val title = extractTitleFromHtml(html) ?: "Facebook Video"
                return VideoResolutionResult.DirectMedia(
                    mediaUrl = options.first().mediaUrl,
                    title = title,
                    platform = VideoPlatform.FACEBOOK,
                    referer = ref,
                    qualityOptions = options
                )
            }
        }

        return VideoResolutionResult.RestrictedOrUnsupported(
            platform = VideoPlatform.FACEBOOK,
            reason = "Could not extract a direct video stream from this Facebook link. Make sure the video is Public (not private or friends-only).",
            openInBrowserUrl = url
        )
    }

    private fun resolveTikTok(url: String, customReferer: String?): VideoResolutionResult {
        val html = fetchText(
            url = url,
            userAgent = MOBILE_USER_AGENT,
            extraHeaders = mapOf(
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                "Accept-Language" to "en-US,en;q=0.9"
            )
        )
        if (!html.isNullOrBlank()) {
            val ref = customReferer ?: "https://www.tiktok.com/"
            val options = extractQualityOptionsFromHtml(html, VideoPlatform.TIKTOK, ref)
            if (options.isNotEmpty()) {
                val title = extractTitleFromHtml(html) ?: "TikTok Video"
                return VideoResolutionResult.DirectMedia(
                    mediaUrl = options.first().mediaUrl,
                    title = title,
                    platform = VideoPlatform.TIKTOK,
                    referer = ref,
                    qualityOptions = options
                )
            }
        }
        return VideoResolutionResult.RestrictedOrUnsupported(
            platform = VideoPlatform.TIKTOK,
            reason = "This TikTok video could not be resolved directly (it may be private, region-locked, or protected).",
            openInBrowserUrl = url
        )
    }

    private fun resolveInstagram(url: String, customReferer: String?): VideoResolutionResult {
        val cleanBase = url.substringBefore('?').trimEnd('/')
        val candidates = listOf(
            "$cleanBase/embed/captioned/",
            "$cleanBase/embed/",
            url
        ).distinct()

        for (candidate in candidates) {
            val html = fetchText(
                url = candidate,
                userAgent = MOBILE_USER_AGENT,
                extraHeaders = mapOf(
                    "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                    "Accept-Language" to "en-US,en;q=0.9"
                )
            ) ?: continue
            val ref = customReferer ?: "https://www.instagram.com/"
            val options = extractQualityOptionsFromHtml(html, VideoPlatform.INSTAGRAM, ref)
            if (options.isNotEmpty()) {
                val title = extractTitleFromHtml(html) ?: "Instagram Reel"
                return VideoResolutionResult.DirectMedia(
                    mediaUrl = options.first().mediaUrl,
                    title = title,
                    platform = VideoPlatform.INSTAGRAM,
                    referer = ref,
                    qualityOptions = options
                )
            }
        }

        return VideoResolutionResult.RestrictedOrUnsupported(
            platform = VideoPlatform.INSTAGRAM,
            reason = "Could not extract a direct video stream from this Instagram link. Public reels/posts work best; login-only posts cannot be downloaded.",
            openInBrowserUrl = url
        )
    }

    private fun resolveVimeo(url: String, customReferer: String?): VideoResolutionResult {
        val vimeoId = Regex("vimeo\\.com/(?:video/)?(\\d+)").find(url)?.groupValues?.getOrNull(1)
        if (!vimeoId.isNullOrBlank()) {
            val cfgJson = fetchText(
                url = "https://player.vimeo.com/video/$vimeoId/config",
                userAgent = DESKTOP_USER_AGENT,
                extraHeaders = mapOf("Referer" to "https://vimeo.com/")
            )
            if (!cfgJson.isNullOrBlank()) {
                val ref = customReferer ?: "https://vimeo.com/"
                val extracted = extractVimeoQualitiesFromConfigJson(cfgJson)
                if (extracted != null && extracted.first.isNotEmpty()) {
                    val options = extracted.first.map { it.copy(referer = ref) }
                    return VideoResolutionResult.DirectMedia(
                        mediaUrl = options.first().mediaUrl,
                        title = extracted.second ?: "Vimeo_$vimeoId",
                        platform = VideoPlatform.VIMEO,
                        referer = ref,
                        qualityOptions = options
                    )
                }
            }
        }
        return resolveGenericPublicPage(url, VideoPlatform.VIMEO, customReferer ?: "https://vimeo.com/")
    }

    private fun resolveGenericPublicPage(
        url: String,
        platform: VideoPlatform,
        customReferer: String?
    ): VideoResolutionResult {
        val html = fetchText(
            url = url,
            userAgent = MOBILE_USER_AGENT,
            extraHeaders = mapOf(
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
            )
        )
        if (!html.isNullOrBlank()) {
            val ref = customReferer ?: url
            val options = extractQualityOptionsFromHtml(html, platform, ref)
            if (options.isNotEmpty()) {
                val title = extractTitleFromHtml(html) ?: "${platform.displayName} Video"
                return VideoResolutionResult.DirectMedia(
                    mediaUrl = options.first().mediaUrl,
                    title = title,
                    platform = platform,
                    referer = ref,
                    qualityOptions = options
                )
            }
        }
        return VideoResolutionResult.RestrictedOrUnsupported(
            platform = platform,
            reason = "No direct public MP4/WebM video stream was found on this ${platform.displayName} page. Only public, non-DRM video links can be downloaded.",
            openInBrowserUrl = url
        )
    }

    // --- Pure, unit-testable HTML & JSON multi-quality extractors ---

    fun inferResolutionHeightFromUrl(url: String): Int {
        // Match explicit WxH like /1280x720/ or /720x1280/ (taking the shorter side for portrait/landscape resolution class)
        Regex("""(?:^|[/_\-.?=&])(\d{3,4})x(\d{3,4})(?:$|[/_\-.?&])""", RegexOption.IGNORE_CASE)
            .find(url)?.let { m ->
                val a = m.groupValues[1].toIntOrNull() ?: 0
                val b = m.groupValues[2].toIntOrNull() ?: 0
                val shortSide = minOf(a, b)
                if (shortSide in 144..2160) return normalizeStandardHeight(shortSide)
            }
        // Match explicit 2160p, 1440p, 1080p, 720p, 480p, 360p, 240p or DASH_720
        Regex("""(?:^|[/_\-.?=&])(?:dash_)?(2160|1440|1080|720|540|480|360|240)p?(?:$|[/_\-.?&])""", RegexOption.IGNORE_CASE)
            .find(url)?.let { m ->
                val h = m.groupValues[1].toIntOrNull() ?: 0
                if (h in 144..2160) return h
            }
        return 0
    }

    private fun normalizeStandardHeight(raw: Int): Int = when {
        raw >= 1900 -> 2160
        raw >= 1300 -> 1440
        raw >= 950 -> 1080
        raw >= 660 -> 720
        raw >= 500 -> 540
        raw >= 420 -> 480
        raw >= 300 -> 360
        raw >= 200 -> 240
        else -> raw
    }

    fun qualityLabelForHeight(height: Int): String = when {
        height >= 2160 -> "2160p 4K UHD"
        height >= 1440 -> "1440p 2K QHD"
        height >= 1080 -> "1080p Full HD"
        height >= 720 -> "720p HD"
        height >= 540 -> "540p High SD"
        height >= 480 -> "480p SD"
        height >= 360 -> "360p Standard"
        height >= 240 -> "240p Low Data"
        height > 0 -> "${height}p"
        else -> "Original Quality"
    }

    fun qualityBadgeForHeight(height: Int): String? = when {
        height >= 2160 -> "4K"
        height >= 1440 -> "2K"
        height >= 1080 -> "FHD"
        height >= 720 -> "HD"
        height >= 480 -> "SD"
        height in 1..479 -> "DATA SAVER"
        else -> null
    }

    /**
     * Extracts ALL distinct real video quality options present in an HTML page
     * (e.g., Facebook HD + SD, TikTok HD + Standard, multi-<source> HTML5 videos).
     */
    fun extractQualityOptionsFromHtml(
        html: String,
        platform: VideoPlatform,
        referer: String? = null
    ): List<DownloadQualityOption> {
        if (html.isBlank()) return emptyList()
        val seenUrls = LinkedHashSet<String>()
        val results = mutableListOf<DownloadQualityOption>()

        fun addCandidate(rawUrl: String, label: String, height: Int, badge: String?) {
            val cleaned = decodeExtractedUrl(rawUrl)
            if (!isValidResolvedMediaCandidate(cleaned)) return
            if (!seenUrls.add(cleaned)) return
            val inferred = if (height > 0) height else inferResolutionHeightFromUrl(cleaned)
            val finalLabel = if (label.isNotBlank()) label else qualityLabelForHeight(inferred)
            val finalBadge = badge ?: qualityBadgeForHeight(inferred) ?: "DIRECT"
            results.add(
                DownloadQualityOption(
                    id = "srv_${results.size}_${inferred}",
                    label = finalLabel,
                    resolutionHeight = inferred,
                    mediaUrl = cleaned,
                    referer = referer,
                    badge = finalBadge,
                    isDirectServerVariant = true
                )
            )
        }

        if (platform == VideoPlatform.FACEBOOK) {
            val hdPatterns = listOf(
                Regex(""""browser_native_hd_url"\s*:\s*"(https?:[^"]+)""""),
                Regex(""""playable_url_quality_hd"\s*:\s*"(https?:[^"]+)""""),
                Regex(""""hd_src_no_ratelimit"\s*:\s*"(https?:[^"]+)""""),
                Regex(""""hd_src"\s*:\s*"(https?:[^"]+)"""")
            )
            for (rx in hdPatterns) {
                val m = rx.find(html)?.groupValues?.getOrNull(1) ?: continue
                addCandidate(m, "HD Quality (720p/1080p)", 720, "HD")
                break
            }
            val sdPatterns = listOf(
                Regex(""""browser_native_sd_url"\s*:\s*"(https?:[^"]+)""""),
                Regex(""""playable_url"\s*:\s*"(https?:[^"]+)""""),
                Regex(""""sd_src_no_ratelimit"\s*:\s*"(https?:[^"]+)""""),
                Regex(""""sd_src"\s*:\s*"(https?:[^"]+)"""")
            )
            for (rx in sdPatterns) {
                val m = rx.find(html)?.groupValues?.getOrNull(1) ?: continue
                addCandidate(m, "SD Quality (360p/480p)", 480, "SD")
                break
            }
        }

        if (platform == VideoPlatform.TIKTOK) {
            Regex(""""downloadAddr"\s*:\s*"(https?:[^"]+)"""").find(html)?.groupValues?.getOrNull(1)?.let {
                addCandidate(it, "HD Quality (Original)", 1080, "HD")
            }
            Regex(""""playAddr"\s*:\s*"(https?:[^"]+)"""").find(html)?.groupValues?.getOrNull(1)?.let {
                val label = if (results.isEmpty()) "HD Quality" else "Standard Quality (Smaller)"
                val h = if (results.isEmpty()) 720 else 480
                addCandidate(it, label, h, if (results.isEmpty()) "HD" else "SD")
            }
        }

        if (platform == VideoPlatform.INSTAGRAM) {
            Regex(""""video_url"\s*:\s*"(https?:[^"]+)"""").findAll(html).take(3).forEachIndexed { idx, match ->
                val u = match.groupValues[1]
                val h = inferResolutionHeightFromUrl(u).takeIf { it > 0 } ?: if (idx == 0) 720 else 480
                addCandidate(u, if (idx == 0) "HD Quality" else qualityLabelForHeight(h), h, qualityBadgeForHeight(h))
            }
        }

        // Parse multi-<source> HTML5 tags with optional label/res/size attributes (e.g., <source src="..." size="720">)
        val sourceTagRx = Regex("""<source\b([^>]+)>""", RegexOption.IGNORE_CASE)
        val srcAttrRx = Regex("""src=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
        val sizeAttrRx = Regex("""(?:size|res|data-res|label)=["']?(\d{3,4})p?["']?""", RegexOption.IGNORE_CASE)
        for (tag in sourceTagRx.findAll(html).take(8)) {
            val attrs = tag.groupValues[1]
            val src = srcAttrRx.find(attrs)?.groupValues?.getOrNull(1) ?: continue
            val h = sizeAttrRx.find(attrs)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: inferResolutionHeightFromUrl(src)
            addCandidate(src, if (h > 0) qualityLabelForHeight(h) else "Direct Stream", h, qualityBadgeForHeight(h))
        }

        if (results.isEmpty()) {
            val fallbackPatterns = listOf(
                Regex("""<meta[^>]+property=["']og:video:secure_url["'][^>]+content=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""<meta[^>]+content=["'](https?://[^"']+)["'][^>]+property=["']og:video:secure_url["']""", RegexOption.IGNORE_CASE),
                Regex("""<meta[^>]+property=["']og:video(?::url)?["'][^>]+content=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex("""<meta[^>]+content=["'](https?://[^"']+)["'][^>]+property=["']og:video(?::url)?["']""", RegexOption.IGNORE_CASE),
                Regex("""<meta[^>]+name=["']twitter:player:stream["'][^>]+content=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE),
                Regex(""""contentUrl"\s*:\s*"(https?:[^"]+\.(?:mp4|webm|mov|mkv)[^"]*)"""", RegexOption.IGNORE_CASE),
                Regex("""<video[^>]+src=["'](https?://[^"']+\.(?:mp4|webm|mov|m4v)[^"']*)["']""", RegexOption.IGNORE_CASE),
                Regex("""<video[^>]+src=["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
            )
            for (rx in fallbackPatterns) {
                val match = rx.find(html)?.groupValues?.getOrNull(1) ?: continue
                val h = inferResolutionHeightFromUrl(match)
                addCandidate(match, if (h > 0) qualityLabelForHeight(h) else "Original Quality", h, qualityBadgeForHeight(h) ?: "ORIGINAL")
                if (results.isNotEmpty()) break
            }
        }

        return results.sortedByDescending { it.resolutionHeight }
    }

    fun extractMediaUrlFromHtml(html: String, platform: VideoPlatform): String? {
        return extractQualityOptionsFromHtml(html, platform).firstOrNull()?.mediaUrl
    }

    fun extractTitleFromHtml(html: String): String? {
        val regexes = listOf(
            Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+property=["']og:title["']""", RegexOption.IGNORE_CASE),
            Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
        )
        for (rx in regexes) {
            val raw = rx.find(html)?.groupValues?.getOrNull(1)?.trim()
            if (!raw.isNullOrBlank()) {
                val decoded = unescapeHtmlEntities(raw)
                    .replace(Regex("\\s+"), " ")
                    .trim()
                if (decoded.length >= 2 && !decoded.equals("Log in or sign up to view", ignoreCase = true)) {
                    return decoded.take(80)
                }
            }
        }
        return null
    }

    fun extractRedditQualitiesFromJson(jsonText: String): Pair<List<DownloadQualityOption>, String?>? {
        return runCatching {
            val trimmed = jsonText.trim()
            val rootObj = if (trimmed.startsWith("[")) {
                org.json.JSONArray(trimmed).optJSONObject(0)
            } else {
                JSONObject(trimmed)
            } ?: return null
            val postData = rootObj
                .optJSONObject("data")
                ?.optJSONArray("children")
                ?.optJSONObject(0)
                ?.optJSONObject("data")
                ?: return null
            val title = postData.optString("title").takeIf { it.isNotBlank() }
            val videoObj = postData.optJSONObject("secure_media")?.optJSONObject("reddit_video")
                ?: postData.optJSONObject("media")?.optJSONObject("reddit_video")
                ?: postData.optJSONArray("crosspost_parent_list")
                    ?.optJSONObject(0)
                    ?.optJSONObject("secure_media")
                    ?.optJSONObject("reddit_video")
                ?: return null
            val rawUrl = videoObj.optString("fallback_url").takeIf { it.isNotBlank() } ?: return null
            val cleanUrl = unescapeHtmlEntities(rawUrl)
            val height = videoObj.optInt("height", 0).takeIf { it > 0 } ?: inferResolutionHeightFromUrl(cleanUrl)
            val bitrate = videoObj.optInt("bitrate_kbps", 0)
            val option = DownloadQualityOption(
                id = "reddit_${height}",
                label = qualityLabelForHeight(height),
                resolutionHeight = height,
                mediaUrl = cleanUrl,
                bitrateKbps = bitrate,
                badge = qualityBadgeForHeight(height) ?: "ORIGINAL",
                isDirectServerVariant = true
            )
            listOf(option) to title
        }.getOrNull()
    }

    fun extractRedditMp4FromJson(jsonText: String): Pair<String, String?>? {
        val q = extractRedditQualitiesFromJson(jsonText) ?: return null
        val first = q.first.firstOrNull() ?: return null
        return first.mediaUrl to q.second
    }

    fun extractTwitterQualitiesFromJson(jsonText: String): Pair<List<DownloadQualityOption>, String?>? {
        return runCatching {
            val root = JSONObject(jsonText)
            val title = root.optString("text")
                .replace(Regex("https?://\\S+"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(70)
                .takeIf { it.isNotBlank() }

            val mediaDetails = root.optJSONArray("mediaDetails") ?: return null
            val options = mutableListOf<DownloadQualityOption>()
            val seenUrls = LinkedHashSet<String>()
            for (i in 0 until mediaDetails.length()) {
                val media = mediaDetails.optJSONObject(i) ?: continue
                val variants = media.optJSONObject("video_info")?.optJSONArray("variants") ?: continue
                for (j in 0 until variants.length()) {
                    val v = variants.optJSONObject(j) ?: continue
                    val contentType = v.optString("content_type")
                    val url = v.optString("url")
                    if (contentType.equals("video/mp4", ignoreCase = true) && url.startsWith("http") && seenUrls.add(url)) {
                        val bitrateBps = v.optLong("bitrate", 0L)
                        val bitrateKbps = (bitrateBps / 1000L).toInt()
                        val height = inferResolutionHeightFromUrl(url).takeIf { it > 0 } ?: when {
                            bitrateKbps >= 1800 -> 1080
                            bitrateKbps >= 750 -> 720
                            bitrateKbps >= 400 -> 480
                            bitrateKbps > 0 -> 360
                            else -> 0
                        }
                        options.add(
                            DownloadQualityOption(
                                id = "x_${height}_${bitrateKbps}_${options.size}",
                                label = qualityLabelForHeight(height),
                                resolutionHeight = height,
                                mediaUrl = url,
                                bitrateKbps = bitrateKbps,
                                badge = qualityBadgeForHeight(height) ?: "MP4",
                                isDirectServerVariant = true
                            )
                        )
                    }
                }
            }
            if (options.isEmpty()) return null
            val sorted = options.sortedWith(
                compareByDescending<DownloadQualityOption> { it.resolutionHeight }
                    .thenByDescending { it.bitrateKbps }
            )
            sorted to title
        }.getOrNull()
    }

    fun extractTwitterMp4FromJson(jsonText: String): Pair<String, String?>? {
        val q = extractTwitterQualitiesFromJson(jsonText) ?: return null
        val first = q.first.firstOrNull() ?: return null
        return first.mediaUrl to q.second
    }

    fun extractVimeoQualitiesFromConfigJson(jsonText: String): Pair<List<DownloadQualityOption>, String?>? {
        return runCatching {
            val root = JSONObject(jsonText)
            val title = root.optJSONObject("video")?.optString("title")?.takeIf { it.isNotBlank() }
            val progressive = root.optJSONObject("request")
                ?.optJSONObject("files")
                ?.optJSONArray("progressive")
                ?: return null
            val options = mutableListOf<DownloadQualityOption>()
            val seenUrls = LinkedHashSet<String>()
            for (i in 0 until progressive.length()) {
                val entry = progressive.optJSONObject(i) ?: continue
                val url = entry.optString("url")
                val height = entry.optInt("height", 0)
                val qualityText = entry.optString("quality", "").trim()
                if (url.startsWith("http") && seenUrls.add(url)) {
                    val resolvedH = height.takeIf { it > 0 } ?: inferResolutionHeightFromUrl(qualityText)
                    options.add(
                        DownloadQualityOption(
                            id = "vimeo_${resolvedH}_${options.size}",
                            label = if (resolvedH > 0) qualityLabelForHeight(resolvedH) else qualityText.ifBlank { "MP4" },
                            resolutionHeight = resolvedH,
                            mediaUrl = url,
                            badge = qualityBadgeForHeight(resolvedH) ?: "MP4",
                            isDirectServerVariant = true
                        )
                    )
                }
            }
            if (options.isEmpty()) return null
            val sorted = options.sortedByDescending { it.resolutionHeight }
            sorted to title
        }.getOrNull()
    }

    fun extractVimeoMp4FromConfigJson(jsonText: String): Pair<String, String?>? {
        val q = extractVimeoQualitiesFromConfigJson(jsonText) ?: return null
        val first = q.first.firstOrNull() ?: return null
        return first.mediaUrl to q.second
    }

    fun decodeExtractedUrl(raw: String): String {
        var s = raw
            .replace("\\/", "/")
            .replace("\\u0026", "&")
            .replace("\\u0025", "%")
            .replace("\\u003d", "=")
            .replace("\\u003D", "=")
            .replace("\\u003f", "?")
            .replace("\\u003F", "?")
            .replace("\\u002f", "/")
            .replace("\\u002F", "/")
        s = unescapeHtmlEntities(s).trim()
        // Handle unicode \uXXXX escapes generically if any remain
        s = Regex("""\\u([0-9a-fA-F]{4})""").replace(s) { m ->
            val code = m.groupValues[1].toInt(16)
            code.toChar().toString()
        }
        return s
    }

    private fun unescapeHtmlEntities(input: String): String {
        return input
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&#x2F;", "/")
            .replace("&#x3D;", "=")
    }

    private fun isValidResolvedMediaCandidate(url: String): Boolean {
        val lower = url.lowercase(Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        if (lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith(".jpg") ||
            lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") ||
            lower.endsWith(".svg") || lower.endsWith(".css") || lower.endsWith(".js")
        ) {
            return false
        }
        if (lower.contains(".m3u8") || lower.contains(".mpd")) return false
        return true
    }

    private fun expandRedirectUrl(initialUrl: String): String? {
        var current = initialUrl
        var hops = 0
        while (hops < MAX_REDIRECTS) {
            var conn: HttpURLConnection? = null
            try {
                val parsed = URL(current)
                conn = (parsed.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", MOBILE_USER_AGENT)
                    setRequestProperty("Range", "bytes=0-0")
                }
                val code = conn.responseCode
                if (code in 301..308 && code != 304) {
                    val loc = conn.getHeaderField("Location") ?: break
                    current = URL(parsed, loc).toString()
                    hops++
                } else {
                    return current
                }
            } catch (_: Exception) {
                return current
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        return current
    }

    private fun fetchText(
        url: String,
        userAgent: String,
        extraHeaders: Map<String, String> = emptyMap()
    ): String? {
        var current = url
        var hops = 0
        while (hops <= MAX_REDIRECTS) {
            var conn: HttpURLConnection? = null
            try {
                val parsed = URL(current)
                conn = (parsed.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 12_000
                    readTimeout = 15_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", userAgent)
                    extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
                }
                val code = conn.responseCode
                if (code in 301..308 && code != 304) {
                    val loc = conn.getHeaderField("Location") ?: return null
                    current = URL(parsed, loc).toString()
                    hops++
                    continue
                }
                if (code !in 200..299) return null
                val sb = StringBuilder()
                BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                    val buf = CharArray(8192)
                    var total = 0
                    while (total < MAX_HTML_BYTES) {
                        val n = reader.read(buf)
                        if (n <= 0) break
                        sb.append(buf, 0, n)
                        total += n
                    }
                }
                return sb.toString()
            } catch (_: Exception) {
                return null
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        return null
    }
}
