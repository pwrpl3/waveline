package com.example.waveline.data

/**
 * Picks the app's main typeface from the files found in assets/fonts/.
 *
 * SF Pro Display Bold is preferred. It is Apple's font and is not shipped with Waveline: add your own
 * copy (see README). Inter Bold, an open-licence lookalike, is accepted as a stand-in.
 * Names are compared ignoring case, spaces, hyphens and underscores, so "SF-Pro-Display-Bold.otf",
 * "SF Pro Display Bold.otf" and "SFProDisplay-Bold.ttf" all match.
 */
object FontChoice {
    /** In order of preference, already normalised (see [normalise]). */
    private val PREFERENCE = listOf("sfprodisplaybold.otf", "sfprodisplaybold.ttf", "interbold.ttf", "interbold.otf")

    fun normalise(fileName: String): String = fileName.lowercase().filterNot { it == '-' || it == '_' || it == ' ' }

    /** The actual file name (as it appears in [available]) to load, or null when none of the supported fonts is there. */
    fun choose(available: Collection<String>): String? {
        val byNormalName = LinkedHashMap<String, String>()
        for (name in available.sorted()) byNormalName.putIfAbsent(normalise(name), name)
        for (wanted in PREFERENCE) byNormalName[wanted]?.let { return it }
        return null
    }
}
