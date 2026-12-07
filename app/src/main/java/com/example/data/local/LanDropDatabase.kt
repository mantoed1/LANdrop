package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [TransferHistoryEntity::class, TrustedDeviceEntity::class],
    version = 1,
    exportSchema = false
)
abstract class LanDropDatabase : RoomDatabase() {
    abstract fun transferHistoryDao(): TransferHistoryDao
    abstract fun trustedDeviceDao(): TrustedDeviceDao

    companion object {
        @Volatile
        private var INSTANCE: LanDropDatabase? = null

        fun getInstance(context: Context): LanDropDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LanDropDatabase::class.java,
                    "landrop_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
