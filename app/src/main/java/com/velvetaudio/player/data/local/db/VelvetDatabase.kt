package com.velvetaudio.player.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        SongEntity::class,
        PlaylistEntity::class,
        PlaylistSongCrossRef::class,
        LyricsEntity::class,
        SearchHistoryEntity::class,
        ListeningSessionEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class VelvetDatabase : RoomDatabase() {
    abstract fun dao(): VelvetDao

    companion object {
        @Volatile
        private var instance: VelvetDatabase? = null

        fun getInstance(context: Context): VelvetDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    VelvetDatabase::class.java,
                    "velvetaudio.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
