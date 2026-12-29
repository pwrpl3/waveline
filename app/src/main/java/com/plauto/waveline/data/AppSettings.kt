package com.plauto.waveline.data

/** App-wide font preference. SF Pro falls back to the system font when not bundled. */
enum class AppFont(val key: String, val label: String) {
    SF_PRO("sf_pro", "SF Pro Display Bold"),
    SYSTEM("system", "System default");

    companion object {
        fun fromKey(key: String?): AppFont = entries.firstOrNull { it.key == key } ?: SF_PRO
    }
}

/** Accent color palette for buttons, active states, likes, and highlights. */
enum class AccentColor(val key: String, val label: String, val argb: Long, val darkOnAccent: Boolean = false) {
    ROSE("rose", "Rose", 0xFFFA586A),
    VIOLET("violet", "Violet", 0xFF9B6BFF),
    OCEAN("ocean", "Ocean", 0xFF3B9EFF),
    EMERALD("emerald", "Emerald", 0xFF2FD48F, darkOnAccent = true),
    AMBER("amber", "Amber", 0xFFF5A623, darkOnAccent = true),
    MONOCHROME("monochrome", "Mono", 0xFFFFFFFF, darkOnAccent = true);

    companion object {
        fun fromKey(key: String?): AccentColor = entries.firstOrNull { it.key == key } ?: ROSE
    }
}

/** Background darkness mode. */
enum class BackgroundTheme(val key: String, val label: String, val subtitle: String) {
    MATTE_DARK("matte", "Matte Dark", "Subtle charcoal gradient"),
    AMOLED("amoled", "Pure Black (AMOLED)", "True black background for OLED screens");

    companion object {
        fun fromKey(key: String?): BackgroundTheme = entries.firstOrNull { it.key == key } ?: MATTE_DARK
    }
}

/** Horizontal alignment of lyrics in the Now Playing screen. */
enum class LyricsAlign(val key: String, val label: String) {
    LEFT("left", "Left"),
    CENTER("center", "Centered");

    companion object {
        fun fromKey(key: String?): LyricsAlign = entries.firstOrNull { it.key == key } ?: LEFT
    }
}

/** Progress bar style in the Now Playing screen. */
enum class ProgressBarStyle(val key: String, val label: String) {
    WAVEFORM("waveform", "Waveform"),
    LINE("line", "Line");

    companion object {
        fun fromKey(key: String?): ProgressBarStyle = entries.firstOrNull { it.key == key } ?: WAVEFORM
    }
}

/** Audio format / quality preset passed to yt-dlp for downloads and streaming. */
enum class AudioQuality(
    val key: String,
    val label: String,
    val subtitle: String,
    val ytdlpFormat: String,
) {
    OPUS(
        key = "opus",
        label = "Best quality (Opus)",
        subtitle = "Recommended — highest quality (-f ba/b)",
        ytdlpFormat = "ba/b",
    ),
    M4A(
        key = "m4a",
        label = "M4A / AAC",
        subtitle = "Wide compatibility",
        ytdlpFormat = "bestaudio[ext=m4a]/bestaudio[acodec^=mp4a]/bestaudio/best",
    ),
    DATA_SAVER(
        key = "data_saver",
        label = "Data saver (~128 kbps)",
        subtitle = "Smaller files and faster downloads",
        ytdlpFormat = "bestaudio[abr<=128]/bestaudio/best",
    );

    companion object {
        fun fromKey(key: String?): AudioQuality = when (key) {
            "best", "opus" -> OPUS
            else -> entries.firstOrNull { it.key == key } ?: OPUS
        }
    }
}

/** App language override. SYSTEM follows the device's language (English fallback). */
enum class AppLanguage(val key: String, val tag: String?, val nativeLabel: String) {
    SYSTEM("system", null, "System default"),
    ENGLISH("en", "en", "English"),
    TURKISH("tr", "tr", "T\u00FCrk\u00E7e");

    companion object {
        fun fromKey(key: String?): AppLanguage = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

/** User-configurable app preferences persisted in SharedPreferences. */
data class AppSettings(
    val language: AppLanguage = AppLanguage.SYSTEM,
    val font: AppFont = AppFont.SF_PRO,
    val accent: AccentColor = AccentColor.ROSE,
    val theme: BackgroundTheme = BackgroundTheme.MATTE_DARK,
    val showLyrics: Boolean = true,
    val lyricsAlign: LyricsAlign = LyricsAlign.LEFT,
    val ambientPlayerBg: Boolean = false,
    val progressStyle: ProgressBarStyle = ProgressBarStyle.WAVEFORM,
    val waveformAnimation: Boolean = true,
    val audioQuality: AudioQuality = AudioQuality.OPUS,
    val autoplaySimilar: Boolean = true,
    val equalizer: EqualizerSettings = EqualizerSettings(),
)

/** Snapshot of cache and history usage shown in Settings -> Storage & Cache. */
data class StorageStats(
    val listenCacheBytes: Long = 0L,
    val lyricsCacheBytes: Long = 0L,
    val waveformCacheBytes: Long = 0L,
    val searchHistoryCount: Int = 0,
)
