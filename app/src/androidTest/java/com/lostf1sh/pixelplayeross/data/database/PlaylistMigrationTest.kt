package com.lostf1sh.pixelplayeross.data.database

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import java.io.IOException
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaylistMigrationTest {

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        instrumentation = InstrumentationRegistry.getInstrumentation(),
        databaseClass = PixelPlayerDatabase::class.java,
    )

    @Test
    @Throws(IOException::class)
    fun migrationFromFiveToSixPreservesRowsAndAllowsRepeatedSongs() {
        migrationHelper.createDatabase(DATABASE_NAME, 5).apply {
            execSQL(
                "INSERT INTO playlist_songs (playlist_id, song_id, sort_order) VALUES " +
                    "('playlist-1', 'intro', 4), ('playlist-2', 'solo', 9), " +
                    "('playlist-1', 'chorus', 4), ('playlist-1', 'outro', 7)"
            )
            close()
        }

        migrationHelper.runMigrationsAndValidate(
            name = DATABASE_NAME,
            version = 6,
            validateDroppedTables = true,
            MIGRATION_5_6,
        ).use { database ->
            database.execSQL(
                "INSERT INTO playlist_songs (playlist_id, song_id, sort_order) " +
                    "VALUES ('playlist-1', 'chorus', 3)"
            )

            assertThat(database.playlistSongIds("playlist-1"))
                .containsExactly("intro", "chorus", "outro", "chorus")
                .inOrder()
            database.query("SELECT sort_order FROM playlist_songs WHERE playlist_id = 'playlist-2'").use { rows ->
                assertThat(rows.moveToFirst()).isTrue()
                assertThat(rows.getInt(0)).isEqualTo(0)
            }
        }
    }

    private fun SupportSQLiteDatabase.playlistSongIds(playlistId: String): List<String> {
        return query(
            "SELECT song_id FROM playlist_songs WHERE playlist_id = ? ORDER BY sort_order",
            arrayOf(playlistId),
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(cursor.getString(0))
            }
        }
    }

    @Test
    fun migrationFromSixToSevenKeepsOldPlaylistOrderAndDefaultsToOnePlay() {
        migrationHelper.createDatabase(DATABASE_NAME, 6).use { db ->
            db.execSQL("INSERT INTO playlist_songs VALUES ('old-mix', 'a', 0), ('old-mix', 'b', 1)")
        }
        migrationHelper.runMigrationsAndValidate(DATABASE_NAME, 7, true, MIGRATION_6_7).use { db ->
            val sql = """SELECT s.song_id, COALESCE(c.play_count, 1) FROM playlist_songs AS s
                LEFT JOIN playlist_play_counts AS c USING(playlist_id, song_id)
                WHERE s.playlist_id = 'old-mix' ORDER BY s.sort_order"""
            db.query(sql).use { rows ->
                val plays = buildList { while (rows.moveToNext()) add(rows.getString(0) to rows.getInt(1)) }
                assertThat(plays).containsExactly("a" to 1, "b" to 1).inOrder()
            }
        }
    }

    private companion object {
        const val DATABASE_NAME = "playlist-migration-test"
    }
}
