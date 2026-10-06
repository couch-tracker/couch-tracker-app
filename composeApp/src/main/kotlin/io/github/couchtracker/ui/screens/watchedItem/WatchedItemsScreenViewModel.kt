package io.github.couchtracker.ui.screens.watchedItem

import android.app.Application
import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.couchtracker.db.app.ProfilesInfo
import io.github.couchtracker.db.profile.Bcp47Language
import io.github.couchtracker.db.profile.FullProfileData
import io.github.couchtracker.db.profile.externalids.ExternalEpisodeId
import io.github.couchtracker.db.profile.externalids.ExternalId
import io.github.couchtracker.db.profile.externalids.ExternalMovieId
import io.github.couchtracker.db.profile.externalids.TmdbExternalEpisodeId
import io.github.couchtracker.db.profile.externalids.TmdbExternalMovieId
import io.github.couchtracker.db.profile.model.watchedItem.WatchedItemType
import io.github.couchtracker.db.profile.model.watchedItem.WatchedItemWrapper
import io.github.couchtracker.settings.getAppSettings
import io.github.couchtracker.tmdb.TmdbMovieId
import io.github.couchtracker.tmdb.tmdbFlowRetryContext
import io.github.couchtracker.ui.ColorSchemes
import io.github.couchtracker.ui.ImageModel
import io.github.couchtracker.ui.actions.Action
import io.github.couchtracker.ui.actions.markEpisodeAsWatchedAction
import io.github.couchtracker.ui.actions.markMovieAsWatchedAction
import io.github.couchtracker.ui.components.WatchedItemListItemModel
import io.github.couchtracker.ui.screens.episodes.EpisodesScreenViewModelHelper
import io.github.couchtracker.ui.screens.movie.MovieScreenViewModelHelper
import io.github.couchtracker.ui.screens.show.ShowScreenViewModelHelper
import io.github.couchtracker.ui.screens.watchedItem.WatchedItemsScreenViewModel.Details
import io.github.couchtracker.ui.showSeasonEpisodeNumberToString
import io.github.couchtracker.utils.Loadable
import io.github.couchtracker.utils.collectAsLoadable
import io.github.couchtracker.utils.collectAsLoadableInScope
import io.github.couchtracker.utils.error.ApiLoadable
import io.github.couchtracker.utils.error.UnsupportedItemError
import io.github.couchtracker.utils.flatMapResult
import io.github.couchtracker.utils.map
import io.github.couchtracker.utils.mapResult
import io.github.couchtracker.utils.resultValueOrNull
import io.github.couchtracker.utils.valueOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform
import kotlin.collections.get
import kotlin.time.Duration

sealed interface WatchedItemsScreenViewModel {

    data class Details(
        val itemTitle: String,
        val runtime: Duration?,
        val originalLanguage: Bcp47Language?,
        val backdrop: ImageModel?,
    )

    val colorScheme: ColorScheme
    val externalId: ExternalId
    val watchedItemType: WatchedItemType

    val helper: WatchedItemsScreenViewModelHelper

    val details get() = helper.details
    val watchedItemModels get() = helper.watchedItemModels

    @Composable
    fun markAsWatchedAction(): Action?

    fun retryAll()

    sealed interface Movie : WatchedItemsScreenViewModel {

        override val watchedItemType get() = WatchedItemType.MOVIE

        class Tmdb(
            application: Application,
            movieId: TmdbMovieId,
        ) : AndroidViewModel(application = application), Movie {

            override val externalId = TmdbExternalMovieId(movieId)

            private val retryContext = tmdbFlowRetryContext()
            private val baseViewModel = MovieScreenViewModelHelper(
                application = application,
                scope = viewModelScope,
                movieId = movieId,
                retryContext = retryContext,
            )
            override val helper = WatchedItemsScreenViewModelHelper(
                context = application,
                viewModel = this,
                externalId = externalId,
                detailsFlow = baseViewModel.fullDetails.map { loadableMovieDetails ->
                    loadableMovieDetails.mapResult { details ->
                        Details(
                            itemTitle = details.baseDetails.title ?: externalId.serialize(),
                            runtime = details.runtime,
                            originalLanguage = details.originalLanguage,
                            backdrop = details.baseDetails.backdrop,
                        )
                    }
                },
            )

            val colorSchemeResult by baseViewModel.colorScheme.collectAsLoadable("colorScheme")
            override val colorScheme get() = colorSchemeResult.resultValueOrNull() ?: ColorSchemes.Movie

            @Composable
            override fun markAsWatchedAction(): Action {
                return markMovieAsWatchedAction(externalId) {
                    WatchedItemSheetMode.New.Movie(
                        itemId = externalId,
                        mediaRuntime = details.runtime,
                        mediaLanguages = listOfNotNull(details.originalLanguage),
                    )
                }
            }

            override fun retryAll() {
                viewModelScope.launch { retryContext.retryAll() }
            }
        }

        class Unknown(
            application: Application,
            override val externalId: ExternalMovieId,
        ) : AndroidViewModel(application = application), Movie {

            override val colorScheme get() = ColorSchemes.Movie
            override val helper = WatchedItemsScreenViewModelHelper(
                context = application,
                viewModel = this,
                externalId = externalId,
                detailsFlow = flowOf(Loadable.error(UnsupportedItemError(externalId))),
            )

            @Composable
            override fun markAsWatchedAction() = null

            override fun retryAll() = Unit
        }
    }

    sealed interface Episode : WatchedItemsScreenViewModel {

        override val watchedItemType get() = WatchedItemType.EPISODE

        class Tmdb(
            application: Application,
            override val externalId: TmdbExternalEpisodeId,
        ) : AndroidViewModel(application = application), Episode {

            private val retryContext = tmdbFlowRetryContext()
            private val showBaseModel = ShowScreenViewModelHelper(
                application = application,
                scope = viewModelScope,
                showId = externalId.id.showId,
                retryContext = retryContext,
            )

            private val seasonModel = EpisodesScreenViewModelHelper(
                application = application,
                scope = viewModelScope,
                seasonId = externalId.id.seasonId,
                retryContext = retryContext,
            )

            private val settings by KoinPlatform.getKoin()
                .getAppSettings()
                .map { Loadable.Loaded(it) }
                .collectAsLoadable("settings")

            val colorSchemeResult by showBaseModel.colorScheme.collectAsLoadable("colorScheme")
            override val colorScheme get() = colorSchemeResult.resultValueOrNull() ?: ColorSchemes.Show

            override val helper = WatchedItemsScreenViewModelHelper(
                context = application,
                viewModel = this,
                externalId = externalId,
                detailsFlow = combine(
                    showBaseModel.baseDetails,
                    seasonModel.seasonDetails,
                ) { loadableShowBaseDetails, loadableSeasonDetails ->
                    loadableShowBaseDetails.flatMapResult { showBaseDetails ->
                        loadableSeasonDetails.mapResult { seasonDetails ->
                            val episodeDetails = seasonDetails.findEpisode()
                            Details(
                                itemTitle = settings.valueOrNull()?.let { settings ->
                                    val formatting = settings.get { StyleAndBehavior.EpisodeNumberFormatting }.current
                                    showSeasonEpisodeNumberToString(
                                        context = application,
                                        formatting = formatting,
                                        showName = showBaseDetails.name ?: externalId.id.showId.toExternalId().serialize(),
                                        seasonNumber = externalId.id.seasonId.number,
                                        episodeNumber = externalId.id.number,
                                        episodeName = episodeDetails?.name,
                                    )
                                }.orEmpty(),
                                runtime = episodeDetails?.runtime,
                                originalLanguage = showBaseDetails.originalLanguage,
                                backdrop = showBaseDetails.backdrop,
                            )
                        }
                    }
                },
            )

            @Composable
            override fun markAsWatchedAction(): Action {
                return markEpisodeAsWatchedAction(externalId.id.showId.toExternalId(), externalId) { watchedSession ->
                    WatchedItemSheetMode.New.Episode(
                        itemId = externalId,
                        watchedSession = watchedSession,
                        mediaRuntime = details.runtime,
                        mediaLanguages = listOfNotNull(details.originalLanguage),
                    )
                }
            }

            private fun EpisodesScreenViewModelHelper.SeasonDetails.findEpisode(): EpisodesScreenViewModelHelper.EpisodeBaseDetails? {
                return episodes.find { it.tmdbEpisodeId == externalId.id }
            }

            override fun retryAll() {
                viewModelScope.launch { retryContext.retryAll() }
            }
        }

        class Unknown(
            application: Application,
            override val externalId: ExternalEpisodeId,
        ) : AndroidViewModel(application = application), Episode {

            override val colorScheme get() = ColorSchemes.Show
            override val helper = WatchedItemsScreenViewModelHelper(
                context = application,
                viewModel = this,
                externalId = externalId,
                detailsFlow = flowOf(Loadable.error(UnsupportedItemError(externalId))),
            )

            @Composable
            override fun markAsWatchedAction() = null

            override fun retryAll() = Unit
        }
    }
}

class WatchedItemsScreenViewModelHelper(
    context: Context,
    viewModel: ViewModel,
    private val externalId: ExternalId,
    detailsFlow: Flow<ApiLoadable<Details>>,
) {

    private val sharedDetailsFlow = detailsFlow.stateIn(viewModel.viewModelScope, SharingStarted.Eagerly, Loadable.Loading)

    private val detailsLoadable by sharedDetailsFlow.collectAsLoadableInScope(viewModel.viewModelScope, "details")

    val details by derivedStateOf {
        detailsLoadable.resultValueOrNull() ?: Details(
            itemTitle = externalId.toString(),
            runtime = null,
            originalLanguage = null,
            backdrop = null,
        )
    }

    val watchedItemModels by getWatchedItemModels(
        context = context,
        detailsFlow = sharedDetailsFlow,
    ).collectAsLoadableInScope(viewModel.viewModelScope, "watchedItemModels")

    fun getWatchedItemModels(
        context: Context,
        detailsFlow: Flow<ApiLoadable<Details>>,
    ) = combine(
        detailsFlow,
        KoinPlatform.getKoin().get<Flow<ProfilesInfo>>(),
    ) { loadableDetails, profilesInfo ->
        profilesInfo.currentFullData.mapResult { currentFullData ->
            currentFullData.watchedItemsForId(externalId).map { watchedItem ->
                WatchedItemListItemModel.Plain.getForWatchedItemsScreen(
                    context = context,
                    watchedItem = watchedItem,
                    itemTitle = loadableDetails.map { details ->
                        details.valueOrNull()?.itemTitle ?: externalId.toString()
                    },
                    runtime = loadableDetails.resultValueOrNull()?.runtime,
                    originalLanguage = loadableDetails.resultValueOrNull()?.originalLanguage,
                )
            }
        }
    }

}
