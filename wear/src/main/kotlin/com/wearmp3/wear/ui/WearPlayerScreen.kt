package com.wearmp3.wear.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.CompactButton
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.dialog.Alert
import androidx.wear.compose.material.dialog.Dialog
import com.google.android.horologist.annotations.ExperimentalHorologistApi
import com.google.android.horologist.audio.ui.VolumePositionIndicator
import com.google.android.horologist.audio.ui.VolumeViewModel
import com.google.android.horologist.audio.ui.components.actions.SetAudioOutputButton
import com.google.android.horologist.audio.ui.components.toAudioOutputUi
import com.google.android.horologist.audio.ui.volumeRotaryBehavior
import com.google.android.horologist.media.ui.components.PodcastControlButtons
import com.google.android.horologist.media.ui.components.controls.SeekButtonIncrement
import com.google.android.horologist.media.ui.components.display.TextMediaDisplay
import com.google.android.horologist.media.ui.screens.player.PlayerScreen
import com.google.android.horologist.media.ui.state.model.TrackPositionUiModel
import com.wearmp3.wear.R
import com.wearmp3.wear.playback.AudioOffloadController
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalHorologistApi::class)
@Composable
fun WearPlayerScreen(
    uiState: WearPlaybackUiState,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onSeekBack15s: () -> Unit,
    onSeekForward30s: () -> Unit,
    onCycleSpeed: () -> Unit,
    onDeleteEpisode: (String) -> Unit,
    onDeletedNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val volumeViewModel: VolumeViewModel = viewModel(factory = VolumeViewModel.Factory)
    val volumeUiState by volumeViewModel.volumeUiState.collectAsStateWithLifecycle()
    val audioOutput by volumeViewModel.audioOutput.collectAsStateWithLifecycle()
    val focusRequester = remember { FocusRequester() }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val speedLabel = AudioOffloadController.formatSpeed(uiState.playbackSpeed)
    val subtitle = buildString {
        append(formatRemainingTime(context, uiState.positionMs, uiState.durationMs))
        append(" · ")
        append(
            if (uiState.isAudioOffloadActive) {
                stringResource(R.string.label_offload)
            } else {
                speedLabel
            },
        )
    }

    val trackPositionUiModel = if (uiState.durationMs > 0L) {
        TrackPositionUiModel.Actual(
            percent = uiState.progressFraction,
            duration = uiState.durationMs.milliseconds,
            position = uiState.positionMs.milliseconds,
            shouldAnimate = uiState.isPlaying,
            isLoading = uiState.isBuffering,
        )
    } else {
        TrackPositionUiModel.Hidden
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .rotaryScrollable(
                behavior = volumeRotaryBehavior(
                    volumeUiStateProvider = { volumeUiState },
                    onRotaryVolumeInput = { volumeViewModel.setVolume(it) },
                ),
                focusRequester = focusRequester,
            )
            .focusable(),
    ) {
        PlayerScreen(
            mediaDisplay = {
                TextMediaDisplay(
                    title = uiState.title.ifBlank { stringResource(R.string.no_episode) },
                    subtitle = subtitle,
                )
            },
            controlButtons = {
                PodcastControlButtons(
                    onPlayButtonClick = onPlay,
                    onPauseButtonClick = onPause,
                    playPauseButtonEnabled = uiState.hasActiveMedia,
                    playing = uiState.isPlaying,
                    onSeekBackButtonClick = onSeekBack15s,
                    seekBackButtonEnabled = uiState.hasActiveMedia,
                    onSeekForwardButtonClick = onSeekForward30s,
                    seekForwardButtonEnabled = uiState.hasActiveMedia,
                    trackPositionUiModel = trackPositionUiModel,
                    seekBackButtonIncrement = SeekButtonIncrement.Known(15),
                    seekForwardButtonIncrement = SeekButtonIncrement.Thirty,
                )
            },
            buttons = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompactButton(
                        onClick = onCycleSpeed,
                        enabled = uiState.hasActiveMedia,
                        colors = ButtonDefaults.secondaryButtonColors(),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Text(
                            text = speedLabel,
                            style = MaterialTheme.typography.caption2,
                        )
                    }

                    SetAudioOutputButton(
                        onVolumeClick = { volumeViewModel.launchOutputSelection() },
                        volumeUiState = volumeUiState,
                        audioOutputUi = audioOutput.toAudioOutputUi(),
                        modifier = Modifier.size(36.dp),
                    )

                    CompactButton(
                        onClick = { showDeleteConfirm = true },
                        enabled = uiState.activeEpisodeId != null,
                        colors = ButtonDefaults.secondaryButtonColors(),
                        modifier = Modifier.height(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete_episode),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            },
        )

        VolumePositionIndicator(
            volumeUiState = { volumeUiState },
            displayIndicatorEvents = volumeViewModel.displayIndicatorEvents,
        )
    }

    Dialog(
        showDialog = showDeleteConfirm,
        onDismissRequest = { showDeleteConfirm = false },
    ) {
        Alert(
            title = {
                Text(
                    text = stringResource(R.string.dialog_delete_title),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.title3,
                )
            },
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 24.dp, bottom = 24.dp),
            negativeButton = {
                Button(
                    onClick = { showDeleteConfirm = false },
                    colors = ButtonDefaults.secondaryButtonColors(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                    )
                }
            },
            positiveButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        val id = uiState.activeEpisodeId
                        if (id != null) {
                            onDeleteEpisode(id)
                            onDeletedNavigateBack()
                        }
                    },
                    colors = ButtonDefaults.primaryButtonColors(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = stringResource(R.string.action_delete),
                    )
                }
            },
        ) {
            Text(
                text = uiState.title,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.body2,
                maxLines = 2,
            )
        }
    }
}
