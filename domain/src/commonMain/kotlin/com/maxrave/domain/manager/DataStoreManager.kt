package com.maxrave.domain.manager

import com.maxrave.domain.data.model.lyrics.LyricsSourceSetting
import com.maxrave.domain.data.model.network.ProxyConfiguration
import com.maxrave.domain.data.player.CrossfeedLevel
import com.maxrave.domain.data.player.EightDDirection
import com.maxrave.domain.data.player.EqualizerSettings
import com.maxrave.domain.data.player.ModulationType
import com.maxrave.domain.data.player.NightLevel
import com.maxrave.domain.data.player.ReverbPreset
import kotlinx.coroutines.flow.Flow

interface DataStoreManager {
    val appVersion: Flow<String>

    suspend fun setAppVersion(version: String)

    val openAppTime: Flow<Int>

    suspend fun openApp()

    suspend fun resetOpenAppTime()

    suspend fun doneOpenAppTime()

    val location: Flow<String>

    suspend fun setLocation(location: String)

    val quality: Flow<String>

    suspend fun setQuality(quality: String)

    val downloadQuality: Flow<String>

    suspend fun setDownloadQuality(quality: String)

    val videoDownloadQuality: Flow<String>

    suspend fun setVideoDownloadQuality(quality: String)

    val language: Flow<String>

    /**
     * Serialized "Moods & Genres" browse result, so the search and home screens can paint their
     * category grid immediately instead of waiting on the network every time. Null until the
     * first successful fetch.
     */
    val moodAndGenresCache: Flow<String?>

    suspend fun setMoodAndGenresCache(json: String)

    /**
     * Cover art resolved per browse category, keyed by its params. The category list itself
     * carries no artwork, so each cover costs one full category browse — worth remembering on
     * disk rather than paying again every time the search screen opens.
     */
    val moodArtworkCache: Flow<String?>

    suspend fun setMoodArtworkCache(json: String)

    /**
     * The AI's reading of the listener's taste behind the Library card, as serialized JSON. Null
     * until the first reading, and set back to null when the listening history is cleared.
     */
    val tasteProfile: Flow<String?>

    suspend fun setTasteProfile(json: String?)

    fun getString(key: String): Flow<String?>

    suspend fun putString(
        key: String,
        value: String,
    )

    val loggedIn: Flow<String>
    val cookie: Flow<String>
    val pageId: Flow<String>
    val authUser: Flow<Int>

    suspend fun setCookie(
        cookie: String,
        pageId: String?,
        authUser: Int = 0,
    )

    suspend fun setLoggedIn(logged: Boolean)

    val normalizeVolume: Flow<String>

    suspend fun setNormalizeVolume(normalize: Boolean)

    /** app log 文件记录暂停态(TRUE=暂停;2026-10-13 持久化,跨 app 重启恢复) */
    val appLogFileLoggingPaused: Flow<String>

    suspend fun setAppLogFileLoggingPaused(paused: Boolean)

    val skipSilent: Flow<String>

    suspend fun setSkipSilent(skip: Boolean)

    val saveStateOfPlayback: Flow<String>

    suspend fun setSaveStateOfPlayback(save: Boolean)

    val shuffleKey: Flow<String>
    val repeatKey: Flow<String>

    suspend fun recoverShuffleAndRepeatKey(
        shuffle: Boolean,
        repeat: Int,
    )

    val saveRecentSongAndQueue: Flow<String>

    suspend fun setSaveRecentSongAndQueue(save: Boolean)

    val recentMediaId: Flow<String>
    val recentPosition: Flow<String>

    suspend fun saveRecentSong(
        mediaId: String,
        position: Long,
    )

    val playlistFromSaved: Flow<String>

    suspend fun setPlaylistFromSaved(playlist: String)

    /** 恢复队列的完整身份(与 playlistFromSaved/queue 表同批写):恢复时还原真实
     *  playlistId/playlistType/continuation——SAVED_QUEUE 占位 id 会丢 NETEASE_PODCAST_/
     *  NETEASE_FM/NETEASE_RADIO 前缀,无尽续播、播客 UI 门控全失效。空=旧数据未写过 */
    val playlistIdFromSaved: Flow<String>

    val playlistTypeFromSaved: Flow<String>

    val continuationFromSaved: Flow<String>

    /** 恢复队列的云盘标记纪元(与三键同批原子写):纪元描述"这队队列以什么形态
     *  建立"(标记纪元=无标记行是插入的普通歌;旧快照=无标记行按云盘歌对待),
     *  不能恢复时按现存曲目重算——标记纪元队列的云盘歌被移光只剩普通歌时,重算
     *  会把纪元翻回旧快照模式,普通歌重启后重新受云盘菜单门控。缺省 false=旧
     *  数据未写过,按旧快照对待(语义自洽:更早的保存都不带标记) */
    val savedQueueCloudDiskFlagEra: Flow<Boolean>

    /** 恢复队列的云盘标记是否来自"恢复旧快照时的回填"(与纪元同批原子写):回填
     *  只能证明队列级出处、证明不了逐行归属(升级前保存可能混着插入的普通歌),
     *  不可逆的"从云盘中删除"入口据此抑制;从云盘页重新起播后的保存会写 false */
    val savedQueueCloudDiskBackfilled: Flow<Boolean>

    /** 旧快照恢复时的原始行注册表(与纪元同批原子写,逗号分隔 videoId,空=未写过):
     *  恢复那一刻就在队列里的行。恢复优先吃持久值——上一轮会话插入并保存的普通歌
     *  在表外,跨重启不再被重新纳入"原始行"而吃云盘菜单门控;只有首次恢复(键缺席)
     *  才按"整队=原始行"建档。云盘页重载后的保存写空(纪元队列不消费注册表) */
    val savedQueueCloudDiskOriginalIds: Flow<String>

    suspend fun setSavedQueueIdentity(
        playlistId: String,
        playlistType: String,
        continuation: String?,
        cloudDiskFlagEra: Boolean = false,
        cloudDiskRestoreBackfilled: Boolean = false,
        cloudDiskRestoredOriginalIds: Set<String> = emptySet(),
    )

    val sendBackToGoogle: Flow<String>

    suspend fun setSendBackToGoogle(send: Boolean)

    val sponsorBlockEnabled: Flow<String>

    suspend fun setSponsorBlockEnabled(enabled: Boolean)

    suspend fun getSponsorBlockCategories(): ArrayList<String>

    suspend fun setSponsorBlockCategories(categories: ArrayList<String>)

    val enableTranslateLyric: Flow<String>

    suspend fun setEnableTranslateLyric(enable: Boolean)

    /**
     * Show the active lyric line in the media notification's artist slot, so it also reaches
     * lock screen / media card / OEM capsules (e.g. Samsung Now Bar) that render that slot.
     */
    val notificationLyrics: Flow<String>

    suspend fun setNotificationLyrics(enable: Boolean)

    /**
     * Which text the notification-lyrics line carries when a translation exists:
     * [NOTIFICATION_LYRICS_MODE_ORIGINAL] (the default) or the original with the
     * translation appended. The translation alone is never a valid choice — it would
     * replace the lyrics the user is actually listening to.
     */
    val notificationLyricsMode: Flow<String>

    suspend fun setNotificationLyricsMode(mode: String)

    val lyricsProvider: Flow<String>
    /** Every lyrics source in the order the user wants them asked. Emits only when the list changes. */
    val lyricsSources: Flow<List<LyricsSourceSetting>>

    suspend fun setLyricsSources(sources: List<LyricsSourceSetting>)

    /** Keep asking further sources when one has lyrics without word times. */
    val preferWordSyncedLyrics: Flow<Boolean>

    suspend fun setPreferWordSyncedLyrics(prefer: Boolean)

    /** For a video, YouTube's own transcript first, even with the YouTube source off; the list only when it has none. */
    val youtubeTranscriptForVideos: Flow<Boolean>

    suspend fun setYoutubeTranscriptForVideos(on: Boolean)

    /** Whether YouTube captions may be ones YouTube generated itself; written ones still come first. */
    val youtubeAutoCaptions: Flow<Boolean>

    suspend fun setYoutubeAutoCaptions(on: Boolean)

    /**
     * Target language for lyric translation, always resolved to a concrete language code:
     * the user's stored choice, or the app language's code when nothing (or an empty string)
     * is stored. Consumers should never have to deal with "".
     */
    val translationLanguage: Flow<String>

    /** The stored translation-language choice verbatim — "" means "follow the app language". */
    val rawTranslationLanguage: Flow<String>

    suspend fun setTranslationLanguage(language: String)

    val maxSongCacheSize: Flow<Int>

    suspend fun setMaxSongCacheSize(size: Int)

    val watchVideoInsteadOfPlayingAudio: Flow<String>

    suspend fun setWatchVideoInsteadOfPlayingAudio(watch: Boolean)

    /**
     * Whether a radio queue should carry audio only, dropping the video entries YouTube mixes in.
     *
     * Scoped to radios on purpose — it is not a global "hide every video" switch, so a playlist or
     * an album the user picked themselves still plays exactly what it contains.
     */
    val radioAudioOnly: Flow<String>

    suspend fun setRadioAudioOnly(audioOnly: Boolean)

    /**
     * Whether radios and the queue Endless queue extends skip songs by channels on AiSList.
     * Scoped like [radioAudioOnly]: a playlist or album the user picked plays what it contains.
     */
    val skipAiArtists: Flow<String>

    suspend fun setSkipAiArtists(skip: Boolean)

    /** Move on when a song disliked on YouTube comes up by itself. Off by default. */
    val skipDislikedSongs: Flow<Boolean>

    suspend fun setSkipDislikedSongs(skip: Boolean)

    /** Pause at volume zero, and play again when the volume comes back. Off by default. */
    val pauseWhenMuted: Flow<Boolean>

    suspend fun setPauseWhenMuted(pause: Boolean)

    /** Start podcasts and long tracks where they stopped. On by default. */
    val resumeLongTracks: Flow<Boolean>

    suspend fun setResumeLongTracks(resume: Boolean)

    val playerVolume: Flow<Float>

    suspend fun setPlayerVolume(volume: Float)

    val videoQuality: Flow<String>

    suspend fun setVideoQuality(quality: String)

    val spdc: Flow<String>

    suspend fun setSpdc(spdc: String)

    // ------------------------------------------------ 网易云音源(feat/netease-source)

    /** 网易云会话 cookie,JSON 形式的 Map(k=v),空串=未登录 */
    val neteaseCookie: Flow<String>

    suspend fun setNeteaseCookie(cookie: String)

    val neteaseAccountName: Flow<String>

    suspend fun setNeteaseAccountName(name: String)

    val neteaseAccountThumbUrl: Flow<String>

    suspend fun setNeteaseAccountThumbUrl(url: String)

    /** 当前激活音源(扇形切换写入),值为 [com.maxrave.domain.source.MusicSource].name */
    val selectedSource: Flow<String>

    suspend fun setSelectedSource(source: String)

    /** 网易云在线音质(NeteaseQuality.name,8 档) */
    val neteaseQuality: Flow<String>

    suspend fun setNeteaseQuality(quality: String)

    /** 网易云下载音质 */
    val neteaseDownloadQuality: Flow<String>

    suspend fun setNeteaseDownloadQuality(quality: String)

    // ===== 文件式下载(第二代)设置分区 =====

    /** 下载文件名格式: [DOWNLOAD_FILE_NAME_TITLE_ONLY]/[DOWNLOAD_FILE_NAME_ARTIST_TITLE]/[DOWNLOAD_FILE_NAME_TITLE_ARTIST] */
    val downloadFileNameFormat: Flow<String>

    suspend fun setDownloadFileNameFormat(format: String)

    /** 同时下载任务数 1..10 */
    val simultaneousDownloads: Flow<Int>

    suspend fun setSimultaneousDownloads(count: Int)

    /**
     * 音频下载档位(2026-10-01 对齐网易在线音质):网易 8 档 key 直存——STANDARD/HIGHER/
     * EXHIGH/LOSSLESS/HIRES/JYEFFECT/SKY/JYMASTER,网易取流直传 NeteaseQuality(自带
     * FALLBACK 降级链,非 VIP 落可播档);YT 按档位折 itag(≤HIGHER=129k,EXHIGH 起=256k
     * Premium,YT 无无损)。旧三档值读时归一:HIGH→EXHIGH;旧键迁移=网易旧值(本就是 8 档
     * key)直接透传,无旧值默认 EXHIGH。
     */
    val audioDownloadQuality: Flow<String>

    suspend fun setAudioDownloadQuality(quality: String)

    /** 下载文件按 主艺人/专辑 建目录 */
    val downloadArtistAlbumFolder: Flow<String>

    suspend fun setDownloadArtistAlbumFolder(enabled: Boolean)

    /** 下载时同步保存同名 .lrc(仅原文时间轴;拉词失败跳过不算下载失败) */
    val downloadSaveLrc: Flow<String>

    suspend fun setDownloadSaveLrc(enabled: Boolean)

    /** AI 补全拿不到的标签(语言/流派兜底等),复用歌词翻译的 AiService key;失败不阻塞下载 */
    val downloadAiTags: Flow<String>

    suspend fun setDownloadAiTags(enabled: Boolean)

    /** 仅 Wi-Fi 下载(默认开;蜂窝下入队的任务等待,网络恢复 Wi-Fi 自动继续) */
    val downloadWifiOnly: Flow<String>

    suspend fun setDownloadWifiOnly(enabled: Boolean)

    /** 关注与网易云同步(双向:关注/取关同步到账号) */
    val neteaseFollowSync: Flow<String>
    val neteaseFavoriteSync: Flow<String>

    suspend fun setNeteaseFollowSync(enabled: Boolean)
    suspend fun setNeteaseFavoriteSync(enabled: Boolean)

    /** 播放遇到取不到流的网易歌(无版权/VIP 试听)时的动作:
     *  [NETEASE_UNAVAILABLE_ACTION_SKIP]/[NETEASE_UNAVAILABLE_ACTION_PAUSE]/[NETEASE_UNAVAILABLE_ACTION_SWITCH_YT] */
    val neteaseUnavailableAction: Flow<String>

    suspend fun setNeteaseUnavailableAction(action: String)

    /** 本地红心变化是否同步云村(默认开,仅网易歌) */
    val neteaseLikeSync: Flow<String>

    suspend fun setNeteaseLikeSync(enabled: Boolean)

    /** 播放数据是否上报网易云(默认开,仅网易歌,需登录) */
    val neteasePlayReport: Flow<String>

    suspend fun setNeteasePlayReport(enabled: Boolean)

    /**
     * Whether following an artist in the app also subscribes to their YouTube channel.
     *
     * Off by default and only settable while signed in: Follow has always been local-only, and
     * writing to someone's account is not something to start doing without being asked.
     */
    /**
     * Ten equalizer band gains in dB, comma separated, or empty for flat.
     *
     * Stored as text rather than ten keys because the bands are only ever read and written
     * together — a curve is one setting, not ten.
     */
    /**
     * Whether the equalizer is applied at all.
     *
     * Separate from the curve so switching it off keeps the shape the user built — turning it back
     * on returns to their settings rather than to flat.
     */
    val equalizerEnabled: Flow<String>

    suspend fun setEqualizerEnabled(enabled: Boolean)

    /**
     * The curve, its preamp and the AutoEq profile last imported, read and written in one piece: the
     * moment between a boosted curve and the headroom it needs is a moment that clips.
     */
    val equalizerCurve: Flow<EqualizerSettings>

    suspend fun setEqualizerCurve(curve: EqualizerSettings)

    /**
     * One of [EQUALIZER_TYPE_BUILT_IN], [EQUALIZER_TYPE_SYSTEM]. Android only — Desktop has no system
     * equalizer and always runs the built-in one. The two never run together.
     */
    val equalizerType: Flow<String>

    suspend fun setEqualizerType(type: String)

    /** The AutoEq profile last imported, as [EqualizerSettings.autoEqProfile] writes it, or empty. */
    val equalizerAutoEqProfile: Flow<String>

    /** Whether each output keeps an equalizer curve of its own. Off by default: one curve for all. */
    val equalizerPerOutput: Flow<Boolean>

    suspend fun setEqualizerPerOutput(enabled: Boolean)

    /**
     * Whether the echo is applied at all.
     *
     * Separate from the three values below for the same reason the equalizer switch is separate
     * from its curve: switching it off has to take the filter out of the audio chain, but the
     * numbers the user dialled in stay put, so switching it back on returns to their echo rather
     * than to the default one.
     */
    val delayEnabled: Flow<String>

    suspend fun setDelayEnabled(enabled: Boolean)

    /** Spacing between echo repeats in milliseconds — where the taps land, not how many there are. */
    val delayTimeMs: Flow<Int>

    suspend fun setDelayTimeMs(timeMs: Int)

    /**
     * How much of each repeat survives into the next one, 0..0.9.
     *
     * The number of audible taps is derived from this rather than stored beside it: a tail length
     * and a tap count are two ways of saying the same thing, and storing both creates a pair that
     * can disagree.
     */
    val delayFeedback: Flow<Float>

    suspend fun setDelayFeedback(feedback: Float)

    /** Echo level against the dry signal, 0..1. */
    val delayMix: Flow<Float>

    suspend fun setDelayMix(mix: Float)

    /**
     * Whether the reverb is applied at all. Separate from the room and the mix on the same
     * reasoning as [delayEnabled] — the room the user picked outlives the switch.
     */
    val reverbEnabled: Flow<String>

    suspend fun setReverbEnabled(enabled: Boolean)

    /**
     * The room being convolved against, as the raw [ReverbPreset] name.
     *
     * Stored as the name and handed back unresolved because a name survives the list growing —
     * an index is a position, and inserting a room in the middle of the list would silently move
     * every device onto a different one. Readers resolve it themselves and fall back to the
     * default when the stored name comes from a newer build than the one reading it.
     */
    val reverbPreset: Flow<String>

    suspend fun setReverbPreset(preset: ReverbPreset)

    /** Wet level of the reverb against the dry signal, 0..1. */
    val reverbMix: Flow<Float>

    suspend fun setReverbMix(mix: Float)

    val eightDEnabled: Flow<String>

    suspend fun setEightDEnabled(enabled: Boolean)

    val eightDDirection: Flow<String>

    suspend fun setEightDDirection(direction: EightDDirection)

    /** Seconds per full revolution, 3..30 in 0.5-second increments. */
    val eightDPeriodSeconds: Flow<Float>

    suspend fun setEightDPeriodSeconds(seconds: Float)

    /** Chorus or flanger, with the values kept while it is off, as for every effect here. */
    val modulationEnabled: Flow<Boolean>

    suspend fun setModulationEnabled(enabled: Boolean)

    val modulationType: Flow<ModulationType>

    suspend fun setModulationType(type: ModulationType)

    /** Sweeps per second. */
    val modulationSpeedHz: Flow<Float>

    suspend fun setModulationSpeedHz(speedHz: Float)

    /** How far the sweep reaches, 0..1. */
    val modulationDepth: Flow<Float>

    suspend fun setModulationDepth(depth: Float)

    /** Level of the swept copy against the dry signal, 0..1. */
    val modulationMix: Flow<Float>

    suspend fun setModulationMix(mix: Float)

    val distortionEnabled: Flow<Boolean>

    suspend fun setDistortionEnabled(enabled: Boolean)

    /** 0..1 */
    val distortionAmount: Flow<Float>

    suspend fun setDistortionAmount(amount: Float)

    val crossfeedEnabled: Flow<Boolean>

    suspend fun setCrossfeedEnabled(enabled: Boolean)

    val crossfeedLevel: Flow<CrossfeedLevel>

    suspend fun setCrossfeedLevel(level: CrossfeedLevel)

    val nightModeEnabled: Flow<Boolean>

    suspend fun setNightModeEnabled(enabled: Boolean)

    val nightModeLevel: Flow<NightLevel>

    suspend fun setNightModeLevel(level: NightLevel)

    /** Mono and balance share one switch. */
    val outputMixEnabled: Flow<Boolean>

    suspend fun setOutputMixEnabled(enabled: Boolean)

    val outputMono: Flow<Boolean>

    suspend fun setOutputMono(mono: Boolean)

    /** -1 left .. 1 right. */
    val outputBalance: Flow<Float>

    suspend fun setOutputBalance(balance: Float)

    val syncFollowToYouTube: Flow<String>

    suspend fun setSyncFollowToYouTube(enabled: Boolean)

    val spotifyLyrics: Flow<String>

    suspend fun setSpotifyLyrics(spotifyLyrics: Boolean)

    val spotifyCanvas: Flow<String>

    suspend fun setSpotifyCanvas(spotifyCanvas: Boolean)

    /**
     * Animated album artwork from the hidden AM catalog, used in place of a Spotify canvas. It
     * needs no account of any kind, so unlike [spotifyCanvas] it is never gated on a login.
     */
    val amAnimatedArtwork: Flow<String>

    suspend fun setAMAnimatedArtwork(enabled: Boolean)

    val spotifyClientToken: Flow<String>

    suspend fun setSpotifyClientToken(token: String)

    val spotifyClientTokenExpires: Flow<Long>

    suspend fun setSpotifyClientTokenExpires(expires: Long)

    val tidalClientId: Flow<String>

    suspend fun setTidalClientId(value: String)

    val tidalClientSecret: Flow<String>

    suspend fun setTidalClientSecret(value: String)

    val spotifyPersonalToken: Flow<String>

    suspend fun setSpotifyPersonalToken(token: String)

    val spotifyPersonalTokenExpires: Flow<Long>

    suspend fun setSpotifyPersonalTokenExpires(expires: Long)

    val homeLimit: Flow<Int>

    suspend fun setHomeLimit(limit: Int)

    val chartKey: Flow<String>

    suspend fun setChartKey(key: String)

    val usingProxy: Flow<String>

    suspend fun setUsingProxy(usingProxy: Boolean)

    val proxyType: Flow<ProxyType>

    suspend fun setProxyType(proxyType: ProxyType)

    val proxyHost: Flow<String>

    suspend fun setProxyHost(proxyHost: String)

    val proxyPort: Flow<Int>

    suspend fun setProxyPort(proxyPort: Int)

    val proxyUsername: Flow<String>

    suspend fun setProxyUsername(proxyUsername: String)

    val proxyPassword: Flow<String>

    suspend fun setProxyPassword(proxyPassword: String)

    fun getJVMProxy(): ProxyConfiguration?

    val endlessQueue: Flow<String>

    suspend fun setEndlessQueue(endlessQueue: Boolean)

    val combineLocalAndYouTubeLiked: Flow<String>

    suspend fun setCombineLocalAndYouTubeLiked(combine: Boolean)

    /** Mirror playlist and album library membership to the signed-in YouTube Music account. */
    val youtubeCollectionSync: Flow<String>

    suspend fun setYouTubeCollectionSync(enabled: Boolean)

    val shouldShowLogInRequiredAlert: Flow<String>

    suspend fun setShouldShowLogInRequiredAlert(shouldShow: Boolean)

    val autoCheckForUpdates: Flow<String>

    suspend fun setAutoCheckForUpdates(autoCheck: Boolean)

    val updateChannel: Flow<String>

    suspend fun setUpdateChannel(channel: String)

    val playbackSpeed: Flow<Float>

    fun setPlaybackSpeed(speed: Float)

    val pitch: Flow<Int>

    fun setPitch(pitch: Int)

    val dataSyncId: Flow<String>

    suspend fun setDataSyncId(dataSyncId: String)

    val visitorData: Flow<String>

    suspend fun setVisitorData(visitorData: String)

    suspend fun setAIProvider(provider: String)

    val aiProvider: Flow<String>

    suspend fun setAIApiKey(apiKey: String)

    val aiApiKey: Flow<String>

    val useAITranslation: Flow<String>

    suspend fun setUseAITranslation(use: Boolean)

    val customModelId: Flow<String>

    suspend fun setCustomModelId(modelId: String)

    val customOpenAIBaseUrl: Flow<String>

    suspend fun setCustomOpenAIBaseUrl(baseUrl: String)

    val customOpenAIHeaders: Flow<String>

    suspend fun setCustomOpenAIHeaders(headers: String)

    val localPlaylistFilter: Flow<String>

    suspend fun setLocalPlaylistFilter(filter: String)

    val killServiceOnExit: Flow<String>

    suspend fun setKillServiceOnExit(kill: Boolean)

    val crossfadeEnabled: Flow<String>

    suspend fun setCrossfadeEnabled(enabled: Boolean)

    val crossfadeDuration: Flow<Int>

    suspend fun setCrossfadeDuration(duration: Int)

    val crossfadeDjMode: Flow<String>

    suspend fun setCrossfadeDjMode(enabled: Boolean)

    /**
     * When on, transitions *between tracks of the same album* skip the crossfade, so an album that
     * was sequenced to run continuously keeps doing so. Edges still crossfade: the last album track
     * into whatever follows it fades normally. Off by default — it changes how crossfade behaves
     * for anyone already using it.
     */
    val crossfadeSkipAlbum: Flow<String>

    suspend fun setCrossfadeSkipAlbum(enabled: Boolean)

    /**
     * When on, liking a song also queues it for offline download, at the existing download quality.
     *
     * Off by default — it spends storage and data without the user asking each time. Only applies
     * from the moment it is switched on: songs liked earlier are left alone, and unliking never
     * removes a download that already exists.
     */
    val autoDownloadLikedSongs: Flow<String>

    suspend fun setAutoDownloadLikedSongs(enabled: Boolean)


    /**
     * Smart downloads (Android only) keep the songs played most, scored from local tracking,
     * downloaded, and refresh them at most once a day when the app opens on an unmetered network.
     * Off by default, for the same reason as [autoDownloadLikedSongs].
     */
    val smartDownloadsEnabled: Flow<String>

    suspend fun setSmartDownloadsEnabled(enabled: Boolean)

    /** How many songs Smart downloads keep: 25, 50 or 100. */
    val smartDownloadsCount: Flow<Int>

    suspend fun setSmartDownloadsCount(count: Int)

    /** When Smart downloads last ran, in epoch milliseconds. 0 lets the next app open run them at once. */
    val smartDownloadsLastRun: Flow<Long>

    suspend fun setSmartDownloadsLastRun(time: Long)
    /**
     * Preferred translation language for YouTube subtitles, always resolved to a concrete
     * language code (mirrors [translationLanguage]).
     */
    val youtubeSubtitleLanguage: Flow<String>

    /** The stored YouTube-subtitle-language choice verbatim — "" means "follow the app language". */
    val rawYoutubeSubtitleLanguage: Flow<String>

    suspend fun setYoutubeSubtitleLanguage(language: String)

    /**
     * Language code (e.g. "vi") of the audio track to prefer on videos that ship several — dubbed
     * podcasts, mostly. Empty means the original track. Deliberately NOT defaulted to the app
     * language the way [youtubeSubtitleLanguage] is: that would swap the speaker's own voice for an
     * AI dub for every user whose app language has one.
     */
    val preferredAudioLanguage: Flow<String>

    suspend fun setPreferredAudioLanguage(language: String)

    val helpBuildLyricsDatabase: Flow<String>

    suspend fun setHelpBuildLyricsDatabase(help: Boolean)

    val contributorName: Flow<String>
    val contributorEmail: Flow<String>

    suspend fun setContributorLyricsDatabase(contributor: Pair<String, String>?)

    val enableLiquidGlass: Flow<String>

    suspend fun setEnableLiquidGlass(enable: Boolean)

    /** One of [THEME_MODE_SYSTEM], [THEME_MODE_DARK], [THEME_MODE_LIGHT], [THEME_MODE_AMOLED]. */
    val themeMode: Flow<String>

    suspend fun setThemeMode(mode: String)

    /** One of [THEME_COLOR_DEFAULT], [THEME_COLOR_WALLPAPER], [THEME_COLOR_CUSTOM]. */
    val themeColorSource: Flow<String>

    suspend fun setThemeColorSource(source: String)

    /** Seed color for the custom theme as an 8-digit ARGB hex string (e.g. "FF8ECAE6"). */
    val customThemeColor: Flow<String>

    suspend fun setCustomThemeColor(argbHex: String)

    /** One of [NOW_PLAYING_STYLE_SPOTIFY], [NOW_PLAYING_STYLE_M3_EXPRESSIVE], [NOW_PLAYING_STYLE_APPLE_MUSIC], [NOW_PLAYING_STYLE_SOUNDCLOUD]. */
    val nowPlayingStyle: Flow<String>

    suspend fun setNowPlayingStyle(style: String)

    /**
     * One of [LYRICS_STYLE_CLASSIC], [LYRICS_STYLE_APPLE_MUSIC]. Deliberately independent of
     * [nowPlayingStyle]: it governs how a lyric line is drawn, everywhere lyrics are drawn —
     * the fullscreen sheet included, whichever player style is in use.
     */
    val lyricsStyle: Flow<String>

    suspend fun setLyricsStyle(style: String)

    /**
     * 触感反馈强度,播放控件(播放/暂停/切歌/红心)的振动三档:
     * [HAPTIC_FEEDBACK_LEVEL_LIGHT]/[HAPTIC_FEEDBACK_LEVEL_MEDIUM]/[HAPTIC_FEEDBACK_LEVEL_STRONG]。
     * 仅 Android 有实际振动;系统"触摸振动"关闭时静默。由 [hapticEnabled] 总开关(默认关)门控。
     */
    val hapticFeedbackLevel: Flow<String>

    suspend fun setHapticFeedbackLevel(level: String)

    /** 触感反馈总开关,默认关;关闭时强度设置保留但不生效 */
    val hapticEnabled: Flow<String>

    suspend fun setHapticEnabled(enabled: Boolean)

    /**
     * Which languages get a Latin-script reading shown for their lyrics, as a comma-separated list
     * of [org.simpmusic.lyrics.romanization.RomanizationLanguage] NAMES — empty string means the
     * feature is off, which is the default.
     *
     * Stored as names rather than ordinals because an enum's ordinal is a position, not an
     * identity: inserting a language into the middle of that enum would silently repoint every
     * saved preference. Stored as ONE key rather than twelve booleans so reading it is a single
     * flow rather than a combine of twelve.
     */
    val romanizationLanguages: Flow<String>

    suspend fun setRomanizationLanguages(languages: String)

    /**
     * How far the audio a listener actually HEARS lags the player's own position, in milliseconds.
     * Bluetooth is the reason this exists: the sink buffers, so at player position P the ear is
     * hearing P - offset, and every lyric display was lighting its line that much too early.
     *
     * Applied at READ time — a display picks its line from `position - offset` — so nothing is
     * written back into the cached [com.maxrave.domain.data.model.metadata.Line] rows, the
     * community lyrics database never sees a local correction, and a change lands on the next
     * frame instead of the next track.
     *
     * Signed and deliberately unbounded: positive pushes lyrics later (the Bluetooth case),
     * negative pulls them earlier, and how far is the listener's call. 0 by default.
     */
    val lyricsOffsetMs: Flow<Int>

    suspend fun setLyricsOffsetMs(offsetMs: Int)

    val explicitContentEnabled: Flow<String>

    suspend fun setExplicitContentEnabled(enabled: Boolean)

    /** Last.fm session key. Has no expiry — it stays valid until the user revokes it on last.fm. */
    val lastfmSessionKey: Flow<String>

    /** The logged-in Last.fm username, kept only so settings can show whose account is connected. */
    val lastfmUsername: Flow<String>

    suspend fun setLastfmSession(
        sessionKey: String,
        username: String,
    )

    val lastfmScrobbleEnabled: Flow<String>

    suspend fun setLastfmScrobbleEnabled(enabled: Boolean)

    /** ListenBrainz user token, pasted from listenbrainz.org/settings. Valid until the user resets it there. */
    val listenBrainzToken: Flow<String>

    /** The ListenBrainz username the token belongs to, kept only so settings can show it. */
    val listenBrainzUsername: Flow<String>

    suspend fun setListenBrainzSession(
        token: String,
        username: String,
    )

    val listenBrainzScrobbleEnabled: Flow<String>

    suspend fun setListenBrainzScrobbleEnabled(enabled: Boolean)

    val localTrackingEnabled: Flow<String>

    suspend fun setLocalTrackingEnabled(enabled: Boolean)

    val blogNotificationEnabled: Flow<String>

    suspend fun setBlogNotificationEnabled(enabled: Boolean)

    // Auto Backup
    val autoBackupEnabled: Flow<String>

    suspend fun setAutoBackupEnabled(enabled: Boolean)

    val autoBackupFrequency: Flow<String>

    suspend fun setAutoBackupFrequency(frequency: String)

    val autoBackupMaxFiles: Flow<Int>

    suspend fun setAutoBackupMaxFiles(max: Int)

    val autoBackupLastTime: Flow<Long>

    suspend fun setAutoBackupLastTime(time: Long)

    enum class ProxyType {
        PROXY_TYPE_HTTP,
        PROXY_TYPE_SOCKS,
    }

    companion object Values {
        const val SIMPMUSIC = "simpmusic"
        // fork:主歌词提供商(播放页三点菜单单选)用的三个附加值;上游的多源歌词来源表
        // (LyricsSourceOrder)不含这三个,但 fork 的菜单契约仍按 Values 常量比对
        const val YOUTUBE = "youtube"
        const val LRCLIB = "lrclib"
        const val BETTER_LYRICS = "better_lyrics"

        /** 网易官方歌词(网易源的默认主选;仅对网易歌可用,数字 songId 直连) */
        const val NETEASE = "netease"

        const val FDROID = "fdroid"
        const val GITHUB_FOSS_NIGHTLY = "github_foss_nightly"
        const val GITHUB = "github_release"

        const val REPEAT_MODE_OFF = "REPEAT_MODE_OFF"
        const val REPEAT_ONE = "REPEAT_ONE"
        const val REPEAT_ALL = "REPEAT_ALL"

        const val TRUE = "TRUE"
        const val FALSE = "FALSE"

        /** 无版权歌曲动作:自动跳过(默认,网易官方行为)/ 暂停 / 跨源回退 YouTube Music 版 */
        const val NETEASE_UNAVAILABLE_ACTION_SKIP = "SKIP"
        const val NETEASE_UNAVAILABLE_ACTION_PAUSE = "PAUSE"
        const val NETEASE_UNAVAILABLE_ACTION_SWITCH_YT = "SWITCH_YT"

        const val THEME_MODE_SYSTEM = "SYSTEM"
        const val THEME_MODE_DARK = "DARK"
        const val THEME_MODE_LIGHT = "LIGHT"

        /** Dark with a pure black page and surface, for OLED screens. */
        const val THEME_MODE_AMOLED = "AMOLED"

        /** 触感反馈强度:轻柔 / 标准(默认) / 强烈,名字与 UI 选项一一对应 */
        const val HAPTIC_FEEDBACK_LEVEL_LIGHT = "LIGHT"
        const val HAPTIC_FEEDBACK_LEVEL_MEDIUM = "MEDIUM"
        const val HAPTIC_FEEDBACK_LEVEL_STRONG = "STRONG"

        /** 下载文件名格式三选(主艺人=艺人列表第一个;连接符 - 无空格) */
        const val DOWNLOAD_FILE_NAME_TITLE_ONLY = "TITLE_ONLY"
        const val DOWNLOAD_FILE_NAME_ARTIST_TITLE = "ARTIST_TITLE"
        const val DOWNLOAD_FILE_NAME_TITLE_ARTIST = "TITLE_ARTIST"

        /** 统一音频下载档位(网易→NeteaseQuality 映射并走 FALLBACK_ORDER 降级;YT→itag,LOSSLESS 取最高码率) */
        const val AUDIO_DOWNLOAD_QUALITY_STANDARD = "STANDARD"
        const val AUDIO_DOWNLOAD_QUALITY_HIGHER = "HIGHER"
        const val AUDIO_DOWNLOAD_QUALITY_EXHIGH = "EXHIGH"
        const val AUDIO_DOWNLOAD_QUALITY_LOSSLESS = "LOSSLESS"
        const val AUDIO_DOWNLOAD_QUALITY_HIRES = "HIRES"
        const val AUDIO_DOWNLOAD_QUALITY_JYEFFECT = "JYEFFECT"
        const val AUDIO_DOWNLOAD_QUALITY_SKY = "SKY"
        const val AUDIO_DOWNLOAD_QUALITY_JYMASTER = "JYMASTER"

        /** 旧三档值的读时归一(仅 HIGH 是 8 档之外的历史值) */
        @Deprecated("历史三档值,读时归一到 8 档")
        const val AUDIO_DOWNLOAD_QUALITY_HIGH = "HIGH"

        const val THEME_COLOR_DEFAULT = "DEFAULT"
        const val THEME_COLOR_WALLPAPER = "WALLPAPER"
        const val THEME_COLOR_CUSTOM = "CUSTOM"

        const val DEFAULT_THEME_COLOR_HEX = "FF8ECAE6"

        const val NOW_PLAYING_STYLE_SPOTIFY = "SPOTIFY"
        const val NOW_PLAYING_STYLE_M3_EXPRESSIVE = "M3_EXPRESSIVE"
        const val NOW_PLAYING_STYLE_APPLE_MUSIC = "APPLE_MUSIC"
        const val NOW_PLAYING_STYLE_SOUNDCLOUD = "SOUNDCLOUD"

        const val LYRICS_STYLE_CLASSIC = "CLASSIC"
        const val LYRICS_STYLE_APPLE_MUSIC = "APPLE_MUSIC"

        const val NOTIFICATION_LYRICS_MODE_ORIGINAL = "ORIGINAL"
        const val NOTIFICATION_LYRICS_MODE_ORIGINAL_AND_TRANSLATION = "ORIGINAL_AND_TRANSLATION"

        const val EQUALIZER_TYPE_BUILT_IN = "BUILT_IN"
        const val EQUALIZER_TYPE_SYSTEM = "SYSTEM"

        const val CROSSFADE_DURATION_AUTO = 0

        const val PROXY_TYPE_HTTP = "http"
        const val PROXY_TYPE_SOCKS = "socks"

        // AI
        const val AI_PROVIDER_GEMINI = "gemini"
        const val AI_PROVIDER_OPENAI = "openai"
        const val AI_PROVIDER_DEEPSEEK = "deepseek"
        const val AI_PROVIDER_ZHIPU = "zhipu"

        /** Kimi Code (月之暗面编程套餐): its name in lower case, as the other providers. */
        const val AI_PROVIDER_KIMI_CODE = "kimi_code"
        const val AI_PROVIDER_CUSTOM_OPENAI = "custom_openai"

        /** Kilo's gateway: lyrics translation works with no key, and it has a default model. */
        const val AI_PROVIDER_KILO = "kilo"

        /** Kilo's own router over its free models, the one model that needs no account. */
        const val AI_KILO_MODEL = "kilo-auto/free"

        /**
         * OpenAI-compatible providers the AI client has a preset base URL for, as stored setting →
         * provider name. None but [AI_PROVIDER_KILO] has a default model, so Settings asks for a model ID.
         */
        val AI_PROVIDER_PRESETS: Map<String, String> =
            linkedMapOf(
                "openrouter" to "OpenRouter",
                "groq" to "Groq",
                "deepseek" to "DeepSeek",
                "mistral" to "Mistral AI",
                "xai" to "xAI (Grok)",
                "together" to "Together AI",
                "fireworks" to "Fireworks AI",
                "cerebras" to "Cerebras",
                "anthropic" to "Anthropic",
                AI_PROVIDER_KILO to "Kilo (free, no API key)",
            )

        const val LOCAL_PLAYLIST_FILTER_OLDER_FIRST = "older_first"
        const val LOCAL_PLAYLIST_FILTER_NEWER_FIRST = "newer_first"
        const val LOCAL_PLAYLIST_FILTER_TITLE = "title"
        const val LOCAL_PLAYLIST_FILTER_CUSTOM_ORDER = "custom_order"

        // Auto Backup Frequency
        const val AUTO_BACKUP_FREQUENCY_DAILY = "daily"
        const val AUTO_BACKUP_FREQUENCY_WEEKLY = "weekly"
        const val AUTO_BACKUP_FREQUENCY_MONTHLY = "monthly"
    }
}
