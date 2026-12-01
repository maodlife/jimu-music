package com.lostf1sh.pixelplayeross.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * DAO for song engagement statistics.
 * Provides efficient database operations for tracking play counts and durations.
 */
@Dao
interface EngagementDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEngagement(engagement: SongEngagementEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEngagements(engagements: List<SongEngagementEntity>)

    @Query("SELECT * FROM song_engagements WHERE song_id = :songId")
    suspend fun getEngagement(songId: String): SongEngagementEntity?

    @Query("SELECT * FROM song_engagements")
    suspend fun getAllEngagements(): List<SongEngagementEntity>

    @Query("SELECT * FROM song_engagements")
    fun getAllEngagementsFlow(): Flow<List<SongEngagementEntity>>

    @Query("SELECT play_count FROM song_engagements WHERE song_id = :songId")
    suspend fun getPlayCount(songId: String): Int?

    @Query("DELETE FROM song_engagements WHERE song_id = :songId")
    suspend fun deleteEngagement(songId: String)

    @Query("DELETE FROM song_engagements WHERE song_id NOT IN (SELECT CAST(id AS TEXT) FROM songs)")
    suspend fun deleteOrphanedEngagements()

    @Query("DELETE FROM song_engagements")
    suspend fun clearAllEngagements()

    @Query("""
        UPDATE song_engagements SET
            play_count = play_count + 1,
            total_play_duration_ms = total_play_duration_ms + :durationMs,
            last_played_timestamp = :timestamp
        WHERE song_id = :songId
    """)
    suspend fun incrementRecordedPlay(songId: String, durationMs: Long, timestamp: Long): Int

    @Transaction
    suspend fun recordPlay(songId: String, durationMs: Long, timestamp: Long) {
        if (incrementRecordedPlay(songId, durationMs, timestamp) == 0) {
            upsertEngagement(SongEngagementEntity(
                songId = songId,
                playCount = 1,
                totalPlayDurationMs = durationMs,
                lastPlayedTimestamp = timestamp,
            ))
        }
    }

    /**
     * Get top songs by play count for quick access.
     */
    @Query("SELECT * FROM song_engagements ORDER BY play_count DESC LIMIT :limit")
    suspend fun getTopPlayedSongs(limit: Int): List<SongEngagementEntity>

    /**
     * Get recently played songs ordered by last played timestamp.
     */
    @Query("SELECT * FROM song_engagements WHERE last_played_timestamp > 0 ORDER BY last_played_timestamp DESC LIMIT :limit")
    suspend fun getRecentlyPlayedSongs(limit: Int): List<SongEngagementEntity>

    @Transaction
    suspend fun replaceAll(engagements: List<SongEngagementEntity>) {
        clearAllEngagements()
        if (engagements.isNotEmpty()) upsertEngagements(engagements)
    }
}
