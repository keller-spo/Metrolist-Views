package com.metrolist.shared.state

import androidx.compose.runtime.mutableStateMapOf
import com.metrolist.shared.api.ReturnYouTubeDislike
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** View counts looked up for songs on screen, shared by the player and the queue. Call from the main thread. */
object SongViewCounts {
    // A dropped connection deserves another try, a song without a public count does not deserve endless ones.
    private const val MAX_FAILURES = 3

    private val counts = mutableStateMapOf<String, Long>()
    private val exactIds = mutableSetOf<String>()
    private val failures = mutableMapOf<String, Int>()

    // Return YouTube Dislike allows 100 requests a minute, and scrolling a long queue can ask for many at once.
    private val requests = Semaphore(3)

    operator fun get(videoId: String): Long? = counts[videoId]

    /**
     * Long lists use the few hundred bytes from Return YouTube Dislike and fall back to YouTube, whose reply is far larger.
     * [exact] asks YouTube first, for the one song that is playing.
     */
    suspend fun load(
        videoId: String,
        exact: Boolean,
    ) {
        if (isLoaded(videoId, exact)) return
        requests.withPermit {
            if (isLoaded(videoId, exact)) return
            var isExact = exact
            var count = if (exact) youTubeCount(videoId) else ReturnYouTubeDislike.votes(videoId)?.viewCount
            if (count == null) {
                isExact = !exact
                count = if (exact) ReturnYouTubeDislike.votes(videoId)?.viewCount else youTubeCount(videoId)
            }
            if (count == null) {
                failures[videoId] = (failures[videoId] ?: 0) + 1
            } else {
                counts[videoId] = count
                if (isExact) exactIds += videoId
            }
        }
    }

    private fun isLoaded(
        videoId: String,
        exact: Boolean,
    ): Boolean = if (exact) videoId in exactIds else videoId in counts || (failures[videoId] ?: 0) >= MAX_FAILURES

    private suspend fun youTubeCount(videoId: String): Long? =
        GlobalYouTubeRepository.instance
            .getSongPlayerInformation(videoId)
            ?.viewCount
            ?.takeIf { it > 0L }
}
