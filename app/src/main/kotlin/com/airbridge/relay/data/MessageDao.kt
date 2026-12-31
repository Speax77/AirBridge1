package com.airbridge.relay.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {

    @Insert
    suspend fun insert(entity: MessageEntity): Long

    @Query("SELECT * FROM messages WHERE status = 'PENDING' AND id > :afterId AND id <= :throughId AND (:onlyId IS NULL OR id = :onlyId) ORDER BY id ASC LIMIT :limit")
    suspend fun pending(afterId: Long, throughId: Long, onlyId: Long?, limit: Int): List<MessageEntity>

    @Query("SELECT COALESCE(MAX(id), 0) FROM messages WHERE status = 'PENDING'")
    suspend fun lastPendingId(): Long

    @Query("SELECT COUNT(*) FROM messages WHERE status = 'PENDING'")
    suspend fun pendingCountNow(): Int

    @Query("SELECT COALESCE((SELECT sent FROM daily_totals WHERE day = :day), 0)")
    fun sentToday(day: String): Flow<Int>

    @Query("INSERT OR REPLACE INTO daily_totals (day, sent) VALUES (:day, COALESCE((SELECT sent FROM daily_totals WHERE day = :day), 0) + 1)")
    suspend fun increment(day: String)

    @Query("DELETE FROM daily_totals WHERE day != :day")
    suspend fun forgetOtherDays(day: String)

    @Query("SELECT * FROM messages WHERE status != 'PENDING' ORDER BY createdAt DESC, id DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<MessageEntity>>

    @Query("SELECT COUNT(*) FROM messages WHERE status = 'PENDING'")
    fun pendingCount(): Flow<Int>

    @Query(
        "UPDATE messages SET status = :status, attempts = :attempts, lastError = :error, " +
            "sentAt = :sentAt, sentChannels = :sentChannels WHERE id = :id"
    )
    suspend fun updateResult(
        id: Long,
        status: String,
        attempts: Int,
        error: String?,
        sentAt: Long?,
        sentChannels: String
    )

    @Query("DELETE FROM messages WHERE status != 'PENDING' AND id NOT IN " +
        "(SELECT id FROM messages WHERE status != 'PENDING' ORDER BY createdAt DESC, id DESC LIMIT :limit)")
    suspend fun trimHistory(limit: Int)

    @Query("DELETE FROM messages WHERE status != 'PENDING'")
    suspend fun clearFinished()
}
