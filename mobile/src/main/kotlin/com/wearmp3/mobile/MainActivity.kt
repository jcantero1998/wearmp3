package com.wearmp3.mobile

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.wearmp3.mobile.data.extractAudioUrisFromIntent
import com.wearmp3.mobile.permissions.MobileRuntimePermissions
import com.wearmp3.mobile.ui.MobileApp
import com.wearmp3.mobile.ui.MobileViewModel

class MainActivity : ComponentActivity() {
    private val viewModel: MobileViewModel by viewModels { MobileViewModel.Factory }
    private var missingPermissionsCount by mutableIntStateOf(0)

    private val openDocumentsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importUris(uris, persistPermission = true)
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        missingPermissionsCount = MobileRuntimePermissions.missingPermissions(this).size
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        missingPermissionsCount = MobileRuntimePermissions.missingPermissions(this).size
        handleIncomingShareIntent(intent)

        setContent {
            MobileApp(
                viewModel = viewModel,
                missingPermissionsCount = missingPermissionsCount,
                onRequestPermissions = {
                    val missing = MobileRuntimePermissions.missingPermissions(this)
                    if (missing.isNotEmpty()) {
                        permissionLauncher.launch(missing.toTypedArray())
                    }
                },
                onPickFilesClick = {
                    openDocumentsLauncher.launch(arrayOf("audio/mpeg", "audio/*"))
                },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        val uris = extractAudioUrisFromIntent(intent)
        if (uris.isNotEmpty()) {
            viewModel.importUris(uris, persistPermission = false)
        }
    }
}
