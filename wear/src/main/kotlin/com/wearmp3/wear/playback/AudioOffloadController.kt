package com.wearmp3.wear.playback

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.util.UnstableApi
import kotlin.math.abs

/**
 * Enables Media3 Audio Offload at 1.0x playback speed for maximum battery efficiency
 * while running with GPS active, and disables it cleanly for variable speeds (1.2x, 1.5x).
 */
@OptIn(UnstableApi::class)
object AudioOffloadController {
    val SUPPORTED_SPEEDS: List<Float> = listOf(1.0f, 1.2f, 1.5f)

    fun isOffloadEnabledForSpeed(speed: Float): Boolean = abs(speed - 1.0f) < 0.01f

    fun nextSpeed(current: Float): Float {
        val index = SUPPORTED_SPEEDS.indexOfFirst { abs(it - current) < 0.01f }
        return if (index < 0) SUPPORTED_SPEEDS.first()
        else SUPPORTED_SPEEDS[(index + 1) % SUPPORTED_SPEEDS.size]
    }

    fun formatSpeed(speed: Float): String = when {
        abs(speed - 1.0f) < 0.01f -> "1.0x"
        abs(speed - 1.2f) < 0.01f -> "1.2x"
        abs(speed - 1.5f) < 0.01f -> "1.5x"
        else -> String.format("%.1fx", speed)
    }

    fun applyForSpeed(player: Player, speed: Float) {
        val enableOffload = isOffloadEnabledForSpeed(speed)
        val offloadPrefs = AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(
                if (enableOffload) {
                    AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED
                } else {
                    AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
                },
            )
            .setIsGaplessSupportRequired(false)
            .setIsSpeedChangeSupportRequired(false)
            .build()

        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setAudioOffloadPreferences(offloadPrefs)
            .build()
    }
}
