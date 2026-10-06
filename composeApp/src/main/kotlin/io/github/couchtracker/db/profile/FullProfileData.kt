package io.github.couchtracker.db.profile

import android.util.Log
import io.github.couchtracker.db.profile.externalids.BookmarkableExternalId
import io.github.couchtracker.db.profile.externalids.ExternalEpisodeId
import io.github.couchtracker.db.profile.externalids.ExternalId
import io.github.couchtracker.db.profile.externalids.ExternalMovieId
import io.github.couchtracker.db.profile.externalids.ExternalShowId
import io.github.couchtracker.db.profile.model.partialtime.PartialDateTime
import io.github.couchtracker.db.profile.model.watchedItem.WatchedEpisodeSessionWrapper
import io.github.couchtracker.db.profile.model.watchedItem.WatchedItemDimensionSelectionsWrapper
import io.github.couchtracker.db.profile.model.watchedItem.WatchedItemDimensionWrapper
import io.github.couchtracker.db.profile.model.watchedItem.WatchedItemWrapper
import io.github.couchtracker.utils.filterKeysOfInstance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.collections.orEmpty
import kotlin.coroutines.CoroutineContext
import kotlin.time.measureTimedValue

private const val LOG_TAG = "FullProfileData"

data class FullProfileData(
    val bookmarkedItems: Map<BookmarkableExternalId, BookmarkedItem>,
    val watchedItems: List<WatchedItemWrapper>,
    val watchedEpisodeSessions: Map<ExternalShowId, List<WatchedEpisodeSessionWrapper>>,
    val watchedItemDimensions: List<WatchedItemDimensionWrapper>,
) {

    private val watchedEpisodes = watchedItems.filterIsInstance<WatchedItemWrapper.Episode>()
    private val watchedMovies = watchedItems.filterIsInstance<WatchedItemWrapper.Movie>()
    val watchedEpisodesBySession: Map<WatchedEpisodeSessionWrapper, List<WatchedItemWrapper.Episode>> = watchedEpisodes
        .groupBy { it.session }
    val watchedItemsByMovie: Map<ExternalMovieId, List<WatchedItemWrapper.Movie>> = watchedMovies.groupBy { it.itemId }
    val watchedItemsByEpisode: Map<ExternalEpisodeId, List<WatchedItemWrapper.Episode>> = watchedEpisodes.groupBy { it.itemId }

    val bookmarkedShows: Map<ExternalShowId, BookmarkedItem> = bookmarkedItems.filterKeysOfInstance()
    val bookmarkedMovies: Map<ExternalMovieId, BookmarkedItem> = bookmarkedItems.filterKeysOfInstance()

    fun watchedEpisodesForShow(showId: ExternalShowId): List<WatchedItemWrapper.Episode> {
        return PartialDateTime.sort(
            items = watchedEpisodeSessions[showId]
                .orEmpty()
                .flatMap { watchedEpisodesBySession[it].orEmpty() },
            getPartialDateTime = { watchAt },
            additionalComparator = compareBy { it.addedAt },
        ).reversed()
    }

    fun watchedItemsForId(externalId: ExternalId): List<WatchedItemWrapper> {
        // TODO use maps?
        return PartialDateTime.sort(
            items = watchedItems.filter { it.itemId == externalId },
            getPartialDateTime = { watchAt },
            additionalComparator = compareBy { it.addedAt },
        ).reversed()
    }

    companion object {

        suspend fun load(db: ProfileData, coroutineContext: CoroutineContext = Dispatchers.IO): FullProfileData {
            Log.d(LOG_TAG, "Starting loading full profile data")
            val (data, time) = measureTimedValue {
                withContext(coroutineContext) {
                    val watchedItemDimensions = WatchedItemDimensionWrapper.load(db)
                    val watchedItemDimensionSelections = WatchedItemDimensionSelectionsWrapper.load(db, watchedItemDimensions)
                    val watchedEpisodeSessions = WatchedEpisodeSessionWrapper.load(db, watchedItemDimensionSelections)
                    FullProfileData(
                        bookmarkedItems = db.bookmarkedItemQueries.selectAll().executeAsList().associateBy { it.itemId },
                        watchedItems = WatchedItemWrapper.load(db, watchedItemDimensionSelections, watchedEpisodeSessions),
                        watchedEpisodeSessions = watchedEpisodeSessions.groupBy { it.showId },
                        watchedItemDimensions = watchedItemDimensions,
                    )
                }
            }
            Log.d(LOG_TAG, "Loading full profile data took $time")
            return data
        }
    }
}
