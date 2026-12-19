package io.clipvault.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ClipListEntity::class,
        ClipItemEntity::class,
        ClipChunkEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class ClipVaultDatabase : RoomDatabase() {
    abstract fun clipDao(): ClipDao

    companion object {
        const val DB_NAME = "clipvault.db"

        fun build(context: Context): ClipVaultDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                ClipVaultDatabase::class.java,
                DB_NAME
            )
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
        }
    }
}
