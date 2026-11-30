package com.lostf1sh.pixelplayeross.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface LocalPlaylistDao {
    @Transaction
    @Query("SELECT * FROM playlists ORDER BY last_modified DESC")
    fun observePlaylistsWithSongs(): Flow<List<PlaylistWithSongsEntity>>

    @Transaction
    @Query("SELECT * FROM playlists WHERE id = :playlistId LIMIT 1")
    fun observePlaylistWithSongs(playlistId: String): Flow<PlaylistWithSongsEntity?>

    @Query("SELECT * FROM playlist_songs WHERE playlist_id = :playlistId ORDER BY sort_order ASC")
    fun observePlaylistSongs(playlistId: String): Flow<List<PlaylistSongEntity>>

    @Query("SELECT * FROM playlist_play_counts")
    fun observeAllPlayCounts(): Flow<List<PlaylistPlayCount>>

    @Query("SELECT * FROM playlist_play_counts WHERE playlist_id = :playlistId")
    fun observePlayCounts(playlistId: String): Flow<List<PlaylistPlayCount>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlayCount(row: PlaylistPlayCount): Long

    @Query("UPDATE playlist_play_counts SET play_count = MIN(play_count + 1, 2147483647) WHERE playlist_id = :playlistId AND song_id = :songId")
    suspend fun incrementExistingCount(playlistId: String, songId: String)

    @Transaction
    suspend fun incrementPlayCount(playlistId: String, songId: String) {
        if (insertPlayCount(PlaylistPlayCount(playlistId, songId, 2)) == -1L) {
            incrementExistingCount(playlistId, songId)
        }
    }

    @Query("DELETE FROM playlist_play_counts WHERE playlist_id = :playlistId AND song_id = :songId")
    suspend fun resetPlayCount(playlistId: String, songId: String)

    @Query("DELETE FROM playlist_play_counts WHERE playlist_id = :playlistId AND song_id NOT IN (SELECT song_id FROM playlist_songs WHERE playlist_id = :playlistId)")
    suspend fun prunePlayCounts(playlistId: String)

    @Query("DELETE FROM playlist_play_counts WHERE playlist_id IN (SELECT id FROM playlists)")
    suspend fun clearSavedPlaylistCounts()

    @Query("SELECT * FROM playlists WHERE id = :playlistId LIMIT 1")
    suspend fun getPlaylistById(playlistId: String): PlaylistEntity?

    @Query("SELECT COUNT(*) FROM playlists")
    suspend fun getPlaylistCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(entity: PlaylistEntity)

    @Update
    suspend fun updatePlaylist(entity: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylistRow(playlistId: String)

    @Transaction
    suspend fun deletePlaylist(playlistId: String) {
        clearPlaylistSongs(playlistId)
        prunePlayCounts(playlistId)
        deletePlaylistRow(playlistId)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylistSongs(entities: List<PlaylistSongEntity>)

    @Query("DELETE FROM playlist_songs WHERE playlist_id = :playlistId")
    suspend fun clearPlaylistSongs(playlistId: String)

    @Query("DELETE FROM playlist_songs")
    suspend fun clearAllPlaylistSongs()

    @Query("DELETE FROM playlists")
    suspend fun clearAllPlaylists()

    @Transaction
    suspend fun replacePlaylistSongs(playlistId: String, songIds: List<String>) {
        clearPlaylistSongs(playlistId)
        val rows = songIds.mapIndexed { index, songId ->
            PlaylistSongEntity(
                playlistId = playlistId,
                songId = songId,
                sortOrder = index
            )
        }
        upsertPlaylistSongs(rows)
        prunePlayCounts(playlistId)
    }

    /**
     * [replacePlaylistSongs], but only while the playlist still exists, so a playlist deleted
     * meanwhile doesn't get song rows back. The playlist row itself is left as it is.
     *
     * @return whether the playlist exists and its songs were replaced.
     */
    @Transaction
    suspend fun replaceSongsOfExistingPlaylist(
        playlistId: String,
        songIds: List<String>,
        restoredCounts: List<PlaylistPlayCount> = emptyList(),
    ): Boolean {
        if (getPlaylistById(playlistId) == null) return false
        replacePlaylistSongs(playlistId, songIds)
        restoredCounts.forEach { insertPlayCount(it) }
        return true
    }

    @Transaction
    suspend fun replaceAllPlaylistsTransactional(
        playlists: List<Pair<PlaylistEntity, List<String>>>,
        restoredCounts: List<PlaylistPlayCount> = emptyList(),
    ) {
        clearSavedPlaylistCounts()
        clearAllPlaylistSongs()
        clearAllPlaylists()
        playlists.forEach { (entity, songIds) ->
            upsertPlaylist(entity)
            replacePlaylistSongs(entity.id, songIds)
        }
        restoredCounts.forEach { insertPlayCount(it) }
    }
}
