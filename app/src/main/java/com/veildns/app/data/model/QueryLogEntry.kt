package com.veildns.app.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "query_logs")
data class QueryLogEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val domain: String,
    val queryType: String,
    val providerName: String,
    val latencyMs: Long,
    val timestampMs: Long,
    val status: String,
)
