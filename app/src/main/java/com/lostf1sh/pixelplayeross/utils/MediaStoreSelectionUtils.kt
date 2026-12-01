package com.lostf1sh.pixelplayeross.utils

import android.os.Build
import android.provider.MediaStore

private val MIDI_MIME_SELECTION_ARGS = arrayOf(
    "audio/midi",
    "audio/x-midi",
    "audio/sp-midi",
    "audio/x-mid"
)
private val MIDI_EXTENSION_SELECTION_ARGS = arrayOf(
    "%.mid",
    "%.midi"
)

/** Optional columns must be left out of the query on Android 10 or the whole query can fail. */
internal fun localAudioProjection(includeGenre: Boolean = false): Array<String> {
    val columns = mutableListOf(
        MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ARTIST_ID, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID,
        MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.MIME_TYPE,
        MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.YEAR,
        MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.DATE_MODIFIED,
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        columns.add(MediaStore.Audio.Media.ALBUM_ARTIST)
        if (includeGenre) columns.add(MediaStore.Audio.Media.GENRE)
    }
    return columns.toTypedArray()
}

/**
 * Builds the baseline MediaStore selection for user-facing local audio.
 *
 * We intentionally do not rely on [MediaStore.Audio.Media.IS_MUSIC] here because some devices
 * and scanners leave valid songs flagged as non-music, which makes library sync and folder
 * browsing appear to "cap out" below the real file count for specific users.
 *
 * MIDI files may be indexed with incomplete duration metadata, so explicit MIDI MIME/path
 * matches bypass the duration floor and are left to playback capability checks.
 */
fun buildLocalAudioSelection(minDurationMs: Int): Pair<String, Array<String>> {
    val clampedMinDurationMs = minDurationMs.coerceAtLeast(0)
    val midiMimePlaceholders = MIDI_MIME_SELECTION_ARGS.joinToString(",") { "?" }
    val midiExtensionSelection = MIDI_EXTENSION_SELECTION_ARGS.joinToString(" OR ") {
        "LOWER(${MediaStore.Audio.Media.DATA}) LIKE ?"
    }
    val selection = buildString {
        append("(")
        append("${MediaStore.Audio.Media.DURATION} >= ?")
        append(" OR LOWER(COALESCE(${MediaStore.Audio.Media.MIME_TYPE}, '')) IN ($midiMimePlaceholders)")
        append(" OR $midiExtensionSelection")
        append(")")
        append(" AND COALESCE(${MediaStore.Audio.Media.TITLE}, '') != ''")
        append(" AND ${MediaStore.Audio.Media.DATA} IS NOT NULL")
    }
    return selection to arrayOf(clampedMinDurationMs.toString()) +
        MIDI_MIME_SELECTION_ARGS +
        MIDI_EXTENSION_SELECTION_ARGS
}
