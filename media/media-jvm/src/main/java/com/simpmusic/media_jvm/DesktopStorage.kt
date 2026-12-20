package com.simpmusic.media_jvm

import com.maxrave.common.DesktopDataRoot
import java.io.File

/**
 * The app's per-user storage root on the desktop, for the folders the player keeps: downloads,
 * reverb IRs and waveform caches. The move of a pre-rebrand `~/.simpmusic`, and the rule that every
 * other desktop data path (database, settings, logs) resolves under the same root, live in
 * [DesktopDataRoot]; this is only the "create it if missing" convenience on top.
 */
object DesktopStorage {
    /** [name] under the storage root, created if missing. */
    fun dir(name: String): File = File(DesktopDataRoot.root(), name).apply { mkdirs() }
}
