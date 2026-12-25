package com.example.waveline.data

import kotlin.math.abs
import kotlin.math.roundToInt

/** The user's lyrics timing offset. A positive value makes the lyrics appear later. */
object SyncDelay {
    const val STEP_MS = 25
    const val LIMIT_MS = 10_000

    fun clamp(ms: Int): Int = ms.coerceIn(-LIMIT_MS, LIMIT_MS)

    fun step(currentMs: Int, steps: Int): Int = clamp(currentMs + steps * STEP_MS)

    /** Whether [forLine] can line this up exactly, or has to stop at the limit. */
    fun reaches(positionMs: Long, lineTimeMs: Long): Boolean = abs(positionMs - lineTimeMs) <= LIMIT_MS

    /** The delay that makes the line stamped [lineTimeMs] the one being sung at [positionMs]. */
    fun forLine(positionMs: Long, lineTimeMs: Long): Int {
        val difference = (positionMs - lineTimeMs).coerceIn(-LIMIT_MS.toLong(), LIMIT_MS.toLong())
        return clamp((difference.toDouble() / STEP_MS).roundToInt() * STEP_MS)
    }

    fun label(ms: Int): String = if (ms > 0) "+$ms ms" else "$ms ms"

    /** The time the lyric timestamps are compared against. */
    fun lyricClock(positionMs: Long, delayMs: Int): Long = positionMs - delayMs

    /** Where to seek so that the line stamped [lineTimeMs] becomes the active one. */
    fun seekTarget(lineTimeMs: Long, delayMs: Int): Long = (lineTimeMs + delayMs).coerceAtLeast(0L)
}
