package com.osudroid.editor

import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.DocumentSection
import kotlin.math.abs
import kotlin.math.round

// Reads the bookmarks of the file, in order.
internal fun BeatmapDocument.readBookmarks(): List<Double> =
    this[DocumentSection.EDITOR, BOOKMARKS].orEmpty().split(',').mapNotNull { it.trim().toDoubleOrNull() }.distinct().sorted()

/**
 * This beatmap with its bookmarks at [times].
 */
fun BeatmapDocument.withBookmarks(times: Collection<Double>): BeatmapDocument =
    with(DocumentSection.EDITOR, BOOKMARKS, times.map { round(it).toLong() }.distinct().sorted().joinToString(","))

/**
 * The bookmark at [time], `null` if there's none.
 */
fun BeatmapDocument.bookmarkAt(time: Double): Double? = bookmarks.firstOrNull { abs(it - time) <= TOLERANCE }

/**
 * This beatmap with a bookmark at [time], or without the one it has there.
 */
fun BeatmapDocument.toggleBookmark(time: Double): BeatmapDocument =
    withBookmarks(bookmarkAt(time)?.let { bookmarks - it } ?: (bookmarks + time))

/**
 * The bookmark closest to [time] after it, or before it, `null` if there are no more.
 */
fun BeatmapDocument.nextBookmark(time: Double, forward: Boolean): Double? =
    if (forward) bookmarks.firstOrNull { it > time + TOLERANCE } else bookmarks.lastOrNull { it < time - TOLERANCE }

private const val BOOKMARKS = "Bookmarks"

// Bookmarks are whole milliseconds, which beats aren't.
private const val TOLERANCE = 2.0
