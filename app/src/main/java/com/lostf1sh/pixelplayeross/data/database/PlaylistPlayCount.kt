package com.lostf1sh.pixelplayeross.data.database

import androidx.room.ColumnInfo
import androidx.room.Entity

/** Only overrides are stored. Folder playlists use the same keys as saved playlists. */
@Entity(tableName = "playlist_play_counts", primaryKeys = ["playlist_id", "song_id"])
data class PlaylistPlayCount(
    @ColumnInfo(name = "playlist_id") val playlistId: String,
    @ColumnInfo(name = "song_id") val songId: String,
    @ColumnInfo(name = "play_count") val count: Int,
)
