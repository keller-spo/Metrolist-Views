package com.metrolist.shared.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.view_count_label
import com.metrolist.shared.generated.resources.view_count_value
import com.metrolist.shared.model.PlaylistSongSort
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.state.SongViewCounts
import com.metrolist.shared.utils.POPULAR_VIEW_COUNT
import com.metrolist.shared.utils.formatViewCount
import com.metrolist.shared.utils.hasViews
import com.metrolist.shared.utils.knownViewCount
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.milliseconds

// Rows that only pass by during a fling should not start a lookup.
private val ViewCountSettleDelay = 400.milliseconds
private const val VIDEO_ID_LENGTH = 11

/**
 * Views of [videoId], or null until they are known. [known] is a count YouTube already sent, which needs no lookup.
 * [exact] is for the playing song and asks YouTube itself.
 */
@Composable
fun rememberViewCount(
    videoId: String?,
    known: Long? = null,
    exact: Boolean = false,
): Long? {
    if (known != null) return known
    // Local files and imported placeholders have other IDs.
    if (videoId?.length != VIDEO_ID_LENGTH) return null
    LaunchedEffect(videoId, exact) {
        if (!exact) delay(ViewCountSettleDelay)
        SongViewCounts.load(videoId, exact)
    }
    return SongViewCounts[videoId]
}

@Composable
fun rememberViewCount(
    song: SongItem,
    exact: Boolean = false,
): Long? {
    val known = remember(song.playCountText) { song.knownViewCount }
    return rememberViewCount(song.id.takeIf { song.hasViews }, known, exact)
}

/** Right-aligned count that lines up with a row's title and artist lines, so a list can be scanned by views. */
@Composable
fun SongViews(
    viewCount: Long,
    countColor: Color,
    labelColor: Color,
    modifier: Modifier = Modifier,
    highlightPopular: Boolean = true,
) {
    Column(modifier = modifier.padding(start = 10.dp), horizontalAlignment = Alignment.End) {
        Text(
            text = formatViewCount(viewCount),
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
            color = if (highlightPopular && viewCount >= POPULAR_VIEW_COUNT) MaterialTheme.colorScheme.primary else countColor,
            maxLines = 1,
            softWrap = false,
        )
        Text(
            text = stringResource(Res.string.view_count_label),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 18.sp),
            color = labelColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** [SongViews] for a song row. Takes no space while the count is unknown. */
@Composable
fun SongRowViews(
    song: SongItem,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    countColor: Color = MaterialTheme.colorScheme.onSurface,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val viewCount = rememberViewCount(song) ?: return
    SongViews(viewCount, countColor, labelColor, modifier, highlightPopular = !isCurrent)
}

/** [song] with a "12M views" label once its count is known, for cards that show it inside their subtitle. */
@Composable
fun rememberSongWithViews(song: SongItem): SongItem {
    if (song.knownViewCount != null) return song
    val viewCount = rememberViewCount(song) ?: return song
    return song.copy(playCountText = stringResource(Res.string.view_count_value, formatViewCount(viewCount)))
}

/** Artist line of the mini player followed by the playing song's views. */
@Composable
fun artistsWithViews(
    artists: String,
    song: SongItem,
): String {
    val viewCount = rememberViewCount(song, exact = true) ?: return artists
    return "$artists \u00b7 ${stringResource(Res.string.view_count_value, formatViewCount(viewCount))}"
}

/** Looks up the views of every song in a list while it is sorted by them, not only of the rows on screen. */
@Composable
fun LoadViewsWhileSorting(
    sort: PlaylistSongSort?,
    songs: List<SongItem>,
) {
    if (sort != PlaylistSongSort.VIEWS) return
    LaunchedEffect(songs) { SongViewCounts.loadAll(songs) }
}
