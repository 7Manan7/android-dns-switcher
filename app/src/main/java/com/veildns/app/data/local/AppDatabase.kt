package com.veildns.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.veildns.app.data.model.QueryLogEntry

@Database(
    entities = [CustomDnsEntity::class, QueryLogEntry::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun customDnsDao(): CustomDnsDao
    abstract fun queryLogDao(): QueryLogDao
}
