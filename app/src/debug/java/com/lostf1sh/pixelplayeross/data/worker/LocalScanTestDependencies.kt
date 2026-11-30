package com.lostf1sh.pixelplayeross.data.worker

import com.lostf1sh.pixelplayeross.data.repository.ArtistImageRepository
import com.lostf1sh.pixelplayeross.data.repository.LyricsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Dependencies of the device-tested worker that are supplied by the debug application's graph. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface LocalScanTestDependencies {
    fun lyricsRepository(): LyricsRepository
    fun cloudSyncCoordinator(): CloudSyncCoordinator
    fun artistImageRepository(): ArtistImageRepository
}
