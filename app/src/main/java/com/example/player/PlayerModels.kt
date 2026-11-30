package com.example.player

import androidx.media3.common.TrackGroup
import com.example.subtitle.ParsedSubtitleTrack
import com.example.subtitle.SubtitleCue

enum class AspectRatioMode(val label: String) {
    FIT("Fit"),
    FILL("Stretch"),
    ZOOM("Zoom"),
    RATIO_16_9("16:9"),
    RATIO_4_3("4:3")
}

enum class VideoDecoderMode(val badge: String, val label: String) {
    HW("HW", "Hardware Decoder"),
    HW_PLUS("HW+", "Hardware+ 4K/10-bit Compat"),
    SW("SW", "SW (FFmpeg/VLC Engine)")
}

enum class StreamingQualityCap(
    val maxHeight: Int,
    val maxWidth: Int,
    val shortLabel: String,
    val subtitle: String
) {
    AUTO(0, 0, "Auto (4K)", "Full original quality up to 4K UHD"),
    P1080(1080, 1920, "1080p", "Full HD crisp streaming"),
    P720(720, 1280, "720p", "HD balanced quality"),
    P480(480, 854, "480p", "SD data saver"),
    P360(360, 640, "360p", "Low data mode (~50% less MB)"),
    P240(240, 426, "240p", "Ultra data saver"),
    P144(144, 256, "144p", "Minimum data usage");

    companion object {
        fun fromName(name: String?): StreamingQualityCap =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: AUTO
    }
}

data class MediaTrackOption(
    val id: String,
    val label: String,
    val language: String?,
    val groupIndex: Int,
    val trackIndex: Int,
    val isSelected: Boolean,
    val trackGroup: TrackGroup? = null,
    val vlcTrackId: Int? = null,
    val resolutionHeight: Int = 0,
    val bitrateKbps: Int = 0
)

data class PlaybackState(
    val currentUri: String? = null,
    val title: String = "",
    val folderName: String = "",
    val sizeBytes: Long = 0L,
    val mimeType: String = "video/mp4",
    val isOnline: Boolean = false,
    val isVaultVideo: Boolean = false,
    val customReferer: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val aspectRatioMode: AspectRatioMode = AspectRatioMode.FIT,
    val errorMessage: String? = null,
    val audioTracks: List<MediaTrackOption> = emptyList(),
    val videoQualityTracks: List<MediaTrackOption> = emptyList(),
    val isAutoVideoQuality: Boolean = true,
    val streamingQualityCap: StreamingQualityCap = StreamingQualityCap.AUTO,
    val embeddedSubtitleTracks: List<MediaTrackOption> = emptyList(),
    val subtitlesEnabled: Boolean = true,
    val useExternalSubtitle: Boolean = false,
    val externalSubtitleTrack: ParsedSubtitleTrack? = null,
    val extractedEmbeddedTracks: List<com.example.subtitle.ExtractedEmbeddedTrack> = emptyList(),
    val extractedEmbeddedSubtitleTrack: ParsedSubtitleTrack? = null,
    val liveEmbeddedCues: List<SubtitleCue> = emptyList(),
    val capturedEmbeddedCues: List<SubtitleCue> = emptyList(),
    val subtitleOffsetMs: Long = 0L,
    val canUndoSubtitleOffset: Boolean = false,
    val calibrationSampleCount: Int = 0,
    val lastSyncSummary: String? = null,
    val isAudioOnlyMode: Boolean = false,
    val hasNextInQueue: Boolean = false,
    val hasPreviousInQueue: Boolean = false,
    val queueIndex: Int = -1,
    val queueSize: Int = 0,
    val repeatMode: Int = 0, // 0 = Normal, 1 = Repeat One, 2 = Repeat All
    val shuffleEnabled: Boolean = false,
    val isSoftwareDecoderActive: Boolean = false,
    val decoderMode: VideoDecoderMode = VideoDecoderMode.HW,
    val useVlcSoftwareEngine: Boolean = false,
    val playerGeneration: Int = 0,
    val volumeBoostPercent: Int = 100,
    val isMuted: Boolean = false,
    val cinemaEqPreset: CinemaEqPreset = CinemaEqPreset.NORMAL
) {
    val activeSubtitleName: String?
        get() = when {
            !subtitlesEnabled -> null
            useExternalSubtitle && externalSubtitleTrack != null -> externalSubtitleTrack.title
            else -> embeddedSubtitleTracks.firstOrNull { it.isSelected }?.label
                ?: extractedEmbeddedSubtitleTrack?.title
        }

    val activeSubtitleKey: String
        get() = when {
            useExternalSubtitle && externalSubtitleTrack?.sourceUri != null ->
                "file:${externalSubtitleTrack.sourceUri}"
            useExternalSubtitle && externalSubtitleTrack != null ->
                "title:${externalSubtitleTrack.title}"
            else -> {
                val selectedEmb = embeddedSubtitleTracks.firstOrNull { it.isSelected }
                if (selectedEmb != null) "embedded:${selectedEmb.id}" else "embedded:default"
            }
        }

    /**
     * All subtitle cues available for the live Tap-to-Sync subtitle browser (from 00:00 to the very end!).
     * Supports external .srt/.ass/.ssa/.vtt files AND full extracted embedded MKV/MP4 subtitle tracks.
     */
    val syncableCues: List<SubtitleCue>
        get() = when {
            useExternalSubtitle && externalSubtitleTrack != null -> externalSubtitleTrack.cues
            extractedEmbeddedSubtitleTrack != null -> extractedEmbeddedSubtitleTrack.cues
            else -> capturedEmbeddedCues
        }
}
