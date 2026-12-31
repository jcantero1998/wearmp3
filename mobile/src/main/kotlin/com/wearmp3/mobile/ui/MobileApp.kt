package com.wearmp3.mobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.SendToMobile
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wearmp3.mobile.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileApp(
    viewModel: MobileViewModel,
    missingPermissionsCount: Int,
    onRequestPermissions: () -> Unit,
    onPickFilesClick: () -> Unit,
) {
    val connectedNodes by viewModel.connectedNodes.collectAsStateWithLifecycle()
    val selectedItems by viewModel.selectedItems.collectAsStateWithLifecycle()
    val transferSession by viewModel.transferSession.collectAsStateWithLifecycle()
    val watchLibrary by viewModel.watchLibrary.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissStatusMessage()
    }

    MaterialTheme {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.app_name)) },
                    actions = {
                        val connected = connectedNodes.isNotEmpty()
                        Text(
                            text = stringResource(
                                if (connected) R.string.status_connected else R.string.status_disconnected,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (connected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(end = 16.dp),
                        )
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.AutoMirrored.Rounded.SendToMobile, contentDescription = null) },
                        label = { Text(stringResource(R.string.tab_send_to_watch)) },
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Rounded.Watch, contentDescription = null) },
                        label = { Text(stringResource(R.string.tab_on_watch)) },
                    )
                }
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (missingPermissionsCount > 0) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.permissions_pending_message),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onRequestPermissions) {
                                Text(stringResource(R.string.action_grant))
                            }
                        }
                    }
                }

                if (selectedTab == 0) {
                    SendToWatchTab(
                        connectedNodes = connectedNodes,
                        selectedItems = selectedItems,
                        transferSession = transferSession,
                        isImporting = isImporting,
                        onPickFilesClick = onPickFilesClick,
                        onSendClick = viewModel::sendSelectedToWatch,
                        onCancelClick = viewModel::cancelTransfer,
                        onRemoveItem = viewModel::removeSelectedItem,
                    )
                } else {
                    OnWatchTab(
                        watchLibrary = watchLibrary,
                        isWatchConnected = connectedNodes.isNotEmpty(),
                        onSyncClick = viewModel::requestWatchLibrarySync,
                        onDeleteEpisode = viewModel::deleteEpisodeOnWatch,
                    )
                }
            }
        }
    }
}
