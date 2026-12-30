package com.wearmp3.mobile.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wearmp3.mobile.WearMp3MobileApplication
import com.wearmp3.mobile.data.AudioMetadataExtractor
import com.wearmp3.mobile.transfer.MobileDataLayerClient
import com.wearmp3.mobile.transfer.MobileFileTransferEngine
import com.wearmp3.mobile.transfer.WatchNodeInfo
import com.wearmp3.shared.model.WatchLibraryState
import com.wearmp3.shared.transfer.TransferSessionState
import com.wearmp3.shared.transfer.TransferSourceItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MobileViewModel(
    application: Application,
    private val dataLayerClient: MobileDataLayerClient,
    private val transferEngine: MobileFileTransferEngine,
    private val metadataExtractor: AudioMetadataExtractor,
) : AndroidViewModel(application) {

    val connectedNodes: StateFlow<List<WatchNodeInfo>> =
        dataLayerClient.observeConnectedWatchNodes()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = emptyList(),
            )

    val transferSession: StateFlow<TransferSessionState> = transferEngine.sessionState

    val watchLibrary: StateFlow<WatchLibraryState> =
        dataLayerClient.observeWatchLibraryState()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = WatchLibraryState(),
            )

    private val _selectedItems = MutableStateFlow<List<TransferSourceItem>>(emptyList())
    val selectedItems: StateFlow<List<TransferSourceItem>> = _selectedItems.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun importUris(uris: List<Uri>, persistPermission: Boolean) {
        if (uris.isEmpty()) return
        val contentResolver = getApplication<Application>().contentResolver
        viewModelScope.launch {
            _isImporting.value = true
            try {
                val imported = mutableListOf<TransferSourceItem>()
                for (uri in uris) {
                    if (persistPermission) {
                        runCatching {
                            contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION,
                            )
                        }
                    }
                    runCatching { metadataExtractor.extract(uri) }
                        .onSuccess(imported::add)
                }

                if (imported.isEmpty()) {
                    _statusMessage.value = "No se pudieron leer los archivos seleccionados."
                } else {
                    _selectedItems.update { current ->
                        val byId = LinkedHashMap<String, TransferSourceItem>()
                        current.forEach { byId[it.metadata.id] = it }
                        imported.forEach { byId[it.metadata.id] = it }
                        byId.values.toList()
                    }
                    val count = imported.size
                    _statusMessage.value = if (count == 1) {
                        "1 audio añadido a la cola."
                    } else {
                        "$count audios añadidos a la cola."
                    }
                }
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun removeSelectedItem(id: String) {
        _selectedItems.update { list -> list.filterNot { it.metadata.id == id } }
    }

    fun clearSelectedItems() {
        _selectedItems.value = emptyList()
    }

    fun sendSelectedToWatch() {
        val node = connectedNodes.value.firstOrNull()
        if (node == null) {
            _statusMessage.value = "Conecta tu Pixel Watch antes de enviar."
            return
        }
        val items = _selectedItems.value
        if (items.isEmpty()) {
            _statusMessage.value = "Selecciona al menos un archivo MP3."
            return
        }
        viewModelScope.launch {
            transferEngine.startTransfer(targetNodeId = node.id, items = items)
        }
    }

    fun cancelTransfer() {
        val node = connectedNodes.value.firstOrNull()
        viewModelScope.launch {
            transferEngine.cancelTransfer(targetNodeId = node?.id)
        }
    }

    fun deleteEpisodeOnWatch(episodeId: String) {
        val node = connectedNodes.value.firstOrNull()
        if (node == null) {
            _statusMessage.value = "Reloj no conectado para borrar el episodio."
            return
        }
        viewModelScope.launch {
            runCatching { dataLayerClient.requestDeleteEpisode(node.id, episodeId) }
                .onSuccess { _statusMessage.value = "Solicitud de borrado enviada al reloj." }
                .onFailure { _statusMessage.value = "Error enviando borrado: ${it.message}" }
        }
    }

    fun requestWatchLibrarySync() {
        val node = connectedNodes.value.firstOrNull()
        if (node == null) {
            _statusMessage.value = "Reloj no conectado."
            return
        }
        viewModelScope.launch {
            runCatching { dataLayerClient.requestLibrarySync(node.id) }
                .onSuccess { _statusMessage.value = "Sincronización solicitada." }
                .onFailure { _statusMessage.value = "No se pudo sincronizar: ${it.message}" }
        }
    }

    fun dismissStatusMessage() {
        _statusMessage.value = null
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as WearMp3MobileApplication
                MobileViewModel(
                    application = app,
                    dataLayerClient = app.container.dataLayerClient,
                    transferEngine = app.container.transferEngine,
                    metadataExtractor = AudioMetadataExtractor(app),
                )
            }
        }
    }
}
