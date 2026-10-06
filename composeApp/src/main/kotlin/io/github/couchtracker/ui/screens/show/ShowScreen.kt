package io.github.couchtracker.ui.screens.show

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import io.github.couchtracker.LocalNavController
import io.github.couchtracker.R
import io.github.couchtracker.db.profile.externalids.ExternalShowId
import io.github.couchtracker.db.profile.externalids.TmdbExternalShowId
import io.github.couchtracker.db.profile.externalids.UnknownExternalShowId
import io.github.couchtracker.tmdb.BaseTmdbShow
import io.github.couchtracker.tmdb.TmdbBaseMemoryCache
import io.github.couchtracker.ui.ColorSchemes
import io.github.couchtracker.ui.Screen
import io.github.couchtracker.ui.actions.Actions
import io.github.couchtracker.ui.actions.ActionsHorizontalFloatingToolbar
import io.github.couchtracker.ui.actions.ShowActions
import io.github.couchtracker.ui.components.CouchTrackerScreenScaffold
import io.github.couchtracker.ui.components.DefaultErrorScreen
import io.github.couchtracker.ui.components.LoadableScreen
import io.github.couchtracker.ui.components.OverviewScreenComponents
import io.github.couchtracker.ui.components.ResultScreen
import io.github.couchtracker.ui.components.SeasonListItem
import io.github.couchtracker.ui.components.WatchedItemListItem
import io.github.couchtracker.ui.components.WatchedItemListItemModel
import io.github.couchtracker.ui.itemsWithPosition
import io.github.couchtracker.ui.screens.seasons.navigateToSeason
import io.github.couchtracker.utils.error.UnsupportedItemError
import io.github.couchtracker.utils.logCompositions
import io.github.couchtracker.utils.mapResult
import io.github.couchtracker.utils.resultErrorOrNull
import io.github.couchtracker.utils.resultValueOrNull
import io.github.couchtracker.utils.str
import io.github.couchtracker.utils.viewModelApplication
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.mp.KoinPlatform

private const val LOG_TAG = "ShowScreen"

@Serializable
data class ShowScreen(val showId: String) : Screen() {

    @Composable
    override fun Content() {
        val externalShowId = ExternalShowId.parse(showId)
        val actions = ShowActions(externalShowId)
        when (externalShowId) {
            is TmdbExternalShowId -> {
                val viewModel = viewModel {
                    ShowScreenViewModel(
                        application = viewModelApplication(),
                        showId = externalShowId.id,
                    )
                }
                val colorScheme = viewModel.colorScheme.resultValueOrNull() ?: ColorSchemes.Show
                ScreenContainer(colorScheme) {
                    TmdbShowContent(viewModel, actions)
                }
            }
            is UnknownExternalShowId -> {
                ScreenContainer(ColorSchemes.Show) {
                    DefaultErrorScreen(
                        error = UnsupportedItemError(externalShowId),
                        manageItemActions = actions,
                    )
                }
            }
        }
    }
}

fun NavController.navigateToShow(id: ExternalShowId, preloadData: BaseTmdbShow?) {
    if (preloadData != null) {
        KoinPlatform.getKoin().get<TmdbBaseMemoryCache>().registerItem(preloadData)
    }
    navigate(ShowScreen(ExternalShowId.serialize(id)))
}

private enum class ShowScreenTab {
    DETAILS,
    SEASONS,
    VIEWING_HISTORY,
}

@Composable
private fun TmdbShowContent(viewModel: ShowScreenViewModel, actions: Actions) {
    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        ResultScreen(
            error = viewModel.baseDetails.resultErrorOrNull(),
            onError = { apiError ->
                DefaultErrorScreen(
                    error = apiError,
                    retry = { viewModel.retryAll() },
                    manageItemActions = actions,
                )
            },
        ) {
            ShowScreenContent(
                viewModel = viewModel,
                totalHeight = constraints.maxHeight,
                reloadShow = { viewModel.retryAll() },
                actions = actions,
            )
        }
    }
}

@Composable
private fun ShowScreenContent(
    viewModel: ShowScreenViewModel,
    totalHeight: Int,
    reloadShow: () -> Unit,
    actions: Actions,
) {
    val coroutineScope = rememberCoroutineScope()
    val pagerState = rememberPagerState(
        initialPage = ShowScreenTab.entries.indexOf(ShowScreenTab.DETAILS),
        pageCount = { ShowScreenTab.entries.size },
    )
    val snackbarHostState = remember { SnackbarHostState() }
    OverviewScreenComponents.ShowSnackbarOnErrorEffect(
        snackbarHostState = snackbarHostState,
        error = { viewModel.aggregateError },
        onRetry = reloadShow,
    )
    logCompositions(LOG_TAG, "Recomposing ShowScreenContent")
    CouchTrackerScreenScaffold(
        title = { viewModel.baseDetails.resultValueOrNull()?.name.orEmpty() },
        backdrop = { viewModel.baseDetails.resultValueOrNull()?.backdrop },
        floatingActionButton = {
            ActionsHorizontalFloatingToolbar(actions, expanded = true)
        },
        snackbarHostState = snackbarHostState,
        belowAppBar = {
            OverviewScreenComponents.HeaderTabRow(
                pagerState = pagerState,
                tabText = { page ->
                    when (ShowScreenTab.entries[page]) {
                        ShowScreenTab.VIEWING_HISTORY -> R.string.tab_show_viewing_history.str()
                        ShowScreenTab.SEASONS -> R.string.tab_show_seasons.str()
                        ShowScreenTab.DETAILS -> R.string.tab_show_details.str()
                    }
                },
                onPageClick = { page ->
                    coroutineScope.launch { pagerState.animateScrollToPage(page) }
                },
            )
        },
        content = { innerPadding ->
            HorizontalPager(pagerState, modifier = Modifier.fillMaxSize()) { page ->
                when (ShowScreenTab.entries[page]) {
                    ShowScreenTab.DETAILS -> OverviewScreenComponents.ShowDetailsContent(
                        innerPadding = innerPadding,
                        viewModel = viewModel,
                        totalHeight = totalHeight,
                    )
                    ShowScreenTab.SEASONS -> OverviewScreenComponents.SeasonsContent(
                        innerPadding = innerPadding,
                        viewModel = viewModel,
                    )
                    ShowScreenTab.VIEWING_HISTORY -> WatchedEpisodesList(
                        innerPadding = innerPadding,
                        viewModel = viewModel,
                    )
                }
            }
        },
    )
}

@Composable
private fun OverviewScreenComponents.ShowDetailsContent(
    innerPadding: PaddingValues,
    viewModel: ShowScreenViewModel,
    totalHeight: Int,
    modifier: Modifier = Modifier,
) {
    logCompositions(LOG_TAG, "Recomposing ShowDetailsContent")
    ContentList(innerPadding, modifier) {
        topSpace()
        section(title = { textBlock("creators", viewModel.fullDetails.mapResult { it.createdByString }, placeholderLines = 2) }) {
            tags(
                tags = viewModel.fullDetails.mapResult { details ->
                    listOfNotNull(
                        details.baseDetails.year?.toString(),
                        details.rating?.formatted,
                    ) + details.genres.map { it.name }
                },
            )
        }
        section(title = { tagline(viewModel.fullDetails.mapResult { it.tagline }) }) {
            overview(viewModel.baseDetails.mapResult { it.overview })
        }
        imagesSection(viewModel.images, totalHeight = totalHeight)
        castSection(viewModel.credits.mapResult { it.cast }, totalHeight = totalHeight)
        crewSection(viewModel.credits.mapResult { it.crew }, totalHeight = totalHeight)
    }
}

@Composable
private fun OverviewScreenComponents.SeasonsContent(
    innerPadding: PaddingValues,
    viewModel: ShowScreenViewModel,
    modifier: Modifier = Modifier,
) {
    val seasons = viewModel.fullDetails.mapResult { it.seasons }
    val navController = LocalNavController.current
    logCompositions(LOG_TAG, "Recomposing SeasonsContent")
    LoadableScreen(
        seasons,
        onError = { apiError ->
            DefaultErrorScreen(
                error = apiError,
                retry = { viewModel.retryAll() },
            )
        },
    ) { seasons ->
        ContentList(
            innerPadding.plus(PaddingValues(vertical = 16.dp, horizontal = 8.dp)),
            modifier,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsWithPosition(seasons) { position, (id, season) ->
                SeasonListItem(
                    season = season,
                    onClick = { navController.navigateToSeason(id.toExternalId()) },
                    position = position,
                )
            }
        }
    }
}

@Composable
private fun WatchedEpisodesList(
    innerPadding: PaddingValues,
    viewModel: ShowScreenViewModel,
) {
    LoadableScreen(
        data = viewModel.history,
        onError = { apiError ->
            DefaultErrorScreen(
                error = apiError,
                retry = { viewModel.retryAll() },
            )
        },
    ) { history ->
        OverviewScreenComponents.ContentList(
            innerPadding = innerPadding.plus(PaddingValues(vertical = 16.dp, horizontal = 8.dp)),
        ) {
            //TODO fix key
            itemsWithPosition(history, key = { i, item -> "${item.watchedItem.id}-$i" }) { position, model ->
                WatchedItemListItem(model, position, modifier = Modifier.animateItem())
            }
        }
    }
}
