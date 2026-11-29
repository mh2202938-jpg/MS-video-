package com.example.subtitle

enum class SubtitleFormat(val extension: String, val label: String) {
    SRT("srt", "SubRip (.srt)"),
    VTT("vtt", "WebVTT (.vtt)"),
    ASS("ass", "Advanced SubStation (.ass)"),
    SSA("ssa", "SubStation Alpha (.ssa)"),
    SBV("sbv", "YouTube SubViewer (.sbv)"),
    SUB("sub", "SubViewer / MicroDVD (.sub)"),
    TTML("ttml", "Timed Text XML (.ttml/.xml)"),
    EMBEDDED("emb", "Embedded")
}

data class SubtitleWord(
    val wordIndex: Int,
    val text: String,
    val estimatedTimeMs: Long
)

data class SubtitleCue(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val cleanText: String,
    val words: List<SubtitleWord>
) {
    fun shiftedStartMs(offsetMs: Long): Long = (startMs + offsetMs).coerceAtLeast(0L)
    fun shiftedEndMs(offsetMs: Long): Long = (endMs + offsetMs).coerceAtLeast(0L)
}

data class ParsedSubtitleTrack(
    val title: String,
    val sourceUri: String?,
    val format: SubtitleFormat,
    val cues: List<SubtitleCue>
)
