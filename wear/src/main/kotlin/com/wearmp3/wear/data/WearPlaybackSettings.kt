package com.wearmp3.wear.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class WearPlaybackSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    private val _autoDeleteOnComplete = MutableStateFlow(
        prefs.getBoolean(KEY_AUTO_DELETE_ON_COMPLETE, false),
    )
    val autoDeleteOnComplete: StateFlow<Boolean> = _autoDeleteOnComplete.asStateFlow()

    fun setAutoDeleteOnComplete(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_AUTO_DELETE_ON_COMPLETE, enabled) }
        _autoDeleteOnComplete.value = enabled
    }

    companion object {
        private const val PREFS_NAME = "wearmp3_settings"
        private const val KEY_AUTO_DELETE_ON_COMPLETE = "auto_delete_on_complete"
    }
}
