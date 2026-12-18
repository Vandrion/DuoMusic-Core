package com.maxrave.data.dataStore

import androidx.datastore.core.DataStore
import dataStoreDispatcher
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.maxrave.common.SELECTED_LANGUAGE
import com.maxrave.common.SUPPORTED_LANGUAGE
import com.maxrave.common.SponsorBlockType
import com.maxrave.domain.data.model.lyrics.LyricsSource
import com.maxrave.domain.data.model.lyrics.LyricsSourceOrder
import com.maxrave.domain.data.model.lyrics.LyricsSourceSetting
import com.maxrave.domain.data.model.network.ProxyConfiguration
import com.maxrave.domain.data.player.CrossfeedLevel
import com.maxrave.domain.data.player.EightDDirection
import com.maxrave.domain.data.player.EightDEffect
import com.maxrave.domain.data.player.EqualizerSettings
import com.maxrave.domain.data.player.ModulationType
import com.maxrave.domain.data.player.NightLevel
import com.maxrave.domain.data.player.ReverbPreset
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.manager.DataStoreManager.Values.AI_PROVIDER_GEMINI
import com.maxrave.domain.manager.DataStoreManager.Values.FALSE
import com.maxrave.domain.manager.DataStoreManager.Values.GITHUB
import com.maxrave.domain.manager.DataStoreManager.Values.LOCAL_PLAYLIST_FILTER_OLDER_FIRST
import com.maxrave.domain.manager.DataStoreManager.Values.PROXY_TYPE_HTTP
import com.maxrave.domain.manager.DataStoreManager.Values.PROXY_TYPE_SOCKS
import com.maxrave.domain.manager.DataStoreManager.Values.REPEAT_ALL
import com.maxrave.domain.manager.DataStoreManager.Values.REPEAT_MODE_OFF
import com.maxrave.domain.manager.DataStoreManager.Values.REPEAT_ONE
import com.maxrave.domain.manager.DataStoreManager.Values.SIMPMUSIC
import com.maxrave.domain.manager.DataStoreManager.Values.TRUE
import com.maxrave.logger.Logger
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import com.maxrave.common.QUALITY as COMMON_QUALITY

internal class DataStoreManagerImpl(
    private val settingsDataStore: DataStore<Preferences>,
) : DataStoreManager {
    override val appVersion: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[APP_VERSION] ?: ""
        }

    override suspend fun setAppVersion(version: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[APP_VERSION] = version
            }
        }
    }

    override val openAppTime: Flow<Int> =
        settingsDataStore.data.map { preferences ->
            preferences[OPEN_APP_TIME] ?: 0
        }

    override suspend fun openApp() {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[OPEN_APP_TIME] = openAppTime.first() + 1
            }
        }
    }

    override suspend fun resetOpenAppTime() {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[OPEN_APP_TIME] = 0
            }
        }
    }

    override suspend fun doneOpenAppTime() {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[OPEN_APP_TIME] = 31
            }
        }
    }

    override val location: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[LOCATION] ?: "VN"
        }

    override suspend fun setLocation(location: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[LOCATION] = location
            }
        }
    }

    override val moodAndGenresCache: Flow<String?> =
        settingsDataStore.data.map { preferences ->
            preferences[MOOD_AND_GENRES_CACHE]
        }

    override suspend fun setMoodAndGenresCache(json: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[MOOD_AND_GENRES_CACHE] = json
            }
        }
    }

    override val moodArtworkCache: Flow<String?> =
        settingsDataStore.data.map { preferences ->
            preferences[MOOD_ARTWORK_CACHE]
        }

    override suspend fun setMoodArtworkCache(json: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[MOOD_ARTWORK_CACHE] = json
            }
        }
    }

    override val tasteProfile: Flow<String?> =
        settingsDataStore.data.map { preferences ->
            preferences[TASTE_PROFILE]
        }

    override suspend fun setTasteProfile(json: String?) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                if (json == null) {
                    settings.remove(TASTE_PROFILE)
                } else {
                    settings[TASTE_PROFILE] = json
                }
            }
        }
    }

    override val quality: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[QUALITY] ?: COMMON_QUALITY.items[0].toString()
        }

    override suspend fun setQuality(quality: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[QUALITY] = quality
            }
        }
    }

    override val downloadQuality: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[DOWNLOAD_QUALITY] ?: COMMON_QUALITY.items[0].toString()
        }

    override suspend fun setDownloadQuality(quality: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[DOWNLOAD_QUALITY] = quality
            }
        }
    }

    override val videoDownloadQuality: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[VIDEO_DOWNLOAD_QUALITY] ?: "720p"
        }

    override suspend fun setVideoDownloadQuality(quality: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[VIDEO_DOWNLOAD_QUALITY] = quality
            }
        }
    }

    override val language: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[stringPreferencesKey(SELECTED_LANGUAGE)] ?: "" // empty = follow the system locale
        }

    override fun getString(key: String): Flow<String?> =
        settingsDataStore.data.map { preferences ->
            preferences[stringPreferencesKey(key)]
        }

    override suspend fun putString(
        key: String,
        value: String,
    ) {
        // Off the caller's thread, like every other write here. DataStore runs an edit's transform in
        // the caller's context, so a write asked for from the main thread needs the main thread to
        // finish. When the player's runBlocking holds the main thread waiting on a later write, the two
        // wait on each other for good: an ANR at launch on 2026-10-10, when the remote config's
        // promos block was saved from the main-thread service scope as playback started.
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[stringPreferencesKey(key)] = value
            }
        }
    }

    override val loggedIn: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[LOGGED_IN] ?: FALSE
        }

    override val cookie: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[COOKIE] ?: ""
        }

    override val pageId: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[PAGE_ID] ?: ""
        }

    override val authUser: Flow<Int> =
        settingsDataStore.data.map { preferences ->
            preferences[AUTH_USER] ?: 0
        }

    override suspend fun setCookie(
        cookie: String,
        pageId: String?,
        authUser: Int,
    ) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[COOKIE] = cookie
                settings[PAGE_ID] = pageId ?: ""
                settings[AUTH_USER] = authUser
            }
        }
    }

    override suspend fun setLoggedIn(logged: Boolean) {
        withContext(dataStoreDispatcher) {
            if (logged) {
                settingsDataStore.edit { settings ->
                    settings[LOGGED_IN] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[LOGGED_IN] = FALSE
                }
            }
        }
    }

    override val normalizeVolume: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[NORMALIZE_VOLUME] ?: FALSE
        }

    override suspend fun setNormalizeVolume(normalize: Boolean) {
        withContext(dataStoreDispatcher) {
            if (normalize) {
                settingsDataStore.edit { settings ->
                    settings[NORMALIZE_VOLUME] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[NORMALIZE_VOLUME] = FALSE
                }
            }
        }
    }

    /** app log 文件记录暂停态(TRUE=暂停);启动时读一次恢复 Logger.fileLoggingEnabled */
    override val appLogFileLoggingPaused: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[APP_LOG_FILE_LOGGING_PAUSED] ?: FALSE
        }

    override suspend fun setAppLogFileLoggingPaused(paused: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[APP_LOG_FILE_LOGGING_PAUSED] = if (paused) TRUE else FALSE
            }
        }
    }


    override val skipSilent: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[SKIP_SILENT] ?: FALSE
        }

    override suspend fun setSkipSilent(skip: Boolean) {
        withContext(dataStoreDispatcher) {
            if (skip) {
                settingsDataStore.edit { settings ->
                    settings[SKIP_SILENT] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[SKIP_SILENT] = FALSE
                }
            }
        }
    }

    override val saveStateOfPlayback: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[SAVE_STATE_OF_PLAYBACK] ?: FALSE
        }

    override suspend fun setSaveStateOfPlayback(save: Boolean) {
        withContext(dataStoreDispatcher) {
            if (save) {
                settingsDataStore.edit { settings ->
                    settings[SAVE_STATE_OF_PLAYBACK] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[SAVE_STATE_OF_PLAYBACK] = FALSE
                }
            }
        }
    }

    override val shuffleKey: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[SHUFFLE_KEY] ?: FALSE
        }
    override val repeatKey: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[REPEAT_KEY] ?: REPEAT_MODE_OFF
        }

    override suspend fun recoverShuffleAndRepeatKey(
        shuffle: Boolean,
        repeat: Int,
    ) {
        withContext(dataStoreDispatcher) {
            if (shuffle) {
                settingsDataStore.edit { settings ->
                    settings[SHUFFLE_KEY] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[SHUFFLE_KEY] = FALSE
                }
            }
            settingsDataStore.edit { settings ->
                settings[REPEAT_KEY] =
                    when (repeat) {
                        1 -> REPEAT_ONE
                        2 -> REPEAT_ALL
                        0 -> REPEAT_MODE_OFF
                        else -> REPEAT_MODE_OFF
                    }
            }
        }
    }

    override val saveRecentSongAndQueue: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[SAVE_RECENT_SONG] ?: FALSE
        }

    override suspend fun setSaveRecentSongAndQueue(save: Boolean) {
        withContext(dataStoreDispatcher) {
            if (save) {
                settingsDataStore.edit { settings ->
                    settings[SAVE_RECENT_SONG] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[SAVE_RECENT_SONG] = FALSE
                }
            }
        }
    }

    override val recentMediaId =
        settingsDataStore.data.map { preferences ->
            preferences[RECENT_SONG_MEDIA_ID_KEY] ?: ""
        }
    override val recentPosition =
        settingsDataStore.data.map { preferences ->
            preferences[RECENT_SONG_POSITION_KEY] ?: "0"
        }

    override suspend fun saveRecentSong(
        mediaId: String,
        position: Long,
    ) {
        Logger.d("saveRecentSong", "$mediaId $position")
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[RECENT_SONG_MEDIA_ID_KEY] = mediaId
                settings[RECENT_SONG_POSITION_KEY] = position.toString()
            }
        }
    }

    override val playlistFromSaved =
        settingsDataStore.data.map { preferences ->
            preferences[FROM_SAVED_PLAYLIST] ?: ""
        }

    override suspend fun setPlaylistFromSaved(playlist: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[FROM_SAVED_PLAYLIST] = playlist
            }
        }
    }

    override val playlistIdFromSaved =
        settingsDataStore.data.map { preferences ->
            preferences[FROM_SAVED_PLAYLIST_ID] ?: ""
        }

    override val playlistTypeFromSaved =
        settingsDataStore.data.map { preferences ->
            preferences[FROM_SAVED_PLAYLIST_TYPE] ?: ""
        }

    override val continuationFromSaved =
        settingsDataStore.data.map { preferences ->
            preferences[FROM_SAVED_CONTINUATION] ?: ""
        }

    override val savedQueueCloudDiskFlagEra: Flow<Boolean> =
        settingsDataStore.data.map { preferences ->
            preferences[FROM_SAVED_CLOUD_FLAG_ERA] ?: false
        }

    override val savedQueueCloudDiskBackfilled: Flow<Boolean> =
        settingsDataStore.data.map { preferences ->
            preferences[FROM_SAVED_CLOUD_BACKFILLED] ?: false
        }

    override val savedQueueCloudDiskOriginalIds: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[FROM_SAVED_CLOUD_ORIGINAL_IDS] ?: ""
        }

    override suspend fun setSavedQueueIdentity(
        playlistId: String,
        playlistType: String,
        continuation: String?,
        cloudDiskFlagEra: Boolean,
        cloudDiskRestoreBackfilled: Boolean,
        cloudDiskRestoredOriginalIds: Set<String>,
    ) {
        // 单 edit 原子写六键(三键+云盘纪元+回填出处+原始行注册表),恢复侧读到的
        // 永远是同一批保存的完整身份
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[FROM_SAVED_PLAYLIST_ID] = playlistId
                settings[FROM_SAVED_PLAYLIST_TYPE] = playlistType
                settings[FROM_SAVED_CONTINUATION] = continuation ?: ""
                settings[FROM_SAVED_CLOUD_FLAG_ERA] = cloudDiskFlagEra
                settings[FROM_SAVED_CLOUD_BACKFILLED] = cloudDiskRestoreBackfilled
                settings[FROM_SAVED_CLOUD_ORIGINAL_IDS] = cloudDiskRestoredOriginalIds.joinToString(",")
            }
        }
    }

    override val sendBackToGoogle =
        settingsDataStore.data.map { preferences ->
            preferences[SEND_BACK_TO_GOOGLE] ?: FALSE
        }

    override suspend fun setSendBackToGoogle(send: Boolean) {
        withContext(dataStoreDispatcher) {
            if (send) {
                settingsDataStore.edit { settings ->
                    settings[SEND_BACK_TO_GOOGLE] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[SEND_BACK_TO_GOOGLE] = FALSE
                }
            }
        }
    }

    override val sponsorBlockEnabled =
        settingsDataStore.data.map { preferences ->
            preferences[SPONSOR_BLOCK_ENABLED] ?: FALSE
        }

    override suspend fun setSponsorBlockEnabled(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            if (enabled) {
                settingsDataStore.edit { settings ->
                    settings[SPONSOR_BLOCK_ENABLED] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[SPONSOR_BLOCK_ENABLED] = FALSE
                }
            }
        }
    }

    override suspend fun getSponsorBlockCategories(): ArrayList<String> {
        val list: ArrayList<String> = arrayListOf()
        for (category in SponsorBlockType.toList()) {
            if (getString(category.value).first() == TRUE) list.add(category.value)
        }
        return list
    }

    override suspend fun setSponsorBlockCategories(categories: ArrayList<String>) {
        withContext(dataStoreDispatcher) {
            Logger.w("setSponsorBlockCategories", categories.toString())
            // Every category is written in ONE edit, keyed by `value` on both branches.
            //
            // The clearing branch used to key on `category.toString()`. SponsorBlockType is a sealed
            // class of data objects, so that is the object's NAME — "SPONSOR" — while the enabled
            // branch and [getSponsorBlockCategories] both use `value`, "sponsor". Unticking a
            // category therefore wrote FALSE to a key nobody reads and left the real one at TRUE:
            // the choice came back unchanged every time the dialog was reopened, and all nine
            // categories stayed on forever. Confirmed against a real settings store where every one
            // of the nine read TRUE.
            settingsDataStore.edit { settings ->
                SponsorBlockType.toList().forEach { category ->
                    settings[stringPreferencesKey(category.value)] =
                        if (categories.contains(category.value)) TRUE else FALSE
                }
            }
        }
    }

    override val enableTranslateLyric =
        settingsDataStore.data.map { preferences ->
            preferences[USE_TRANSLATION_LANGUAGE] ?: FALSE
        }

    override suspend fun setEnableTranslateLyric(enable: Boolean) {
        withContext(dataStoreDispatcher) {
            if (enable) {
                settingsDataStore.edit { settings ->
                    settings[USE_TRANSLATION_LANGUAGE] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[USE_TRANSLATION_LANGUAGE] = FALSE
                }
            }
        }
    }

    override val notificationLyrics =
        settingsDataStore.data.map { preferences ->
            preferences[NOTIFICATION_LYRICS] ?: TRUE
        }

    override suspend fun setNotificationLyrics(enable: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[NOTIFICATION_LYRICS] = if (enable) TRUE else FALSE
            }
        }
    }

    override val notificationLyricsMode =
        settingsDataStore.data.map { preferences ->
            preferences[NOTIFICATION_LYRICS_MODE] ?: DataStoreManager.NOTIFICATION_LYRICS_MODE_ORIGINAL
        }

    override suspend fun setNotificationLyricsMode(mode: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[NOTIFICATION_LYRICS_MODE] = mode
            }
        }
    }

    override val lyricsProvider =
        settingsDataStore.data.map { preferences ->
            preferences[LYRICS_PROVIDER] ?: SIMPMUSIC
        }

    override suspend fun setLyricsProvider(provider: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[LYRICS_PROVIDER] = provider
            }
        }
    }

    // Every write to the settings file re-emits it (the playback position does every few seconds), and a new
    // list makes the app ask for the playing song's lyrics again, hence distinctUntilChanged.
    override val lyricsSources: Flow<List<LyricsSourceSetting>> =
        settingsDataStore.data
            .map { preferences ->
                LyricsSourceOrder.read(
                    stored = preferences[LYRICS_SOURCES],
                    mainProvider = preferences[LYRICS_PROVIDER] ?: SIMPMUSIC,
                    spotifyOn = preferences[SPOTIFY_LYRICS] == TRUE,
                )
            }.distinctUntilChanged()

    override suspend fun setLyricsSources(sources: List<LyricsSourceSetting>) {
        withContext(Dispatchers.IO) {
            settingsDataStore.edit { settings ->
                settings[LYRICS_SOURCES] = LyricsSourceOrder.write(sources)
                LyricsSourceOrder.mainProvider(sources)?.let { settings[LYRICS_PROVIDER] = it }
                sources.firstOrNull { it.source == LyricsSource.SPOTIFY }?.let { settings[SPOTIFY_LYRICS] = if (it.enabled) TRUE else FALSE }
            }
        }
    }

    override val preferWordSyncedLyrics: Flow<Boolean> =
        settingsDataStore.data.map { preferences -> preferences[LYRICS_PREFER_WORD_SYNC] == TRUE }.distinctUntilChanged()

    override suspend fun setPreferWordSyncedLyrics(prefer: Boolean) {
        withContext(Dispatchers.IO) {
            settingsDataStore.edit { settings ->
                settings[LYRICS_PREFER_WORD_SYNC] = if (prefer) TRUE else FALSE
            }
        }
    }

    override val youtubeTranscriptForVideos: Flow<Boolean> =
        settingsDataStore.data.map { preferences -> preferences[LYRICS_YOUTUBE_TRANSCRIPT_FOR_VIDEOS] == TRUE }.distinctUntilChanged()

    override suspend fun setYoutubeTranscriptForVideos(on: Boolean) {
        withContext(Dispatchers.IO) {
            settingsDataStore.edit { settings ->
                settings[LYRICS_YOUTUBE_TRANSCRIPT_FOR_VIDEOS] = if (on) TRUE else FALSE
            }
        }
    }

    override val youtubeAutoCaptions: Flow<Boolean> =
        settingsDataStore.data.map { preferences -> preferences[LYRICS_YOUTUBE_AUTO_CAPTIONS] == TRUE }.distinctUntilChanged()

    override suspend fun setYoutubeAutoCaptions(on: Boolean) {
        withContext(Dispatchers.IO) {
            settingsDataStore.edit { settings ->
                settings[LYRICS_YOUTUBE_AUTO_CAPTIONS] = if (on) TRUE else FALSE
            }
        }
    }

    override val translationLanguage =
        settingsDataStore.data.map { preferences ->
            // "" is the stored form of "follow the app language", so it resolves exactly
            // like a missing key — consumers must never see an empty code.
            preferences[TRANSLATION_LANGUAGE]?.takeIf { it.isNotEmpty() } ?: defaultLanguageCode()
        }

    override val rawTranslationLanguage: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[TRANSLATION_LANGUAGE] ?: ""
        }

    override suspend fun setTranslationLanguage(language: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[TRANSLATION_LANGUAGE] = language
            }
        }
    }

    override val maxSongCacheSize =
        settingsDataStore.data.map { preferences ->
            // 默认 2GB 而非"∞"(-1):NoOpCacheEvictor 从不淘汰,∞ 默认曾把播放缓存养到
            // 4GB+ 写满 userdata(2026-10-12 模拟器实测 ENOSPC 崩 DataStore 写入——任何
            // 小写入都会炸,app 每次冷启即崩)。"∞"仍是设置里的显式选项,存量用户存的
            // -1 原样生效;只有从未选过的用户吃到这个有界默认。
            preferences[MAX_SONG_CACHE_SIZE] ?: 2000
        }

    override suspend fun setMaxSongCacheSize(size: Int) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[MAX_SONG_CACHE_SIZE] = size
            }
        }
    }

    override val watchVideoInsteadOfPlayingAudio =
        settingsDataStore.data.map { preferences ->
            preferences[WATCH_VIDEO_INSTEAD_OF_PLAYING_AUDIO] ?: FALSE
        }

    override suspend fun setWatchVideoInsteadOfPlayingAudio(watch: Boolean) {
        withContext(dataStoreDispatcher) {
            if (watch) {
                settingsDataStore.edit { settings ->
                    settings[WATCH_VIDEO_INSTEAD_OF_PLAYING_AUDIO] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[WATCH_VIDEO_INSTEAD_OF_PLAYING_AUDIO] = FALSE
                }
            }
        }
    }

    override val radioAudioOnly =
        settingsDataStore.data.map { preferences ->
            preferences[RADIO_AUDIO_ONLY] ?: FALSE
        }

    override suspend fun setRadioAudioOnly(audioOnly: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[RADIO_AUDIO_ONLY] = if (audioOnly) TRUE else FALSE
            }
        }
    }

    override val skipAiArtists =
        settingsDataStore.data.map { preferences ->
            preferences[SKIP_AI_ARTISTS] ?: FALSE
        }

    override suspend fun setSkipAiArtists(skip: Boolean) {
        withContext(Dispatchers.IO) {
            settingsDataStore.edit { settings ->
                settings[SKIP_AI_ARTISTS] = if (skip) TRUE else FALSE
            }
        }
    }

    override val skipDislikedSongs: Flow<Boolean> =
        settingsDataStore.data.map { preferences -> preferences[SKIP_DISLIKED_SONGS] == TRUE }.distinctUntilChanged()

    override suspend fun setSkipDislikedSongs(skip: Boolean) {
        withContext(Dispatchers.IO) {
            settingsDataStore.edit { settings ->
                settings[SKIP_DISLIKED_SONGS] = if (skip) TRUE else FALSE
            }
        }
    }

    override val pauseWhenMuted: Flow<Boolean> =
        settingsDataStore.data.map { preferences -> preferences[PAUSE_WHEN_MUTED] == TRUE }.distinctUntilChanged()

    override suspend fun setPauseWhenMuted(pause: Boolean) {
        withContext(Dispatchers.IO) {
            settingsDataStore.edit { settings ->
                settings[PAUSE_WHEN_MUTED] = if (pause) TRUE else FALSE
            }
        }
    }

    override val resumeLongTracks: Flow<Boolean> =
        settingsDataStore.data.map { preferences -> preferences[RESUME_LONG_TRACKS] != FALSE }.distinctUntilChanged()

    override suspend fun setResumeLongTracks(resume: Boolean) {
        withContext(Dispatchers.IO) {
            settingsDataStore.edit { settings ->
                settings[RESUME_LONG_TRACKS] = if (resume) TRUE else FALSE
            }
        }
    }

    override val playerVolume: Flow<Float> =
        settingsDataStore.data.map { preferences ->
            preferences[PLAYER_VOLUME] ?: 1.0f
        }

    override suspend fun setPlayerVolume(volume: Float) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[PLAYER_VOLUME] = volume.coerceIn(0f, 1f)
            }
        }
    }

    override val videoQuality =
        settingsDataStore.data.map { preferences ->
            preferences[VIDEO_QUALITY] ?: "720p"
        }

    override suspend fun setVideoQuality(quality: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[VIDEO_QUALITY] = quality
            }
        }
    }

    override val spdc =
        settingsDataStore.data.map { preferences ->
            preferences[SPDC] ?: ""
        }

    override suspend fun setSpdc(spdc: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[SPDC] = spdc
            }
        }
        // Every Spotify sign-in and sign-out path writes through here; the value itself never goes out.
        Logger.i("Auth", if (spdc.isEmpty()) "Spotify: sp_dc cleared" else "Spotify: sp_dc saved")
    }

    // ------------------------------------------------ 网易云音源(feat/netease-source)

    override val neteaseCookie =
        settingsDataStore.data.map { preferences ->
            preferences[NETEASE_COOKIE] ?: ""
        }

    override suspend fun setNeteaseCookie(cookie: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[NETEASE_COOKIE] = cookie
            }
        }
    }

    override val neteaseAccountName =
        settingsDataStore.data.map { preferences ->
            preferences[NETEASE_ACCOUNT_NAME] ?: ""
        }

    override suspend fun setNeteaseAccountName(name: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[NETEASE_ACCOUNT_NAME] = name
            }
        }
    }

    override val neteaseAccountThumbUrl =
        settingsDataStore.data.map { preferences ->
            preferences[NETEASE_ACCOUNT_THUMB] ?: ""
        }

    override suspend fun setNeteaseAccountThumbUrl(url: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[NETEASE_ACCOUNT_THUMB] = url
            }
        }
    }

    override val selectedSource =
        settingsDataStore.data.map { preferences ->
            preferences[SELECTED_SOURCE] ?: "YOUTUBE_MUSIC"
        }

    override suspend fun setSelectedSource(source: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[SELECTED_SOURCE] = source
            }
        }
        Logger.w("SRCPROBE", "setSelectedSource written: $source")
    }

    override val neteaseQuality =
        settingsDataStore.data.map { preferences ->
            preferences[NETEASE_QUALITY] ?: "EXHIGH"
        }

    override suspend fun setNeteaseQuality(quality: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[NETEASE_QUALITY] = quality
            }
        }
    }

    override val neteaseDownloadQuality =
        settingsDataStore.data.map { preferences ->
            preferences[NETEASE_DOWNLOAD_QUALITY] ?: "LOSSLESS"
        }

    override suspend fun setNeteaseDownloadQuality(quality: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[NETEASE_DOWNLOAD_QUALITY] = quality
            }
        }
    }

    // ===== 文件式下载(第二代)设置分区 =====

    override val downloadFileNameFormat =
        settingsDataStore.data.map { preferences ->
            preferences[DOWNLOAD_FILE_NAME_FORMAT] ?: DataStoreManager.DOWNLOAD_FILE_NAME_TITLE_ARTIST
        }

    override suspend fun setDownloadFileNameFormat(format: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[DOWNLOAD_FILE_NAME_FORMAT] = format
            }
        }
    }

    override val simultaneousDownloads =
        settingsDataStore.data.map { preferences ->
            (preferences[SIMULTANEOUS_DOWNLOADS] ?: 3).coerceIn(1, 10)
        }

    override suspend fun setSimultaneousDownloads(count: Int) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[SIMULTANEOUS_DOWNLOADS] = count.coerceIn(1, 10)
            }
        }
    }

    /**
     * 读时惰性迁移:新键没写过时,把旧键(downloadQuality/neteaseDownloadQuality)折叠进统一三档。
     * 网易优先——旧版下载对网易走 neteaseDownloadQuality(默认 LOSSLESS),迁移后行为不突变;
     * 惰性(只读不回写)与 QUALITY.normalize 同款,避免读写竞态。
     */
    override val audioDownloadQuality =
        settingsDataStore.data.map { preferences ->
            normalizeDownloadQuality(
                preferences[AUDIO_DOWNLOAD_QUALITY]
                    ?: migrateLegacyDownloadQuality(
                        netease = preferences[NETEASE_DOWNLOAD_QUALITY],
                        youtube = preferences[DOWNLOAD_QUALITY],
                    ),
            )
        }

    /** 8 档之外的存量值归一:HIGH(旧三档)→EXHIGH;未知→EXHIGH(默认) */
    private fun normalizeDownloadQuality(saved: String): String =
        when (saved) {
            "STANDARD", "HIGHER", "EXHIGH", "LOSSLESS", "HIRES", "JYEFFECT", "SKY", "JYMASTER" -> saved
            DataStoreManager.AUDIO_DOWNLOAD_QUALITY_HIGH -> DataStoreManager.AUDIO_DOWNLOAD_QUALITY_EXHIGH
            else -> DataStoreManager.AUDIO_DOWNLOAD_QUALITY_EXHIGH
        }

    private fun migrateLegacyDownloadQuality(
        netease: String?,
        youtube: String?,
    ): String {
        netease?.let { saved ->
            // 网易旧键本来就是 8 档 key(在线音质同空间)——直接透传,归一交给上一层
            return saved
        }
        youtube?.let { saved ->
            return when {
                saved.contains("Low", ignoreCase = true) -> DataStoreManager.AUDIO_DOWNLOAD_QUALITY_STANDARD
                saved.contains("Medium", ignoreCase = true) -> DataStoreManager.AUDIO_DOWNLOAD_QUALITY_STANDARD
                else -> DataStoreManager.AUDIO_DOWNLOAD_QUALITY_EXHIGH
            }
        }
        return DataStoreManager.AUDIO_DOWNLOAD_QUALITY_EXHIGH
    }

    override suspend fun setAudioDownloadQuality(quality: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[AUDIO_DOWNLOAD_QUALITY] = quality
            }
        }
    }

    override val downloadArtistAlbumFolder =
        settingsDataStore.data.map { preferences ->
            preferences[DOWNLOAD_ARTIST_ALBUM_FOLDER] ?: DataStoreManager.FALSE
        }

    override suspend fun setDownloadArtistAlbumFolder(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[DOWNLOAD_ARTIST_ALBUM_FOLDER] = if (enabled) DataStoreManager.TRUE else DataStoreManager.FALSE
            }
        }
    }

    override val downloadSaveLrc =
        settingsDataStore.data.map { preferences ->
            preferences[DOWNLOAD_SAVE_LRC] ?: DataStoreManager.TRUE
        }

    override suspend fun setDownloadSaveLrc(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[DOWNLOAD_SAVE_LRC] = if (enabled) DataStoreManager.TRUE else DataStoreManager.FALSE
            }
        }
    }

    override val downloadAiTags =
        settingsDataStore.data.map { preferences ->
            preferences[DOWNLOAD_AI_TAGS] ?: DataStoreManager.FALSE
        }

    override suspend fun setDownloadAiTags(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[DOWNLOAD_AI_TAGS] = if (enabled) DataStoreManager.TRUE else DataStoreManager.FALSE
            }
        }
    }

    override val downloadWifiOnly =
        settingsDataStore.data.map { preferences ->
            preferences[DOWNLOAD_WIFI_ONLY] ?: DataStoreManager.TRUE
        }

    override suspend fun setDownloadWifiOnly(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[DOWNLOAD_WIFI_ONLY] = if (enabled) DataStoreManager.TRUE else DataStoreManager.FALSE
            }
        }
    }

    override val neteaseFollowSync =
        settingsDataStore.data.map { preferences ->
            preferences[NETEASE_FOLLOW_SYNC] ?: FALSE
        }

    override suspend fun setNeteaseFollowSync(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[NETEASE_FOLLOW_SYNC] = if (enabled) TRUE else FALSE
            }
        }
    }

    /** 歌单收藏与网易云双向同步(默认开;关=仅本地收藏) */
    override val neteaseFavoriteSync =
        settingsDataStore.data.map { preferences ->
            preferences[NETEASE_FAVORITE_SYNC] ?: TRUE
        }

    override suspend fun setNeteaseFavoriteSync(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[NETEASE_FAVORITE_SYNC] = if (enabled) TRUE else FALSE
            }
        }
    }

    override val neteaseUnavailableAction =
        settingsDataStore.data.map { preferences ->
            preferences[NETEASE_UNAVAILABLE_ACTION] ?: DataStoreManager.Values.NETEASE_UNAVAILABLE_ACTION_SKIP
        }

    override suspend fun setNeteaseUnavailableAction(action: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[NETEASE_UNAVAILABLE_ACTION] = action
            }
        }
    }

    override val neteaseLikeSync =
        settingsDataStore.data.map { preferences ->
            preferences[NETEASE_LIKE_SYNC] ?: TRUE
        }

    override suspend fun setNeteaseLikeSync(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[NETEASE_LIKE_SYNC] = if (enabled) TRUE else FALSE
            }
        }
    }

    override val neteasePlayReport =
        settingsDataStore.data.map { preferences ->
            preferences[NETEASE_PLAY_REPORT] ?: TRUE
        }

    override suspend fun setNeteasePlayReport(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[NETEASE_PLAY_REPORT] = if (enabled) TRUE else FALSE
            }
        }
    }

    override val equalizerEnabled: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[EQUALIZER_ENABLED] ?: FALSE
        }

    override suspend fun setEqualizerEnabled(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[EQUALIZER_ENABLED] = if (enabled) TRUE else FALSE
            }
        }
    }

    override val equalizerCurve: Flow<EqualizerSettings> =
        settingsDataStore.data
            .map { preferences ->
                EqualizerSettings(
                    bandsDb = EqualizerSettings.parseBands(preferences[EQUALIZER_BANDS].orEmpty()),
                    preampDb = preferences[EQUALIZER_PREAMP]?.toFloatOrNull() ?: 0f,
                    autoEqProfile = preferences[EQUALIZER_AUTOEQ_PROFILE].orEmpty(),
                )
            }.distinctUntilChanged()

    override val equalizerCurve: Flow<EqualizerSettings> =
        settingsDataStore.data.map { preferences ->
            EqualizerSettings(
                bandsDb = EqualizerSettings.parseBands(preferences[EQUALIZER_BANDS].orEmpty()),
                preampDb = preferences[EQUALIZER_PREAMP]?.toFloatOrNull() ?: 0f,
                autoEqProfile = preferences[EQUALIZER_AUTOEQ_PROFILE] ?: "",
            )
        }

    override suspend fun setEqualizerCurve(curve: EqualizerSettings) {
        withContext(Dispatchers.IO) {
            settingsDataStore.edit { settings ->
                settings[EQUALIZER_BANDS] = EqualizerSettings.formatBands(curve.bandsDb)
                settings[EQUALIZER_PREAMP] = curve.preampDb.toString()
                settings[EQUALIZER_AUTOEQ_PROFILE] = curve.autoEqProfile
            }
        }
    }

    override val equalizerType =
        settingsDataStore.data.map { preferences ->
            preferences[EQUALIZER_TYPE] ?: DataStoreManager.EQUALIZER_TYPE_BUILT_IN
        }

    override suspend fun setEqualizerType(type: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[EQUALIZER_TYPE] = type
            }
        }
    }

    override val equalizerAutoEqProfile: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[EQUALIZER_AUTOEQ_PROFILE] ?: ""
        }

    override val equalizerPerOutput: Flow<Boolean> = switch(EQUALIZER_PER_OUTPUT)

    override suspend fun setEqualizerPerOutput(enabled: Boolean) = store(EQUALIZER_PER_OUTPUT, if (enabled) TRUE else FALSE)

    override val delayEnabled: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[DELAY_ENABLED] ?: FALSE
        }

    override suspend fun setDelayEnabled(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[DELAY_ENABLED] = if (enabled) TRUE else FALSE
            }
        }
    }

    override val delayTimeMs: Flow<Int> =
        settingsDataStore.data.map { preferences ->
            // Written as text like the preamp is, so a value that cannot be read back — hand
            // edited, or written by a build that stored something else here — falls to the
            // default instead of failing the whole preferences read on a typed key.
            preferences[DELAY_TIME_MS]?.toIntOrNull() ?: 400
        }

    override suspend fun setDelayTimeMs(timeMs: Int) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[DELAY_TIME_MS] = timeMs.toString()
            }
        }
    }

    override val delayFeedback: Flow<Float> =
        settingsDataStore.data.map { preferences ->
            preferences[DELAY_FEEDBACK]?.toFloatOrNull() ?: 0.45f
        }

    override suspend fun setDelayFeedback(feedback: Float) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[DELAY_FEEDBACK] = feedback.toString()
            }
        }
    }

    override val delayMix: Flow<Float> =
        settingsDataStore.data.map { preferences ->
            preferences[DELAY_MIX]?.toFloatOrNull() ?: 0.3f
        }

    override suspend fun setDelayMix(mix: Float) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[DELAY_MIX] = mix.toString()
            }
        }
    }

    override val reverbEnabled: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[REVERB_ENABLED] ?: FALSE
        }

    override suspend fun setReverbEnabled(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[REVERB_ENABLED] = if (enabled) TRUE else FALSE
            }
        }
    }

    override val reverbPreset: Flow<String> =
        settingsDataStore.data.map { preferences ->
            // Handed back as the raw name: this layer has no business deciding what an unknown
            // room means, and the readers that build a filter out of it already have a default.
            preferences[REVERB_PRESET] ?: ReverbPreset.HALL.name
        }

    override suspend fun setReverbPreset(preset: ReverbPreset) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[REVERB_PRESET] = preset.name
            }
        }
    }

    override val reverbMix: Flow<Float> =
        settingsDataStore.data.map { preferences ->
            preferences[REVERB_MIX]?.toFloatOrNull() ?: 0.35f
        }

    override suspend fun setReverbMix(mix: Float) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[REVERB_MIX] = mix.toString()
            }
        }
    }

    override val eightDEnabled: Flow<String> =
        settingsDataStore.data.map { it[EIGHT_D_ENABLED] ?: FALSE }

    override suspend fun setEightDEnabled(enabled: Boolean) {
        settingsDataStore.edit { it[EIGHT_D_ENABLED] = if (enabled) TRUE else FALSE }
    }

    override val eightDDirection: Flow<String> =
        settingsDataStore.data.map { EightDDirection.fromStored(it[EIGHT_D_DIRECTION].orEmpty()).name }

    override suspend fun setEightDDirection(direction: EightDDirection) {
        settingsDataStore.edit { it[EIGHT_D_DIRECTION] = direction.name }
    }

    override val eightDPeriodSeconds: Flow<Float> =
        settingsDataStore.data.map {
            EightDEffect.normalizePeriod(it[EIGHT_D_PERIOD_SECONDS]?.toFloatOrNull() ?: EightDEffect.DEFAULT_PERIOD_SECONDS)
        }

    override suspend fun setEightDPeriodSeconds(seconds: Float) {
        settingsDataStore.edit { it[EIGHT_D_PERIOD_SECONDS] = EightDEffect.normalizePeriod(seconds).toString() }
    }

    override val modulationEnabled: Flow<Boolean> = switch(MODULATION_ENABLED)

    override suspend fun setModulationEnabled(enabled: Boolean) = store(MODULATION_ENABLED, if (enabled) TRUE else FALSE)

    override val modulationType: Flow<ModulationType> =
        settingsDataStore.data.map { ModulationType.fromStored(it[MODULATION_TYPE].orEmpty()) }.distinctUntilChanged()

    override suspend fun setModulationType(type: ModulationType) = store(MODULATION_TYPE, type.name)

    override val modulationSpeedHz: Flow<Float> = number(MODULATION_SPEED_HZ, 0.8f)

    override suspend fun setModulationSpeedHz(speedHz: Float) = store(MODULATION_SPEED_HZ, speedHz.toString())

    override val modulationDepth: Flow<Float> = number(MODULATION_DEPTH, 0.4f)

    override suspend fun setModulationDepth(depth: Float) = store(MODULATION_DEPTH, depth.toString())

    override val modulationMix: Flow<Float> = number(MODULATION_MIX, 0.5f)

    override suspend fun setModulationMix(mix: Float) = store(MODULATION_MIX, mix.toString())

    override val distortionEnabled: Flow<Boolean> = switch(DISTORTION_ENABLED)

    override suspend fun setDistortionEnabled(enabled: Boolean) = store(DISTORTION_ENABLED, if (enabled) TRUE else FALSE)

    override val distortionAmount: Flow<Float> = number(DISTORTION_AMOUNT, 0.3f)

    override suspend fun setDistortionAmount(amount: Float) = store(DISTORTION_AMOUNT, amount.toString())

    override val crossfeedEnabled: Flow<Boolean> = switch(CROSSFEED_ENABLED)

    override suspend fun setCrossfeedEnabled(enabled: Boolean) = store(CROSSFEED_ENABLED, if (enabled) TRUE else FALSE)

    override val crossfeedLevel: Flow<CrossfeedLevel> =
        settingsDataStore.data.map { CrossfeedLevel.fromStored(it[CROSSFEED_LEVEL].orEmpty()) }.distinctUntilChanged()

    override suspend fun setCrossfeedLevel(level: CrossfeedLevel) = store(CROSSFEED_LEVEL, level.name)

    override val nightModeEnabled: Flow<Boolean> = switch(NIGHT_MODE_ENABLED)

    override suspend fun setNightModeEnabled(enabled: Boolean) = store(NIGHT_MODE_ENABLED, if (enabled) TRUE else FALSE)

    override val nightModeLevel: Flow<NightLevel> =
        settingsDataStore.data.map { NightLevel.fromStored(it[NIGHT_MODE_LEVEL].orEmpty()) }.distinctUntilChanged()

    override suspend fun setNightModeLevel(level: NightLevel) = store(NIGHT_MODE_LEVEL, level.name)

    override val outputMixEnabled: Flow<Boolean> = switch(OUTPUT_MIX_ENABLED)

    override suspend fun setOutputMixEnabled(enabled: Boolean) = store(OUTPUT_MIX_ENABLED, if (enabled) TRUE else FALSE)

    // On until changed: the switch above says "mono and balance", so the first flick has to do something.
    override val outputMono: Flow<Boolean> =
        settingsDataStore.data.map { it[OUTPUT_MONO] != FALSE }.distinctUntilChanged()

    override suspend fun setOutputMono(mono: Boolean) = store(OUTPUT_MONO, if (mono) TRUE else FALSE)

    override val outputBalance: Flow<Float> = number(OUTPUT_BALANCE, 0f)

    override suspend fun setOutputBalance(balance: Float) = store(OUTPUT_BALANCE, balance.toString())

    private fun switch(key: Preferences.Key<String>): Flow<Boolean> =
        settingsDataStore.data.map { it[key] == TRUE }.distinctUntilChanged()

    private fun number(
        key: Preferences.Key<String>,
        default: Float,
    ): Flow<Float> = settingsDataStore.data.map { it[key]?.toFloatOrNull() ?: default }.distinctUntilChanged()

    private suspend fun store(
        key: Preferences.Key<String>,
        value: String,
    ) {
        withContext(Dispatchers.IO) { settingsDataStore.edit { it[key] = value } }
    }

    override val syncFollowToYouTube: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[SYNC_FOLLOW_TO_YOUTUBE] ?: FALSE
        }

    override suspend fun setSyncFollowToYouTube(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[SYNC_FOLLOW_TO_YOUTUBE] = if (enabled) TRUE else FALSE
            }
        }
    }

    override val spotifyLyrics: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[SPOTIFY_LYRICS] ?: FALSE
        }

    override suspend fun setSpotifyLyrics(spotifyLyrics: Boolean) {
        withContext(dataStoreDispatcher) {
            if (spotifyLyrics) {
                settingsDataStore.edit { settings ->
                    settings[SPOTIFY_LYRICS] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[SPOTIFY_LYRICS] = FALSE
                }
            }
        }
    }

    override val spotifyCanvas: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[SPOTIFY_CANVAS] ?: FALSE
        }

    override suspend fun setSpotifyCanvas(spotifyCanvas: Boolean) {
        withContext(dataStoreDispatcher) {
            if (spotifyCanvas) {
                settingsDataStore.edit { settings ->
                    settings[SPOTIFY_CANVAS] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[SPOTIFY_CANVAS] = FALSE
                }
            }
        }
    }

    override val amAnimatedArtwork: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[AM_ANIMATED_ARTWORK] ?: FALSE
        }

    override suspend fun setAMAnimatedArtwork(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[AM_ANIMATED_ARTWORK] = if (enabled) TRUE else FALSE
            }
        }
    }

    override val spotifyClientToken: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[SPOTIFY_CLIENT_TOKEN] ?: ""
        }

    override suspend fun setSpotifyClientToken(token: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[SPOTIFY_CLIENT_TOKEN] = token
            }
        }
    }

    override val spotifyClientTokenExpires: Flow<Long> =
        settingsDataStore.data.map { preferences ->
            preferences[SPOTIFY_CLIENT_TOKEN_EXPIRES] ?: 0
        }

    override suspend fun setSpotifyClientTokenExpires(expires: Long) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[SPOTIFY_CLIENT_TOKEN_EXPIRES] = expires
            }
        }
    }

    // Fallback "" (blank) on purpose: credentials are not hard-coded in source — they come
    // only from the remote config. CommonRepositoryImpl pushes a value into YouTube only when
    // non-blank, so an empty cache simply leaves TIDAL disabled until the first fetch.
    override val tidalClientId: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[TIDAL_CLIENT_ID] ?: ""
        }

    override suspend fun setTidalClientId(value: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[TIDAL_CLIENT_ID] = value
            }
        }
    }

    override val tidalClientSecret: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[TIDAL_CLIENT_SECRET] ?: ""
        }

    override suspend fun setTidalClientSecret(value: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[TIDAL_CLIENT_SECRET] = value
            }
        }
    }

    override val spotifyPersonalToken: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[SPOTIFY_PERSONAL_TOKEN] ?: ""
        }

    override suspend fun setSpotifyPersonalToken(token: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[SPOTIFY_PERSONAL_TOKEN] = token
            }
        }
    }

    override val spotifyPersonalTokenExpires: Flow<Long> =
        settingsDataStore.data.map { preferences ->
            preferences[SPOTIFY_PERSONAL_TOKEN_EXPIRES] ?: 0
        }

    override suspend fun setSpotifyPersonalTokenExpires(expires: Long) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[SPOTIFY_PERSONAL_TOKEN_EXPIRES] = expires
            }
        }
    }

    override val homeLimit: Flow<Int> =
        settingsDataStore.data.map { preferences ->
            preferences[HOME_LIMIT] ?: 5
        }

    override suspend fun setHomeLimit(limit: Int) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[HOME_LIMIT] = limit
            }
        }
    }

    override val chartKey =
        settingsDataStore.data.map { preferences ->
            preferences[CHART_KEY] ?: "ZZ"
        }

    override suspend fun setChartKey(key: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[CHART_KEY] = key
            }
        }
    }

    override val themeMode =
        settingsDataStore.data.map { preferences ->
            preferences[THEME_MODE] ?: DataStoreManager.THEME_MODE_SYSTEM
        }

    override suspend fun setThemeMode(mode: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[THEME_MODE] = mode
            }
        }
    }

    override val themeColorSource =
        settingsDataStore.data.map { preferences ->
            preferences[THEME_COLOR_SOURCE] ?: DataStoreManager.THEME_COLOR_DEFAULT
        }

    override suspend fun setThemeColorSource(source: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[THEME_COLOR_SOURCE] = source
            }
        }
    }

    override val customThemeColor =
        settingsDataStore.data.map { preferences ->
            preferences[CUSTOM_THEME_COLOR] ?: DataStoreManager.DEFAULT_THEME_COLOR_HEX
        }

    override suspend fun setCustomThemeColor(argbHex: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[CUSTOM_THEME_COLOR] = argbHex
            }
        }
    }

    override val nowPlayingStyle =
        settingsDataStore.data.map { preferences ->
            preferences[NOW_PLAYING_STYLE] ?: DataStoreManager.NOW_PLAYING_STYLE_SPOTIFY
        }

    override suspend fun setNowPlayingStyle(style: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[NOW_PLAYING_STYLE] = style
            }
        }
    }

    override val lyricsStyle =
        settingsDataStore.data.map { preferences ->
            preferences[LYRICS_STYLE] ?: DataStoreManager.LYRICS_STYLE_CLASSIC
        }

    override suspend fun setLyricsStyle(style: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[LYRICS_STYLE] = style
            }
        }
    }

    override val hapticFeedbackLevel =
        settingsDataStore.data.map { preferences ->
            preferences[HAPTIC_FEEDBACK_LEVEL] ?: DataStoreManager.Values.HAPTIC_FEEDBACK_LEVEL_MEDIUM
        }

    override suspend fun setHapticFeedbackLevel(level: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[HAPTIC_FEEDBACK_LEVEL] = level
            }
        }
    }

    override val hapticEnabled: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[HAPTIC_ENABLED] ?: FALSE
        }

    override suspend fun setHapticEnabled(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[HAPTIC_ENABLED] = if (enabled) TRUE else FALSE
            }
        }
    }

    override val romanizationLanguages =
        settingsDataStore.data.map { preferences ->
            preferences[ROMANIZATION_LANGUAGES] ?: ""
        }

    override suspend fun setRomanizationLanguages(languages: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[ROMANIZATION_LANGUAGES] = languages
            }
        }
    }

    override val lyricsOffsetMs =
        settingsDataStore.data.map { preferences ->
            preferences[LYRICS_OFFSET_MS] ?: 0
        }

    override suspend fun setLyricsOffsetMs(offsetMs: Int) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[LYRICS_OFFSET_MS] = offsetMs
            }
        }
    }

    override val usingProxy =
        settingsDataStore.data.map { preferences ->
            preferences[USING_PROXY] ?: FALSE
        }

    override suspend fun setUsingProxy(usingProxy: Boolean) {
        withContext(dataStoreDispatcher) {
            if (usingProxy) {
                settingsDataStore.edit { settings ->
                    settings[USING_PROXY] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[USING_PROXY] = FALSE
                }
            }
        }
    }

    override val proxyType =
        settingsDataStore.data
            .map { preferences ->
                preferences[PROXY_TYPE]
            }.map {
                when (it) {
                    PROXY_TYPE_HTTP -> DataStoreManager.ProxyType.PROXY_TYPE_HTTP
                    PROXY_TYPE_SOCKS -> DataStoreManager.ProxyType.PROXY_TYPE_SOCKS
                    else -> DataStoreManager.ProxyType.PROXY_TYPE_HTTP
                }
            }

    override suspend fun setProxyType(proxyType: DataStoreManager.ProxyType) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[PROXY_TYPE] =
                    when (proxyType) {
                        DataStoreManager.ProxyType.PROXY_TYPE_HTTP -> PROXY_TYPE_HTTP
                        DataStoreManager.ProxyType.PROXY_TYPE_SOCKS -> PROXY_TYPE_SOCKS
                    }
            }
        }
    }

    override val proxyHost =
        settingsDataStore.data.map { preferences ->
            preferences[PROXY_HOST] ?: ""
        }

    override suspend fun setProxyHost(proxyHost: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[PROXY_HOST] = proxyHost
            }
        }
    }

    override val proxyPort =
        settingsDataStore.data.map { preferences ->
            preferences[PROXY_PORT] ?: 8000
        }

    override suspend fun setProxyPort(proxyPort: Int) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[PROXY_PORT] = proxyPort
            }
        }
    }

    override val proxyUsername =
        settingsDataStore.data.map { preferences ->
            preferences[PROXY_USERNAME] ?: ""
        }

    override suspend fun setProxyUsername(proxyUsername: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[PROXY_USERNAME] = proxyUsername
            }
        }
    }

    override val proxyPassword =
        settingsDataStore.data.map { preferences ->
            preferences[PROXY_PASSWORD] ?: ""
        }

    override suspend fun setProxyPassword(proxyPassword: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[PROXY_PASSWORD] = proxyPassword
            }
        }
    }

    override fun getJVMProxy(): ProxyConfiguration? =
        runBlocking {
            try {
                if (usingProxy.first() == TRUE) {
                    val proxyType = proxyType.first()
                    val proxyHost = proxyHost.first()
                    val proxyPort = proxyPort.first()
                    val proxyUsername = proxyUsername.first()
                    val proxyPassword = proxyPassword.first()
                    return@runBlocking ProxyConfiguration(
                        proxyHost,
                        proxyPort,
                        proxyType,
                        proxyUsername.ifEmpty { null },
                        proxyPassword.ifEmpty { null },
                    )
                } else {
                    return@runBlocking null
                }
            } catch (e: Exception) {
                e.printStackTrace()
                return@runBlocking null
            }
        }

    override val endlessQueue =
        settingsDataStore.data.map { preferences ->
            preferences[ENDLESS_QUEUE] ?: FALSE
        }

    override suspend fun setEndlessQueue(endlessQueue: Boolean) {
        withContext(dataStoreDispatcher) {
            if (endlessQueue) {
                settingsDataStore.edit { settings ->
                    settings[ENDLESS_QUEUE] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[ENDLESS_QUEUE] = FALSE
                }
            }
        }
    }

    override val combineLocalAndYouTubeLiked: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[COMBINE_LOCAL_AND_YOUTUBE_LIKED] ?: TRUE
        }

    override suspend fun setCombineLocalAndYouTubeLiked(combine: Boolean) {
        withContext(dataStoreDispatcher) {
            if (combine) {
                settingsDataStore.edit { settings ->
                    settings[COMBINE_LOCAL_AND_YOUTUBE_LIKED] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[COMBINE_LOCAL_AND_YOUTUBE_LIKED] = FALSE
                }
            }
        }
    }

    override val youtubeCollectionSync: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[YOUTUBE_COLLECTION_SYNC] ?: TRUE
        }

    override suspend fun setYouTubeCollectionSync(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[YOUTUBE_COLLECTION_SYNC] = if (enabled) TRUE else FALSE
            }
        }
    }

    override val shouldShowLogInRequiredAlert =
        settingsDataStore.data.map { preferences ->
            preferences[SHOULD_SHOW_LOG_IN_REQUIRED_ALERT] ?: TRUE
        }

    override suspend fun setShouldShowLogInRequiredAlert(shouldShow: Boolean) {
        withContext(dataStoreDispatcher) {
            if (shouldShow) {
                settingsDataStore.edit { settings ->
                    settings[SHOULD_SHOW_LOG_IN_REQUIRED_ALERT] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[SHOULD_SHOW_LOG_IN_REQUIRED_ALERT] = FALSE
                }
            }
        }
    }

    override val autoCheckForUpdates =
        settingsDataStore.data.map { preferences ->
            preferences[AUTO_CHECK_FOR_UPDATES] ?: TRUE
        }

    override suspend fun setAutoCheckForUpdates(autoCheck: Boolean) {
        withContext(dataStoreDispatcher) {
            if (autoCheck) {
                settingsDataStore.edit { settings ->
                    settings[AUTO_CHECK_FOR_UPDATES] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[AUTO_CHECK_FOR_UPDATES] = FALSE
                }
            }
        }
    }

    override val updateChannel =
        settingsDataStore.data.map { preferences ->
            preferences[UPDATE_CHANNEL] ?: GITHUB
        }

    override suspend fun setUpdateChannel(channel: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[UPDATE_CHANNEL] = channel
            }
        }
    }

    override val playbackSpeed =
        settingsDataStore.data.map { preferences ->
            preferences[PLAYBACK_SPEED] ?: 1.0f
        }

    override fun setPlaybackSpeed(speed: Float) {
        runBlocking {
            settingsDataStore.edit { settings ->
                settings[PLAYBACK_SPEED] = speed
            }
        }
    }

    override val pitch =
        settingsDataStore.data.map { preferences ->
            preferences[PITCH] ?: 0
        }

    override fun setPitch(pitch: Int) {
        runBlocking {
            settingsDataStore.edit { settings ->
                settings[PITCH] = pitch
            }
        }
    }

    override val dataSyncId =
        settingsDataStore.data.map { preferences ->
            preferences[DATA_SYNC_ID] ?: ""
        }

    override suspend fun setDataSyncId(dataSyncId: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[DATA_SYNC_ID] = dataSyncId
            }
        }
    }

    override val visitorData =
        settingsDataStore.data.map { preferences ->
            preferences[VISITOR_DATA] ?: ""
        }

    override suspend fun setVisitorData(visitorData: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[VISITOR_DATA] = visitorData
            }
        }
    }

    override suspend fun setAIProvider(provider: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[stringPreferencesKey("ai_provider")] = provider
            }
        }
    }

    override val aiProvider: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[AI_PROVIDER] ?: AI_PROVIDER_GEMINI
        }

    override suspend fun setAIApiKey(apiKey: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[AI_API_KEY] = apiKey
            }
        }
    }

    override val aiApiKey: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[AI_API_KEY] ?: ""
        }

    override val useAITranslation: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[USE_AI_TRANSLATION] ?: FALSE
        }

    override suspend fun setUseAITranslation(use: Boolean) {
        withContext(dataStoreDispatcher) {
            if (use) {
                settingsDataStore.edit { settings ->
                    settings[USE_AI_TRANSLATION] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[USE_AI_TRANSLATION] = FALSE
                }
            }
        }
    }

    override val customModelId =
        settingsDataStore.data.map { preferences ->
            preferences[CUSTOM_MODEL_ID] ?: ""
        }

    override suspend fun setCustomModelId(modelId: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[CUSTOM_MODEL_ID] = modelId
            }
        }
    }

    override val customOpenAIBaseUrl: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[CUSTOM_OPENAI_BASE_URL] ?: ""
        }

    override suspend fun setCustomOpenAIBaseUrl(baseUrl: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[CUSTOM_OPENAI_BASE_URL] = baseUrl
            }
        }
    }

    override val customOpenAIHeaders: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[CUSTOM_OPENAI_HEADERS] ?: ""
        }

    override suspend fun setCustomOpenAIHeaders(headers: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[CUSTOM_OPENAI_HEADERS] = headers
            }
        }
    }

    override val localPlaylistFilter: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[LOCAL_PLAYLIST_FILTER] ?: LOCAL_PLAYLIST_FILTER_OLDER_FIRST
        }

    override suspend fun setLocalPlaylistFilter(filter: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[LOCAL_PLAYLIST_FILTER] = filter
            }
        }
    }

    override val killServiceOnExit: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[KILL_SERVICE_ON_EXIT] ?: FALSE
        }

    override suspend fun setKillServiceOnExit(kill: Boolean) {
        withContext(dataStoreDispatcher) {
            if (kill) {
                settingsDataStore.edit { settings ->
                    settings[KILL_SERVICE_ON_EXIT] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[KILL_SERVICE_ON_EXIT] = FALSE
                }
            }
        }
    }

    override val crossfadeEnabled: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[CROSSFADE_ENABLED] ?: FALSE
        }

    override suspend fun setCrossfadeEnabled(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            if (enabled) {
                settingsDataStore.edit { settings ->
                    settings[CROSSFADE_ENABLED] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[CROSSFADE_ENABLED] = FALSE
                }
            }
        }
    }

    override val crossfadeDuration: Flow<Int> =
        settingsDataStore.data.map { preferences ->
            preferences[CROSSFADE_DURATION] ?: 5000
        }

    override suspend fun setCrossfadeDuration(duration: Int) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[CROSSFADE_DURATION] = duration
            }
        }
    }

    override val crossfadeDjMode: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[CROSSFADE_DJ_MODE] ?: TRUE
        }

    override suspend fun setCrossfadeDjMode(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[CROSSFADE_DJ_MODE] = if (enabled) TRUE else FALSE
            }
        }
    }

    // Defaults to FALSE: anyone already running crossfade would otherwise find it silently absent
    // on albums after updating.
    override val crossfadeSkipAlbum: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[CROSSFADE_SKIP_ALBUM] ?: FALSE
        }

    override suspend fun setCrossfadeSkipAlbum(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[CROSSFADE_SKIP_ALBUM] = if (enabled) TRUE else FALSE
            }
        }
    }

    // Defaults to FALSE: it spends storage and mobile data on the user's behalf.
    override val autoDownloadLikedSongs: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[AUTO_DOWNLOAD_LIKED_SONGS] ?: FALSE
        }

    override suspend fun setAutoDownloadLikedSongs(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[AUTO_DOWNLOAD_LIKED_SONGS] = if (enabled) TRUE else FALSE
            }
        }
    }

    // Defaults to FALSE for the same reason as autoDownloadLikedSongs.
    override val smartDownloadsEnabled: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[SMART_DOWNLOADS_ENABLED] ?: FALSE
        }

    override suspend fun setSmartDownloadsEnabled(enabled: Boolean) {
        withContext(Dispatchers.IO) {
            settingsDataStore.edit { settings ->
                settings[SMART_DOWNLOADS_ENABLED] = if (enabled) TRUE else FALSE
            }
        }
    }

    override val smartDownloadsCount: Flow<Int> =
        settingsDataStore.data.map { preferences ->
            preferences[SMART_DOWNLOADS_COUNT] ?: 50
        }

    override suspend fun setSmartDownloadsCount(count: Int) {
        withContext(Dispatchers.IO) {
            settingsDataStore.edit { settings ->
                settings[SMART_DOWNLOADS_COUNT] = count
            }
        }
    }

    override val smartDownloadsLastRun: Flow<Long> =
        settingsDataStore.data.map { preferences ->
            preferences[SMART_DOWNLOADS_LAST_RUN] ?: 0L
        }

    override suspend fun setSmartDownloadsLastRun(time: Long) {
        withContext(Dispatchers.IO) {
            settingsDataStore.edit { settings ->
                settings[SMART_DOWNLOADS_LAST_RUN] = time
            }
        }
    }

    override val youtubeSubtitleLanguage =
        settingsDataStore.data.map { preferences ->
            // Same contract as translationLanguage: "" means "follow the app language".
            preferences[YOUTUBE_SUBTITLE_LANGUAGE]?.takeIf { it.isNotEmpty() } ?: defaultLanguageCode()
        }

    override val rawYoutubeSubtitleLanguage: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[YOUTUBE_SUBTITLE_LANGUAGE] ?: ""
        }

    override suspend fun setYoutubeSubtitleLanguage(language: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[YOUTUBE_SUBTITLE_LANGUAGE] = language
            }
        }
    }

    /**
     * The app language as a translation target: its 2-letter code, with Traditional Chinese
     * kept as "zh-Hant" so YouTube's tlang and the AI prompt produce Traditional output.
     * An empty stored app language means "follow system", so the runtime locale supplies the
     * tag — pinning English here would translate a Chinese system's lyrics into English.
     */
    private suspend fun defaultLanguageCode(): String = languageTagToTargetCode(language.first().ifEmpty { systemLanguageTag() })

    private fun languageTagToTargetCode(tag: String): String {
        val normalized = tag.replace('_', '-').lowercase()
        return when {
            // Locale tags of Traditional-Chinese regions arrive without a script subtag.
            normalized.startsWith("zh-hant") || normalized.startsWith("zh-tw") ||
                normalized.startsWith("zh-hk") || normalized.startsWith("zh-mo") -> "zh-Hant"

            normalized.length >= 2 -> normalized.substring(0..1)
            else -> "en"
        }
    }

    override val preferredAudioLanguage =
        settingsDataStore.data.map { preferences ->
            preferences[PREFERRED_AUDIO_LANGUAGE] ?: ""
        }

    override suspend fun setPreferredAudioLanguage(language: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[PREFERRED_AUDIO_LANGUAGE] = language.trim()
            }
        }
    }

    override val helpBuildLyricsDatabase: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[HELP_BUILD_LYRICS_DATABASE] ?: FALSE
        }

    override suspend fun setHelpBuildLyricsDatabase(help: Boolean) {
        withContext(dataStoreDispatcher) {
            if (help) {
                settingsDataStore.edit { settings ->
                    settings[HELP_BUILD_LYRICS_DATABASE] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[HELP_BUILD_LYRICS_DATABASE] = FALSE
                }
            }
        }
    }

    override val contributorName: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[CONTRIBUTOR_NAME] ?: ""
        }

    override val contributorEmail: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[CONTRIBUTOR_EMAIL] ?: ""
        }

    override suspend fun setContributorLyricsDatabase(
        contributor: Pair<String, String>?, // contributor name and email, null if anonymous
    ) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                if (contributor == null) {
                    settings[CONTRIBUTOR_NAME] = ""
                    settings[CONTRIBUTOR_EMAIL] = ""
                } else {
                    settings[CONTRIBUTOR_NAME] = contributor.first
                    settings[CONTRIBUTOR_EMAIL] = contributor.second
                }
            }
        }
    }

    override val backupDownloaded: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[BACKUP_DOWNLOADED] ?: FALSE
        }

    override suspend fun setBackupDownloaded(backupDownloaded: Boolean) {
        withContext(Dispatchers.IO) {
            if (backupDownloaded) {
                settingsDataStore.edit { settings ->
                    settings[BACKUP_DOWNLOADED] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[BACKUP_DOWNLOADED] = FALSE
                }
            }
        }
    }

    // One instance: MiniPlayer collects this on every recomposition, and a new Flow each time
    // restarted its DataStore collector at every progress tick.
    private val _enableLiquidGlass =
        settingsDataStore.data.map { preferences ->
            preferences[LIQUID_GLASS] ?: FALSE
        }

    override val enableLiquidGlass: Flow<String>
        get() = _enableLiquidGlass

    override suspend fun setEnableLiquidGlass(enable: Boolean) {
        withContext(dataStoreDispatcher) {
            if (enable) {
                settingsDataStore.edit { settings ->
                    settings[LIQUID_GLASS] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[LIQUID_GLASS] = FALSE
                }
            }
        }
    }

    override val explicitContentEnabled: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[EXPLICIT_CONTENT_ENABLED] ?: TRUE
        }

    override suspend fun setExplicitContentEnabled(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            if (enabled) {
                settingsDataStore.edit { settings ->
                    settings[EXPLICIT_CONTENT_ENABLED] = TRUE
                }
            } else {
                settingsDataStore.edit { settings ->
                    settings[EXPLICIT_CONTENT_ENABLED] = FALSE
                }
            }
        }
    }

    override val lastfmSessionKey: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[LASTFM_SESSION_KEY] ?: ""
        }

    override val lastfmUsername: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[LASTFM_USERNAME] ?: ""
        }

    /**
     * Key and username are written together, and an empty key clears both.
     *
     * They only mean anything as a pair: a username with no key cannot scrobble, and a key with no
     * username leaves settings unable to say whose account is connected. One edit also means
     * logging out cannot leave half the pair behind if the process dies mid-way.
     */
    override suspend fun setLastfmSession(
        sessionKey: String,
        username: String,
    ) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[LASTFM_SESSION_KEY] = sessionKey
                settings[LASTFM_USERNAME] = if (sessionKey.isEmpty()) "" else username
            }
        }
        Logger.i("Auth", if (sessionKey.isEmpty()) "Last.fm: session cleared" else "Last.fm: session saved")
    }

    override val lastfmScrobbleEnabled: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[LASTFM_SCROBBLE_ENABLED] ?: TRUE
        }

    override suspend fun setLastfmScrobbleEnabled(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[LASTFM_SCROBBLE_ENABLED] = if (enabled) TRUE else FALSE
            }
        }
    }

    override val listenBrainzToken: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[LISTENBRAINZ_TOKEN] ?: ""
        }

    override val listenBrainzUsername: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[LISTENBRAINZ_USERNAME] ?: ""
        }

    /** Written as a pair in one edit, like [setLastfmSession]; an empty token clears both. */
    override suspend fun setListenBrainzSession(
        token: String,
        username: String,
    ) {
        withContext(Dispatchers.IO) {
            settingsDataStore.edit { settings ->
                settings[LISTENBRAINZ_TOKEN] = token
                settings[LISTENBRAINZ_USERNAME] = if (token.isEmpty()) "" else username
            }
        }
        Logger.i("Auth", if (token.isEmpty()) "ListenBrainz: token cleared" else "ListenBrainz: token saved")
    }

    override val listenBrainzScrobbleEnabled: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[LISTENBRAINZ_SCROBBLE_ENABLED] ?: TRUE
        }

    override suspend fun setListenBrainzScrobbleEnabled(enabled: Boolean) {
        withContext(Dispatchers.IO) {
            settingsDataStore.edit { settings ->
                settings[LISTENBRAINZ_SCROBBLE_ENABLED] = if (enabled) TRUE else FALSE
            }
        }
    }

    override val localTrackingEnabled: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[LOCAL_TRACKING_ENABLED] ?: FALSE
        }

    override suspend fun setLocalTrackingEnabled(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[LOCAL_TRACKING_ENABLED] = if (enabled) TRUE else FALSE
            }
        }
    }

    override val blogNotificationEnabled: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[BLOG_NOTIFICATION_ENABLED] ?: TRUE
        }

    override suspend fun setBlogNotificationEnabled(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[BLOG_NOTIFICATION_ENABLED] = if (enabled) TRUE else FALSE
            }
        }
    }

    // Auto Backup
    override val autoBackupEnabled: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[AUTO_BACKUP_ENABLED] ?: FALSE
        }

    override suspend fun setAutoBackupEnabled(enabled: Boolean) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[AUTO_BACKUP_ENABLED] = if (enabled) TRUE else FALSE
            }
        }
    }

    override val autoBackupFrequency: Flow<String> =
        settingsDataStore.data.map { preferences ->
            preferences[AUTO_BACKUP_FREQUENCY] ?: DataStoreManager.AUTO_BACKUP_FREQUENCY_DAILY
        }

    override suspend fun setAutoBackupFrequency(frequency: String) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[AUTO_BACKUP_FREQUENCY] = frequency
            }
        }
    }

    override val autoBackupMaxFiles: Flow<Int> =
        settingsDataStore.data.map { preferences ->
            preferences[AUTO_BACKUP_MAX_FILES] ?: 5
        }

    override suspend fun setAutoBackupMaxFiles(max: Int) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[AUTO_BACKUP_MAX_FILES] = max
            }
        }
    }

    override val autoBackupLastTime: Flow<Long> =
        settingsDataStore.data.map { preferences ->
            preferences[AUTO_BACKUP_LAST_TIME] ?: 0L
        }

    override suspend fun setAutoBackupLastTime(time: Long) {
        withContext(dataStoreDispatcher) {
            settingsDataStore.edit { settings ->
                settings[AUTO_BACKUP_LAST_TIME] = time
            }
        }
    }

    companion object Settings {
        val APP_VERSION = stringPreferencesKey("app_version")
        val COOKIE = stringPreferencesKey("cookie")

        val PAGE_ID = stringPreferencesKey("page_id")
        val AUTH_USER = intPreferencesKey("auth_user")
        val LOGGED_IN = stringPreferencesKey("logged_in")
        val LOCATION = stringPreferencesKey("location")
        val MOOD_AND_GENRES_CACHE = stringPreferencesKey("mood_and_genres_cache")
        val MOOD_ARTWORK_CACHE = stringPreferencesKey("mood_artwork_cache")
        val TASTE_PROFILE = stringPreferencesKey("ai_taste_profile")
        val QUALITY = stringPreferencesKey("quality")
        val DOWNLOAD_QUALITY = stringPreferencesKey("download_quality")
        val VIDEO_DOWNLOAD_QUALITY = stringPreferencesKey("video_download_quality")
        // 文件式下载(第二代)分区
        val DOWNLOAD_FILE_NAME_FORMAT = stringPreferencesKey("download_file_name_format")
        val SIMULTANEOUS_DOWNLOADS = intPreferencesKey("simultaneous_downloads")
        val AUDIO_DOWNLOAD_QUALITY = stringPreferencesKey("audio_download_quality")
        val DOWNLOAD_ARTIST_ALBUM_FOLDER = stringPreferencesKey("download_artist_album_folder")
        val DOWNLOAD_SAVE_LRC = stringPreferencesKey("download_save_lrc")
        val DOWNLOAD_AI_TAGS = stringPreferencesKey("download_ai_tags")
        val DOWNLOAD_WIFI_ONLY = stringPreferencesKey("download_wifi_only")
        val NORMALIZE_VOLUME = stringPreferencesKey("normalize_volume")
        val APP_LOG_FILE_LOGGING_PAUSED = stringPreferencesKey("app_log_file_logging_paused")
        val SKIP_SILENT = stringPreferencesKey("skip_silent")
        val SAVE_STATE_OF_PLAYBACK = stringPreferencesKey("save_state_of_playback")
        val SAVE_RECENT_SONG = stringPreferencesKey("save_recent_song")
        val RECENT_SONG_MEDIA_ID_KEY = stringPreferencesKey("recent_song_media_id")
        val RECENT_SONG_POSITION_KEY = stringPreferencesKey("recent_song_position")
        val SHUFFLE_KEY = stringPreferencesKey("shuffle_key")
        val REPEAT_KEY = stringPreferencesKey("repeat_key")
        val SEND_BACK_TO_GOOGLE = stringPreferencesKey("send_back_to_google")
        val FROM_SAVED_PLAYLIST = stringPreferencesKey("from_saved_playlist")
        val FROM_SAVED_PLAYLIST_ID = stringPreferencesKey("from_saved_playlist_id")
        val FROM_SAVED_PLAYLIST_TYPE = stringPreferencesKey("from_saved_playlist_type")
        val FROM_SAVED_CONTINUATION = stringPreferencesKey("from_saved_continuation")
        val FROM_SAVED_CLOUD_FLAG_ERA = booleanPreferencesKey("from_saved_cloud_flag_era")
        val FROM_SAVED_CLOUD_BACKFILLED = booleanPreferencesKey("from_saved_cloud_backfilled")
        val FROM_SAVED_CLOUD_ORIGINAL_IDS = stringPreferencesKey("from_saved_cloud_original_ids")

        val KILL_SERVICE_ON_EXIT = stringPreferencesKey("kill_service_on_exit")
        val CROSSFADE_ENABLED = stringPreferencesKey("crossfade_enabled")
        val CROSSFADE_DURATION = intPreferencesKey("crossfade_duration")
        val CROSSFADE_DJ_MODE = stringPreferencesKey("crossfade_dj_mode")
        val CROSSFADE_SKIP_ALBUM = stringPreferencesKey("crossfade_skip_album")
        val AUTO_DOWNLOAD_LIKED_SONGS = stringPreferencesKey("auto_download_liked_songs")
        val SMART_DOWNLOADS_ENABLED = stringPreferencesKey("smart_downloads_enabled")
        val SMART_DOWNLOADS_COUNT = intPreferencesKey("smart_downloads_count")
        val SMART_DOWNLOADS_LAST_RUN = longPreferencesKey("smart_downloads_last_run")
        val LYRICS_PROVIDER = stringPreferencesKey("lyrics_provider")
        val LYRICS_SOURCES = stringPreferencesKey("lyrics_sources")
        val LYRICS_PREFER_WORD_SYNC = stringPreferencesKey("lyrics_prefer_word_sync")
        val LYRICS_YOUTUBE_TRANSCRIPT_FOR_VIDEOS = stringPreferencesKey("lyrics_youtube_transcript_for_videos")
        val LYRICS_YOUTUBE_AUTO_CAPTIONS = stringPreferencesKey("lyrics_youtube_auto_captions")
        val TRANSLATION_LANGUAGE = stringPreferencesKey("translation_language")
        val USE_TRANSLATION_LANGUAGE = stringPreferencesKey("use_translation_language")
        val NOTIFICATION_LYRICS = stringPreferencesKey("notification_lyrics")
        val NOTIFICATION_LYRICS_MODE = stringPreferencesKey("notification_lyrics_mode")

        val SPONSOR_BLOCK_ENABLED = stringPreferencesKey("sponsor_block_enabled")
        val MAX_SONG_CACHE_SIZE = intPreferencesKey("maxSongCacheSize")
        val WATCH_VIDEO_INSTEAD_OF_PLAYING_AUDIO =
            stringPreferencesKey("watch_video_instead_of_playing_audio")
        val RADIO_AUDIO_ONLY = stringPreferencesKey("radio_audio_only")
        val SKIP_AI_ARTISTS = stringPreferencesKey("skip_ai_artists")
        val SKIP_DISLIKED_SONGS = stringPreferencesKey("skip_disliked_songs")
        val PAUSE_WHEN_MUTED = stringPreferencesKey("pause_when_muted")
        val RESUME_LONG_TRACKS = stringPreferencesKey("resume_long_tracks")
        val VIDEO_QUALITY = stringPreferencesKey("video_quality")
        val PLAYER_VOLUME = floatPreferencesKey("player_volume")
        val SPDC = stringPreferencesKey("sp_dc")
        val NETEASE_COOKIE = stringPreferencesKey("netease_cookie")
        val NETEASE_ACCOUNT_NAME = stringPreferencesKey("netease_account_name")
        val NETEASE_ACCOUNT_THUMB = stringPreferencesKey("netease_account_thumb")
        val SELECTED_SOURCE = stringPreferencesKey("selected_source")
        val NETEASE_QUALITY = stringPreferencesKey("netease_quality")
        val NETEASE_DOWNLOAD_QUALITY = stringPreferencesKey("netease_download_quality")
        val NETEASE_FOLLOW_SYNC = stringPreferencesKey("netease_follow_sync")
        val NETEASE_FAVORITE_SYNC = stringPreferencesKey("netease_favorite_sync")
        val NETEASE_UNAVAILABLE_ACTION = stringPreferencesKey("netease_unavailable_action")
        val NETEASE_LIKE_SYNC = stringPreferencesKey("netease_like_sync")
        val NETEASE_PLAY_REPORT = stringPreferencesKey("netease_play_report")
        val HAPTIC_FEEDBACK_LEVEL = stringPreferencesKey("haptic_feedback_level")
        val HAPTIC_ENABLED = stringPreferencesKey("haptic_enabled")
        val SPOTIFY_LYRICS = stringPreferencesKey("spotify_lyrics")
        val SYNC_FOLLOW_TO_YOUTUBE = stringPreferencesKey("sync_follow_to_youtube")
        val EQUALIZER_AUTOEQ_PROFILE = stringPreferencesKey("equalizer_autoeq_profile")
        val EQUALIZER_BANDS = stringPreferencesKey("equalizer_bands")
        val EQUALIZER_ENABLED = stringPreferencesKey("equalizer_enabled")
        val EQUALIZER_TYPE = stringPreferencesKey("equalizer_type")
        val EQUALIZER_PREAMP = stringPreferencesKey("equalizer_preamp")
        val EQUALIZER_PER_OUTPUT = stringPreferencesKey("equalizer_per_output")
        val DELAY_ENABLED = stringPreferencesKey("delay_enabled")
        val DELAY_TIME_MS = stringPreferencesKey("delay_time_ms")
        val DELAY_FEEDBACK = stringPreferencesKey("delay_feedback")
        val DELAY_MIX = stringPreferencesKey("delay_mix")
        val REVERB_ENABLED = stringPreferencesKey("reverb_enabled")
        val EIGHT_D_ENABLED = stringPreferencesKey("eight_d_enabled")
        val EIGHT_D_DIRECTION = stringPreferencesKey("eight_d_direction")
        val EIGHT_D_PERIOD_SECONDS = stringPreferencesKey("eight_d_period_seconds")
        val REVERB_PRESET = stringPreferencesKey("reverb_preset")
        val REVERB_MIX = stringPreferencesKey("reverb_mix")
        val MODULATION_ENABLED = stringPreferencesKey("modulation_enabled")
        val MODULATION_TYPE = stringPreferencesKey("modulation_type")
        val MODULATION_SPEED_HZ = stringPreferencesKey("modulation_speed_hz")
        val MODULATION_DEPTH = stringPreferencesKey("modulation_depth")
        val MODULATION_MIX = stringPreferencesKey("modulation_mix")
        val DISTORTION_ENABLED = stringPreferencesKey("distortion_enabled")
        val DISTORTION_AMOUNT = stringPreferencesKey("distortion_amount")
        val CROSSFEED_ENABLED = stringPreferencesKey("crossfeed_enabled")
        val CROSSFEED_LEVEL = stringPreferencesKey("crossfeed_level")
        val NIGHT_MODE_ENABLED = stringPreferencesKey("night_mode_enabled")
        val NIGHT_MODE_LEVEL = stringPreferencesKey("night_mode_level")
        val OUTPUT_MIX_ENABLED = stringPreferencesKey("output_mix_enabled")
        val OUTPUT_MONO = stringPreferencesKey("output_mono")
        val OUTPUT_BALANCE = stringPreferencesKey("output_balance")
        val SPOTIFY_CANVAS = stringPreferencesKey("spotify_canvas")
        val AM_ANIMATED_ARTWORK = stringPreferencesKey("am_animated_artwork")
        val SPOTIFY_CLIENT_TOKEN = stringPreferencesKey("spotify_client_token")
        val SPOTIFY_CLIENT_TOKEN_EXPIRES = longPreferencesKey("spotify_client_token_expires")
        val SPOTIFY_PERSONAL_TOKEN = stringPreferencesKey("spotify_personal_token")
        val SPOTIFY_PERSONAL_TOKEN_EXPIRES = longPreferencesKey("spotify_personal_token_expires")
        val TIDAL_CLIENT_ID = stringPreferencesKey("tidal_client_id")
        val TIDAL_CLIENT_SECRET = stringPreferencesKey("tidal_client_secret")
        val HOME_LIMIT = intPreferencesKey("home_limit")
        val CHART_KEY = stringPreferencesKey("chart_key")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_COLOR_SOURCE = stringPreferencesKey("theme_color_source")
        val CUSTOM_THEME_COLOR = stringPreferencesKey("custom_theme_color")
        val NOW_PLAYING_STYLE = stringPreferencesKey("now_playing_style")
        val LYRICS_STYLE = stringPreferencesKey("lyrics_style")
        val ROMANIZATION_LANGUAGES = stringPreferencesKey("romanization_languages")
        val LYRICS_OFFSET_MS = intPreferencesKey("lyrics_offset_ms")
        val USING_PROXY = stringPreferencesKey("using_proxy")
        val PROXY_TYPE = stringPreferencesKey("proxy_type")
        val PROXY_HOST = stringPreferencesKey("proxy_host")
        val PROXY_PORT = intPreferencesKey("proxy_port")
        val PROXY_USERNAME = stringPreferencesKey("proxy_username")
        val PROXY_PASSWORD = stringPreferencesKey("proxy_password")
        val ENDLESS_QUEUE = stringPreferencesKey("endless_queue")
        val COMBINE_LOCAL_AND_YOUTUBE_LIKED = stringPreferencesKey("combine_local_and_youtube_liked")
        val YOUTUBE_COLLECTION_SYNC = stringPreferencesKey("youtube_collection_sync")
        val SHOULD_SHOW_LOG_IN_REQUIRED_ALERT = stringPreferencesKey("should_show_log_in_required_alert")
        val AUTO_CHECK_FOR_UPDATES = stringPreferencesKey("auto_check_for_updates")
        val UPDATE_CHANNEL = stringPreferencesKey("update_channel")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val PITCH = intPreferencesKey("pitch")
        val OPEN_APP_TIME = intPreferencesKey("open_app_time")
        val DATA_SYNC_ID = stringPreferencesKey("data_sync_id")
        val VISITOR_DATA = stringPreferencesKey("visitor_data")
        val AI_PROVIDER = stringPreferencesKey("ai_provider")
        val AI_API_KEY = stringPreferencesKey("ai_gemini_api_key")

        val CUSTOM_MODEL_ID = stringPreferencesKey("custom_model_id")
        val CUSTOM_OPENAI_BASE_URL = stringPreferencesKey("custom_openai_base_url")
        val CUSTOM_OPENAI_HEADERS = stringPreferencesKey("custom_openai_headers")

        val USE_AI_TRANSLATION = stringPreferencesKey("use_ai_translation")

        val LOCAL_PLAYLIST_FILTER = stringPreferencesKey("local_playlist_filter")
        val YOUTUBE_SUBTITLE_LANGUAGE = stringPreferencesKey("youtube_subtitle_language")
        val PREFERRED_AUDIO_LANGUAGE = stringPreferencesKey("preferred_audio_language")
        val HELP_BUILD_LYRICS_DATABASE = stringPreferencesKey("help_build_lyrics_database")
        val CONTRIBUTOR_NAME = stringPreferencesKey("contributor_name")
        val CONTRIBUTOR_EMAIL = stringPreferencesKey("contributor_email")


        val LIQUID_GLASS = stringPreferencesKey("liquid_glass")

        val EXPLICIT_CONTENT_ENABLED = stringPreferencesKey("explicit_content_enabled")


        val LASTFM_SESSION_KEY = stringPreferencesKey("lastfm_session_key")
        val LASTFM_USERNAME = stringPreferencesKey("lastfm_username")
        val LASTFM_SCROBBLE_ENABLED = stringPreferencesKey("lastfm_scrobble_enabled")

        val LISTENBRAINZ_TOKEN = stringPreferencesKey("listenbrainz_token")
        val LISTENBRAINZ_USERNAME = stringPreferencesKey("listenbrainz_username")
        val LISTENBRAINZ_SCROBBLE_ENABLED = stringPreferencesKey("listenbrainz_scrobble_enabled")

        val LOCAL_TRACKING_ENABLED = stringPreferencesKey("local_tracking_enabled")

        val BLOG_NOTIFICATION_ENABLED = stringPreferencesKey("blog_notification_enabled")

        // Auto Backup
        val AUTO_BACKUP_ENABLED = stringPreferencesKey("auto_backup_enabled")
        val AUTO_BACKUP_FREQUENCY = stringPreferencesKey("auto_backup_frequency")
        val AUTO_BACKUP_MAX_FILES = intPreferencesKey("auto_backup_max_files")
        val AUTO_BACKUP_LAST_TIME = longPreferencesKey("auto_backup_last_time")
    }
}

expect fun createDataStoreInstance(): DataStore<Preferences>

/**
 * A preferences file of its own beside the settings file, for state that belongs to this install
 * only: backups copy the settings file, never these. [name] is the file name without
 * `.preferences_pb`. DataStore allows one instance per file, so each name is created once, by a
 * Koin single.
 */
expect fun createLocalDataStore(name: String): DataStore<Preferences>
