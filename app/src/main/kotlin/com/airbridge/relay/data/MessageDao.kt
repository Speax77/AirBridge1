package com.airbridge.relay.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {

    @Insert
    suspend fun insert(entity: MessageEntity): Long

    @Query("SELECT * FROM messages WHERE status = 'PENDING' AND id > :afterId AND id <= :throughId AND (:testId IS NULL OR id = :testId AND type = 'test') ORDER BY id ASC LIMIT :limit")
    suspend fun pending(afterId: Long, throughId: Long, testId: Long?, limit: Int): List<MessageEntity>

    @Query("SELECT COALESCE(MAX(id), 0) FROM messages WHERE status = 'PENDING'")
    suspend fun lastPendingId(): Long

    @Query("SELECT COUNT(*) FROM messages WHERE status = 'PENDING'")
    suspend fun pendingCountNow(): Int

    @Query("SELECT COUNT(*) FROM messages WHERE status = 'SENT' AND sentAt >= :since")
    fun sentSince(since: Long): Flow<Int>

    @Query("UPDATE messages SET sentChannels = :channels WHERE id = :id")
    suspend fun checkpointChannels(id: Long, channels: String)

    @Query("SELECT * FROM messages ORDER BY createdAt DESC LIMIT :limit")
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

    @Query("DELETE FROM messages WHERE createdAt < :cutoff")
    suspend fun purge(cutoff: Long)

    @Query("DELETE FROM messages WHERE status != 'PENDING'")
    suspend fun clearFinished()

    @Query("DELETE FROM messages")
    suspend fun clear()
}
