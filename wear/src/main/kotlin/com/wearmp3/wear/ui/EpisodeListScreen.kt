package com.wearmp3.wear.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Switch
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.ToggleChip
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import com.wearmp3.wear.R
import com.wearmp3.wear.data.EpisodeEntity

@Composable
fun EpisodeListScreen(
    episodes: List<EpisodeEntity>,
    playbackUiState: WearPlaybackUiState,
    autoDeleteOnComplete: Boolean,
    onEpisodeClick: (EpisodeEntity) -> Unit,
    onResumeActiveClick: () -> Unit,
    onToggleAutoDelete: (Boolean) -> Unit,
) {
    val listState = rememberScalingLazyListState()

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) },
    ) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(top = 28.dp, bottom = 36.dp, start = 10.dp, end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                ListHeader {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.title3,
                        color = MaterialTheme.colors.primary,
                    )
                }
            }

            if (playbackUiState.hasActiveMedia) {
                item {
                    Chip(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onResumeActiveClick,
                        label = {
                            Text(
                                text = stringResource(R.string.now_playing),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        secondaryLabel = {
                            Text(
                                text = playbackUiState.title.ifBlank {
                                    stringResource(R.string.return_to_player)
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = stringResource(R.string.now_playing),
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        colors = ChipDefaults.primaryChipColors(),
                    )
                }
            }

            if (episodes.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Podcasts,
                            contentDescription = null,
                            tint = MaterialTheme.colors.onSurfaceVariant,
                            modifier = Modifier.size(28.dp),
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.empty_episodes_title),
                            style = MaterialTheme.typography.title3,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.empty_episodes_body),
                            style = MaterialTheme.typography.caption2,
                            color = MaterialTheme.colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                items(items = episodes, key = { it.id }) { episode ->
                    EpisodeRowCard(
                        episode = episode,
                        isActive = playbackUiState.activeEpisodeId == episode.id,
                        onClick = { onEpisodeClick(episode) },
                    )
                }
            }

            item {
                ToggleChip(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    checked = autoDeleteOnComplete,
                    onCheckedChange = onToggleAutoDelete,
                    label = {
                        Text(
                            text = stringResource(R.string.auto_delete_toggle),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    toggleControl = {
                        Switch(checked = autoDeleteOnComplete)
                    },
                )
            }
        }
    }
}

@Composable
private fun EpisodeRowCard(
    episode: EpisodeEntity,
    isActive: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val progressFraction = if (episode.durationMs > 0L) {
        (episode.positionMs.toFloat() / episode.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val containerColor = if (isActive) {
        MaterialTheme.colors.surface.copy(alpha = 0.95f)
    } else {
        MaterialTheme.colors.surface
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = episode.title,
                style = MaterialTheme.typography.button,
                color = if (isActive) MaterialTheme.colors.primary else MaterialTheme.colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (episode.isCompleted) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = stringResource(R.string.episode_completed),
                    tint = MaterialTheme.colors.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(3.dp))

        val remainingLabel = if (episode.isCompleted) {
            stringResource(R.string.episode_completed)
        } else {
            formatRemainingTime(context, episode.positionMs, episode.durationMs)
        }
        val subtitle = buildString {
            append(remainingLabel)
            if (episode.artist.isNotBlank()) {
                append(" · ")
                append(episode.artist)
            }
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.caption3,
            color = MaterialTheme.colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.16f)),
        ) {
            if (progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction)
                        .fillMaxHeight()
                        .background(MaterialTheme.colors.primary),
                )
            }
        }
    }
}

fun formatRemainingTime(context: Context, positionMs: Long, durationMs: Long): String {
    if (durationMs <= 0L) return context.getString(R.string.duration_unknown_min)
    val remainingMs = (durationMs - positionMs).coerceAtLeast(0L)
    val totalSeconds = remainingMs / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return when {
        hours > 0L -> context.getString(R.string.remaining_hours_mins, hours, minutes)
        minutes > 0L -> context.getString(R.string.remaining_mins, minutes)
        else -> context.getString(R.string.remaining_secs, seconds)
    }
}
