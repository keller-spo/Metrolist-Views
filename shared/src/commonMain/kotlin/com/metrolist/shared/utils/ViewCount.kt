package com.metrolist.shared.utils

import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem

const val POPULAR_VIEW_COUNT = 100_000_000L

private const val THOUSAND = 1_000L
private const val MILLION = 1_000_000L
private const val BILLION = 1_000_000_000L

private val VIEW_COUNT_REGEX = Regex("([0-9]+(?:[.,'’\\s\u00a0\u202f][0-9]+)*)(.*)")
private val WHITESPACE_REGEX = Regex("[\\s\u00a0\u202f]+")

private val RELEASE_YEAR_REGEX = Regex("[0-9]{4}")

private val VIEW_COUNT_UNITS =
    buildMap {
        listOf("k", "mil", "rb", "tys", "тыс").forEach { put(it, THOUSAND) }
        listOf("m", "mi", "mln", "mio", "mn", "milj", "jt", "млн").forEach { put(it, MILLION) }
        listOf("b", "bi", "bn", "md", "mrd", "mld", "млрд").forEach { put(it, BILLION) }
    }

private val VIEW_COUNT_CJK_UNITS =
    mapOf(
        '万' to 10_000L,
        '萬' to 10_000L,
        '만' to 10_000L,
        '亿' to 100_000_000L,
        '億' to 100_000_000L,
        '억' to 100_000_000L,
    )

/** Approximate number behind a label such as "1.2B plays" or "85 M de reproducciones", or null when it has no number. */
fun parseViewCount(raw: String?): Long? {
    val match = VIEW_COUNT_REGEX.find(raw.orEmpty()) ?: return null
    val (number, trailing) = match.destructured
    val label = trailing.trim()
    val cjkUnit = label.firstOrNull()?.let(VIEW_COUNT_CJK_UNITS::get)
    // Spanish writes billions as two units: "1,2 mil M".
    val units =
        cjkUnit?.let(::listOf)
            ?: label
                .split(WHITESPACE_REGEX)
                .map { VIEW_COUNT_UNITS[it.trimEnd('.').lowercase()] }
                .takeWhile { it != null }
                .filterNotNull()
    val multiplier = units.fold(1L) { total, unit -> total * unit }
    return (parseViewNumber(number, abbreviated = units.isNotEmpty()) * multiplier).toLong()
}

private fun parseViewNumber(
    number: String,
    abbreviated: Boolean,
): Double {
    val separator = number.indexOfLast { !it.isDigit() }
    val fraction = number.substring(separator + 1)
    // Three digits after a separator are a thousands group, and exact counts have no fraction.
    if (separator < 0 || !abbreviated || fraction.length == 3) return number.filter(Char::isDigit).toDouble()
    return "${number.take(separator).filter(Char::isDigit)}.$fraction".toDouble()
}

/** The count YouTube sent with this song. The same field can hold a bare release year, which is not one. */
val SongItem.knownViewCount: Long?
    get() = playCountText?.takeUnless { it.matches(RELEASE_YEAR_REGEX) }?.let(::parseViewCount)

/** Whether this song is a YouTube video whose views can be looked up. */
val SongItem.hasViews: Boolean
    get() = !isLocal && !isUploaded && !isUnavailable

/** Compact count such as "1.3B" or "124M", rounded down like YouTube so 99.9M never reads as 100M. */
fun formatViewCount(count: Long): String {
    val (unit, suffix) =
        when {
            count >= BILLION -> BILLION to "B"
            count >= MILLION -> MILLION to "M"
            count >= THOUSAND -> THOUSAND to "K"
            else -> return count.toString()
        }
    val whole = count / unit
    val tenth = count % unit * 10 / unit
    return if (whole >= 10 || tenth == 0L) "$whole$suffix" else "$whole${localeDecimalSeparator()}$tenth$suffix"
}

/** Sorts or narrows search results by their view count. Results without a count sort last and are never popular. */
fun List<YTItem>.presentByViews(
    sortByViews: Boolean,
    popularOnly: Boolean,
): List<YTItem> {
    if (!sortByViews && !popularOnly) return this
    val counted = distinctBy(YTItem::id).map { it to (it as? SongItem)?.knownViewCount }
    val kept = if (popularOnly) counted.filter { (_, views) -> views != null && views >= POPULAR_VIEW_COUNT } else counted
    val ordered = if (sortByViews) kept.sortedByDescending { (_, views) -> views ?: -1L } else kept
    return ordered.map { (item, _) -> item }
}
