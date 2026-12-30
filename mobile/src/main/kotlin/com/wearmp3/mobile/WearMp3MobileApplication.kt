package com.wearmp3.mobile

import android.app.Application
import android.content.Context
import com.wearmp3.mobile.transfer.MobileDataLayerClient
import com.wearmp3.mobile.transfer.MobileFileTransferEngine

class MobileAppContainer(context: Context) {
    val dataLayerClient: MobileDataLayerClient = MobileDataLayerClient(context)
    val transferEngine: MobileFileTransferEngine = MobileFileTransferEngine(
        context = context,
        dataLayerClient = dataLayerClient,
    )
}

class WearMp3MobileApplication : Application() {
    lateinit var container: MobileAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = MobileAppContainer(this)
    }

    companion object {
        fun from(context: Context): MobileAppContainer =
            (context.applicationContext as WearMp3MobileApplication).container
    }
}
