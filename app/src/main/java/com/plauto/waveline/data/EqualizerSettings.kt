package com.plauto.waveline.data

/** Built-in 5-band equalizer presets (values in whole dB, -6..+6; bassBoost in 0..1000). */
enum class EqPreset(
    val key: String,
    val bandsDb: List<Int>,
    val bassBoost: Int,
) {
    FLAT("flat", listOf(0, 0, 0, 0, 0), 0),
    BASS_BOOST("bass_boost", listOf(5, 3, 0, 0, 1), 650),
    ROCK("rock", listOf(4, 2, -1, 2, 4), 300),
    POP("pop", listOf(-1, 2, 4, 2, -1), 150),
    VOCAL("vocal", listOf(-2, 0, 4, 3, 0), 0),
    CUSTOM("custom", listOf(0, 0, 0, 0, 0), 0);

    companion object {
        fun fromKey(key: String?): EqPreset = entries.firstOrNull { it.key == key } ?: FLAT
    }
}

/** Persisted 5-band equalizer + bass boost state. */
data class EqualizerSettings(
    val enabled: Boolean = false,
    val preset: EqPreset = EqPreset.FLAT,
    val bandsDb: List<Int> = EqPreset.FLAT.bandsDb,
    val bassBoost: Int = 0,
) {
    fun normalizedBands(): List<Int> = List(BAND_COUNT) { idx ->
        bandsDb.getOrElse(idx) { 0 }.coerceIn(MIN_DB, MAX_DB)
    }

    fun encodeBands(): String = normalizedBands().joinToString(",")

    companion object {
        const val BAND_COUNT = 5
        const val MIN_DB = -6
        const val MAX_DB = 6
        const val MAX_BASS = 1000
        val BAND_LABELS = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")

        fun decodeBands(raw: String?): List<Int> {
            if (raw.isNullOrBlank()) return EqPreset.FLAT.bandsDb
            val parsed = raw.split(",").mapNotNull { it.trim().toIntOrNull() }
            return List(BAND_COUNT) { idx -> parsed.getOrElse(idx) { 0 }.coerceIn(MIN_DB, MAX_DB) }
        }
    }
}
