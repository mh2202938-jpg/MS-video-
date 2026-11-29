package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        VideoRecordEntity::class,
        SubtitleSyncEntity::class,
        VideoFolderEntity::class,
        MusicPlaylistEntity::class,
        PlaylistTrackEntity::class,
        TransferHistoryEntity::class,
        DownloadedVideoEntity::class,
        TrackLyricsEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class MsPlayerDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao

    companion object {
        @Volatile
        private var INSTANCE: MsPlayerDatabase? = null

        fun getInstance(context: Context): MsPlayerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MsPlayerDatabase::class.java,
                    "ms_player.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
