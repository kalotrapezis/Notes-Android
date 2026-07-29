package dev.dettmer.simplenotes.ui.main.components

import java.util.Locale

/**
 * Fork addition: the glyph shown for a folder or tag on the collapsed sidebar rail.
 *
 * Folders and tags carry their emoji *in the name* ("📚 Study"), on the desktop
 * app too — there is no separate icon field in the sync format and we are not
 * adding one. So the rail derives its glyph from the name:
 *
 *  - leading emoji if there is one, kept whole (skin tones, ZWJ families, VS16),
 *  - otherwise the first letter, uppercased locale-independently so Greek and
 *    Cyrillic names keep their own alphabet,
 *  - "•" for a name that is empty or all whitespace.
 */
fun glyphFor(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return BULLET
    val cluster = firstCluster(trimmed)
    return if (isPictographic(cluster.codePointAt(0))) {
        cluster
    } else {
        cluster.uppercase(Locale.ROOT)
    }
}

private const val BULLET = "•"
private const val ZWJ = 0x200D

/**
 * First extended-grapheme-ish cluster of [text].
 *
 * Hand-rolled rather than [java.text.BreakIterator]: the JDK and Android ship
 * different segmentation rules, and a ZWJ family emoji splitting into a lone
 * 👨 on one of them is exactly the bug this function exists to prevent. We only
 * need emoji-shaped clusters and single letters, so the rules below cover it.
 */
private fun firstCluster(text: String): String {
    var i = Character.charCount(text.codePointAt(0))
    while (i < text.length) {
        val cp = text.codePointAt(i)
        val width = Character.charCount(cp)
        val joins = when {
            cp == ZWJ -> true
            isCombining(cp) -> true
            // Variation selectors and the regional-indicator pair of a flag.
            cp in 0xFE00..0xFE0F -> true
            cp in 0x1F3FB..0x1F3FF -> true // skin-tone modifiers
            cp in 0x1F1E6..0x1F1FF -> true // regional indicators
            // A ZWJ is only meaningful with what follows it, so pull that in too.
            i >= width && text.codePointBefore(i) == ZWJ -> true
            else -> false
        }
        if (!joins) break
        i += width
    }
    return text.substring(0, i)
}

private fun isCombining(cp: Int): Boolean = when (Character.getType(cp).toByte()) {
    Character.NON_SPACING_MARK,
    Character.COMBINING_SPACING_MARK,
    Character.ENCLOSING_MARK,
    -> true
    else -> false
}

private fun isPictographic(cp: Int): Boolean =
    Character.getType(cp).toByte() == Character.OTHER_SYMBOL ||
        cp in 0x1F000..0x1FAFF ||
        cp in 0x2600..0x27BF
