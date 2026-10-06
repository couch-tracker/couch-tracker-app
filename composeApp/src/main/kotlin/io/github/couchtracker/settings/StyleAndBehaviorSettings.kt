package io.github.couchtracker.settings

import androidx.annotation.StringRes
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.navigation.NavController
import io.github.couchtracker.R
import io.github.couchtracker.db.profile.externalids.ExternalEpisodeId
import io.github.couchtracker.db.profile.externalids.ExternalSeasonId
import io.github.couchtracker.model.sort.Sorter
import io.github.couchtracker.settings.StyleAndBehaviorSettings.UpNextSortOrderOption
import io.github.couchtracker.ui.screens.episodes.navigateToEpisode
import io.github.couchtracker.ui.screens.seasons.navigateToSeason
import io.github.couchtracker.utils.settings.LoadedSettings
import io.github.couchtracker.utils.settings.PreferencesSetting
import kotlinx.coroutines.flow.flowOf
import org.koin.core.component.KoinComponent
import java.util.Locale

object StyleAndBehaviorSettings : AbstractAppSettings(), KoinComponent {

    @Suppress("EnumNaming", "EnumEntryNameCase")
    enum class EpisodeNumberFormattingOption(
        private val template: String,
    ) {
        S01E02($$"S%1$02dE%2$02d"),
        sXXeYY($$"s%1$02de%2$02d"),
        XXxYY($$"%1$02dx%2$02d"),
        XxY($$"%1$dx%2$d"),
        ;

        fun format(seasonNumber: Int, episodeNumber: Int): String {
            return template.format(locale = Locale.ROOT, seasonNumber, episodeNumber)
        }
    }

    val EpisodeNumberFormatting = setting<EpisodeNumberFormattingOption>(
        key = "episodeNumberFormatting",
        default = EpisodeNumberFormattingOption.S01E02,
    )

    enum class OpenEpisodeBehaviorOption {
        HIGHLIGHT_IN_SEASON {
            override fun open(navController: NavController, seasonId: ExternalSeasonId?, episodeId: ExternalEpisodeId) {
                if (seasonId != null) {
                    navController.navigateToSeason(seasonId, episodeId)
                } else {
                    // If the seasonId is unknown, we fall back to just opening the episode
                    navController.navigateToEpisode(episodeId)
                }
            }
        },
        OPEN_EPISODE_DETAILS {
            override fun open(navController: NavController, seasonId: ExternalSeasonId?, episodeId: ExternalEpisodeId) {
                navController.navigateToEpisode(episodeId)
            }
        },
        ;

        abstract fun open(navController: NavController, seasonId: ExternalSeasonId?, episodeId: ExternalEpisodeId)
    }

    val OpenEpisodeBehavior = setting<OpenEpisodeBehaviorOption>(
        key = "openEpisodeBehavior",
        default = OpenEpisodeBehaviorOption.HIGHLIGHT_IN_SEASON,
    )

    enum class UpNextSortOrderOption(@StringRes val stringRes: Int) {
        LAST_WATCHED_FIRST(R.string.up_next_sort_option_last_watched_first),
        NEWEST_FIRST(R.string.up_next_sort_option_newest_first),
        OLDEST_FIRST(R.string.up_next_sort_option_oldest_first),
    }

    val UpNextEnableSuggestions = setting(
        key = booleanPreferencesKey("up-next-enable-suggestions"),
        default = flowOf(true),
    )
    val UpNextDivideAired = setting(
        key = booleanPreferencesKey("up-next-divide-aired"),
        default = flowOf(true),
    )
    val UpNextSortOrder = setting(
        key = "up-next-sort-order",
        default = UpNextSortOrderOption.LAST_WATCHED_FIRST,
    )

    val ShowsWatchlistSortOrder: PreferencesSetting<String, Sorter, Sorter> = jsonSetting(
        key = "shows-watchlist-sort-order",
        default = Sorter.Alphabetical() as Sorter,
    )

    val ShowsFollowingSortOrder: PreferencesSetting<String, Sorter, Sorter> = jsonSetting(
        key = "shows-following-sort-order",
        default = Sorter.Alphabetical() as Sorter,
    )

    val MoviesWatchlistSortOrder: PreferencesSetting<String, Sorter, Sorter> = jsonSetting(
        key = "movies-watchlist-sort-order",
        default = Sorter.Alphabetical() as Sorter,
    )
}

data class UpNextOptions(
    val enableSmartSuggestions: Boolean,
    val divideAired: Boolean,
    val sortOrder: UpNextSortOrderOption,
)

fun LoadedSettings<AppSettings>.upNextOptions(): UpNextOptions {
    val loaded = this
    return UpNextOptions(
        enableSmartSuggestions = loaded.get { StyleAndBehavior.UpNextEnableSuggestions }.current,
        divideAired = loaded.get { StyleAndBehavior.UpNextDivideAired }.current,
        sortOrder = loaded.get { StyleAndBehavior.UpNextSortOrder }.current,
    )
}
