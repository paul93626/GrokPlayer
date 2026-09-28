package com.grokplayer.ui.components

private val EXTENSION = Regex("\\.[A-Za-z0-9]{2,5}$")
private val BREAK_AFTER = charArrayOf('_', '-', '.')
private const val ZERO_WIDTH_SPACE = '\u200B'

/** File name without a trailing media extension: "Trip_03.mp4" -> "Trip_03", "v1.2 final" stays. */
fun displayTitle(fileName: String): String {
    val stripped = fileName.replace(EXTENSION, "")
    return stripped.ifBlank { fileName }
}

/**
 * Adds a zero-width break opportunity after '_', '-' and '.' so long file names wrap
 * at word-like boundaries ("Weekend_Trip_4K_" / "Vlog_03") instead of mid-token.
 */
fun softBreaks(text: String): String {
    if (text.none { it in BREAK_AFTER }) return text
    val out = StringBuilder(text.length + 8)
    for (c in text) {
        out.append(c)
        if (c in BREAK_AFTER) out.append(ZERO_WIDTH_SPACE)
    }
    return out.toString()
}

/** Short resolution label from the frame size ("4K", "1080p"), or null when unknown. */
fun resolutionLabel(width: Int, height: Int): String? {
    if (width <= 0 || height <= 0) return null
    val short = minOf(width, height)
    return when {
        short >= 2160 -> "4K"
        short >= 1440 -> "1440p"
        short >= 1080 -> "1080p"
        short >= 720 -> "720p"
        short >= 480 -> "480p"
        else -> "${short}p"
    }
}
