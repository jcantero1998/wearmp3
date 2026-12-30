package com.wearmp3.wear.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [EpisodeEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class WearDatabase : RoomDatabase() {
    abstract fun episodeDao(): EpisodeDao

    companion object {
        private const val DATABASE_NAME = "wearmp3.db"

        fun create(context: Context): WearDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                WearDatabase::class.java,
                DATABASE_NAME,
            ).build()
    }
}
