package com.wearmp3.mobile.permissions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.wearmp3.shared.WearPermissions

object MobileRuntimePermissions {
    fun requiredPermissions(sdkInt: Int = Build.VERSION.SDK_INT): List<String> = buildList {
        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (sdkInt >= WearPermissions.SDK_INT_ANDROID_17) {
            add(WearPermissions.ACCESS_LOCAL_NETWORK)
        }
    }

    fun missingPermissions(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): List<String> = requiredPermissions(sdkInt).filter { permission ->
        ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
    }
}
