package com.metrolist.shared.state

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.snapshotFlow
import com.metrolist.shared.api.ReturnYouTubeDislike
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.utils.hasViews
import com.metrolist.shared.utils.knownViewCount
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** View counts looked up for songs on screen, shared by every song row and the player. Call from the main thread. */
object SongViewCounts {
    // A dropped connection deserves another try, a song without a public count does not deserve endless ones.
    private const val MAX_FAILURES = 3
    private const val MAX_SAVED = 2_000
    private const val FRESH_DAYS = 14L

    // Return YouTube Dislike allows 100 requests a minute.
    private const val MAX_LOOKUPS_PER_MINUTE = 90
    private val SaveInterval = 30.seconds

    private val counts = mutableStateMapOf<String, Long>()
    private val fetchedDays = LinkedHashMap<String, Long>()
    private val exactIds = mutableSetOf<String>()
    private val failures = mutableMapOf<String, Int>()
    private val requests = Semaphore(4)
    private val exactMutex = Mutex()
    private val lookupMutex = Mutex()
    private val lookupTimes = ArrayDeque<TimeMark>()
    private var lastSave: TimeMark = TimeSource.Monotonic.markNow()

    /** Every known count. Paced, because lists sorted by views reorder on each change. */
    val values: Flow<Map<String, Long>> =
        snapshotFlow { counts.toMap() }.conflate().transform {
            emit(it)
            delay(700.milliseconds)
        }

    init {
        Settings.shared.songViewCounts.split(';').forEach { entry ->
            val parts = entry.split(':')
            val count = parts.getOrNull(1)?.toLongOrNull() ?: return@forEach
            counts[parts[0]] = count
            fetchedDays[parts[0]] = parts.getOrNull(2)?.toLongOrNull() ?: 0L
        }
    }

    operator fun get(videoId: String): Long? = counts[videoId]

    /**
     * Lists use the few hundred bytes from Return YouTube Dislike and fall back to YouTube, whose reply is far larger.
     * [exact] asks YouTube first, for the one song that is playing.
     */
    suspend fun load(
        videoId: String,
        exact: Boolean,
    ) {
        if (exact) {
            // The mini player and the full player ask for the same song at once.
            exactMutex.withLock {
                if (videoId in exactIds) return
                val youTube = youTubeCount(videoId)
                store(videoId, youTube ?: votesCount(videoId), isExact = youTube != null)
            }
            return
        }
        if (isLoaded(videoId)) return
        requests.withPermit {
            if (isLoaded(videoId)) return
            val votes = votesCount(videoId)
            store(videoId, votes ?: youTubeCount(videoId), isExact = votes == null)
        }
    }

    /** Looks up a whole list, a few songs at a time so rows on screen still get their turn. */
    suspend fun loadAll(songs: List<SongItem>) {
        val pending = ArrayDeque(songs.filter { it.hasViews && it.knownViewCount == null }.map { it.id }.distinct())
        coroutineScope {
            repeat(2) {
                launch {
                    while (true) load(pending.removeFirstOrNull() ?: break, exact = false)
                }
            }
        }
        save()
    }

    private fun isLoaded(videoId: String): Boolean {
        if ((failures[videoId] ?: 0) >= MAX_FAILURES) return true
        return videoId in counts && today() - (fetchedDays[videoId] ?: 0L) <= FRESH_DAYS
    }

    private fun store(
        videoId: String,
        count: Long?,
        isExact: Boolean,
    ) {
        if (count == null) {
            failures[videoId] = (failures[videoId] ?: 0) + 1
            return
        }
        counts[videoId] = count
        // Re-inserting moves the song to the end, so the oldest ones are dropped when saving.
        fetchedDays.remove(videoId)
        fetchedDays[videoId] = today()
        if (isExact) exactIds += videoId
        if (lastSave.elapsedNow() >= SaveInterval) save()
    }

    private fun save() {
        lastSave = TimeSource.Monotonic.markNow()
        Settings.shared.songViewCounts =
            fetchedDays.entries
                .toList()
                .takeLast(MAX_SAVED)
                .joinToString(";") { (id, day) -> "$id:${counts[id]}:$day" }
    }

    private fun today(): Long = Clock.System.now().toEpochMilliseconds() / 1.days.inWholeMilliseconds

    private suspend fun votesCount(videoId: String): Long? {
        lookupMutex.withLock {
            if (lookupTimes.size >= MAX_LOOKUPS_PER_MINUTE) delay(1.minutes - lookupTimes.removeFirst().elapsedNow())
            lookupTimes.addLast(TimeSource.Monotonic.markNow())
        }
        return ReturnYouTubeDislike.votes(videoId)?.viewCount
    }

    private suspend fun youTubeCount(videoId: String): Long? =
        GlobalYouTubeRepository.instance
            .getSongPlayerInformation(videoId)
            ?.viewCount
            ?.takeIf { it > 0L }
}
