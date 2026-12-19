package com.veildns.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.veildns.app.data.model.QueryLogEntry
import kotlinx.coroutines.flow.Flow

@Dao
interface QueryLogDao {
    @Query("SELECT * FROM query_logs ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 200): Flow<List<QueryLogEntry>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: QueryLogEntry)

    @Query("DELETE FROM query_logs")
    suspend fun clearAll()

    @Query("DELETE FROM query_logs WHERE id NOT IN (SELECT id FROM query_logs ORDER BY timestampMs DESC LIMIT :keepCount)")
    suspend fun trimTo(keepCount: Int = 500)
}
