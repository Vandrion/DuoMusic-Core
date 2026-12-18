package com.maxrave.data.db

import DatabaseDao
import androidx.room.AutoMigration
import androidx.room.ConstructedBy
import androidx.room.RoomDatabaseConstructor
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.execSQL
import androidx.room.useWriterConnection
import com.maxrave.domain.data.entities.AlbumEntity
import com.maxrave.domain.data.entities.ArtistEntity
import com.maxrave.domain.data.entities.ArtistMotionEntity
import com.maxrave.domain.data.entities.AutoEqCurveEntity
import com.maxrave.domain.data.entities.AutoEqEntryEntity
import com.maxrave.domain.data.entities.AutoEqIndexMetaEntity
import com.maxrave.domain.data.entities.BlockedArtistEntity
import com.maxrave.domain.data.entities.BlockedSongEntity
import com.maxrave.domain.data.entities.DeletedLyricsEntity
import com.maxrave.domain.data.entities.EpisodeEntity
import com.maxrave.domain.data.entities.EqualizerOutputEntity
import com.maxrave.domain.data.entities.EqualizerPresetEntity
import com.maxrave.domain.data.entities.FollowedArtistSingleAndAlbum
import com.maxrave.domain.data.entities.GoogleAccountEntity
import com.maxrave.domain.data.entities.NeteaseAccountEntity
import com.maxrave.domain.data.entities.LocalPlaylistEntity
import com.maxrave.domain.data.entities.LyricsEntity
import com.maxrave.domain.data.entities.NewFormatEntity
import com.maxrave.domain.data.entities.NotificationEntity
import com.maxrave.domain.data.entities.PairSongLocalPlaylist
import com.maxrave.domain.data.entities.PlaybackPositionEntity
import com.maxrave.domain.data.entities.PlaylistEntity
import com.maxrave.domain.data.entities.PodcastsEntity
import com.maxrave.domain.data.entities.QueueEntity
import com.maxrave.domain.data.entities.RecognizedSongEntity
import com.maxrave.domain.data.entities.SearchHistory
import com.maxrave.domain.data.entities.SetVideoIdEntity
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.entities.SongInfoEntity
import com.maxrave.domain.data.entities.TranslatedLyricsEntity
import com.maxrave.domain.data.entities.YourYouTubePlaylistList
import com.maxrave.domain.data.entities.analytics.EventArtistEntity
import com.maxrave.domain.data.entities.analytics.PlaybackEventEntity
import com.maxrave.domain.data.entities.sync.SyncChangeEntity
import com.maxrave.domain.data.entities.PendingDownloadEntity

@Database(
    entities = [
        NewFormatEntity::class, SongInfoEntity::class, SearchHistory::class, SongEntity::class, ArtistEntity::class,
        AlbumEntity::class, PlaylistEntity::class, LocalPlaylistEntity::class, LyricsEntity::class, QueueEntity::class,
        SetVideoIdEntity::class, PairSongLocalPlaylist::class, GoogleAccountEntity::class, NeteaseAccountEntity::class, FollowedArtistSingleAndAlbum::class,
        NotificationEntity::class, TranslatedLyricsEntity::class, PodcastsEntity::class, EpisodeEntity::class,
        YourYouTubePlaylistList::class, PlaybackEventEntity::class, EventArtistEntity::class,
        AutoEqEntryEntity::class, AutoEqIndexMetaEntity::class, AutoEqCurveEntity::class,
        ArtistMotionEntity::class, SyncChangeEntity::class, DeletedLyricsEntity::class,
        BlockedSongEntity::class, BlockedArtistEntity::class, PlaybackPositionEntity::class, RecognizedSongEntity::class,
        EqualizerPresetEntity::class, EqualizerOutputEntity::class, PendingDownloadEntity::class,
    ],
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 2, to = 3), AutoMigration(
            from = 1,
            to = 3,
        ), AutoMigration(from = 3, to = 4), AutoMigration(from = 2, to = 4), AutoMigration(
            from = 3,
            to = 5,
        ), AutoMigration(4, 5), AutoMigration(6, 7), AutoMigration(
            7,
            8,
            spec = AutoMigration7_8::class,
        ), AutoMigration(8, 9),
        AutoMigration(9, 10),
        AutoMigration(from = 11, to = 12, spec = AutoMigration11_12::class),
        AutoMigration(13, 14),
        AutoMigration(14, 15),
        AutoMigration(15, 16),
        AutoMigration(16, 17),
        AutoMigration(17, 18),
        AutoMigration(16, 18),
        AutoMigration(15, 18),
        AutoMigration(18, 19),
        AutoMigration(17, 19),
        AutoMigration(16, 19),
        AutoMigration(19, 20),
        AutoMigration(18, 20),
        AutoMigration(17, 20),
        AutoMigration(20, 21),
        AutoMigration(19, 21),
        AutoMigration(18, 21),
        AutoMigration(21, 22),
        AutoMigration(20, 22),
        AutoMigration(19, 22),
        AutoMigration(22, 23),
        AutoMigration(21, 23),
        AutoMigration(20, 23),
        AutoMigration(23, 24),
        AutoMigration(22, 24),
        AutoMigration(21, 24),
        // 25 adds the AutoEq cache. Three new tables and nothing else, so Room generates
        // the migration itself — no spec, and no path by which existing rows can be touched.
        AutoMigration(24, 25),
        AutoMigration(23, 25),
        AutoMigration(22, 25),
        // 26 adds SongEntity.source / PlaylistEntity.source (NOT NULL with a YOUTUBE_MUSIC
        // default, so every pre-multi-source row lands on the right side) — plain ADD COLUMN,
        // no spec needed.
        AutoMigration(25, 26),
        AutoMigration(24, 26),
        AutoMigration(23, 26),
        // 27 adds the netease_account table (multi-account), nothing else
        AutoMigration(26, 27),
        AutoMigration(25, 27),
        AutoMigration(24, 27),
        // 28 is the manual 27→28 source backfill (see MusicDatabase.android.kt) — no auto path.
        // 29 adds local_playlist.netease_playlist_id (nullable ADD COLUMN) — plain enough for
        // the generator on all three arrivals.
        AutoMigration(28, 29),
        AutoMigration(27, 29),
        AutoMigration(26, 29),
        // 30 adds GoogleAccountEntity.authUser (NOT NULL, SQL default 0), nothing else.
        // Upstream shipped this as their v26 — same number, different schema — so it is
        // renumbered to 30 here; our v26 history must stay frozen for fork users.
        AutoMigration(29, 30),
        // 31 adds song.downloadedFilePath / downloadedVideoFilePath (nullable ADD COLUMN,
        // file-based downloads). Plain enough for the generator.
        AutoMigration(30, 31),
        // 32 adds song.neteaseProgramId (nullable ADD COLUMN, podcast row tagging for the
        // download page's Podcasts tab). Plain enough for the generator.
        AutoMigration(31, 32),
        // 33 adds the artist_motion table (Apple Music animated artist artwork). Upstream
        // shipped this as their v27 — same number, different schema — so it is renumbered to 33
        // here; our v27 history stays frozen for fork users. One new table and nothing else, so
        // Room generates the migration itself.
        AutoMigration(32, 33),
        // 34 is library sync (#2663): the sync_change table, plus nullable syncId columns (each
        // with a unique index, which SQLite lets hold any number of NULLs) on local_playlist and
        // playback_event, and playback_event.deviceId. Upstream shipped this as their v28 — same
        // number, different schema — so it is renumbered to 34 here; our v28 history stays
        // frozen for fork users. Only additions, so Room generates the migration itself.
        AutoMigration(33, 34),
        // 35 adds deleted_lyrics (删歌词本地拒收名单,#2959):一个新表无其他变更。
        // Upstream shipped this as their v29 — same number, different schema — so it is
        // renumbered to 35 here; our v29 history stays frozen for fork users.
        AutoMigration(34, 35),
        // 36 folds upstream v30..v34 (their numbers collide with ours, so they arrive as one
        // renumbered step): lyrics.pickedFrom/pickedId, blocked_song/blocked_artist/
        // playback_position/recognized_song, equalizer_preset/equalizer_output,
        // pending_download, song.genres — all ADDs (new tables + nullable columns), so Room
        // generates the migration itself. Diff verified against our 35.json ∪ upstream 34.json.
        AutoMigration(35, 36),

    ],
    version = 36, // 36 = fork 35 ∪ upstream 34(纯增量);上游 30..34 撞号折进一步迁移
)
@ConstructedBy(MusicDatabaseConstructor::class)
@TypeConverters(Converters::class)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun getDatabaseDao(): DatabaseDao

    abstract fun getSyncDao(): SyncDao

    /**
     * Rewrite the database file so the pages a bulk delete freed go back to the filesystem.
     *
     * It lives here rather than on the DAO because the DAO has no way to ask for a **writer**
     * connection. `DatabaseDao.raw()` is the only door out to arbitrary SQL, and Room cannot parse
     * what a `@RawQuery` will do, so it generates `performSuspending(__db, isReadOnly = true, ...)`
     * for it — while a parsed `@Query` that deletes gets `isReadOnly = false`. Reader connections
     * are opened with `PRAGMA query_only = 1`, under which VACUUM fails outright with "attempt to
     * write a readonly database". `PRAGMA wal_checkpoint` is accepted on that very same connection,
     * which is why the sibling `DatabaseDao.checkpoint()` works and hid this for so long.
     *
     * [execSQL] prepares and steps the statement without opening a transaction, which is required:
     * SQLite refuses VACUUM inside one. Do not wrap this call in [androidx.room.Transactor.withTransaction].
     */
    suspend fun vacuum() {
        useWriterConnection { it.execSQL("VACUUM") }
    }

    /**
     * Writes a consistent copy of the whole database to [path] with `VACUUM INTO`, which reads inside one
     * transaction and so never copies a half-written state. Library sync takes one before a merge that
     * deletes something. Needs the writer connection for the same reason as [vacuum], and the bundled
     * SQLite every platform uses here, since `VACUUM INTO` arrived in SQLite 3.27.
     */
    suspend fun backupTo(path: String) {
        val quoted = path.replace("'", "''")
        useWriterConnection { it.execSQL("VACUUM INTO '$quoted'") }
    }
}

expect fun getDatabaseBuilder(converters: Converters): RoomDatabase.Builder<MusicDatabase>

expect fun getDatabasePath(): String
@Suppress("KotlinNoActualForExpect")
expect object MusicDatabaseConstructor : RoomDatabaseConstructor<MusicDatabase> {
    override fun initialize(): MusicDatabase
}
