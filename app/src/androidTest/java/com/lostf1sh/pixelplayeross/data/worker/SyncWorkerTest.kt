package com.lostf1sh.pixelplayeross.data.worker

import android.Manifest
import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.google.common.truth.Truth.assertThat
import com.lostf1sh.pixelplayeross.data.database.MusicDao
import com.lostf1sh.pixelplayeross.data.database.PixelPlayerDatabase
import com.lostf1sh.pixelplayeross.data.preferences.UserPreferencesRepository
import com.lostf1sh.pixelplayeross.data.service.PlaybackActivityTracker
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class SyncWorkerTest {

    @get:Rule
    val mediaReadPermissionRule: GrantPermissionRule = GrantPermissionRule.grant(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    )

    private lateinit var context: Context
    private lateinit var database: PixelPlayerDatabase
    private lateinit var musicDao: MusicDao
    private lateinit var preferences: UserPreferencesRepository

    private inner class TestSyncWorkerFactory(
        private val tracker: LocalLibraryChangeTracker = LocalLibraryChangeTracker()
    ) : WorkerFactory() {
        override fun createWorker(
            appContext: Context,
            workerClassName: String,
            workerParameters: WorkerParameters
        ): ListenableWorker? {
            return if (workerClassName == SyncWorker::class.java.name) {
                val services = EntryPointAccessors.fromApplication(
                    appContext.applicationContext, LocalScanTestDependencies::class.java,
                )
                SyncWorker(
                    appContext = appContext,
                    workerParams = workerParameters,
                    musicDao = musicDao,
                    userPreferencesRepository = preferences,
                    lyricsRepository = services.lyricsRepository(),
                    cloudSyncCoordinator = services.cloudSyncCoordinator(),
                    artistImageRepository = services.artistImageRepository(),
                    localLibraryChangeTracker = tracker
                )
            } else {
                null
            }
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PixelPlayerDatabase::class.java)
            .addCallback(PixelPlayerDatabase.createRuntimeArtifactsCallback())
            .allowMainThreadQueries()
            .build()
        musicDao = database.musicDao()
        preferences = UserPreferencesRepository(MemoryPreferences(), Json)
        runBlocking {
            preferences.setExtractArtistsFromTitle(false)
            preferences.clearArtistSettingsRescanRequired()
            preferences.setMinSongDuration(10_000)
            preferences.setMetadataCharsetRepairVersion(SyncWorker.CURRENT_METADATA_CHARSET_REPAIR_VERSION)
        }
    }

    @After
    @Throws(IOException::class)
    fun tearDown() {
        PlaybackActivityTracker.setPlaybackActive(false)
        database.close()
    }

    private fun createMockSongCursor(): MatrixCursor {
        val cursor = MatrixCursor(arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ARTIST_ID, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.ALBUM_ARTIST, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.MIME_TYPE, MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.DATE_MODIFIED
        ))
        cursor.addRow(arrayOf<Any?>(1L, "Test Song 1", "Test Artist 1", 101L, "Test Album 1", 201L, null, 180000L, "/sdcard/Music/song1.mp3", "audio/mpeg", 1, 2024, 100L, 101L))
        cursor.addRow(arrayOf<Any?>(2L, "Test Song 2", "Test Artist 2", 102L, "Test Album 2", 202L, null, 240000L, "/sdcard/Music/song2.mp3", "audio/mpeg", 2, 2024, 100L, 101L))
        return cursor
    }

    private fun createMockAlbumCursor(): MatrixCursor {
        val cursor = MatrixCursor(arrayOf(
            MediaStore.Audio.Albums._ID, MediaStore.Audio.Albums.ALBUM, MediaStore.Audio.Albums.ARTIST
        ))
        cursor.addRow(arrayOf<Any>(201L, "Test Album 1", "Test Artist 1"))
        cursor.addRow(arrayOf<Any>(202L, "Test Album 2", "Test Artist 2"))
        return cursor
    }

    private fun createMockArtistCursor(): MatrixCursor {
         val cursor = MatrixCursor(arrayOf(
            MediaStore.Audio.Artists._ID, MediaStore.Audio.Artists.ARTIST
        ))
        cursor.addRow(arrayOf<Any>(101L, "Test Artist 1"))
        cursor.addRow(arrayOf<Any>(102L, "Test Artist 2"))
        return cursor
    }

    private fun createMockGenreCursor(): MatrixCursor {
        return MatrixCursor(arrayOf(MediaStore.Audio.GenresColumns.NAME))
    }

    @Test
    fun testSyncWorker_success_whenMediaStoreHasData() = runBlocking {
        val testContext = mediaContext { uri, _, _, _ ->
            when (uri.toString()) {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI.toString() -> createMockSongCursor()
                MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI.toString() -> createMockAlbumCursor()
                MediaStore.Audio.Artists.EXTERNAL_CONTENT_URI.toString() -> createMockArtistCursor()
                else -> createMockGenreCursor()
            }
        }

        val worker = TestListenableWorkerBuilder<SyncWorker>(testContext)
            .setWorkerFactory(TestSyncWorkerFactory())
            .setInputData(workDataOf(SyncWorker.INPUT_RUN_MAINTENANCE to false))
            .build()

        val result = worker.doWork()
        assertSuccessfulSongCount(result, expectedCount = 2)

        val songsInDb = musicDao.getSongs(emptyList(), false).first()
        assertThat(songsInDb).hasSize(2)
        assertThat(songsInDb.find { it.id == 1L }?.title).isEqualTo("Test Song 1")

        val albumsInDb = musicDao.getAlbums(emptyList(), false, 0, 1).first()
        assertThat(albumsInDb).hasSize(2)
        assertThat(albumsInDb.find { it.id == 201L }?.title).isEqualTo("Test Album 1")

        val artistsInDb = musicDao.getArtists(emptyList(), false).first()
        assertThat(artistsInDb).hasSize(2)
        assertThat(artistsInDb.map { it.name })
            .containsExactly("Test Artist 1", "Test Artist 2")
        Unit
    }

    @Test
    fun testSyncWorker_success_whenMediaStoreIsEmpty() = runBlocking {
        val testContext = mediaContext { _, projection, _, _ ->
            MatrixCursor(projection)
        }

        val worker = TestListenableWorkerBuilder<SyncWorker>(testContext)
            .setWorkerFactory(TestSyncWorkerFactory())
            .setInputData(workDataOf(SyncWorker.INPUT_RUN_MAINTENANCE to false))
            .build()

        val result = worker.doWork()
        assertSuccessfulSongCount(result, expectedCount = 0)
        assertThat(musicDao.getSongCount().first()).isEqualTo(0)
        assertThat(musicDao.getAlbumCount().first()).isEqualTo(0)
        assertThat(musicDao.getArtistCount().first()).isEqualTo(0)
    }

    @Test
    fun incrementalSync_recoversAlbumTracksIndexedWithOldTimestamps() = runBlocking {
        var visibleTrackCount = 3
        val songSelections = mutableListOf<String>()
        val testContext = mediaContext { uri, projection, selection, selectionArgs ->
            val cursor = MatrixCursor(projection)
            if (uri == MediaStore.Audio.Media.EXTERNAL_CONTENT_URI) {
                val usesTimestamp = selection.contains("${MediaStore.Audio.Media.DATE_MODIFIED} > ?")
                if (MediaStore.Audio.Media.TITLE in projection) {
                    songSelections += selection
                }
                // The scanner exposes the remaining tracks after a previous sync, with
                // timestamps older than its watermark (for example, after restoring files).
                if (!usesTimestamp || 100L > selectionArgs.last().toLong()) {
                    for (track in 1..visibleTrackCount) {
                        val values = mapOf(
                            MediaStore.Audio.Media._ID to track.toLong(),
                            MediaStore.Audio.Media.TITLE to "Track $track",
                            MediaStore.Audio.Media.ARTIST to "milet",
                            MediaStore.Audio.Media.ARTIST_ID to 1L,
                            MediaStore.Audio.Media.ALBUM to "Made of Glass",
                            MediaStore.Audio.Media.ALBUM_ID to 201L,
                            MediaStore.Audio.Media.ALBUM_ARTIST to "milet",
                            MediaStore.Audio.Media.DURATION to 180_000L,
                            MediaStore.Audio.Media.DATA to "/storage/emulated/0/Music/milet - Made of Glass/$track.flac",
                            MediaStore.Audio.Media.MIME_TYPE to "audio/flac",
                            MediaStore.Audio.Media.TRACK to track,
                            MediaStore.Audio.Media.YEAR to 2026,
                            MediaStore.Audio.Media.DATE_ADDED to 100L,
                            MediaStore.Audio.Media.DATE_MODIFIED to 100L
                        )
                        cursor.addRow(projection.map { values[it] })
                    }
                }
            }
            cursor
        }
        suspend fun sync(): ListenableWorker.Result =
            TestListenableWorkerBuilder<SyncWorker>(testContext)
                .setWorkerFactory(TestSyncWorkerFactory())
                .setInputData(workDataOf(SyncWorker.INPUT_RUN_MAINTENANCE to false))
                .build()
                .doWork()

        assertSuccessfulSongCount(sync(), expectedCount = 3)
        assertThat(preferences.getLastSyncTimestamp()).isGreaterThan(100_000L)
        val editedSong = musicDao.getSongByIdOnce(1L)!!.copy(
            title = "My title",
            titleUserEdited = true
        )
        musicDao.updateSongs(listOf(editedSong))

        visibleTrackCount = 16
        assertSuccessfulSongCount(sync(), expectedCount = 16)
        assertThat(musicDao.getSongsByAlbumId(201L).first().map { it.id })
            .containsExactlyElementsIn((1L..16L).toList())
        assertThat(musicDao.getAlbumById(201L).first()?.songCount).isEqualTo(16)
        assertThat(musicDao.getSongByIdOnce(1L)?.title).isEqualTo("My title")
        assertThat(songSelections.last()).doesNotContain("${MediaStore.Audio.Media.DATE_MODIFIED} > ?")

        // Once the IDs match, ordinary incremental scans keep their timestamp filter.
        assertSuccessfulSongCount(sync(), expectedCount = 16)
        assertThat(songSelections.last()).contains("${MediaStore.Audio.Media.DATE_MODIFIED} > ?")
    }

    @Test
    fun incrementalSync_flagsChangesThatArriveWhileScanning() = runBlocking {
        val tracker = LocalLibraryChangeTracker()
        var visibleTrackCount = 3
        var songQueries = 0
        val testContext = mediaContext { uri, projection, _, _ ->
            val cursor = MatrixCursor(projection)
            if (uri == MediaStore.Audio.Media.EXTERNAL_CONTENT_URI) {
                addMadeOfGlassRows(cursor, projection, trackCount = visibleTrackCount)
                if (MediaStore.Audio.Media.TITLE in projection && songQueries++ == 0) {
                    // MediaStore finishes indexing the rest of the copy after this scan read it.
                    tracker.onMediaStoreChanged()
                    visibleTrackCount = 16
                }
            }
            cursor
        }
        suspend fun sync(): ListenableWorker.Result =
            TestListenableWorkerBuilder<SyncWorker>(testContext)
                .setWorkerFactory(TestSyncWorkerFactory(tracker))
                .setInputData(workDataOf(SyncWorker.INPUT_RUN_MAINTENANCE to false))
                .build()
                .doWork()

        assertSuccessfulSongCount(sync(), expectedCount = 3)
        assertThat(tracker.hasUnscannedChanges()).isTrue()

        // The follow-up sync SyncManager schedules for that change picks up the rest.
        assertSuccessfulSongCount(sync(), expectedCount = 16)
        assertThat(musicDao.getSongsByAlbumId(201L).first()).hasSize(16)
        assertThat(tracker.hasUnscannedChanges()).isFalse()
    }

    @Test
    fun incrementalSync_defersDuringPlayback_unlessBypassRequested() = runBlocking {
        val testContext = mediaContext { uri, _, _, _ ->
            when (uri.toString()) {
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI.toString() -> createMockSongCursor()
                else -> createMockGenreCursor()
            }
        }
        suspend fun sync(
            bypassPlaybackDeferral: Boolean,
            runAttemptCount: Int = 0
        ): ListenableWorker.Result =
            TestListenableWorkerBuilder<SyncWorker>(testContext)
                .setWorkerFactory(TestSyncWorkerFactory())
                .setInputData(
                    workDataOf(
                        SyncWorker.INPUT_RUN_MAINTENANCE to false,
                        SyncWorker.INPUT_BYPASS_PLAYBACK_DEFERRAL to bypassPlaybackDeferral
                    )
                )
                .setRunAttemptCount(runAttemptCount)
                .build()
                .doWork()

        PlaybackActivityTracker.setPlaybackActive(true)

        assertThat(sync(bypassPlaybackDeferral = false)).isEqualTo(ListenableWorker.Result.retry())
        assertThat(musicDao.getSongCount().first()).isEqualTo(0)

        assertSuccessfulSongCount(sync(bypassPlaybackDeferral = true), expectedCount = 2)

        // Background syncs still run once the deferral budget is spent.
        assertSuccessfulSongCount(
            sync(
                bypassPlaybackDeferral = false,
                runAttemptCount = SyncWorker.MAX_PLAYBACK_DEFERRALS
            ),
            expectedCount = 2
        )
    }

    @Test
    fun incrementalSync_repairsMetadataTextDamagedBeforeTheCharsetFix() = runBlocking {
        var damaged = true
        val songSelections = mutableListOf<String>()
        val testContext = mediaContext { uri, projection, selection, selectionArgs ->
            val cursor = MatrixCursor(projection)
            if (uri == MediaStore.Audio.Media.EXTERNAL_CONTENT_URI) {
                val usesTimestamp = selection.contains("${MediaStore.Audio.Media.DATE_MODIFIED} > ?")
                if (MediaStore.Audio.Media.TITLE in projection) {
                    songSelections += selection
                }
                if (!usesTimestamp || 100L > selectionArgs.last().toLong()) {
                    // Older builds stored U+FFFD where the accented letter was; MediaStore
                    // itself still has the correct text.
                    val replacement = '\uFFFD'
                    val titles = if (damaged) {
                        listOf("Ch${replacement}teau", "For${replacement}t", "Plain Song")
                    } else {
                        listOf("Château", "Forêt", "Plain Song")
                    }
                    val artist = if (damaged) "C${replacement}line" else "Céline"
                    val album = if (damaged) "Ch${replacement}teau Rouge" else "Château Rouge"
                    titles.forEachIndexed { index, title ->
                        val track = index + 1
                        val values = mapOf(
                            MediaStore.Audio.Media._ID to track.toLong(),
                            MediaStore.Audio.Media.TITLE to title,
                            MediaStore.Audio.Media.ARTIST to artist,
                            MediaStore.Audio.Media.ARTIST_ID to 1L,
                            MediaStore.Audio.Media.ALBUM to album,
                            MediaStore.Audio.Media.ALBUM_ID to 301L,
                            MediaStore.Audio.Media.ALBUM_ARTIST to artist,
                            MediaStore.Audio.Media.DURATION to 180_000L,
                            MediaStore.Audio.Media.DATA to "/storage/emulated/0/Music/Chateau/$track.m4a",
                            MediaStore.Audio.Media.MIME_TYPE to "audio/mp4",
                            MediaStore.Audio.Media.TRACK to track,
                            MediaStore.Audio.Media.YEAR to 2026,
                            MediaStore.Audio.Media.DATE_ADDED to 100L,
                            MediaStore.Audio.Media.DATE_MODIFIED to 100L
                        )
                        cursor.addRow(projection.map { values[it] })
                    }
                }
            }
            cursor
        }
        suspend fun sync(): ListenableWorker.Result =
            TestListenableWorkerBuilder<SyncWorker>(testContext)
                .setWorkerFactory(TestSyncWorkerFactory())
                .setInputData(workDataOf(SyncWorker.INPUT_RUN_MAINTENANCE to false))
                .build()
                .doWork()

        // A library synced by an older build, with one title edited by the user afterwards.
        assertSuccessfulSongCount(sync(), expectedCount = 3)
        assertThat(musicDao.getSongByIdOnce(1L)?.title).isEqualTo("Ch\uFFFDteau")
        musicDao.updateSongs(
            listOf(musicDao.getSongByIdOnce(2L)!!.copy(title = "My title", titleUserEdited = true))
        )

        // After the update: the repair has not run yet, and every file is older than the
        // last sync, so a plain incremental sync would not read any of them.
        damaged = false
        preferences.setMetadataCharsetRepairVersion(0)
        preferences.setLastSyncTimestamp(TimeUnit.DAYS.toMillis(365L * 1000))

        assertSuccessfulSongCount(sync(), expectedCount = 3)
        assertThat(songSelections.last()).doesNotContain("${MediaStore.Audio.Media.DATE_MODIFIED} > ?")
        assertThat(musicDao.getSongByIdOnce(1L)?.title).isEqualTo("Château")
        assertThat(musicDao.getSongByIdOnce(1L)?.artistName).isEqualTo("Céline")
        assertThat(musicDao.getSongByIdOnce(2L)?.title).isEqualTo("My title")
        assertThat(musicDao.getSongByIdOnce(2L)?.albumName).isEqualTo("Château Rouge")
        assertThat(musicDao.getAlbumById(301L).first()?.title).isEqualTo("Château Rouge")
        assertThat(musicDao.getAlbumCount().first()).isEqualTo(1)
        // The artist stored under the damaged name is left without songs and removed.
        assertThat(musicDao.getAllArtistsListRaw().map { it.name }).containsExactly("Céline")
        assertThat(preferences.getMetadataCharsetRepairVersion()).isEqualTo(SyncWorker.CURRENT_METADATA_CHARSET_REPAIR_VERSION)

        // The repair runs once; the next sync is an ordinary timestamp-filtered one.
        assertSuccessfulSongCount(sync(), expectedCount = 3)
        assertThat(songSelections.last()).contains("${MediaStore.Audio.Media.DATE_MODIFIED} > ?")
    }

    // Query through the platform resolver. Reflecting on ContentResolver methods in a mock
    // loads framework types that are unavailable on some supported Android versions.
    private fun mediaContext(
        queryMedia: (Uri, Array<out String>, String, Array<out String>) -> Cursor,
    ): Context {
        val provider = object : ContentProvider() {
            override fun onCreate() = true

            override fun query(
                uri: Uri,
                projection: Array<out String>?,
                selection: String?,
                selectionArgs: Array<out String>?,
                sortOrder: String?,
            ): Cursor = queryMedia(uri, projection ?: emptyArray(), selection.orEmpty(), selectionArgs ?: emptyArray())

            override fun getType(uri: Uri): String? = null
            override fun insert(uri: Uri, values: ContentValues?): Uri? = error("Read-only media fixture")
            override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
                error("Read-only media fixture")

            override fun update(
                uri: Uri,
                values: ContentValues?,
                selection: String?,
                selectionArgs: Array<out String>?,
            ): Int = error("Read-only media fixture")
        }
        val resolver = ContentResolver.wrap(provider)
        return object : ContextWrapper(context) {
            override fun getContentResolver() = resolver
        }
    }

    private fun addMadeOfGlassRows(cursor: MatrixCursor, projection: Array<out String>, trackCount: Int) {
        for (track in 1..trackCount) {
            val values = mapOf(
                MediaStore.Audio.Media._ID to track.toLong(),
                MediaStore.Audio.Media.TITLE to "Track $track",
                MediaStore.Audio.Media.ARTIST to "milet",
                MediaStore.Audio.Media.ARTIST_ID to 1L,
                MediaStore.Audio.Media.ALBUM to "Made of Glass",
                MediaStore.Audio.Media.ALBUM_ID to 201L,
                MediaStore.Audio.Media.ALBUM_ARTIST to "milet",
                MediaStore.Audio.Media.DURATION to 180_000L,
                MediaStore.Audio.Media.DATA to "/storage/emulated/0/Music/milet - Made of Glass/$track.flac",
                MediaStore.Audio.Media.MIME_TYPE to "audio/flac",
                MediaStore.Audio.Media.TRACK to track,
                MediaStore.Audio.Media.YEAR to 2026,
                MediaStore.Audio.Media.DATE_ADDED to 100L,
                MediaStore.Audio.Media.DATE_MODIFIED to 100L
            )
            cursor.addRow(projection.map { values[it] })
        }
    }

    private fun assertSuccessfulSongCount(
        result: ListenableWorker.Result,
        expectedCount: Int,
    ) {
        assertThat(result).isInstanceOf(ListenableWorker.Result.Success::class.java)
        val output = (result as ListenableWorker.Result.Success).outputData
        assertThat(output.getInt(SyncWorker.OUTPUT_TOTAL_SONGS, -1)).isEqualTo(expectedCount)
    }
}

private class MemoryPreferences : DataStore<Preferences> {
    override val data = MutableStateFlow(emptyPreferences())
    private val lock = Mutex()

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        lock.withLock { transform(data.value).also { data.value = it } }
}
