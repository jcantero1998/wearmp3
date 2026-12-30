package com.wearmp3.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController

private val WearMp3Colors = Colors(
    primary = Color(0xFF4CE0B3),
    primaryVariant = Color(0xFF1F9D79),
    secondary = Color(0xFFB7F07A),
    secondaryVariant = Color(0xFF7BB844),
    background = Color.Black,
    surface = Color(0xFF1C2024),
    error = Color(0xFFFF6B6B),
    onPrimary = Color.Black,
    onSecondary = Color.Black,
    onBackground = Color.White,
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFFB0B8C1),
    onError = Color.Black,
)

private object WearRoutes {
    const val LIBRARY = "library"
    const val PLAYER = "player"
}

@Composable
fun WearMp3App(
    viewModel: WearPlayerViewModel = viewModel(factory = WearPlayerViewModel.Factory),
) {
    MaterialTheme(colors = WearMp3Colors) {
        val navController = rememberSwipeDismissableNavController()
        val episodes by viewModel.episodes.collectAsStateWithLifecycle()
        val playbackUiState by viewModel.uiState.collectAsStateWithLifecycle()
        val autoDeleteOnComplete by viewModel.autoDeleteOnComplete.collectAsStateWithLifecycle()

        SwipeDismissableNavHost(
            navController = navController,
            startDestination = WearRoutes.LIBRARY,
        ) {
            composable(WearRoutes.LIBRARY) {
                EpisodeListScreen(
                    episodes = episodes,
                    playbackUiState = playbackUiState,
                    autoDeleteOnComplete = autoDeleteOnComplete,
                    onEpisodeClick = { episode ->
                        viewModel.playEpisode(episode)
                        navController.navigate(WearRoutes.PLAYER)
                    },
                    onResumeActiveClick = {
                        navController.navigate(WearRoutes.PLAYER)
                    },
                    onToggleAutoDelete = viewModel::setAutoDeleteOnComplete,
                )
            }
            composable(WearRoutes.PLAYER) {
                WearPlayerScreen(
                    uiState = playbackUiState,
                    onPlay = viewModel::play,
                    onPause = viewModel::pause,
                    onSeekBack15s = viewModel::seekBack15s,
                    onSeekForward30s = viewModel::seekForward30s,
                    onCycleSpeed = viewModel::cyclePlaybackSpeed,
                    onDeleteEpisode = viewModel::deleteEpisode,
                    onDeletedNavigateBack = {
                        navController.popBackStack()
                    },
                )
            }
        }
    }
}
