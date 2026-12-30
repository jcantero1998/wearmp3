package com.wearmp3.wear

import android.app.Application
import android.content.Context
import com.wearmp3.shared.model.EpisodeMetadata
import com.wearmp3.wear.data.EpisodeEntity
import com.wearmp3.wear.data.EpisodeRepository
import com.wearmp3.wear.data.WearDatabase
import com.wearmp3.wear.data.WearPlaybackSettings
import com.wearmp3.wear.transfer.AndroidWifiNetworkProvider
import com.wearmp3.wear.transfer.ChannelStreamHandoff
import com.wearmp3.wear.transfer.OkHttpEpisodeDownloader
import com.wearmp3.wear.transfer.PlayServicesWatchControlPlane
import com.wearmp3.wear.transfer.ReceivedEpisodeStore
import com.wearmp3.wear.transfer.WatchLibraryPublisher
import com.wearmp3.wear.transfer.WatchTransferCoordinator
import java.io.File

class WearAppContainer(context: Context) {
    val database: WearDatabase = WearDatabase.create(context)
    val settings: WearPlaybackSettings = WearPlaybackSettings(context)
    val episodeRepository: EpisodeRepository = EpisodeRepository(
        context = context,
        dao = database.episodeDao(),
        settings = settings,
    )
    val libraryPublisher: WatchLibraryPublisher = WatchLibraryPublisher(
        context = context,
        repository = episodeRepository,
    )
    val channelStreamHandoff: ChannelStreamHandoff = ChannelStreamHandoff()

    private val receivedEpisodeStore: ReceivedEpisodeStore = object : ReceivedEpisodeStore {
        override val episodesDir: File
            get() = episodeRepository.episodesDir

        override fun tempEpisodeFile(id: String): File = episodeRepository.tempEpisodeFile(id)

        override fun episodeFile(id: String): File = episodeRepository.episodeFile(id)

        override suspend fun saveCompletedEpisode(
            metadata: EpisodeMetadata,
            finalFile: File,
            sizeBytes: Long,
        ) {
            val existing = episodeRepository.getEpisode(metadata.id)
            episodeRepository.upsertEpisode(
                EpisodeEntity(
                    id = metadata.id,
                    title = metadata.title,
                    artist = metadata.artist,
                    filePath = finalFile.absolutePath,
                    durationMs = metadata.durationMs,
                    positionMs = existing?.positionMs ?: 0L,
                    playbackSpeed = existing?.playbackSpeed ?: 1.0f,
                    sizeBytes = sizeBytes,
                    addedAt = existing?.addedAt ?: System.currentTimeMillis(),
                    isCompleted = existing?.isCompleted ?: false,
                ),
            )
        }

        override suspend fun publishLibraryState() {
            libraryPublisher.publishNow()
        }
    }

    val transferCoordinator: WatchTransferCoordinator = WatchTransferCoordinator(
        store = receivedEpisodeStore,
        wifiNetworkProvider = AndroidWifiNetworkProvider(context),
        httpDownloader = OkHttpEpisodeDownloader(),
        controlPlane = PlayServicesWatchControlPlane(context),
    )

    init {
        episodeRepository.onLibraryChanged = {
            libraryPublisher.schedulePublish()
        }
    }
}

class WearMp3Application : Application() {
    lateinit var container: WearAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = WearAppContainer(this)
    }

    companion object {
        fun from(context: Context): WearAppContainer =
            (context.applicationContext as WearMp3Application).container
    }
}
