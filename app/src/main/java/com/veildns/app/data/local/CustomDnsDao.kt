package com.veildns.app.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomDnsDao {
    @Query("SELECT * FROM custom_dns_providers ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<CustomDnsEntity>>

    @Query("SELECT * FROM custom_dns_providers ORDER BY createdAtMs DESC")
    suspend fun getAll(): List<CustomDnsEntity>

    @Query("SELECT * FROM custom_dns_providers WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CustomDnsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CustomDnsEntity)

    @Delete
    suspend fun delete(entity: CustomDnsEntity)

    @Query("DELETE FROM custom_dns_providers WHERE id = :id")
    suspend fun deleteById(id: String)
}
