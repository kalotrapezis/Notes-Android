package dev.local.notes.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * Just enough Markdown for the read view: the same subset the format toolbar
 * writes. A parser, not a renderer — no HTML, no tables, no links-as-links.
 *
 * ponytail: a hand-rolled scanner rather than a Markdown dependency. If nested
 * or reference-style syntax ever matters, swap in a real parser then.
 */
fun renderMarkdown(source: String, bodySize: TextUnit = 16.sp): AnnotatedString = buildAnnotatedString {
    val lines = source.lines()
    var fenced = false

    lines.forEachIndexed { index, raw ->
        if (index > 0) append('\n')

        if (raw.trimStart().startsWith("```")) {
            fenced = !fenced
            return@forEachIndexed  // the fence itself is syntax; drop it
        }
        if (fenced) {
            withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = bodySize * 0.9f)) { append(raw) }
            return@forEachIndexed
        }

        val heading = Regex("^(#{1,6})\\s+(.*)").find(raw)
        if (heading != null) {
            val level = heading.groupValues[1].length
            val scale = when (level) {
                1 -> 1.7f
                2 -> 1.4f
                3 -> 1.2f
                else -> 1.05f
            }
            withStyle(SpanStyle(fontSize = bodySize * scale, fontWeight = FontWeight.Bold)) {
                appendInline(heading.groupValues[2], bodySize)
            }
            return@forEachIndexed
        }

        val quote = Regex("^\\s*>\\s?(.*)").find(raw)
        if (quote != null) {
            withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                append("│ ")
                appendInline(quote.groupValues[1], bodySize)
            }
            return@forEachIndexed
        }

        // Task boxes before plain bullets — "- [ ] x" is also a bullet.
        val task = Regex("^(\\s*)[-*]\\s+\\[([ xX])]\\s+(.*)").find(raw)
        if (task != null) {
            append(task.groupValues[1])
            append(if (task.groupValues[2].isBlank()) "☐ " else "☑ ")
            appendInline(task.groupValues[3], bodySize)
            return@forEachIndexed
        }

        val bullet = Regex("^(\\s*)[-*+]\\s+(.*)").find(raw)
        if (bullet != null) {
            append(bullet.groupValues[1])
            append("• ")
            appendInline(bullet.groupValues[2], bodySize)
            return@forEachIndexed
        }

        val numbered = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)").find(raw)
        if (numbered != null) {
            append("${numbered.groupValues[1]}${numbered.groupValues[2]}. ")
            appendInline(numbered.groupValues[3], bodySize)
            return@forEachIndexed
        }

        appendInline(raw, bodySize)
    }
}

/** Inline spans: `**bold**`, `*italic*`, `~~strike~~`, `` `code` ``. */
private fun AnnotatedString.Builder.appendInline(text: String, bodySize: TextUnit) {
    // Longest markers first, so ** is never mistaken for two *.
    val markers = listOf(
        "**" to SpanStyle(fontWeight = FontWeight.Bold),
        "__" to SpanStyle(fontWeight = FontWeight.Bold),
        "~~" to SpanStyle(textDecoration = TextDecoration.LineThrough),
        "*" to SpanStyle(fontStyle = FontStyle.Italic),
        "_" to SpanStyle(fontStyle = FontStyle.Italic),
        "`" to SpanStyle(fontFamily = FontFamily.Monospace, fontSize = bodySize * 0.9f),
    )

    var i = 0
    while (i < text.length) {
        val hit = markers.firstNotNullOfOrNull { (marker, style) ->
            if (!text.startsWith(marker, i)) return@firstNotNullOfOrNull null
            val close = text.indexOf(marker, i + marker.length)
            // An unclosed marker is literal text, not the start of a span.
            if (close < 0 || close == i + marker.length) null
            else Triple(style, i + marker.length, close)
        }
        if (hit == null) {
            append(text[i])
            i++
        } else {
            val (style, from, to) = hit
            withStyle(style) { append(text.substring(from, to)) }
            i = to + markers.first { text.startsWith(it.first, from - it.first.length) }.first.length
        }
    }
}
