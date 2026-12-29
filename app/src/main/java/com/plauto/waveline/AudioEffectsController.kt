package com.plauto.waveline

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.plauto.waveline.data.EqualizerSettings
import kotlin.math.roundToInt

/**
 * Owns the Android [Equalizer] and [BassBoost] audio effects bound to [ExoPlayer]'s audio session.
 * All audiofx calls are guarded with [runCatching] because some devices/emulators omit audiofx HALs.
 */
class AudioEffectsController {
    private var player: ExoPlayer? = null
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var sessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var settings: EqualizerSettings = EqualizerSettings()

    private val listener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            bindSession(audioSessionId)
        }
    }

    @Synchronized
    fun attach(exoPlayer: ExoPlayer) {
        detach()
        player = exoPlayer
        exoPlayer.addListener(listener)
        bindSession(exoPlayer.audioSessionId)
    }

    @Synchronized
    fun detach() {
        player?.removeListener(listener)
        player = null
        releaseEffects()
        sessionId = C.AUDIO_SESSION_ID_UNSET
    }

    @Synchronized
    fun update(newSettings: EqualizerSettings) {
        settings = newSettings
        if (sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId != 0) {
            if (equalizer == null && newSettings.enabled) {
                initEffects(sessionId)
            }
            applyCurrentSettings()
        }
    }

    private fun bindSession(newSessionId: Int) {
        if (newSessionId == C.AUDIO_SESSION_ID_UNSET || newSessionId == 0) return
        if (newSessionId == sessionId && equalizer != null) {
            applyCurrentSettings()
            return
        }
        releaseEffects()
        sessionId = newSessionId
        if (settings.enabled) {
            initEffects(newSessionId)
            applyCurrentSettings()
        }
    }

    private fun initEffects(audioSessionId: Int) {
        equalizer = runCatching { Equalizer(0, audioSessionId) }.getOrNull()
        bassBoost = runCatching { BassBoost(0, audioSessionId) }.getOrNull()
    }

    private fun applyCurrentSettings() {
        val eq = equalizer
        val bands = settings.normalizedBands()
        if (eq != null) {
            runCatching {
                eq.enabled = settings.enabled
                if (settings.enabled) {
                    val range = eq.bandLevelRange
                    val minMb = range[0].toInt()
                    val maxMb = range[1].toInt()
                    val deviceBands = eq.numberOfBands.toInt()
                    for (i in 0 until deviceBands) {
                        val mappedIdx = if (deviceBands <= 1) 0
                        else ((i.toFloat() / (deviceBands - 1)) * (bands.lastIndex)).roundToInt()
                            .coerceIn(0, bands.lastIndex)
                        val targetMb = (bands[mappedIdx] * 100).coerceIn(minMb, maxMb).toShort()
                        eq.setBandLevel(i.toShort(), targetMb)
                    }
                }
            }
        }
        val bass = bassBoost
        if (bass != null) {
            runCatching {
                val strength = settings.bassBoost.coerceIn(0, EqualizerSettings.MAX_BASS)
                val enableBass = settings.enabled && strength > 0
                bass.enabled = enableBass
                if (enableBass && bass.strengthSupported) {
                    bass.setStrength(strength.toShort())
                }
            }
        }
    }

    private fun releaseEffects() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        equalizer = null
        bassBoost = null
    }
}
