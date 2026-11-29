package com.example.data

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

data class NormalizedVideoUrl(
    val playableUrl: String,
    val suggestedTitle: String,
    val formatHint: String
)

/**
 * Normalizes copied video URLs from browsers, Telegram, WhatsApp, cloud storage, or streaming CDNs
 * so ExoPlayer can play them reliably without choking on extra whitespace, surrounding message text,
 * unencoded spaces, or cloud-drive share formats.
 */
object VideoUrlNormalizer {

    private val URL_EXTRACT_REGEX = Regex("(https?://[^\\s<>\"'\\]\\)]+)", RegexOption.IGNORE_CASE)
    private val BARE_DOMAIN_REGEX = Regex("^(?:www\\.)?[a-zA-Z0-9-]+\\.[a-zA-Z]{2,}(?:/[^\\s]*)?$")
    private val GDRIVE_FILE_REGEX = Regex(
        "https?://drive\\.google\\.com/file/d/([a-zA-Z0-9_-]+)",
        RegexOption.IGNORE_CASE
    )
    private val GDRIVE_OPEN_REGEX = Regex(
        "https?://drive\\.google\\.com/(?:open|uc)\\?.*\\bid=([a-zA-Z0-9_-]+)",
        RegexOption.IGNORE_CASE
    )

    fun extractAndNormalize(rawInput: String): NormalizedVideoUrl? {
        val cleanedInput = rawInput
            .replace("\u200B", "")
            .replace("\uFEFF", "")
            .replace("\u00A0", " ")
            .trim()
        if (cleanedInput.isEmpty()) return null

        // 1. Extract the first http/https URL if the user pasted surrounding text (e.g. from Telegram/WhatsApp)
        var candidate = URL_EXTRACT_REGEX.find(cleanedInput)?.groupValues?.getOrNull(1)
            ?: if (BARE_DOMAIN_REGEX.matches(cleanedInput)) {
                "https://$cleanedInput"
            } else if (cleanedInput.startsWith("http://", ignoreCase = true) ||
                cleanedInput.startsWith("https://", ignoreCase = true)
            ) {
                cleanedInput
            } else {
                return null
            }

        // Trim trailing punctuation commonly attached when copying from chat apps
        candidate = candidate.trimEnd('.', ',', ';', '!', '?', ')', ']', '>', '"', '\'')

        // Encode raw spaces inside path/query if user copied an unescaped URL
        if (candidate.contains(' ')) {
            candidate = candidate.replace(" ", "%20")
        }

        // 2. Normalize direct cloud storage share links (Google Drive & Dropbox)
        candidate = normalizeCloudDirectLinks(candidate)

        // Validate scheme and host cleanly via standard java.net.URI
        val parsed = runCatching { URI(candidate) }.getOrNull() ?: return null
        val scheme = parsed.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") return null
        val host = parsed.host?.takeIf { it.isNotBlank() } ?: return null

        return NormalizedVideoUrl(
            playableUrl = candidate,
            suggestedTitle = extractSuggestedTitle(parsed, host),
            formatHint = detectFormatHint(candidate)
        )
    }

    private fun normalizeCloudDirectLinks(url: String): String {
        GDRIVE_FILE_REGEX.find(url)?.groupValues?.getOrNull(1)?.let { fileId ->
            return "https://drive.google.com/uc?export=download&confirm=t&id=$fileId"
        }
        if (url.contains("drive.google.com", ignoreCase = true) && !url.contains("export=download", ignoreCase = true)) {
            GDRIVE_OPEN_REGEX.find(url)?.groupValues?.getOrNull(1)?.let { fileId ->
                return "https://drive.google.com/uc?export=download&confirm=t&id=$fileId"
            }
        }
        if (url.contains("dropbox.com", ignoreCase = true)) {
            return when {
                url.contains("dl=0", ignoreCase = true) -> url.replace("dl=0", "dl=1", ignoreCase = true)
                !url.contains("dl=1", ignoreCase = true) && !url.contains("raw=1", ignoreCase = true) -> {
                    val sep = if (url.contains("?")) "&" else "?"
                    "$url${sep}dl=1"
                }
                else -> url
            }
        }
        return url
    }

    fun detectFormatHint(url: String): String {
        val lower = url.lowercase(Locale.ROOT)
        val pathOnly = lower.substringBefore('?').substringBefore('#')
        return when {
            pathOnly.endsWith(".m3u8") || lower.contains(".m3u8") || lower.contains("format=m3u8") -> "HLS"
            pathOnly.endsWith(".mpd") || lower.contains(".mpd") || lower.contains("format=mpd") -> "DASH"
            pathOnly.endsWith(".mkv") || lower.contains(".mkv") -> "MKV"
            pathOnly.endsWith(".webm") -> "WEBM"
            pathOnly.endsWith(".avi") -> "AVI"
            pathOnly.endsWith(".mov") -> "MOV"
            pathOnly.endsWith(".ts") || pathOnly.endsWith(".m2ts") -> "TS"
            pathOnly.endsWith(".mp4") || pathOnly.endsWith(".m4v") || lower.contains(".mp4") -> "MP4"
            else -> "STREAM"
        }
    }

    private fun extractSuggestedTitle(uri: URI, host: String): String {
        val path = uri.rawPath.orEmpty().trimEnd('/')
        val rawSegment = path.substringAfterLast('/')
        val decoded = runCatching { URLDecoder.decode(rawSegment, "UTF-8") }.getOrDefault(rawSegment).trim()
        if (decoded.isNotBlank() && decoded.length > 2 && !decoded.equals("uc", true) && !decoded.equals("index.m3u8", true)) {
            return decoded
        }
        val cleanHost = host.removePrefix("www.")
        return "$cleanHost Video"
    }
}
