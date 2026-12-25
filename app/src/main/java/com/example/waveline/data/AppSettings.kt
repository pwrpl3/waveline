package com.example.waveline.data

/** App-wide font preference. SF Pro falls back to the system font when not bundled. */
enum class AppFont(val key: String, val label: String) {
    SF_PRO("sf_pro", "SF Pro Display Bold"),
    SYSTEM("system", "System default");

    companion object {
        fun fromKey(key: String?): AppFont = entries.firstOrNull { it.key == key } ?: SF_PRO
    }
}

/** Audio format / quality preset passed to yt-dlp for downloads and streaming. */
enum class AudioQuality(
    val key: String,
    val label: String,
    val subtitle: String,
    val ytdlpFormat: String,
) {
    M4A(
        key = "m4a",
        label = "Best M4A / AAC",
        subtitle = "Recommended — widest compatibility",
        ytdlpFormat = "bestaudio[ext=m4a]/bestaudio[acodec^=mp4a]/bestaudio/best",
    ),
    BEST(
        key = "best",
        label = "Best quality (any format)",
        subtitle = "Highest bitrate available (Opus / WebM / M4A)",
        ytdlpFormat = "bestaudio/best",
    ),
    DATA_SAVER(
        key = "data_saver",
        label = "Data saver (~128 kbps)",
        subtitle = "Smaller files and faster downloads",
        ytdlpFormat = "bestaudio[abr<=128][ext=m4a]/bestaudio[abr<=128]/bestaudio[ext=m4a]/bestaudio/best",
    );

    companion object {
        fun fromKey(key: String?): AudioQuality = entries.firstOrNull { it.key == key } ?: M4A
    }
}

/** User-configurable app preferences persisted in SharedPreferences. */
data class AppSettings(
    val font: AppFont = AppFont.SF_PRO,
    val audioQuality: AudioQuality = AudioQuality.M4A,
    val autoplaySimilar: Boolean = true,
)

/** Snapshot of cache and history usage shown in Settings -> Storage & Cache. */
data class StorageStats(
    val listenCacheBytes: Long = 0L,
    val lyricsCacheBytes: Long = 0L,
    val waveformCacheBytes: Long = 0L,
    val searchHistoryCount: Int = 0,
)
