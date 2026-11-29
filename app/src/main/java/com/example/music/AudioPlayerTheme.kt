package com.example.music

/**
 * User-selectable Now Playing visual themes for MS Player's Audio Player.
 */
enum class AudioPlayerTheme(val code: String, val label: String) {
    SPINNING_VINYL("spinning_vinyl", "Spinning Disc"),
    SPINNING_ARTWORK("spinning_artwork", "Spinning Art"),
    NEON_WAVE("neon_wave", "Neon Pulse"),
    GALAXY_ORBIT("galaxy_orbit", "Galaxy Orbit"),
    CLASSIC_COVER("classic_cover", "Classic");

    companion object {
        fun fromCode(code: String?): AudioPlayerTheme =
            entries.firstOrNull { it.code == code } ?: SPINNING_VINYL
    }
}

/**
 * Persisted Video Library display styles for MS Player's Videos screen.
 */
enum class VideoDisplayMode(val code: String, val label: String) {
    LIST("list", "List"),
    GRID("grid", "Grid"),
    FOLDERS("folders", "Folders");

    fun next(): VideoDisplayMode = when (this) {
        LIST -> GRID
        GRID -> FOLDERS
        FOLDERS -> LIST
    }

    companion object {
        fun fromCode(code: String?): VideoDisplayMode =
            entries.firstOrNull { it.code == code } ?: LIST
    }
}
