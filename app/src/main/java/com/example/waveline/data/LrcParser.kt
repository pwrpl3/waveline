package com.example.waveline.data

/**
 * Parser for the LRC format returned by LRCLIB.
 *
 * Handles: several timestamps per line ("[00:10.00][01:20.50]text"), 1-3 digit fractions,
 * the "[offset:+/-ms]" header, enhanced word tags ("<00:10.50>"), BOMs, and metadata
 * tags such as "[ar:...]" which are ignored.
 */
object LrcParser {
    private val LEADING_TAGS = Regex("""^(?:\s*\[\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?\])+""")
    private val SINGLE_TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\]""")
    private val OFFSET_TAG = Regex("""^\[offset:\s*([+-]?\d+)\s*\]""", RegexOption.IGNORE_CASE)
    private val WORD_TAG = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")

    fun parse(raw: String): List<LyricLine> {
        var offsetMs = 0L
        val out = ArrayList<LyricLine>()

        for (rawLine in raw.lineSequence()) {
            val line = rawLine.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) continue

            val offset = OFFSET_TAG.find(line)
            if (offset != null) {
                offsetMs = offset.groupValues[1].toLongOrNull() ?: 0L
                continue
            }

            val prefix = LEADING_TAGS.find(line) ?: continue
            val text = WORD_TAG.replace(line.substring(prefix.value.length), "").trim()

            for (m in SINGLE_TAG.findAll(prefix.value)) {
                val minutes = m.groupValues[1].toLong()
                val seconds = m.groupValues[2].toLong()
                val fraction = m.groupValues[3]
                val millis = if (fraction.isEmpty()) 0L else fraction.padEnd(3, '0').take(3).toLong()
                // Per the LRC spec a positive offset makes lyrics appear sooner.
                val time = ((minutes * 60 + seconds) * 1000 + millis - offsetMs).coerceAtLeast(0L)
                out.add(LyricLine(time, text))
            }
        }

        out.sortBy { it.timeMs } // stable sort keeps the file order for equal timestamps
        return collapseBlankRuns(out)
    }

    /** Keeps at most one blank (instrumental-break) line in a row and drops trailing blanks. */
    private fun collapseBlankRuns(lines: List<LyricLine>): List<LyricLine> {
        val result = ArrayList<LyricLine>(lines.size)
        for (l in lines) {
            if (l.text.isEmpty() && result.lastOrNull()?.text?.isEmpty() == true) continue
            result.add(l)
        }
        while (result.isNotEmpty() && result.last().text.isEmpty()) result.removeAt(result.size - 1)
        return result
    }

    /** Index of the line that should be highlighted at [positionMs], or -1 before the first line. */
    fun activeIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty() || positionMs < lines[0].timeMs) return -1
        var lo = 0
        var hi = lines.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (lines[mid].timeMs <= positionMs) lo = mid else hi = mid - 1
        }
        return lo
    }
}
