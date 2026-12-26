package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.example.data.model.ChannelStatus
import com.example.data.model.SecurityLevel

class MinhaTvConverters {
    @TypeConverter
    fun fromStatus(status: ChannelStatus): String = status.name

    @TypeConverter
    fun toStatus(raw: String): ChannelStatus =
        runCatching { ChannelStatus.valueOf(raw) }.getOrDefault(ChannelStatus.UNCHECKED)

    @TypeConverter
    fun fromSecurity(level: SecurityLevel): String = level.name

    @TypeConverter
    fun toSecurity(raw: String): SecurityLevel =
        runCatching { SecurityLevel.valueOf(raw) }.getOrDefault(SecurityLevel.SAFE)
}

@Database(
    entities = [
        PlaylistSourceEntity::class,
        ChannelEntity::class,
        CustomPlaylistEntity::class,
        CustomPlaylistEntryEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
@TypeConverters(MinhaTvConverters::class)
abstract class MinhaTvDatabase : RoomDatabase() {
    abstract fun minhaTvDao(): MinhaTvDao

    companion object {
        @Volatile
        private var INSTANCE: MinhaTvDatabase? = null

        fun getInstance(context: Context): MinhaTvDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MinhaTvDatabase::class.java,
                    "minha_tv.db",
                ).build().also { INSTANCE = it }
            }
    }
}
