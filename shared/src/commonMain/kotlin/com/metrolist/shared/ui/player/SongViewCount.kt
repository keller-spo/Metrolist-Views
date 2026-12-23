package com.metrolist.shared.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.view_count_label
import com.metrolist.shared.state.SongViewCounts
import com.metrolist.shared.utils.formatViewCount
import com.metrolist.shared.viewmodels.PlayerViewModel
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.milliseconds

// Rows that only pass by during a fling should not start a lookup.
private val ViewCountSettleDelay = 400.milliseconds

/** Exact view count of the playing song, or null until it is known. */
@Composable
internal fun rememberViewCount(song: PlayerViewModel.SongUiModel?): Long? {
    val videoId = song?.takeUnless { it.isLocal || it.isUploaded }?.id ?: return null
    LaunchedEffect(videoId) { SongViewCounts.load(videoId, exact = true) }
    return SongViewCounts[videoId]
}

/** View count of a queued song: the one YouTube sent with the queue when there is one, otherwise a lookup. */
@Composable
internal fun rememberViewCount(track: QueueTrack): Long? {
    if (!track.hasViews) return null
    LaunchedEffect(track.id, track.viewCount) {
        if (track.viewCount != null) return@LaunchedEffect
        delay(ViewCountSettleDelay)
        SongViewCounts.load(track.id, exact = false)
    }
    return SongViewCounts[track.id] ?: track.viewCount
}

/** Right-aligned count that lines up with a queue row's title and artist lines, so a list can be scanned by views. */
@Composable
internal fun QueueTrackViews(
    viewCount: Long,
    countColor: Color,
    labelColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.End) {
        Text(
            text = formatViewCount(viewCount),
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
            color = countColor,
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
