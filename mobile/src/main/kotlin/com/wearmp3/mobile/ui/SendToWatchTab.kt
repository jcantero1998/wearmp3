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
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Send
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
                    Text("Seleccionar MP3")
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
                        Text("Cancelar")
                    }
                } else {
                    Button(
                        onClick = onSendClick,
                        enabled = activeNode != null && selectedItems.isNotEmpty() && !isImporting,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Enviar al reloj")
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
                            text = "Sin audios en cola",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Pulsa \"Seleccionar MP3\" o comparte audios desde Telegram, tu navegador o gestor de archivos.",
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
                        text = activeNode?.displayName ?: "Reloj no conectado",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (activeNode != null) {
                            "Listo para transferir por Wi-Fi local (con fallback Bluetooth)"
                        } else {
                            "Comprueba que WearMP3 esté instalado y vinculado en tu Pixel Watch"
                        },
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
                        Text(if (isWifi) "Wi-Fi (rápido)" else "Bluetooth (fallback)")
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
                            contentDescription = "Quitar",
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
                    val transportName = when (progress.transport) {
                        TransferTransport.WIFI_HTTP -> "Wi-Fi"
                        TransferTransport.BLUETOOTH_CHANNEL -> "Bluetooth"
                    }
                    Text(
                        text = "${statusLabel(progress.status)} · $transportName",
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

private fun statusLabel(status: TransferStatus): String = when (status) {
    TransferStatus.QUEUED -> "En cola"
    TransferStatus.CONNECTING -> "Conectando"
    TransferStatus.TRANSFERRING -> "Transfiriendo"
    TransferStatus.COMPLETED -> "Completado"
    TransferStatus.FALLBACK_REQUESTED -> "Cambiando a Bluetooth"
    TransferStatus.FAILED -> "Error"
    TransferStatus.CANCELLED -> "Cancelado"
}
