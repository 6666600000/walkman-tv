package com.walkman.tv.source.catalog


/** Format a play count like lx-music: 亿 / 万 / plain. */
fun formatPlayCount(n: Long): String = when {
    n > 100_000_000 -> String.format("%.1f亿", n / 100_000_000.0)
    n > 10_000 -> String.format("%.1f万", n / 10_000.0)
    else -> n.toString()
}

private val namedEntities = mapOf(
    "&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&apos;" to "'",
    "&nbsp;" to " ", "&middot;" to "·", "&ndash;" to "–", "&mdash;" to "—", "&hellip;" to "…",
)
private val numDecRegex = Regex("&#(\\d+);")
private val numHexRegex = Regex("&#[xX]([0-9A-Fa-f]+);")

/** Decode HTML entities in platform-supplied titles (iOS `decodingHTMLEntities`). */
fun String.decodeHtmlEntities(): String {
    if (!contains("&")) return this
    var s = this
    namedEntities.forEach { (k, v) -> s = s.replace(k, v) }
    s = numDecRegex.replace(s) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value }
    s = numHexRegex.replace(s) { m -> m.groupValues[1].toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value }
    return s
}

