package io.github.couchtracker.ui.components

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.couchtracker.LocalNavController
import io.github.couchtracker.R
import io.github.couchtracker.db.profile.Bcp47Language
import io.github.couchtracker.db.profile.externalids.externalSeasonIdOrNull
import io.github.couchtracker.db.profile.model.watchedItem.WatchedItemWrapper
import io.github.couchtracker.db.profile.model.watchedItem.localizedWatchAt
import io.github.couchtracker.settings.StyleAndBehaviorSettings
import io.github.couchtracker.settings.appSettings
import io.github.couchtracker.ui.ImageModel
import io.github.couchtracker.ui.ItemPosition
import io.github.couchtracker.ui.ListItemShapes
import io.github.couchtracker.ui.LocalWatchedItemSheetScaffoldState
import io.github.couchtracker.ui.PlaceholdersDefaults
import io.github.couchtracker.ui.rememberPlaceholderPainter
import io.github.couchtracker.ui.screens.show.ShowScreenViewModelHelper
import io.github.couchtracker.ui.screens.watchedItem.DeleteWatchedItemConfirmDialog
import io.github.couchtracker.ui.screens.watchedItem.WatchedItemInfoDialog
import io.github.couchtracker.ui.screens.watchedItem.WatchedItemProgress
import io.github.couchtracker.ui.screens.watchedItem.WatchedItemProgressState.InProgress
import io.github.couchtracker.ui.screens.watchedItem.WatchedItemSheetMode
import io.github.couchtracker.ui.screens.watchedItem.rememberProgressState
import io.github.couchtracker.ui.seasonEpisodeNumberToString
import io.github.couchtracker.utils.Loadable
import io.github.couchtracker.utils.error.ApiLoadable
import io.github.couchtracker.utils.mapError
import io.github.couchtracker.utils.mapResult
import io.github.couchtracker.utils.resultValueOrNull
import io.github.couchtracker.utils.str
import io.github.couchtracker.utils.valueOrNull
import kotlin.time.Duration

private val STILL_WIDTH = 112.dp
private val STILL_HEIGHT = 64.dp

private val POSTER_HEIGHT = 80.dp
private val POSTER_WIDTH = POSTER_HEIGHT * 2 / 3

@Composable
fun WatchedItemListItem(
    model: WatchedItemListItemModel,
    position: ItemPosition,
    modifier: Modifier = Modifier,
) {
    val progressState = model.watchedItem.rememberProgressState(model.runtime)

    var infoDialogOpen by remember { mutableStateOf(false) }
    var deleteDialogOpen by remember { mutableStateOf(false) }

    ListItem(
        modifier = modifier,
        shapes = ListItemShapes(position),
        leadingContent = when (model) {
            is WatchedItemListItemModel.Plain -> null
            is WatchedItemListItemModel.WithItemDetails -> {
                {
                    WatchedItemListItemImage(
                        model = model.imageModel,
                        width = if (model.isBackdrop) STILL_WIDTH else POSTER_WIDTH,
                        height = if (model.isBackdrop) STILL_HEIGHT else POSTER_HEIGHT,
                        onClick = model.openProvider(),
                    )
                }
            }
        },
        onClick = { infoDialogOpen = true },
        content = {
            Column {
                val headline = when (model) {
                    is WatchedItemListItemModel.Plain -> null
                    is WatchedItemListItemModel.WithItemDetails -> when (model.headline) {
                        Loadable.Loading -> Loadable.Loading
                        is Loadable.Loaded if model.headline.value != null -> Loadable.Loaded(model.headline.value)
                        else -> null
                    }
                }
                if (headline != null) {
                    LoadableText(headline, style = MaterialTheme.typography.titleSmall)
                }

                val title = when (model) {
                    is WatchedItemListItemModel.Plain -> Loadable.Loaded(model.absoluteTime)
                    is WatchedItemListItemModel.WithItemDetails -> model.itemTitle
                }
                LoadableText(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        supportingContent = {
            val subtitle = when (model) {
                is WatchedItemListItemModel.Plain -> null
                is WatchedItemListItemModel.WithItemDetails if progressState !is InProgress -> model.absoluteTime
                is WatchedItemListItemModel.WithItemDetails -> null
            }
            Column {
                AnimatedText(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    additionalContent = { Spacer(Modifier.height(2.dp)) },
                )
                WatchedItemDimensionSelections(
                    selections = model.watchedItem.selections.dimensions,
                    emptyPlaceholder = {
                        when (model) {
                            is WatchedItemListItemModel.Plain -> Text(
                                R.string.watched_item_no_additional_information.str(),
                                fontStyle = FontStyle.Italic,
                            )
                            is WatchedItemListItemModel.WithItemDetails -> Unit
                        }
                    },
                )
                WatchedItemProgress(progressState, type = model.watchedItem.type(), modifier = Modifier.fillMaxWidth())
            }
        },
    )

    if (infoDialogOpen) {
        val watchedItemScaffold = LocalWatchedItemSheetScaffoldState.current
        WatchedItemInfoDialog(
            itemTitle = model.itemTitle.valueOrNull(),
            watchedItem = model.watchedItem,
            onDismissRequest = { infoDialogOpen = false },
            onEditRequest = {
                watchedItemScaffold.open(
                    WatchedItemSheetMode.Edit(
                        watchedItem = model.watchedItem,
                        watchedItemType = model.watchedItem.type(),
                        mediaRuntime = model.runtime,
                        mediaLanguages = listOfNotNull(model.originalLanguage),
                    ),
                )
            },
            onDeleteRequest = { deleteDialogOpen = true },
        )
    }

    DeleteWatchedItemConfirmDialog(
        watchedItem = model.watchedItem.takeIf { deleteDialogOpen },
        onDismissRequest = { deleteDialogOpen = false },
    )
}

@Composable
private fun AnimatedText(
    text: String?,
    style: TextStyle,
    additionalContent: @Composable () -> Unit = {},
) {
    val titleTransition = updateTransition(text)
    titleTransition.AnimatedContent(
        modifier = Modifier.fillMaxWidth(),
        contentKey = { it != null },
        transitionSpec = { (fadeIn() + expandVertically()) togetherWith (fadeOut() + shrinkVertically()) },
    ) { text ->
        Column(Modifier.fillMaxWidth()) {
            if (text != null) {
                Text(text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
                additionalContent()
            }
        }
    }
}


sealed interface WatchedItemListItemModel {
    val watchedItem: WatchedItemWrapper
    val absoluteTime: String
    val itemTitle: Loadable<String>
    val runtime: Duration?
    val originalLanguage: Bcp47Language?

    data class Plain(
        override val watchedItem: WatchedItemWrapper,
        override val absoluteTime: String,
        override val itemTitle: Loadable<String>,
        override val runtime: Duration?,
        override val originalLanguage: Bcp47Language?,
    ) : WatchedItemListItemModel {

        companion object {
            fun getForWatchedItemsScreen(
                context: Context,
                watchedItem: WatchedItemWrapper,
                itemTitle: Loadable<String>,
                runtime: Duration?,
                originalLanguage: Bcp47Language?,
            ): Plain {
                return Plain(
                    watchedItem = watchedItem,
                    absoluteTime = watchedItem.absoluteTime(context),
                    itemTitle = itemTitle,
                    runtime = runtime,
                    originalLanguage = originalLanguage,
                )
            }
        }
    }

    data class WithItemDetails(
        override val watchedItem: WatchedItemWrapper,
        override val absoluteTime: String,
        override val itemTitle: Loadable<String>,
        override val runtime: Duration?,
        override val originalLanguage: Bcp47Language?,
        val headline: Loadable<String?>,
        val openProvider: @Composable () -> (() -> Unit),
        val imageModel: ImageModel?,
        val isBackdrop: Boolean,
    ) : WatchedItemListItemModel {

        companion object {

            // TODO cambiare parametri
            fun getForGenericScreen(
                context: Context,
                watchedItem: WatchedItemWrapper.Episode,
                episodeFormatting: StyleAndBehaviorSettings.EpisodeNumberFormattingOption,
                show: ApiLoadable<ShowScreenViewModelHelper.BaseDetails>,
                episode: ApiLoadable<ShowScreenViewModelHelper.EpisodeDetails?>,
            ): WithItemDetails {
                return WithItemDetails(
                    watchedItem = watchedItem,
                    absoluteTime = watchedItem.absoluteTime(context),
                    itemTitle = episode
                        .mapResult { episodeDetails ->
                            if (episodeDetails != null) {
                                seasonEpisodeNumberToString(
                                    context = context,
                                    formatting = episodeFormatting,
                                    seasonNumber = episodeDetails.seasonNumber,
                                    episodeNumber = episodeDetails.episodeNumber,
                                    episodeName = episodeDetails.name,
                                )
                            } else {
                                watchedItem.itemId.serialize()
                            }
                        }
                        .mapError { watchedItem.itemId.serialize() },
                    runtime = episode.resultValueOrNull()?.runtime,
                    originalLanguage = show.resultValueOrNull()?.originalLanguage,
                    headline = show.mapResult { it.name }.mapError { null },
                    openProvider = {
                        val navController = LocalNavController.current
                        val seasonId = episode.resultValueOrNull()?.seasonId ?: watchedItem.itemId.externalSeasonIdOrNull()
                        val openEpisodeBehavior = appSettings().get { StyleAndBehavior.OpenEpisodeBehavior }
                        return@WithItemDetails { openEpisodeBehavior.current.open(navController, seasonId, watchedItem.itemId) }
                    },
                    imageModel = show.resultValueOrNull()?.backdrop,
                    isBackdrop = false,
                )
            }

            fun getForShowScreen(
                context: Context,
                watchedItem: WatchedItemWrapper.Episode,
                episodeFormatting: StyleAndBehaviorSettings.EpisodeNumberFormattingOption,
                show: ApiLoadable<ShowScreenViewModelHelper.BaseDetails>,
                episode: ApiLoadable<ShowScreenViewModelHelper.EpisodeDetails?>,
            ): WithItemDetails {
                return WithItemDetails(
                    watchedItem = watchedItem,
                    absoluteTime = watchedItem.absoluteTime(context),
                    itemTitle = episode
                        .mapResult { episodeDetails ->
                            if (episodeDetails != null) {
                                seasonEpisodeNumberToString(
                                    context = context,
                                    formatting = episodeFormatting,
                                    seasonNumber = episodeDetails.seasonNumber,
                                    episodeNumber = episodeDetails.episodeNumber,
                                    episodeName = episodeDetails.name,
                                )
                            } else {
                                watchedItem.itemId.serialize()
                            }
                        }
                        .mapError { watchedItem.itemId.serialize() },
                    runtime = episode.resultValueOrNull()?.runtime,
                    originalLanguage = show.resultValueOrNull()?.originalLanguage,
                    headline = Loadable.Loaded(null),
                    openProvider = {
                        val navController = LocalNavController.current
                        val seasonId = episode.resultValueOrNull()?.seasonId ?: watchedItem.itemId.externalSeasonIdOrNull()
                        val openEpisodeBehavior = appSettings().get { StyleAndBehavior.OpenEpisodeBehavior }
                        return@WithItemDetails { openEpisodeBehavior.current.open(navController, seasonId, watchedItem.itemId) }
                    },
                    imageModel = episode.resultValueOrNull()?.backdrop,
                    isBackdrop = true,
                )
            }
        }
    }

    companion object {
        private fun WatchedItemWrapper.absoluteTime(context: Context) = localizedWatchAt(context, includeTimeZone = false)
    }
}

@Composable
private fun WatchedItemListItemImage(
    model: ImageModel?,
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
) {
    Surface(shape = MaterialTheme.shapes.small) {
        AsyncImage(
            with(LocalDensity.current) {
                model?.getCoilModel(width.roundToPx(), height.roundToPx())
            },
            modifier = Modifier
                .size(width, height)
                .clickable { onClick() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            fallback = rememberPlaceholderPainter(PlaceholdersDefaults.SHOW.icon, isError = false),
            error = rememberPlaceholderPainter(PlaceholdersDefaults.SHOW.icon, isError = true),
        )
    }
}
