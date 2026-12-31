package com.wearmp3.mobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wearmp3.mobile.R
import com.wearmp3.mobile.transfer.WatchNodeInfo
import com.wearmp3.shared.model.TransferProgress
import com.wearmp3.shared.model.TransferStatus
import com.wearmp3.shared.model.TransferTransport
import com.wearmp3.shared.transfer.TransferSessionState
import com.wearmp3.shared.transfer.TransferSourceItem

@Composable
fun SendToWatchTab(
    connectedNodes: List<WatchNodeInfo>,
    selectedItems: List<TransferSourceItem>,
    transferSession: TransferSessionState,
    isImporting: Boolean,
    onPickFilesClick: () -> Unit,
    onSendClick: () -> Unit,
    onCancelClick: () -> Unit,
    onRemoveItem: (String) -> Unit,
) {
    val activeNode = connectedNodes.firstOrNull()
    val hasProgress = transferSession.progressByFileId.isNotEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            WatchConnectionCard(
                activeNode = activeNode,
                showTransportChip = transferSession.isActive || hasProgress,
                activeTransport = transferSession.activeTransport,
                errorMessage = transferSession.errorMessage,
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onPickFilesClick,
                    enabled = !isImporting && !transferSession.isActive,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(stringResource(R.string.action_pick_mp3))
                }

                if (transferSession.isActive) {
                    OutlinedButton(
                        onClick = onCancelClick,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(stringResource(R.string.action_cancel))
                    }
                } else {
                    Button(
                        onClick = onSendClick,
                        enabled = activeNode != null && selectedItems.isNotEmpty() && !isImporting,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(stringResource(R.string.action_send_to_watch))
                    }
                }
            }
        }

        if (isImporting) {
            item {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        if (selectedItems.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AudioFile,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.empty_queue_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.empty_queue_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(items = selectedItems, key = { it.metadata.id }) { item ->
                SelectedAudioCard(
                    item = item,
                    progress = transferSession.progressByFileId[item.metadata.id],
                    canRemove = !transferSession.isActive,
                    onRemove = { onRemoveItem(item.metadata.id) },
                )
            }
        }
    }
}

@Composable
private fun WatchConnectionCard(
    activeNode: WatchNodeInfo?,
    showTransportChip: Boolean,
    activeTransport: TransferTransport,
    errorMessage: String?,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (activeNode != null) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Watch,
                    contentDescription = null,
                    tint = if (activeNode != null) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(28.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeNode?.displayName ?: stringResource(R.string.watch_not_connected),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            if (activeNode != null) {
                                R.string.watch_ready_subtitle
                            } else {
                                R.string.watch_disconnected_subtitle
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (showTransportChip) {
                Spacer(modifier = Modifier.height(10.dp))
                val isWifi = activeTransport == TransferTransport.WIFI_HTTP
                AssistChip(
                    onClick = {},
                    enabled = false,
                    label = {
                        Text(
                            stringResource(
                                if (isWifi) R.string.transport_wifi_fast else R.string.transport_bluetooth_fallback,
                            ),
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isWifi) Icons.Rounded.Wifi else Icons.Rounded.Bluetooth,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                )
            }

            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun SelectedAudioCard(
    item: TransferSourceItem,
    progress: TransferProgress?,
    canRemove: Boolean,
    onRemove: () -> Unit,
) {
    val meta = item.metadata
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = meta.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = buildString {
                        if (meta.artist.isNotBlank()) {
                            append(meta.artist)
                            append(" · ")
                        }
                        append(formatDurationMs(meta.durationMs))
                        append(" · ")
                        append(formatBytes(meta.sizeBytes))
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (canRemove) {
                    IconButton(onClick = onRemove) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_remove),
                        )
                    }
                }
            }

            if (progress != null) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val transportName = stringResource(
                        when (progress.transport) {
                            TransferTransport.WIFI_HTTP -> R.string.transport_wifi_short
                            TransferTransport.BLUETOOTH_CHANNEL -> R.string.transport_bluetooth_short
                        },
                    )
                    Text(
                        text = stringResource(
                            R.string.transfer_progress_line,
                            stringResource(statusLabelRes(progress.status)),
                            transportName,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (progress.status == TransferStatus.FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Text(
                        text = "${progress.percent}%",
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                if (!progress.errorMessage.isNullOrBlank() && progress.status == TransferStatus.FAILED) {
                    Text(
                        text = progress.errorMessage!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

private fun statusLabelRes(status: TransferStatus): Int = when (status) {
    TransferStatus.QUEUED -> R.string.transfer_status_queued
    TransferStatus.CONNECTING -> R.string.transfer_status_connecting
    TransferStatus.TRANSFERRING -> R.string.transfer_status_transferring
    TransferStatus.COMPLETED -> R.string.transfer_status_completed
    TransferStatus.FALLBACK_REQUESTED -> R.string.transfer_status_fallback
    TransferStatus.FAILED -> R.string.transfer_status_failed
    TransferStatus.CANCELLED -> R.string.transfer_status_cancelled
}
