package com.maxrave.common

import java.io.File

/**
 * The app's per-user data root on the desktop: `~/.duomusic` since the 2026-11 rebrand.
 *
 * A pre-rebrand `~/.simpmusic` is moved over whole, once, before the first path is handed out —
 * downloads, reverb IRs and waveform caches survive the rename in place, and so does everything
 * that lives beside them (database, settings, logs): every desktop data path resolves through
 * [root], so nothing can still be addressing the old directory once it has been renamed away.
 * If both roots exist (the app ran once on the new name, then an old build created data again)
 * the new one wins and the legacy root is left untouched for the user to inspect; a failed move
 * (permissions, cross-device home) degrades to an empty new root rather than an error.
 */
object DesktopDataRoot {
    private val home = System.getProperty("user.home") ?: "."
    private val legacyRoot = File(home, ".simpmusic")
    private val root = File(home, ".duomusic")

    @Volatile
    private var migrated = false

    /** The storage root, after the one-way legacy move. Not created here: callers make what they need. */
    @Synchronized
    fun root(): File {
        if (!migrated) {
            migrated = true
            if (legacyRoot.isDirectory && !root.exists()) {
                runCatching { legacyRoot.renameTo(root) }
            }
        }
        return root
    }

    /** [path] under the storage root, each segment a directory or file name. Not created here. */
    fun resolve(path: List<String>): File = path.fold(root()) { file, segment -> File(file, segment) }
}
