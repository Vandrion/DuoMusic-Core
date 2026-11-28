package com.maxrave.data.mediaservice

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.media.audiofx.LoudnessEnhancer
import com.maxrave.common.ASC
import com.maxrave.common.CUSTOM_ORDER
import com.maxrave.common.Config.ALBUM_CLICK
import com.maxrave.common.Config.PLAYLIST_CLICK
import com.maxrave.common.Config.RADIO_CLICK
import com.maxrave.common.Config.RECOVER_TRACK_QUEUE
import com.maxrave.common.Config.SHARE
import com.maxrave.common.Config.SONG_CLICK
import com.maxrave.common.Config.VIDEO_CLICK
import com.maxrave.common.DESC
import com.maxrave.common.LOCAL_PLAYLIST_ID
import com.maxrave.common.LOCAL_PLAYLIST_ID_SAVED_QUEUE
import com.maxrave.common.NETEASE_CLOUD_DISK_PLAYLIST_ID
import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.common.NETEASE_FM_PLAYLIST_ID
import com.maxrave.common.NETEASE_MV_MEDIA_ID_PREFIX
import com.maxrave.common.NETEASE_PODCAST_QUEUE_PREFIX
import com.maxrave.common.NETEASE_PODCAST_RADIO_QUEUE_PREFIX
import com.maxrave.common.NETEASE_RADIO_APPEND_BATCH
import com.maxrave.common.NETEASE_RADIO_BATCH_SIZE
import com.maxrave.common.NETEASE_RADIO_PLAYLIST_ID_PREFIX
import com.maxrave.common.NETEASE_ARTIST_RADIO_PLAYLIST_ID_PREFIX
import com.maxrave.common.SPONSOR_BLOCK_MIN_SEGMENT_SECONDS
import com.maxrave.common.SPONSOR_BLOCK_SKIP_MARGIN_MS
import com.maxrave.common.SponsorBlockType
import com.maxrave.common.TITLE
import com.maxrave.common.songRadioPlaylistId
import com.maxrave.data.db.Converters
import com.maxrave.data.lastfm.LastfmScrobbler
import com.maxrave.data.repository.NeteasePlayability
import com.maxrave.data.repository.NeteaseRepositoryImpl
import com.maxrave.data.repository.NeteaseArtistRadio
import com.maxrave.data.repository.SearchRepositoryImpl
import com.maxrave.data.repository.toResultSong
import com.maxrave.domain.data.entities.NewFormatEntity
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.mediaService.SponsorSkipSegments
import com.maxrave.domain.data.model.searchResult.songs.Artist
import com.maxrave.domain.data.model.streams.YouTubeWatchEndpoint
import com.maxrave.domain.source.MusicSource
import com.maxrave.domain.data.player.AudioEffects
import com.maxrave.domain.data.player.DelayEffect
import com.maxrave.domain.data.player.EightDDirection
import com.maxrave.domain.data.player.EightDEffect
import com.maxrave.domain.data.player.GenericCastState
import com.maxrave.domain.data.player.GenericCommandButton
import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.data.player.GenericMediaMetadata
import com.maxrave.domain.data.player.GenericPlaybackParameters
import com.maxrave.domain.data.player.GenericTracks
import com.maxrave.domain.data.player.PlayerConstants
import com.maxrave.domain.data.player.PlayerError
import com.maxrave.domain.data.player.ReverbEffect
import com.maxrave.domain.data.player.ReverbPreset
import com.maxrave.domain.extension.isVideo
import com.maxrave.domain.extension.now
import com.maxrave.domain.extension.toGenericMediaItem
import com.maxrave.domain.extension.toSongEntity
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.manager.DataStoreManager.Values.FALSE
import com.maxrave.domain.manager.DataStoreManager.Values.TRUE
import com.maxrave.domain.mediaservice.handler.ControlState
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.mediaservice.handler.NowPlayingTrackState
import com.maxrave.domain.mediaservice.handler.PlayerEvent
import com.maxrave.domain.mediaservice.handler.PlaylistType
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.domain.mediaservice.handler.RadioQueueTrim
import com.maxrave.domain.mediaservice.handler.RepeatState
import com.maxrave.domain.mediaservice.handler.SimpleMediaState
import com.maxrave.domain.mediaservice.handler.SleepTimerState
import com.maxrave.domain.mediaservice.handler.ToastType
import com.maxrave.domain.mediaservice.player.MediaPlayerInterface
import com.maxrave.domain.mediaservice.player.MediaPlayerListener
import com.maxrave.domain.repository.AnalyticsRepository
import com.maxrave.domain.repository.DiscordRepository
import com.maxrave.domain.repository.LocalPlaylistRepository
import com.maxrave.domain.repository.SongRepository
import com.maxrave.domain.repository.StreamRepository
import com.maxrave.domain.utils.FilterState
import com.maxrave.domain.utils.MusicVideoType
import com.maxrave.domain.utils.REPLAY_MIX_PLAYLIST_ID
import com.maxrave.domain.utils.Resource
import com.maxrave.domain.utils.connectArtists
import com.maxrave.domain.utils.isEndlessQueueId
import com.maxrave.domain.utils.isEndlessRadioQueueId
import com.maxrave.domain.utils.toArrayListTrack
import com.maxrave.domain.utils.toListName
import com.maxrave.domain.utils.toSongEntity
import com.maxrave.domain.utils.toTrack
import com.maxrave.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.cancellable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.flow.singleOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.koin.mp.KoinPlatform.getKoin
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import com.maxrave.domain.data.model.metadata.Line

private val TAG = "Media3ServiceHandlerImpl"

internal class MediaServiceHandlerImpl(
    private val dataStoreManager: DataStoreManager,
    private val songRepository: SongRepository,
    private val streamRepository: StreamRepository,
    private val localPlaylistRepository: LocalPlaylistRepository,
    private val analyticsRepository: AnalyticsRepository,
    private val discordRepository: DiscordRepository,
    private val coroutineScope: CoroutineScope,
) : MediaPlayerHandler,
    MediaPlayerListener {
    private val backgroundScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val context: Context = getKoin().get()
    override val player: MediaPlayerInterface = getKoin().get()

    /** 随机播放快照:开着随机时保存队列原序(空列表=装载完成后待洗牌的哨兵),关闭后清空。 */
    private var shuffleRestoreListTracks: List<Track>? = null

    /**
     * 无尽队列快照:普通队列首次转电台前记下原 playlistId/续页令牌/原曲目集,
     * [restoreOriginalQueueAfterEndless](关无尽开关)据此裁回原队列。原生电台/FM 队列不快照。
     */
    private var endlessRestore: EndlessRestore? = null

    private data class EndlessRestore(
        val playlistId: String?,
        val playlistType: PlaylistType?,
        val continuation: String?,
        val originalTrackIds: List<String>,
    )

    @Volatile
    private var discordRPC: RichPresenceClient? = null

    /**
     * Built here rather than injected: it needs nothing this handler does not already hold, and
     * threading it through [createMediaServiceHandler] would mean changing that expect signature
     * and all three actuals for one dependency.
     */
    private val lastfmScrobbler = LastfmScrobbler(dataStoreManager)

    /** 灰歌探针/回退搜索走 Koin 懒取:构造签名保持不动(expect/actual 三端免改) */
    private val neteaseRepository: NeteaseRepositoryImpl by lazy { getKoin().get<NeteaseRepositoryImpl>() }
    private val searchRepository: SearchRepositoryImpl by lazy { getKoin().get<SearchRepositoryImpl>() }

    /** 连续"无版权动作"计数(防整队灰歌/REPEAT_ALL 绕圈跳不停),STATE_READY 归零 */
    private var unavailableChainCount = 0

    /** onPlayerError 置位:其后的 STATE_IDLE 发 Stopped(停转圈)而非 Initial(装载中转圈) */
    private var sawPlaybackError = false

    /**
     * SWITCH_YT 换源记录(曲目 id + 时间戳):换上后 30s 内的第一声播放失败按"换源失败"处理
     * (跳过+专属提示)而非 legacy 超时文案。不能在 STATE_READY 清——adapter 在换源装载**启动**时
     * 就乐观分发 READY,真失败还没发生标记就没了(实测踩坑);也不等切歌回调,纯时间窗自愈。
     */
    private var switchedReplacementMediaId: String? = null
    private var switchedReplacementAt = 0L

    /**
     * PAUSE 档灰歌记录:暂停后播放键(play() 对 ERROR/IDLE 态=原曲重载)会反复重试同一首
     * 灰歌、每次都再失败再 toast——命中此标记时播放键改跳下一首。按 id 比对(换曲/重载
     * 其它歌自然失配),无需时间窗:这首歌就是灰的,跳过永远是对的。
     */
    private var pausedUnavailableMediaId: String? = null

    override var onUpdateNotification: (List<GenericCommandButton>) -> Unit = {}
    override var showToast: (ToastType) -> Unit = {}
    override var pushPlayerError: (PlayerError) -> Unit = {}
    private val _simpleMediaState = MutableStateFlow<SimpleMediaState>(SimpleMediaState.Initial)
    override val simpleMediaState: StateFlow<SimpleMediaState> = _simpleMediaState.asStateFlow()

    private val _nowPlaying = MutableStateFlow<GenericMediaItem?>(player.currentMediaItem)
    override val nowPlaying: StateFlow<GenericMediaItem?> = _nowPlaying.asStateFlow()

    private val _queueData =
        MutableStateFlow<QueueData>(
            QueueData(
                queueState = QueueData.StateSource.STATE_CREATED,
                data = QueueData.Data(),
            ),
        )
    override val queueData = _queueData.asStateFlow()

    private val _controlState =
        MutableStateFlow<ControlState>(
            ControlState(
                isPlaying = player.isPlaying,
                isShuffle = player.shuffleModeEnabled,
                repeatState =
                    when (player.repeatMode) {
                        PlayerConstants.REPEAT_MODE_ONE -> {
                            RepeatState.One
                        }

                        PlayerConstants.REPEAT_MODE_ALL -> {
                            RepeatState.All
                        }

                        PlayerConstants.REPEAT_MODE_OFF -> {
                            RepeatState.None
                        }

                        else -> {
                            RepeatState.None
                        }
                    },
                isLiked = false,
                isNextAvailable = player.hasNextMediaItem(),
                isPreviousAvailable = player.hasPreviousMediaItem(),
                isCrossfading = false,
                volume = 1f,
            ),
        )

    override val controlState: StateFlow<ControlState> = _controlState.asStateFlow()

    private val _nowPlayingState = MutableStateFlow<NowPlayingTrackState>(NowPlayingTrackState.initial())
    override val nowPlayingState: StateFlow<NowPlayingTrackState> = _nowPlayingState.asStateFlow()

    private val _sleepTimerState = MutableStateFlow<SleepTimerState>(SleepTimerState(false, 0))
    override val sleepTimerState: StateFlow<SleepTimerState> = _sleepTimerState.asStateFlow()

    // SponsorBlock skip segments
    private val _skipSegments: MutableStateFlow<List<SponsorSkipSegments>?> = MutableStateFlow<List<SponsorSkipSegments>?>(null)
    override val skipSegments: StateFlow<List<SponsorSkipSegments>?> = _skipSegments.asStateFlow()

    // SponsorBlock's ticked categories, kept current by a collector in init; null while SponsorBlock is
    // off or not loaded yet. The per-tick skip check reads this instead of asking DataStore on every progress tick (one
    // read for the switch plus one per category). Kept identical to JvmMediaPlayerHandlerImpl.
    private val sponsorBlockCategories = MutableStateFlow<Set<String>?>(null)

    private val _format: MutableStateFlow<NewFormatEntity?> = MutableStateFlow<NewFormatEntity?>(null)
    override val format: StateFlow<NewFormatEntity?> = _format.asStateFlow()

    private val _currentSongIndex: MutableStateFlow<Int> = MutableStateFlow(player.currentMediaItemIndex)
    override val currentSongIndex: StateFlow<Int> = _currentSongIndex.asStateFlow()

    private val _castState = MutableStateFlow(GenericCastState.NOT_CASTING)
    override val castState: StateFlow<GenericCastState> = _castState.asStateFlow()

    // System media lyrics use only the existing MediaSession's title slot. The adapter's
    // stored queue keeps the real title/artist, so disabling lyrics restores the song metadata.
    private var lyricLines: List<Line>? = null
    private var currentLyricLine: String? = null

    // MediaId the current line override was applied to. An in-place swap can itself surface
    // as a transition event, so resets must key off the mediaId, not off transition events.
    private var lyricMediaId: String? = null

    override fun updateLyricLines(lines: List<Line>?) {
        lyricLines = lines
        if (lines == null) applyLyricLine(null)
    }

    private fun resetLyricLineForNewTrack(newItem: GenericMediaItem?) {
        lyricLines = null
        if (newItem?.mediaId != null && newItem.mediaId == lyricMediaId) return
        lyricMediaId = null
        applyLyricLine(null)
    }

    /** Last non-empty line whose start time has passed — keeps showing it through instrumental gaps. */
    private fun currentLyricLineAt(positionMs: Long): String? {
        val lines = lyricLines ?: return null
        var text: String? = null
        for (line in lines) {
            val start = line.startTimeMs.toLongOrNull() ?: continue
            if (start <= positionMs) {
                // Some providers leave raw LRC time tags embedded in the line — line-level
                // "[00:12.34]" and word-level "<00:14.5>" (enhanced LRC), decimal comma
                // variants included. They must never reach a notification line.
                val words =
                    line.words
                        .replace(LRC_TIME_TAG, "")
                        .replace(Regex("\\s{2,}"), " ")
                        .trim()
                if (words.isNotEmpty()) text = words
            } else {
                break
            }
        }
        return text
    }

    private companion object {
        val LRC_TIME_TAG = Regex("""[\[<]\d{1,3}:\d{1,2}(?:[.:,]\d{1,3})?[\]>]""")
    }

    private fun applyLyricLine(text: String?) {
        if (text == currentLyricLine) return
        val hadOverride = currentLyricLine != null
        currentLyricLine = text
        // Nothing was overridden, so a null line has nothing to restore — skipping also avoids
        // the redundant item replace (and its transition bounce) on every fresh track.
        if (text == null && !hadOverride) return
        val item = player.currentMediaItem ?: return
        val metadata = item.metadata ?: return
        lyricMediaId = text?.let { item.mediaId }
        if (text != null) {
            // Lyric on top (title slot — the line every renderer, capsule layouts included,
            // shows first), real title and artist demoted to the second line.
            val secondLine =
                listOfNotNull(
                    metadata.title?.takeIf { it.isNotBlank() },
                    metadata.artist?.takeIf { it.isNotBlank() },
                ).joinToString(" - ")
            player.updateCurrentItemTexts(title = text, artist = secondLine)
        } else {
            player.updateCurrentItemTexts(
                title = metadata.title.orEmpty(),
                artist = metadata.artist.orEmpty(),
            )
        }
    }

    // List of Specific variables

    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var secondLoudnessEnhancer: LoudnessEnhancer? = null

    private var skipSilent = false

    private var normalizeVolume = false

    /** Written by the equalizer-type collector; read on the player's thread by [shouldOpenOrCloseEqualizerIntent]. */
    @Volatile
    private var systemEqualizerSelected = false

    private var watchTimeList: ArrayList<Float> = arrayListOf()

    private var volumeNormalizationJob: Job? = null

    private var sleepTimerJob: Job? = null

    /** How long the sleep timer spends ramping the volume down before it stops playback. */
    private val sleepFadeDurationMs = 5_000L

    /** Steps in that ramp — 50, matching the crossfade ramp, so 100ms per step at 5 seconds. */
    private val sleepFadeSteps = 50

    /**
     * Silence held after the ramp before playback is actually stopped.
     *
     * The gain is applied in the audio pipeline, ahead of the sink, so it reaches the speaker one
     * buffer late — AudioTrack alone holds 250–750 ms. Pausing the moment the ramp hits zero would
     * therefore cut while the audible level is still around -12 dBFS, which is exactly the abrupt
     * stop this feature exists to remove. Sized above the largest buffer media3 will allocate.
     */
    private val sleepFadeTailMs = 800L

    private var getSkipSegmentsJob: Job? = null

    private var getFormatJob: Job? = null

    private var progressJob: Job? = null

    private var bufferedJob: Job? = null

    private var updateNotificationJob: Job? = null

    private var toggleLikeJob: Job? = null

    private var loadJob: Job? = null
    private val restoreQueueMutex = Mutex()

    // Set by restoreQueueAndPlay before it contends for restoreQueueMutex, so a startup
    // restore already holding the lock can honour the play request itself instead of
    // finishing paused. One-way for the life of the process: mayBeRestoreQueue only ever
    // runs once, from init.
    @Volatile
    private var playRequestedDuringRestore = false

    // Set by restoreSavedQueue once the saved track is in the player - i.e. once a play request
    // can be honoured without the rest of the queue. Written after the addMediaItem that reads
    // [playRequestedDuringRestore] and re-read immediately afterwards, so the restore and a
    // resumption request racing it can never both miss the other's write: whichever runs second
    // sees the first, and exactly one of them starts playback.
    @Volatile
    private var restoreHasPrimedPlayer = false

    private var songEntityJob: Job? = null

    private var jobWatchtime: Job? = null

    private var getDataOfNowPlayingTrackStateJob: Job? = null

    // Discord Rich Presence is pushed event-driven (song change, resume, seek, speed) instead of on
    // the 100ms progress tick: the gateway only tolerates a few presence updates per minute, so the
    // old 10Hz spam kept disconnecting the socket and froze presence on the previous song (#2236).
    // Ordering uses a monotonic sequence (rpcEventSeq), NOT wall-clock time, since the wall clock can
    // step backward (NTP/manual) and would otherwise freeze presence. Snapshots are written with a
    // compare-and-keep-newest update (never overwriting a newer `seq` with an older one, regardless of
    // suspend-resume interleaving) and conflated through a single sender (rpcSenderJob), which drops
    // any snapshot older than the last one it handled and drops snapshots while playback isn't active
    // (per controlState.isPlaying) so a stale in-flight send can't resurrect presence after pause/close.
    private val rpcEventSeq = AtomicLong(0L)

    private data class RpcSnapshot(
        val song: SongEntity,
        val progressMs: Long,
        val durationMs: Long,
        val speed: Float,
        val seq: Long,
    )

    private val rpcSnapshotFlow = MutableStateFlow<RpcSnapshot?>(null)

    @Volatile
    private var rpcSenderJob: Job? = null

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }

    private fun fromListIntToString(list: List<Int>?): String? = list?.let { json.encodeToString(list) }

    private fun fromStringToListInt(value: String?): List<Int>? =
        try {
            value?.let { json.decodeFromString<List<Int>>(it) }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }

    //
    init {
        // Remove the experimental Live Update left by older builds. It produced a second
        // capsule beside the native music capsule; lyrics now use the media session alone.
        context.getSystemService(NotificationManager::class.java)?.apply {
            cancel(2027)
            deleteNotificationChannel("duomusic_nowbar_lyrics")
        }
        player.addListener(this)
        progressJob = Job()
        bufferedJob = Job()
        sleepTimerJob = Job()
        volumeNormalizationJob = Job()
        updateNotificationJob = Job()
        toggleLikeJob = Job()
        loadJob = Job()
        songEntityJob = Job()
        getSkipSegmentsJob = Job()
        getFormatJob = Job()
        jobWatchtime = Job()
        skipSilent = runBlocking { dataStoreManager.skipSilent.first() == TRUE }
        // Collected rather than read once like the settings around it: the equalizer is adjusted
        // while music is playing, and a curve that only takes effect after a restart is useless
        // for judging what you just changed.
        backgroundScope.launch {
            // While the system equalizer is selected the built-in curve goes flat, the same as its own switch being off.
            combine(
                dataStoreManager.equalizerType,
                dataStoreManager.equalizerEnabled,
                dataStoreManager.equalizerBands,
                dataStoreManager.equalizerPreamp,
            ) { type, enabled, bands, preamp -> Triple(enabled == TRUE && type != DataStoreManager.EQUALIZER_TYPE_SYSTEM, bands, preamp) }
                .distinctUntilChanged()
                .collect { (enabled, bands, preamp) ->
                    // Switched off sends a flat curve rather than skipping the call: the filter
                    // has to actually come out of the audio chain, and the stored bands are left
                    // alone so switching back on returns to the user's own shape.
                    player.setEqualizer(
                        bandsDb =
                            if (enabled) bands.split(",").mapNotNull { it.trim().toFloatOrNull() } else emptyList(),
                        preampDb = if (enabled) preamp else 0f,
                    )
                }
        }
        // Switching while music plays must hand over at once, or both equalizers run together: the
        // adapter only asks to open or close when the player's own state changes, not the setting.
        backgroundScope.launch {
            dataStoreManager.equalizerType
                .map { it == DataStoreManager.EQUALIZER_TYPE_SYSTEM }
                .distinctUntilChanged()
                .collect { system ->
                    if (system == systemEqualizerSelected) return@collect
                    systemEqualizerSelected = system
                    // Main, like the adapter's own calls: both read the player's audio session.
                    withContext(Dispatchers.Main) {
                        if (!system) {
                            sendCloseEqualizerIntent()
                        } else if (player.isPlaying) {
                            sendOpenEqualizerIntent()
                        }
                    }
                }
        }
        // A collector of its own rather than more legs on the equalizer's: `combine` takes at most
        // five flows with a lambda, and these seven fold into two halves that each stand alone.
        backgroundScope.launch {
            val delayEffects =
                combine(
                    dataStoreManager.delayEnabled,
                    dataStoreManager.delayTimeMs,
                    dataStoreManager.delayFeedback,
                    dataStoreManager.delayMix,
                ) { enabled, timeMs, feedback, mix ->
                    // Off is null rather than a zero mix: the filter has to actually come out of
                    // the audio chain, and the stored values are left alone so switching back on
                    // returns to the user's own settings.
                    if (enabled == TRUE) DelayEffect(timeMs = timeMs, feedback = feedback, mix = mix) else null
                }
            val reverbEffects =
                combine(
                    dataStoreManager.reverbEnabled,
                    dataStoreManager.reverbPreset,
                    dataStoreManager.reverbMix,
                ) { enabled, presetName, mix ->
                    if (enabled == TRUE) {
                        ReverbEffect(
                            // A room written by a newer build is a name this one has never heard
                            // of; falling back beats letting valueOf take the whole collector down.
                            preset = runCatching { ReverbPreset.valueOf(presetName) }.getOrDefault(ReverbPreset.HALL),
                            mix = mix,
                        )
                    } else {
                        null
                    }
                }
            combine(delayEffects, reverbEffects) { echo, room -> AudioEffects(delay = echo, reverb = room) }
                .distinctUntilChanged()
                .collect { effects -> player.setAudioEffects(effects) }
        }
        backgroundScope.launch {
            combine(
                dataStoreManager.eightDEnabled,
                dataStoreManager.eightDDirection,
                dataStoreManager.eightDPeriodSeconds,
            ) { enabled, direction, seconds ->
                if (enabled == TRUE) {
                    EightDEffect(EightDDirection.fromStored(direction), seconds).normalized()
                } else {
                    null
                }
            }.distinctUntilChanged().collect { player.setEightD(it) }
        }
        normalizeVolume =
            runBlocking { dataStoreManager.normalizeVolume.first() == TRUE }
        _nowPlaying.value = player.currentMediaItem
        if (runBlocking { dataStoreManager.saveStateOfPlayback.first() } == TRUE) {
            Logger.d(TAG, "SaveStateOfPlayback TRUE")
            val shuffleKey = runBlocking { dataStoreManager.shuffleKey.first() }
            val repeatKey = runBlocking { dataStoreManager.repeatKey.first() }
            Logger.d(TAG, "Shuffle: $shuffleKey")
            Logger.d(TAG, "Repeat: $repeatKey")
            val restoredShuffle = shuffleKey == TRUE
            val restoredRepeatMode =
                when (repeatKey) {
                    DataStoreManager.REPEAT_ONE -> PlayerConstants.REPEAT_MODE_ONE
                    DataStoreManager.REPEAT_ALL -> PlayerConstants.REPEAT_MODE_ALL
                    else -> PlayerConstants.REPEAT_MODE_OFF
                }
            // 物理随机(网易官方同款):恢复只置哨兵,等队列装载完成(load 尾部)统一洗牌
            if (restoredShuffle) shuffleRestoreListTracks = emptyList()
            player.repeatMode = restoredRepeatMode
            // Ensure controlState is in sync after restore, regardless of listener callbacks
            _controlState.value =
                _controlState.value.copy(
                    isShuffle = restoredShuffle,
                    repeatState =
                        when (restoredRepeatMode) {
                            PlayerConstants.REPEAT_MODE_ONE -> RepeatState.One
                            PlayerConstants.REPEAT_MODE_ALL -> RepeatState.All
                            else -> RepeatState.None
                        },
                )
        }
        mayBeRestoreQueue()
        coroutineScope.launch {
            val controlStateJob =
                launch {
                    controlState.collectLatest {
                        updateNotification()
                    }
                }
            val sponsorBlockCategoriesJob =
                launch {
                    combine(
                        SponsorBlockType.toList().map { type ->
                            dataStoreManager.getString(type.value).map { if (it == TRUE) type.value else null }
                        },
                    ) { ticked -> ticked.filterNotNull().toSet() }
                        .combine(dataStoreManager.sponsorBlockEnabled) { ticked, enabled -> ticked.takeIf { enabled == TRUE } }
                        .collect { sponsorBlockCategories.value = it }
                }
            val skipSegmentsJob =
                launch {
                    simpleMediaState
                        .filter { it is SimpleMediaState.Progress }
                        .map {
                            val current = (it as SimpleMediaState.Progress).progress
                            val duration = player.duration
                            if (duration > 0L) {
                                (current.toFloat() / player.duration) * 100
                            } else {
                                -1f
                            }
                        }.filter { it >= 0f }
                        .distinctUntilChanged()
                        .collect { current ->
                            val categories = sponsorBlockCategories.value
                            val skipSegments = skipSegments.value
                            if (categories != null && player.duration > 0L && skipSegments != null) {
                                for (skip in skipSegments) {
                                    if (categories.contains(skip.category)) {
                                        if (skip.segment[1] - skip.segment[0] < SPONSOR_BLOCK_MIN_SEGMENT_SECONDS) {
                                            continue
                                        }
                                        val firstPart = ((skip.segment[0] / skip.videoDuration) * 100).toFloat()
                                        val secondPart =
                                            ((skip.segment[1] / skip.videoDuration) * 100).toFloat()
                                        if (current in firstPart..secondPart) {
                                            Logger.w(TAG, "Seek to $secondPart")
                                            Logger.d(TAG, "Seek to Cr: $current, First: $firstPart, Second: $secondPart")
                                            skipSegment(
                                                (secondPart * player.duration).toLong() / 100 + SPONSOR_BLOCK_SKIP_MARGIN_MS,
                                            )
                                            showToast(ToastType.SponsorBlockSkip(skip.category))
                                        }
                                    }
                            }
                        }
                    }
                }
            val notificationLyricsJob =
                launch {
                    // Observe the switch directly as well as playback progress: turning it
                    // off must restore title/artist even while playback (and its ticker) is paused.
                    combine(simpleMediaState, dataStoreManager.notificationLyrics) { state, enabled ->
                        if (enabled == TRUE) {
                            val position = (state as? SimpleMediaState.Progress)?.progress ?: player.currentPosition
                            currentLyricLineAt(position)
                        } else {
                            null
                        }
                    }.collect { line -> applyLyricLine(line) }
                }
            val playbackJob =
                launch {
                    format.collectLatest { formatTemp ->
                        if (dataStoreManager.sendBackToGoogle.first() == TRUE) {
                            if (formatTemp != null) {
                                println("format in viewModel: $formatTemp")
                                Logger.d(TAG, "Collect format ${formatTemp.videoId}")
                                Logger.w(TAG, "Format expire at ${formatTemp.expiredTime}")
                                Logger.i(TAG, "AtrUrl ${formatTemp.playbackTrackingAtrUrl}")
                                initPlayback(
                                    formatTemp.playbackTrackingVideostatsPlaybackUrl,
                                    formatTemp.playbackTrackingAtrUrl,
                                    formatTemp.playbackTrackingVideostatsWatchtimeUrl,
                                    formatTemp.cpn,
                                )
                            }
                        }
                    }
                }
            val playbackSpeedPitchJob =
                launch {
                    combine(dataStoreManager.playbackSpeed, dataStoreManager.pitch) { speed, pitch ->
                        Pair(speed, pitch)
                    }.collectLatest { pair ->
                        Logger.w(TAG, "Playback speed: ${pair.first}, Pitch: ${pair.second}")
                        player.playbackParameters =
                            GenericPlaybackParameters(
                                pair.first,
                                2f.pow(pair.second.toFloat() / 12),
                            )
                        Logger.w(TAG, "Playback current speed: ${player.playbackParameters.speed}, Pitch: ${player.playbackParameters.pitch}")
                        // A speed change shifts the RPC start/end timestamps (Discord renders the bar
                        // from timestamps client-side), so refresh presence while actively playing.
                        if (player.isPlaying) {
                            nowPlayingState.value.songEntity?.let { updateDiscordRpc(it) }
                        }
                    }
                }
            val discordRPCEnabledJob =
                launch {
                    // Run Rich Presence only when it's enabled AND the user is logged in. Building a
                    // client with a blank token makes the gateway loop connect→identify-fail→
                    // reconnect forever and drains the battery (issue #2157). Combining both flows also
                    // tears the RPC down the moment the user logs out.
                    combine(
                        dataStoreManager.richPresenceEnabled,
                        discordRepository.loggedIn,
                    ) { enabled, loggedIn ->
                        enabled == TRUE && loggedIn
                    }.distinctUntilChanged().collectLatest { shouldRun ->
                        if (shouldRun) {
                            // Both branches below are independently idempotent: a toggle on→off→on
                            // race must not skip (re)creating whichever of discordRPC/rpcSenderJob
                            // dropped out (#Fix 6).
                            if (discordRPC == null) {
                                discordRPC = createRichPresenceClient(discordRepository)
                            }
                            if (rpcSenderJob?.isActive != true) {
                                // One sender for the whole RPC lifetime: collectLatest cancels an
                                // in-flight send (socket spin-wait or artwork HTTP) the moment a newer
                                // snapshot arrives, giving both ordering and latest-wins.
                                rpcSenderJob =
                                    coroutineScope.launch(Dispatchers.IO) {
                                        var lastHandledSeq = 0L
                                        rpcSnapshotFlow.filterNotNull().collectLatest { snap ->
                                            if (snap.seq < lastHandledSeq) return@collectLatest
                                            lastHandledSeq = snap.seq
                                            // Drop it if playback stopped meanwhile — e.g. a seek's
                                            // updateDiscordRpc() suspends at playbackSpeed.first() and
                                            // its snapshot lands here after onIsPlayingChanged(false)
                                            // already closed the RPC (Fix 1). controlState.value is a
                                            // safe field read from Dispatchers.IO, unlike player.isPlaying.
                                            if (!controlState.value.isPlaying) return@collectLatest
                                            discordRPC
                                                ?.updateSong(snap.progressMs, snap.durationMs, snap.speed, snap.song)
                                                ?.onFailure { if (it !is CancellationException) Logger.e(TAG, "Discord RPC update failed: ${it.message}") }
                                        }
                                    }
                                nowPlayingState.value.songEntity?.let { song ->
                                    backgroundScope.launch {
                                        updateDiscordRpc(song)
                                    }
                                }
                            }
                        } else {
                            // NonCancellable: this cleanup must run to completion even if a newer
                            // upstream emission cancels this collectLatest action mid-flight, otherwise
                            // the next `shouldRun` pass could see a half-torn-down state (Fix 6).
                            withContext(NonCancellable) {
                                rpcSenderJob?.cancel()
                                rpcSenderJob = null
                                if (discordRPC?.isRpcRunning() == true) {
                                    discordRPC?.closeRPC()
                                }
                                discordRPC = null
                                // Drop any retained snapshot so a relaunched sender (fresh
                                // lastHandledSeq = 0) can't replay a stale update to the freshly created
                                // socket on an off→on toggle (Fix B). rpcEventSeq itself is NOT reset —
                                // it must stay monotonic across toggles.
                                rpcSnapshotFlow.value = null
                            }
                        }
                    }
                }
            controlStateJob.join()
            sponsorBlockCategoriesJob.join()
            skipSegmentsJob.join()
            playbackJob.join()
            playbackSpeedPitchJob.join()
            discordRPCEnabledJob.join()
        }
    }

    private fun getDataOfNowPlayingState(mediaItem: GenericMediaItem) {
        val videoId =
            if (mediaItem.isVideo()) {
                mediaItem.mediaId.removePrefix(MERGING_DATA_TYPE.VIDEO)
            } else {
                mediaItem.mediaId
            }
        val track =
            queueData.value.data.listTracks
                .find { it.videoId == videoId }
        _nowPlayingState.update {
            it.copy(
                mediaItem = mediaItem,
                track = track,
            )
        }
        _format.value = null
        _skipSegments.value = null
        getDataOfNowPlayingTrackStateJob?.cancel()
        getDataOfNowPlayingTrackStateJob =
            coroutineScope.launch {
                Logger.w(TAG, "getDataOfNowPlayingState: $videoId")
                Logger.d(TAG, "getDataOfNowPlayingState: ${track?.thumbnails}")
                songRepository.getSongById(videoId).cancellable().singleOrNull().let { found ->
                    // 元数据回填:存档行可能被老混合页映射冻成无 id 形状(artistId=[""]/album 空白),
                    // 而播放已存行走本分支不 insertSong(IGNORE 自愈够不着)——队列行的新鲜
                    // 元数据在这里补齐,返回合并行让详情卡/跳转立即可用(不等 DB Flow 重发)。
                    val songEntity =
                        found?.let { existing ->
                            track?.let { queueTrack ->
                                songRepository.backfillSongMetadata(queueTrack.toSongEntity(), existing)
                            } ?: existing
                        }
                    if (songEntity != null) {
                        _controlState.update { it.copy(isLiked = songEntity.liked) }
                        var thumbUrl =
                            track?.thumbnails?.lastOrNull()?.url
                                ?: songEntity.thumbnails
                                ?: "http://i.ytimg.com/vi/${songEntity.videoId}/maxresdefault.jpg"
                        Logger.d(TAG, "getDataOfNowPlayingState before: $thumbUrl")
                        thumbUrl = Regex("=w\\d+-h\\d+").replace(thumbUrl, "=w544-h544")
                        Logger.d(TAG, "getDataOfNowPlayingState: $thumbUrl")
                        if (songEntity.thumbnails != thumbUrl) {
                            songRepository.updateThumbnailsSongEntity(thumbUrl, songEntity.videoId).singleOrNull()?.let {
                                Logger.d(TAG, "getDataOfNowPlayingState: Updated thumbs $it")
                            }
                        }
                        // Rows written before the parsers carried YouTube's real MUSIC_VIDEO_TYPE_*
                        // hold an invented label ("Song", "video", a view count). They are corrected
                        // here as the user plays them rather than by a migration. normalize() drops
                        // anything that is not a real type, so an unknown never overwrites a known one.
                        MusicVideoType.normalize(track?.videoType)?.let { freshVideoType ->
                            if (songEntity.videoType != freshVideoType) {
                                songRepository.updateVideoTypeSongEntity(freshVideoType, songEntity.videoId).singleOrNull()?.let {
                                    Logger.d(TAG, "getDataOfNowPlayingState: Updated videoType $it")
                                }
                            }
                        }
                        songRepository.updateSongInLibrary(now(), songEntity.videoId).singleOrNull().let {
                            Logger.d(TAG, "getDataOfNowPlayingState: $it")
                        }
                        songRepository.updateListenCount(songEntity.videoId)
                        _nowPlayingState.update {
                            it.copy(
                                songEntity =
                                    songEntity.copy(
                                        thumbnails = thumbUrl,
                                    ),
                            )
                        }
                        updateDiscordRpc(songEntity)
                        // Launched separately: "now playing" is a network round trip, and this job
                        // still has the rest of the track state to publish.
                        coroutineScope.launch { lastfmScrobbler.onTrackStarted(songEntity) }
                    } else {
                        // 网易 MV 无 DB 行走这里,但 isLiked 由 mvDetail.subed 专管——
                        // 重置 false 会覆盖收藏对账结果(transition 重发时翻回空心,实测)
                        if (!videoId.startsWith(NETEASE_MV_MEDIA_ID_PREFIX)) {
                            _controlState.update { it.copy(isLiked = false) }
                        }
                        var thumbUrl =
                            track?.thumbnails?.lastOrNull()?.url
                                ?: "http://i.ytimg.com/vi/${track?.videoId}/maxresdefault.jpg"
                        Logger.d(TAG, "getDataOfNowPlayingState before: $thumbUrl")
                        thumbUrl = Regex("=w\\d+-h\\d+").replace(thumbUrl, "=w544-h544")
                        val songEntity =
                            (track?.toSongEntity() ?: mediaItem.toSongEntity()).copy(
                                thumbnails = thumbUrl,
                            )
                        // 网易 MV 不是歌:合成行只留在内存驱动 UI 字段,不落 song 表
                        //(假 YT source 行)、不 scrobble Last.fm(污染听歌记录);RPC 展示 MV 名无害保留
                        val isNeteaseMv = track?.videoId?.startsWith(NETEASE_MV_MEDIA_ID_PREFIX) == true
                        if (!isNeteaseMv) {
                            songRepository
                                .insertSong(
                                    songEntity,
                                ).singleOrNull()
                                ?.let {
                                    Logger.w(TAG, "getDataOfNowPlayingState: $it")
                                }
                        }
                        Logger.w(TAG, "getDataOfNowPlayingState: $songEntity")
                        _nowPlayingState.update {
                            it.copy(
                                songEntity = songEntity,
                            )
                        }
                        updateDiscordRpc(songEntity)
                        // Launched separately: "now playing" is a network round trip, and this job
                        // still has the rest of the track state to publish.
                        if (!isNeteaseMv) {
                            coroutineScope.launch { lastfmScrobbler.onTrackStarted(songEntity) }
                        }
                    }
                }
                songEntityJob?.cancel()
                songEntityJob =
                    coroutineScope.launch {
                        songRepository.getSongAsFlow(videoId).cancellable().filterNotNull().collectLatest { songEntity ->
                            if (dataStoreManager.explicitContentEnabled.first() == FALSE && songEntity.isExplicit) {
                                showToast(ToastType.ExplicitContent)
                                if (player.hasNextMediaItem()) {
                                    player.seekToNext()
                                } else if (player.hasPreviousMediaItem()) {
                                    player.seekToPrevious()
                                } else {
                                    player.stop()
                                }
                                return@collectLatest
                            }
                            _nowPlayingState.update {
                                it.copy(
                                    songEntity = songEntity,
                                )
                            }
                            _controlState.update {
                                it.copy(
                                    isLiked = songEntity.liked,
                                )
                            }
                        }
                    }
                // SponsorBlock 只索引 YT videoId,网易数字 ID/网易 MV 查询恒空,别白发请求
                if (dataStoreManager.sponsorBlockEnabled.first() == TRUE &&
                    videoId.toLongOrNull() == null &&
                    !videoId.startsWith(NETEASE_MV_MEDIA_ID_PREFIX)
                ) {
                    getSkipSegments(videoId)
                } else {
                    _skipSegments.value = null
                }
                if (dataStoreManager.sendBackToGoogle.first() == TRUE) {
                    getFormat(videoId)
                }
            }
    }

    private fun getSkipSegments(videoId: String) {
        _skipSegments.value = null
        coroutineScope.launch {
            streamRepository.getSkipSegments(videoId).collect { response ->
                when (response) {
                    is Resource.Success -> {
                        _skipSegments.value = response.data
                    }

                    is Resource.Error -> {
                        Logger.e(TAG, "getSkipSegments: ${response.message}")
                        _skipSegments.value = null
                    }
                }
            }
        }
    }

    private fun getFormat(mediaId: String?) {
        getFormatJob?.cancel()
        getFormatJob =
            coroutineScope.launch {
                if (mediaId != null) {
                    streamRepository.getFormatFlow(mediaId).cancellable().collectLatest { f ->
                        Logger.d(TAG, "Get format for $mediaId: itag ${f?.itag}, expires ${f?.expiredTime}")
                        if (f != null) {
                            _format.emit(f)
                        } else {
                            _format.emit(null)
                        }
                    }
                }
            }
    }

    /** The queue id the watch-time reports carry: none for the local Replay Mix, a made-up id. */
    private val reportedPlaylistId: String?
        get() = queueData.value.data.playlistId?.takeUnless { it == REPLAY_MIX_PLAYLIST_ID }

    private fun initPlayback(
        playback: String?,
        atr: String?,
        watchTime: String?,
        cpn: String?,
    ) {
        jobWatchtime?.cancel()
        coroutineScope.launch {
            if (playback != null && atr != null && watchTime != null && cpn != null) {
                watchTimeList = arrayListOf()
                streamRepository
                    .initPlayback(playback, atr, watchTime, cpn, reportedPlaylistId)
                    .collect {
                        if (it.first == 204) {
                            Logger.d("Check initPlayback", "Success")
                            watchTimeList.add(0f)
                            watchTimeList.add(5.54f)
                            watchTimeList.add(it.second)
                            updateWatchTime()
                        }
                    }
            }
        }
    }

    private fun updateWatchTime() {
        coroutineScope.launch {
            jobWatchtime =
                launch {
                    simpleMediaState.collect { state ->
                        if (state is SimpleMediaState.Progress) {
                            val value = state.progress
                            if (value > 0 && watchTimeList.isNotEmpty()) {
                                val second = (value / 1000).toFloat()
                                if (second in watchTimeList.last()..watchTimeList.last() + 1.2f) {
                                    val watchTimeUrl =
                                        _format.value?.playbackTrackingVideostatsWatchtimeUrl
                                    val cpn = _format.value?.cpn
                                    if (second + 20.23f < (player.duration / 1000).toFloat()) {
                                        watchTimeList.add(second + 20.23f)
                                        if (watchTimeUrl != null && cpn != null) {
                                            streamRepository
                                                .updateWatchTime(
                                                    watchTimeUrl,
                                                    watchTimeList,
                                                    cpn,
                                                    reportedPlaylistId,
                                                ).collect { response ->
                                                    if (response == 204) {
                                                        Logger.d("Check updateWatchTime", "Success")
                                                    }
                                                }
                                        }
                                    } else {
                                        watchTimeList.clear()
                                        if (watchTimeUrl != null && cpn != null) {
                                            streamRepository
                                                .updateWatchTimeFull(
                                                    watchTimeUrl,
                                                    cpn,
                                                    reportedPlaylistId,
                                                ).collect { response ->
                                                    if (response == 204) {
                                                        Logger.d("Check updateWatchTimeFull", "Success")
                                                    }
                                                }
                                        }
                                    }
                                    Logger.w("Check updateWatchTime", watchTimeList.toString())
                                }
                            }
                        }
                    }
                }
            jobWatchtime?.join()
        }
    }

    private fun updateNextPreviousTrackAvailability() {
        _controlState.value =
            _controlState.value.copy(
                isNextAvailable = player.hasNextMediaItem(),
                // On the first track of the queue Previous restarts it, so the button stays usable there,
                // except under Repeat All in a radio or a mix, where it would wrap round to the end of a
                // queue that keeps loading more.
                isPreviousAvailable =
                    (player.hasPreviousMediaItem() || currentOrderIndex() == 0) &&
                        !(
                            player.repeatMode == PlayerConstants.REPEAT_MODE_ALL &&
                                currentOrderIndex() == 0 &&
                                queueData.value.data.playlistId?.isEndlessQueueId() == true
                        ),
            )
    }

    private fun addMediaItemNotSet(
        mediaItem: GenericMediaItem,
        index: Int? = null,
    ) {
        index?.let {
            player.addMediaItem(it, mediaItem)
        } ?: player.addMediaItem(mediaItem)
        if (player.mediaItemCount == 1) {
            player.prepare()
            player.playWhenReady = true
        }
        updateNextPreviousTrackAvailability()
    }

    private fun moveMediaItem(
        fromIndex: Int,
        newIndex: Int,
    ) {
        player.moveMediaItem(fromIndex, newIndex)
        _currentSongIndex.value = player.currentMediaItemIndex
    }

    private fun skipSegment(position: Long) {
        if (position in 0..player.duration) {
            player.seekTo(position)
        } else if (position > player.duration) {
            player.seekToNext()
        }
    }

    private fun sendOpenEqualizerIntent() {
        // No local audio session to expose to an equalizer while casting (or before one exists).
        if (_castState.value.isRemote || player.audioSessionId == PlayerConstants.AUDIO_SESSION_ID_UNSET) return
        context.sendBroadcast(
            Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, player.audioSessionId)
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
            },
        )
    }

    private fun sendCloseEqualizerIntent() {
        if (_castState.value.isRemote || player.audioSessionId == PlayerConstants.AUDIO_SESSION_ID_UNSET) return
        context.sendBroadcast(
            Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION).apply {
                putExtra(AudioEffect.EXTRA_AUDIO_SESSION, player.audioSessionId)
                // Mandatory per AudioEffect's javadoc, and missing from the pre-2.0.0 code this was
                // restored from. AOSP's MusicFX returns early on a null package and closes sessions
                // by package, so without it every CLOSE was ignored — and switching from the system
                // equalizer back to the built-in one left both running until the track ended.
                putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
            },
        )
    }

    @SuppressLint("PrivateResource")
    private fun updateNotification() {
        updateNotificationJob?.cancel()
        updateNotificationJob =
            coroutineScope.launch {
                var id = (player.currentMediaItem?.mediaId ?: "")
                if (id.contains("Video")) {
                    id = id.removePrefix("Video")
                }
                // 网易 MV 无 DB 行,liked 由 mvDetail.subed 驱动(现值保留),查库只会拿回
                // 恒 false 覆盖收藏对账结果(updateNotification 播放态变化高频重入,实测
                // 2ms 内把 like(true) 翻回)。播客节目同病:节目赞是 A_DJ_1_ 云端资源态,
                // Room song.liked 恒 false 且写入不回写,切歌后的真值由 refreshRemoteSongLike
                // 拉服务端落 controlState——这里查库只会把它翻回未赞。判定走队列哨兵
                // (CR-22:只认 NETEASE_PODCAST_ 前缀,禁用曲目形状指纹)。
                val liked =
                    if (id.startsWith(NETEASE_MV_MEDIA_ID_PREFIX) ||
                        _queueData.value?.data?.isNeteasePodcastQueue == true
                    ) {
                        _controlState.value.isLiked
                    } else {
                        songRepository
                            .getSongById(id)
                            .singleOrNull()
                            ?.liked ?: false
                    }
                Logger.w("Check liked", liked.toString())
                _controlState.value = _controlState.value.copy(isLiked = liked)
                onUpdateNotification.invoke(
                    listOf(
                        GenericCommandButton.Like(liked),
                        GenericCommandButton.Shuffle(isShuffled = _controlState.value.isShuffle),
                        GenericCommandButton.Repeat(repeatState = _controlState.value.repeatState),
                        GenericCommandButton.Radio,
                    ),
                )
            }
    }

    // Region: Override functions
    override fun startProgressUpdate() {
        // Cancel any previous loop first: onIsPlayingChanged(true) can fire repeatedly
        // (crossfade swap, rebuffer→ready, resume-on-focus-gain) and a leaked loop would
        // otherwise multiply both the UI updates and the periodic position writes (#2152).
        progressJob?.cancel()
        progressJob =
            coroutineScope.launch {
                // Persist the playback position to DataStore on this interval so a sudden
                // service/process kill while playing in the background (aggressive OEMs)
                // still restores the correct position instead of restarting the track from
                // the beginning (#2152). The position is otherwise only saved on pause /
                // track change / release, which misses uninterrupted background playback.
                val positionPersistIntervalMs = 5_000L
                // Named so the persist counter below cannot drift out of step with it, which is
                // what a second hardcoded copy of the number did.
                val tickIntervalMs = 50L
                var sinceLastPositionSaveMs = 0L
                while (true) {
                    delay(tickIntervalMs)
                    _simpleMediaState.value = SimpleMediaState.Progress(player.currentPosition)
                    sinceLastPositionSaveMs += tickIntervalMs
                    if (sinceLastPositionSaveMs >= positionPersistIntervalMs) {
                        sinceLastPositionSaveMs = 0
                        mayBeSaveRecentPosition()
                        // Riding the existing 5s tick instead of adding one: the scrobble point is
                        // half the track or four minutes, so five seconds of granularity is plenty
                        // and the 100ms loop stays as cheap as it was.
                        lastfmScrobbler.onProgress(player.currentPosition)
                    }
                }
            }
    }

    override fun startBufferedUpdate() {
        // Same reason as startProgressUpdate above: this is reached once per track load and once
        // per stall, and stopBufferedUpdate only cancels the newest job — so every earlier loop
        // survives and keeps pushing Loading every 500 ms for the rest of the session.
        bufferedJob?.cancel()
        bufferedJob =
            coroutineScope.launch {
                while (true) {
                    delay(500)
                    _simpleMediaState.value =
                        SimpleMediaState.Loading(player.bufferedPercentage, player.duration)
                    val current = nowPlayingState.value.songEntity
                    if (current?.durationSeconds == 0 && player.duration > 0L) {
                        _nowPlayingState.update {
                            it.copy(
                                songEntity =
                                    current.copy(
                                        durationSeconds = (player.duration / 1000).toInt(),
                                    ),
                            )
                        }
                    }
                }
            }
    }

    override fun stopProgressUpdate() {
        progressJob?.cancel()
        Logger.w(TAG, "stopProgressUpdate: ${progressJob?.isActive}")
    }

    override fun stopBufferedUpdate() {
        bufferedJob?.cancel()
        // Deliberately emits nothing: this runs when buffering *ends*, so publishing Loading here
        // said the opposite of what happened.
    }

    override suspend fun onPlayerEvent(playerEvent: PlayerEvent) {
        when (playerEvent) {
            is PlayerEvent.UpdateVolume -> {}

            PlayerEvent.Backward -> {
                player.seekBack()
            }

            PlayerEvent.Forward -> {
                player.seekForward()
            }

            PlayerEvent.PlayPause -> {
                if (player.isPlaying) {
                    player.pause()
                    stopProgressUpdate()
                } else if (
                    pausedUnavailableMediaId != null &&
                    player.currentMediaItem?.mediaId?.removePrefix("Video") == pausedUnavailableMediaId
                ) {
                    // PAUSE 档灰歌:重载必再失败(播放键循环根因),改跳下一首/队尾保持暂停
                    if (player.hasNextMediaItem()) {
                        showUnavailableToast(ToastType.UnavailableSongSkipped)
                        player.seekToNext()
                        startProgressUpdate()
                    } else {
                        showUnavailableToast(ToastType.UnavailableSongPaused)
                    }
                } else {
                    player.play()
                    startProgressUpdate()
                }
            }

            PlayerEvent.Next -> {
                resetCrossfade()
                player.seekToNext()
            }

            PlayerEvent.Previous -> {
                resetCrossfade()
                player.seekToPrevious()
            }

            PlayerEvent.SkipToPrevious -> {
                resetCrossfade()
                player.seekToPreviousMediaItem()
            }

            PlayerEvent.Stop -> {
                stopProgressUpdate()
                player.stop()
                _nowPlayingState.value = NowPlayingTrackState.initial()
            }

            is PlayerEvent.UpdateProgress -> {
                player.seekTo((player.duration * playerEvent.newProgress / 100).toLong())
            }

            PlayerEvent.Shuffle -> {
                // 随机播放=物理洗牌队列(网易官方同款,2026-09-22 定案):开=快照原序+
                // 当前曲置首+其余随机,关=按当前曲恢复快照。封面闪动已在 UI 层根治
                // (pager 内容 key+直跳,不再依赖"列表不重排"这个约束)。
                if (shuffleRestoreListTracks != null) {
                    restoreQueueFromShuffle()
                } else {
                    shuffleQueuePhysical()
                }
            }

            PlayerEvent.Repeat -> {
                when (player.repeatMode) {
                    PlayerConstants.REPEAT_MODE_OFF -> {
                        player.repeatMode = PlayerConstants.REPEAT_MODE_ALL
                        _controlState.value = _controlState.value.copy(repeatState = RepeatState.All)
                    }

                    PlayerConstants.REPEAT_MODE_ONE -> {
                        player.repeatMode = PlayerConstants.REPEAT_MODE_OFF
                        _controlState.value = _controlState.value.copy(repeatState = RepeatState.None)
                    }

                    PlayerConstants.REPEAT_MODE_ALL -> {
                        player.repeatMode = PlayerConstants.REPEAT_MODE_ONE
                        _controlState.value = _controlState.value.copy(repeatState = RepeatState.One)
                    }

                    else -> {
                        when (controlState.first().repeatState) {
                            RepeatState.None -> {
                                player.repeatMode = PlayerConstants.REPEAT_MODE_ALL
                                _controlState.value = _controlState.value.copy(repeatState = RepeatState.All)
                            }

                            RepeatState.One -> {
                                player.repeatMode = PlayerConstants.REPEAT_MODE_ALL
                                _controlState.value = _controlState.value.copy(repeatState = RepeatState.All)
                            }

                            RepeatState.All -> {
                                player.repeatMode = PlayerConstants.REPEAT_MODE_ONE
                                _controlState.value = _controlState.value.copy(repeatState = RepeatState.One)
                            }
                        }
                    }
                }
            }

            PlayerEvent.ToggleLike -> {
                toggleLike()
            }
        }
    }

    override fun toggleRadio() {
        coroutineScope.launch {
            val currentSong = nowPlayingState.value.songEntity ?: return@launch
            Logger.d(TAG, "toggleRadio: ${currentSong.title}")
            songRepository
                .getRadioFromEndpoint(
                    YouTubeWatchEndpoint(
                        videoId = currentSong.videoId,
                        playlistId = songRadioPlaylistId(currentSong.videoId),
                    ),
                ).collectLatest { res ->
                    val data = res.data
                    when (res) {
                        is Resource.Success if (data != null && data.first.isNotEmpty()) -> {
                            setQueueData(
                                QueueData.Data(
                                    listTracks = data.first,
                                    firstPlayedTrack = data.first.first(),
                                    playlistId = songRadioPlaylistId(currentSong.videoId),
                                    playlistName = "\"${currentSong.title}\" Radio",
                                    playlistType = PlaylistType.RADIO,
                                    continuation = data.second,
                                ),
                            )
                            clearMediaItems()
                            currentSong.durationSeconds.let {
                                songRepository.updateDurationSeconds(it, currentSong.videoId)
                            }
                            addMediaItem(currentSong.toGenericMediaItem(), playWhenReady = true)
                            loadPlaylistOrAlbum(0)
                        }

                        else -> {
                            Logger.e(TAG, "toggleRadio: ${res.message}")
                        }
                    }
                }
        }
    }

    override fun toggleLike() {
        // 红心=云端账号状态:通知栏与播放页同一条路径——直接切换云端,成功后镜像
        // 本地缓存行并同步通知栏图标。
        Logger.w(TAG, "toggleLike: ${nowPlayingState.value.mediaItem.mediaId}")
        toggleLikeJob?.cancel()
        toggleLikeJob =
            coroutineScope.launch {
                var id = (player.currentMediaItem?.mediaId ?: "")
                if (id.contains("Video")) {
                    id = id.removePrefix("Video")
                }
                // 网易 MV:红心=收藏/取消收藏 MV;写后重拉 subed 对账,不做本地乐观翻转
                if (id.startsWith(NETEASE_MV_MEDIA_ID_PREFIX)) {
                    val mvid = id.removePrefix(NETEASE_MV_MEDIA_ID_PREFIX).toLongOrNull() ?: return@launch
                    val likedNow = _controlState.value.isLiked == true
                    neteaseRepository
                        .subscribeMv(mvid, !likedNow)
                        .getOrNull()
                    // 写库异步,立即回读会撞上主从延迟拿旧态(实测 88ms 内 subed 仍旧值)
                    delay(800)
                    neteaseRepository.getMvDetail(mvid).getOrNull()?.subed?.let { subed ->
                        _controlState.value = _controlState.value.copy(isLiked = subed)
                    }
                    return@launch
                }
                val likedNow = songRepository.getSongById(id).singleOrNull()?.liked == true
                val ok = songRepository.setRemoteLikeStatus(id, !likedNow).getOrDefault(false)
                if (ok) {
                    songRepository.setLikedLocal(id, if (!likedNow) 1 else 0)
                    _controlState.value = _controlState.value.copy(isLiked = !likedNow)
                }
                delay(200)
            }
    }

    override fun like(liked: Boolean) {
        _controlState.value = _controlState.value.copy(isLiked = liked)
    }

    override fun resetSongAndQueue() {
        player.clearMediaItems()
        _queueData.value = QueueData()
    }

    override fun sleepStart(minutes: Int) {
        sleepTimerJob?.cancel()
        sleepTimerJob =
            coroutineScope.launch(Dispatchers.Main) {
                var stoppedPlayback = false
                try {
                    if (minutes == Int.MAX_VALUE) {
                        // "End of current song" mode: use sentinel -1 to indicate this special state
                        _sleepTimerState.update {
                            it.copy(isDone = false, timeRemaining = -1)
                        }
                        // Poll until player duration is available (may be -1 initially)
                        var duration = player.duration
                        while (duration <= 0L) {
                            delay(500)
                            duration = player.duration
                        }
                        val remaining = (duration - player.currentPosition).coerceAtLeast(0L)
                        // Fade over the tail of the track rather than after it, so the song is
                        // already silent by the time it ends. A track with less time left than the
                        // fade gets a shorter one instead of bleeding into whatever plays next.
                        // Fade and tail together must fit inside what is left, or the timer would
                        // run past the end of the track and pause somewhere inside the next one.
                        val fadeMs = sleepFadeDurationMs.coerceAtMost(remaining)
                        val tailMs = sleepFadeTailMs.coerceAtMost(remaining - fadeMs)
                        delay(remaining - fadeMs - tailMs)
                        fadeOutForSleep(fadeMs)
                        delay(tailMs)
                        player.pause()
                        stoppedPlayback = true
                        _sleepTimerState.update {
                            it.copy(isDone = true, timeRemaining = 0)
                        }
                    } else {
                        _sleepTimerState.update {
                            it.copy(isDone = false, timeRemaining = minutes)
                        }
                        var count = minutes
                        while (count > 0) {
                            // The fade belongs inside the final minute, so shorten that wait by its length.
                            val isFinalMinute = count == 1
                            delay(
                                if (isFinalMinute) 60 * 1000L - sleepFadeDurationMs - sleepFadeTailMs else 60 * 1000L,
                            )
                            if (isFinalMinute) {
                                fadeOutForSleep(sleepFadeDurationMs)
                                delay(sleepFadeTailMs)
                            }
                            count--
                            _sleepTimerState.update {
                                it.copy(isDone = false, timeRemaining = count)
                            }
                        }
                        player.pause()
                        stoppedPlayback = true
                        _sleepTimerState.update {
                            it.copy(isDone = true, timeRemaining = 0)
                        }
                    }
                } finally {
                    // Only the cancelled path clears the attenuation here — sleepStop(), or the
                    // scope going away mid-fade. When the timer runs to completion the adapter
                    // clears it instead, from inside the pause it queued, because pause() is
                    // asynchronous and this coroutine cannot tell when playback actually stopped.
                    // Restoring it from here would lift the volume back over the last of the audio.
                    if (!stoppedPlayback) player.sleepFadeFactor = 1f
                }
            }
    }

    /**
     * Ramps [player]'s sleep-fade attenuation down to silence over [durationMs].
     *
     * Uses the same equal-power (cosine) curve as the crossfade ramp: loudness is perceived
     * logarithmically, so a linear ramp sounds like it drops away early and then lingers near the
     * bottom. Leaves the factor at zero: the caller holds that silence for [sleepFadeTailMs] so the
     * attenuated audio can drain through the sink, and only restores the factor after pausing.
     */
    private suspend fun fadeOutForSleep(durationMs: Long) {
        if (durationMs <= 0L) return
        // Fewer steps than the nominal 50 for a very short fade, so the ramp cannot outlast the
        // budget it was given: 50 steps at the 1ms floor would take 50ms regardless of duration.
        val steps = sleepFadeSteps.toLong().coerceAtMost(durationMs).toInt()
        val delayPerStep = (durationMs / steps).coerceAtLeast(1L)
        for (step in 1..steps) {
            val progress = step.toFloat() / steps
            player.sleepFadeFactor = cos(progress * PI / 2).toFloat()
            delay(delayPerStep)
        }
    }

    override fun sleepStop() {
        sleepTimerJob?.cancel()
        _sleepTimerState.value = SleepTimerState(false, 0)
    }

    override fun removeMediaItem(position: Int) {
        // A position handed in from the queue screen can be stale: a radio trims its played history
        // off the front while that screen is open. Check it against the queue as it is now, and
        // apply the removal to the current list rather than to a copy taken before.
        if (position !in queueData.value.data.listTracks.indices) return
        // The queue shows the shuffled order while shuffle is on, the player removes by playlist
        // position; the same translation playMediaItemInMediaSource makes when a row is tapped.
        player.removeMediaItem(if (player.shuffleModeEnabled) player.getUnshuffledIndex(position) else position)
        _queueData.update {
            val list = it.data.listTracks.toMutableList()
            if (position !in list.indices) return@update it
            list.removeAt(position)
            it.copy(
                data =
                    it.data.copy(
                        listTracks = list,
                    ),
            )
        }
        _currentSongIndex.value = player.currentMediaItemIndex
    }

    override fun addMediaItem(
        mediaItem: GenericMediaItem,
        playWhenReady: Boolean,
    ) {
        player.clearMediaItems()
        player.setMediaItem(mediaItem)
        player.prepare()
        player.playWhenReady = playWhenReady
    }

    override fun clearMediaItems() {
        player.clearMediaItems()
    }

    override fun addMediaItemList(mediaItemList: List<GenericMediaItem>) {
        for (mediaItem in mediaItemList) {
            addMediaItemNotSet(mediaItem)
        }
    }

    override fun playMediaItemInMediaSource(index: Int) {
        // 物理随机:queueData 与 player playlist 同序,UI 行号即 player 索引,无需换算
        player.seekTo(index, 0)
        player.prepare()
        player.playWhenReady = true
    }

    override fun currentSongIndex(): Int = player.currentMediaItemIndex

    override suspend fun swap(
        from: Int,
        to: Int,
    ) {
//        if (from < to) {
//            for (i in from until to) {
//                moveItemDown(i)
//            }
//        } else {
//            for (i in from downTo to + 1) {
//                moveItemUp(i)
//            }
//        }
        // A drag in the queue is in the order the queue shows, which with shuffle on is the shuffled
        // one; see moveQueueItem. queueData follows through the timeline event either way.
        if (player.shuffleModeEnabled) player.moveShuffledItem(from, to) else moveMediaItem(from, to)
    }

    override fun resetCrossfade() {
        _controlState.update {
            it.copy(
                isCrossfading = false,
            )
        }
    }

    override fun shufflePlaylist(firstRowId: Int) {
        val playlistId = _queueData.value.data.playlistId ?: return
        val firstPlayedTrack = _queueData.value.data.firstPlayedTrack ?: return
        coroutineScope.launch {
            if (playlistId.startsWith(LOCAL_PLAYLIST_ID)) {
                songRepository.insertSong(firstPlayedTrack.toSongEntity()).collect {
                    Logger.w(TAG, "Inserted song: ${firstPlayedTrack.title}")
                }
                clearMediaItems()
                firstPlayedTrack.durationSeconds?.let {
                    songRepository.updateDurationSeconds(it, firstPlayedTrack.videoId)
                }
                addMediaItem(firstPlayedTrack.toGenericMediaItem(), playWhenReady = true)
                val longId = playlistId.replace(LOCAL_PLAYLIST_ID, "").toLong()
                // The playlist's real rows, one per copy of a song, minus the one already playing.
                // Not positions: they keep a gap after a removal and stop matching `tracks` after a
                // move, so a list of positions left songs out or played the first one twice.
                val rowIds =
                    localPlaylistRepository.getPlaylistRows(longId).map { it.id }.toMutableList().apply {
                        remove(firstRowId)
                    }
                Logger.d(TAG, "shufflePlaylist: ${rowIds.size} rows left to shuffle")
                if (rowIds.isEmpty()) return@launch
                rowIds.shuffle()
                _queueData.update {
                    it.copy(
                        // After the prefix: the batch offset, then the shuffled row ids
                        data =
                            it.data.copy(
                                continuation = "SHUFFLE0_${fromListIntToString(rowIds)}",
                            ),
                    )
                }
                loadMore()
            }
        }
    }

    override fun loadMore() {
        if (queueData.value.queueState == QueueData.StateSource.STATE_INITIALIZING) return
        // Separate local and remote data
        // Local Add Prefix to PlaylistID to differentiate between local and remote
        // Local: LC-PlaylistID
        val playlistId = _queueData.value.data.playlistId
        if (playlistId == null) {
            // 无 playlistId 的队列(mix 页分区起播等):无尽开着时下拉也换尾曲种子续几首,
            // 别在这里直接 return 把无尽钩子挡死。开关关闭时 startEndlessRadio 自己早退。
            startEndlessRadio()
            return
        }
        Logger.w("Check loadMore", playlistId.toString())
        val continuation = _queueData.value.data.continuation
        Logger.w("Check loadMore", continuation.toString())
        // 网易私人FM:批批连播,直取 personalRadio 追加。不走下面 YT 的 RDAMVM 电台路径——
        // 数字 videoId 进 getRelated 必失败,且 RDAMVM 前缀判等会误伤语义。
        if (playlistId == NETEASE_FM_PLAYLIST_ID) {
            getNeteaseFmBatch()
            return
        }
        if (playlistId.startsWith(NETEASE_ARTIST_RADIO_PLAYLIST_ID_PREFIX)) {
            getNeteaseArtistRadioBatch()
            return
        }
        // 网易单曲电台(NETEASE_RADIO_<songId>):按 continuation 里的 item offset 续批 simiSong。
        if (playlistId.startsWith(NETEASE_RADIO_PLAYLIST_ID_PREFIX)) {
            getNeteaseRadioBatch()
            return
        }
        // 网易播客队列:不走无尽电台(尾曲 mainSong 当种子拉相似歌,会把外来歌混进剧集队列,
        // 2026-09-29 实证)。RADIO 队列续本台节目下一页(起播只带第一页 30 条);其余播完即止。
        if (playlistId.startsWith(NETEASE_PODCAST_QUEUE_PREFIX)) {
            if (playlistId.startsWith(NETEASE_PODCAST_RADIO_QUEUE_PREFIX)) {
                appendNeteasePodcastRadioPage()
            }
            return
        }
        // 网易 MV 队列:单一 MV 实体不是歌,播完即止(无尽钩子任何分支都不进)
        if (playlistId.startsWith(NETEASE_MV_MEDIA_ID_PREFIX)) {
            return
        }
        if (continuation != null) {
            if (playlistId.startsWith(LOCAL_PLAYLIST_ID)) {
                coroutineScope.launch {
                    _queueData.update {
                        it.copy(
                            queueState = QueueData.StateSource.STATE_INITIALIZING,
                        )
                    }
                    val longId =
                        try {
                            playlistId.replace(LOCAL_PLAYLIST_ID, "").toLong()
                        } catch (e: NumberFormatException) {
                            return@launch
                        }
                    Logger.w("Check loadMore", longId.toString())
                    if (continuation.startsWith("SHUFFLE")) {
                        val regex = Regex("(?<=SHUFFLE)\\d+(?=_)")
                        var offset = regex.find(continuation)?.value?.toInt() ?: return@launch
                        val posString = continuation.removePrefix("SHUFFLE${offset}_")
                        val rowIds = fromStringToListInt(posString) ?: return@launch
                        val theLastLoad = 50 * (offset + 1) >= rowIds.size
                        localPlaylistRepository
                            .getPlaylistPairSongByRowIds(
                                longId,
                                rowIds.subList(50 * offset, if (theLastLoad) rowIds.size else 50 * (offset + 1)),
                            ).singleOrNull()
                            ?.let { pair ->
                                Logger.w("Check loadMore response", pair.size.toString())
                                songRepository.getSongsByListVideoId(pair.map { it.songId }).lastOrNull()?.let { songs ->
                                    if (songs.isNotEmpty()) {
                                        delay(300)
                                        loadMoreCatalog(songs.toArrayListTrack())
                                        offset++
                                        _queueData.update {
                                            it.copy(
                                                data =
                                                    it.data.copy(
                                                        continuation =
                                                            if (!theLastLoad) {
                                                                "SHUFFLE${offset}_$posString"
                                                            } else {
                                                                null
                                                            },
                                                    ),
                                            )
                                        }
                                    }
                                }
                            }
                    } else if (
                        continuation.startsWith(ASC) ||
                        continuation.startsWith(DESC) ||
                        continuation.startsWith(CUSTOM_ORDER) ||
                        continuation.startsWith(TITLE)
                    ) {
                        val filter =
                            if (continuation.startsWith(ASC)) {
                                FilterState.OlderFirst
                            } else if (continuation.startsWith(DESC)) {
                                FilterState.NewerFirst
                            } else if (continuation.startsWith(CUSTOM_ORDER)) {
                                FilterState.CustomOrder
                            } else {
                                FilterState.Title
                            }
                        val converters = Converters()

                        when (filter) {
                            FilterState.NewerFirst, FilterState.OlderFirst -> {
                                val localDateTime =
                                    try {
                                        val timestampString =
                                            if (filter == FilterState.OlderFirst) {
                                                continuation.removePrefix(ASC)
                                            } else {
                                                continuation.removePrefix(DESC)
                                            }
                                        val timestamp = timestampString.toLong()
                                        converters.fromTimestamp(timestamp)
                                            ?: return@launch
                                    } catch (e: Exception) {
                                        Logger.e(TAG, "loadMore: Failed to parse timestamp", e)
                                        return@launch
                                    }
                                localPlaylistRepository
                                    .getPlaylistPairSongByTime(
                                        longId,
                                        filter,
                                        localDateTime,
                                    ).lastOrNull()
                                    ?.let { pair ->
                                        Logger.w("Check loadMore response", pair.size.toString())
                                        songRepository.getSongsByListVideoId(pair.map { it.songId }).single().let { songs ->
                                            if (songs.isNotEmpty()) {
                                                delay(300)
                                                loadMoreCatalog(songs.toArrayListTrack())
                                                _queueData.update {
                                                    it.copy(
                                                        data =
                                                            it.data.copy(
                                                                continuation =
                                                                    if (filter ==
                                                                        FilterState.OlderFirst
                                                                    ) {
                                                                        ASC +
                                                                            pair.lastOrNull()?.inPlaylist?.let { inPlaylist ->
                                                                                converters.dateToTimestamp(inPlaylist)
                                                                            }
                                                                    } else {
                                                                        DESC +
                                                                            pair.lastOrNull()?.inPlaylist?.let { inPlaylist ->
                                                                                converters.dateToTimestamp(inPlaylist)
                                                                            }
                                                                    },
                                                            ),
                                                    )
                                                }
                                            } else {
                                                _queueData.update {
                                                    it.copy(
                                                        queueState = QueueData.StateSource.STATE_INITIALIZED,
                                                    )
                                                }
                                                reorderShuffledQueue(player.getCurrentMediaTimeLine())
                                            }
                                        }
                                    }
                            }

                            FilterState.Title, FilterState.CustomOrder -> {
                                val offset =
                                    if (filter == FilterState.CustomOrder) {
                                        continuation.removePrefix(CUSTOM_ORDER).toInt()
                                    } else {
                                        continuation.removePrefix(TITLE).toInt()
                                    }
                                localPlaylistRepository
                                    .getPlaylistPairSongByOffset(
                                        longId,
                                        offset,
                                        filter,
                                    ).lastOrNull()
                                    ?.let { pair ->
                                        Logger.w("Check loadMore response", pair.size.toString())
                                        songRepository.getSongsByListVideoId(pair.map { it.songId }).single().let { songs ->
                                            if (songs.isNotEmpty()) {
                                                delay(300)
                                                loadMoreCatalog(songs.toArrayListTrack())
                                                _queueData.update {
                                                    it.copy(
                                                        data =
                                                            it.data.copy(
                                                                continuation =
                                                                    if (filter ==
                                                                        FilterState.CustomOrder
                                                                    ) {
                                                                        CUSTOM_ORDER + (offset + 1)
                                                                    } else {
                                                                        TITLE + (offset + 1).toString()
                                                                    },
                                                            ),
                                                    )
                                                }
                                            } else {
                                                _queueData.update {
                                                    it.copy(
                                                        queueState = QueueData.StateSource.STATE_INITIALIZED,
                                                    )
                                                }
                                                reorderShuffledQueue(player.getCurrentMediaTimeLine())
                                            }
                                        }
                                    }
                            }
                        }
                    }
                }
            } else {
                coroutineScope.launch {
                    _queueData.update {
                        it.copy(
                            queueState = QueueData.StateSource.STATE_INITIALIZING,
                        )
                    }
                    Logger.w(TAG, "Check loadMore continuation $continuation")
                    songRepository
                        .getContinueTrack(playlistId, continuation)
                        .lastOrNull()
                        .let { response ->
                            val list = response?.first
                            if (list != null) {
                                Logger.d(TAG, "Check loadMore response: ${list.size} tracks")
                                loadMoreCatalog(list)
                                _queueData.update {
                                    it.copy(
                                        data =
                                            it.data.copy(
                                                continuation = response.second,
                                            ),
                                    )
                                }
                            } else {
                                _queueData.update {
                                    it.copy(
                                        // 先复位:无尽开关关闭时 startEndlessRadio 直接早退,
                                        // 不置回 INITIALIZED 会让队列尾永久转圈、loadMore 被锁死
                                        queueState = QueueData.StateSource.STATE_INITIALIZED,
                                        data =
                                            it.data.copy(
                                                continuation = null,
                                            ),
                                    )
                                }
                                startEndlessRadio()
                            }
                        }
                }
            }
        } else {
            startEndlessRadio()
        }
    }

    /**
     * 无尽队列钩子：队列内容耗尽时以当前尾曲为种子转入电台模式，续播不停。种子按 ID 形状
     * 分流（[songRadioPlaylistId]）——YT 走 RDAMVM + getRelated 原路径；网易纯数字 ID 走
     * NETEASE_RADIO_ 哨兵 + simiSong 首批（[getNeteaseRadioBatch] 读 playlistId 当种子、
     * continuation 当偏移，首批判 "0"）。种子与当前 playlistId 相同视为已在该电台模式，早退。
     */
    private fun startEndlessRadio() {
        // 原生电台(电台形态且非普通队列转换来的)语义即无尽，豁免 endlessQueue 开关；
        // 普通队列(歌单/专辑/mix 分区)是否转电台仍由开关决定(对齐 YTM autoplay)。
        if (runBlocking { dataStoreManager.endlessQueue.first() } != TRUE &&
            !queueData.value.data.isEndlessRadioQueue
        ) {
            return
        }
        Logger.w(TAG, "loadMore: Endless Queue")
        // 混合队列尾曲可能是网易 MV(NETEASE_MV_ 前缀):MV 当种子会按 id 形状误路由到
        // YT 电台分支必败(静默不续)。往前找最近的一首歌当种子;整队皆 MV 则不转电台
        // (纯 MV 队列在 loadMore 入口已早退,不会走到这里)。
        val lastTrack =
            queueData.value.data.listTracks
                .lastOrNull { !it.videoId.startsWith(NETEASE_MV_MEDIA_ID_PREFIX) } ?: return
        val radioId = songRadioPlaylistId(lastTrack.videoId)
        if (radioId == queueData.value.data.playlistId) {
            // 同种子:INITIALIZING=上一批在途,等落地即可;INITIALIZED 但队列没长=上一批
            // 失败/丢失——重拉同种子。之前这里无条件早退,而转电台时 playlistId 已改成
            // RDAMVM<种子>,首批一旦失败种子永不推进,后续触发全部命中本分支被静默丢弃,
            // 队列永久卡死在"已在电台模式"(用户症状:拉到底不再续批,来回滑动也无效)。
            if (queueData.value.queueState == QueueData.StateSource.STATE_INITIALIZING) {
                Logger.w(TAG, "loadMore: Already in radio mode (fetch in flight)")
                return
            }
            // 网易电台的失败重试由 getNeteaseRadioBatch 保留 offset 兜底,这里不重复打
            // 同种子防循环;YT 分支重试由 UI 触发节奏(边沿+2s 抑制窗)天然限频。
            if (!radioId.startsWith(NETEASE_RADIO_PLAYLIST_ID_PREFIX)) {
                Logger.w(TAG, "loadMore: same-seed batch missing, retry getRelated(${lastTrack.videoId})")
                getRelated(lastTrack.videoId)
            }
            return
        }
        // 转电台前快照原队列身份+曲目集:关无尽开关时裁回原队列用(对齐 YTM autoplay
        // 关掉即移除已追加的推荐歌;随机快照同思路)。原生电台队列在上面早退,不会进来。
        if (endlessRestore == null) {
            endlessRestore =
                EndlessRestore(
                    playlistId = queueData.value.data.playlistId,
                    playlistType = queueData.value.data.playlistType,
                    continuation = queueData.value.data.continuation,
                    originalTrackIds = queueData.value.data.listTracks.map { it.videoId },
                )
        }
        // 电台身份标记:普通队列转来的标 converted(UI 开关保持可关/可恢复)，原生电台
        // 换种子续链保持原生(锁定无尽)。已是 converted 的换种子不得丢标记。
        val radioConverted =
            queueData.value.data.radioConvertedFromQueue ||
                queueData.value.data.playlistId?.isEndlessRadioQueueId() != true
        if (radioId.startsWith(NETEASE_RADIO_PLAYLIST_ID_PREFIX)) {
            _queueData.update {
                it.copy(
                    queueState = QueueData.StateSource.STATE_INITIALIZED,
                    data =
                        it.data.copy(
                            playlistId = radioId,
                            continuation = "0",
                            // 与 YT 分支同款语义:跑过用户选的列表后,这队列就由电台续批
                            // 无限增长——标 RADIO 让历史裁剪(RadioQueueTrim)也覆盖网易。
                            playlistType = PlaylistType.RADIO,
                            radioConvertedFromQueue = radioConverted,
                        ),
                )
            }
            reorderShuffledQueue(player.getCurrentMediaTimeLine())
            getNeteaseRadioBatch()
        } else {
            // YT 分支:以尾曲为种子转 RDAMVM 电台。Replay Mix(RDSIMPMUSICREPLAY,RD 前缀)
            // 命中上面的 isEndlessRadioQueue 豁免,跑完本地榜单后同样按尾曲形状续电台
            // (上游 2.7.0 Replay Mix 语义,fork 宽口径天然覆盖)。
            _queueData.update {
                it.copy(
                    queueState = QueueData.StateSource.STATE_INITIALIZED,
                    data =
                        it.data.copy(
                            playlistId = "RDAMVM${lastTrack.videoId}",
                            // Past the end of what the user picked, this queue IS a radio: from here
                            // on it is extended by the radio of its last track and grows without end.
                            // Saying so keeps the type honest and lets the history trim apply, while
                            // the album snapshot for the crossfade rule was already taken at load.
                            playlistType = PlaylistType.RADIO,
                            radioConvertedFromQueue = radioConverted,
                        ),
                )
            }
            reorderShuffledQueue(player.getCurrentMediaTimeLine())
            getRelated(lastTrack.videoId)
        }
    }

    /**
     * 关无尽开关:裁掉电台追加的歌、恢复原队列身份(playlistId/续页令牌),对齐 YTM
     * autoplay 关掉即移除未播的推荐歌。正在播的追加歌保留为队尾(不打断播放);
     * 随机快照同步收缩,防之后"关随机"把已裁的歌复活。无可快照(原生电台/FM/未转换)时无操作。
     */
    override fun restoreOriginalQueueAfterEndless() {
        val snap = endlessRestore ?: return
        endlessRestore = null
        val keepIds = snap.originalTrackIds.toHashSet()
        val currentId = player.currentMediaItem?.mediaId
        val kept =
            queueData.value.data.listTracks
                .filter { it.videoId in keepIds || it.videoId == currentId }
        if (kept.isEmpty()) return
        _queueData.update {
            it.copy(
                queueState = QueueData.StateSource.STATE_INITIALIZED,
                data =
                    it.data.copy(
                        playlistId = snap.playlistId,
                        playlistType = snap.playlistType,
                        continuation = snap.continuation,
                        listTracks = kept.toCollection(ArrayList()),
                        radioConvertedFromQueue = false,
                    ),
            )
        }
        // 无尽期间的在途裁剪无需作废:上游 2026-10 的 radio trim 改为"player 回执驱动"
        // (onRadioHistoryRemoved 校验 removed ids 仍领导队列才落刀),晚到的回执要么与
        // player 已删事实对齐、要么被校验挡住,不会再出现旧 pendingRadioTrimTo 时代的错切。
        shuffleRestoreListTracks =
            shuffleRestoreListTracks
                ?.filter { it.videoId in keepIds || it.videoId == currentId }
                ?.takeIf { it.isNotEmpty() }
        val newIds = kept.map { it.videoId }
        // 原子裁剪:逐个 removeMediaItem 是异步的,同步读 mediaItemCount 自旋等待会 ANR
        player.trimQueueTo(newIds)
        updateNextPreviousTrackAvailability()
        Logger.w(TAG, "restoreOriginalQueueAfterEndless: ${kept.size} tracks, playlistId=${snap.playlistId}")
    }

    /**
     * simiSong 电台见底后的无尽续链：以**当前**尾曲换一个新种子接着开电台（YT 的 RDAMVM
     * 钩子每次耗尽也天然换尾曲重播种子）。种子没变——整批撞重、队列没长——就不再续，
     * 与 FM 批次的重试上限同理，防"同一批相似歌反复拉"的死循环。
     */
    private fun reseedNeteaseRadioIfEndless() {
        // 原生电台(菜单"收听电台"/艺人电台/相似歌电台)换种子续链不依赖开关——电台语义
        // 即无尽;普通队列转来的电台(endlessRestore 快照还在)尊重开关,关了就到尾收摊。
        if (runBlocking { dataStoreManager.endlessQueue.first() } != TRUE &&
            queueData.value.data.radioConvertedFromQueue
        ) {
            return
        }
        val lastTrack =
            queueData.value.data.listTracks
                .lastOrNull() ?: return
        val nextRadioId = songRadioPlaylistId(lastTrack.videoId)
        if (nextRadioId == queueData.value.data.playlistId) return
        Logger.w(TAG, "getNeteaseRadioBatch: endless reseed to $nextRadioId")
        _queueData.update {
            it.copy(
                queueState = QueueData.StateSource.STATE_INITIALIZED,
                data = it.data.copy(playlistId = nextRadioId, continuation = "0"),
            )
        }
        getNeteaseRadioBatch()
    }

    override fun getRelated(videoId: String) {
        if (queueData.value.queueState == QueueData.StateSource.STATE_INITIALIZING) return
        coroutineScope.launch {
            // 拉批全程置 INITIALIZING:loadMore 入口按它拦重入,UI 的 pending 补射与加载
            // 指示也认它。之前整个网络窗口队列读作 INITIALIZED,窗口内的重复触发全在
            // startEndlessRadio 的同种子早退里静默丢掉——队列看起来"卡住不再续批"
            _queueData.update {
                it.copy(queueState = QueueData.StateSource.STATE_INITIALIZING)
            }
            try {
                songRepository.getRelatedData(videoId).collect { response ->
                    when (response) {
                        is Resource.Success -> {
                            loadMoreCatalog(response.data?.first?.toCollection(arrayListOf()) ?: arrayListOf())
                            _queueData.update {
                                it.copy(
                                    data =
                                        it.data.copy(
                                            continuation = response.data?.second,
                                        ),
                                )
                            }
                        }

                        is Resource.Error -> {
                            // W 级:kermit Logger.d 不进 logcat,失败曾经完全不可见
                            Logger.w(TAG, "getRelated: ${response.message}")
                            _queueData.update {
                                it.copy(
                                    queueState = QueueData.StateSource.STATE_INITIALIZED,
                                    data =
                                        it.data.copy(
                                            continuation = null,
                                        ),
                                )
                            }
                            reorderShuffledQueue(player.getCurrentMediaTimeLine())
                        }
                    }
                }
            } finally {
                // 空流/异常收场兜底:别把队列永久留在 INITIALIZING(loadMore 会被入口锁死)
                if (queueData.value.queueState == QueueData.StateSource.STATE_INITIALIZING) {
                    _queueData.update {
                        it.copy(queueState = QueueData.StateSource.STATE_INITIALIZED)
                    }
                }
            }
        }
    }

    /**
     * 网易私人FM 续批：拉一批 personalRadio、按现有队列去重后追加。与 YT 电台不同，FM 不做
     * "已在电台模式"早退——每批耗尽都继续拉。一批常只有 3 首，整批撞上队列里已有的歌不罕见，
     * 去重为空时最多再拉 2 次换批；仍为空则置回 INITIALIZED 等下次触发，不无限重试。
     * 仓库经 Koin 懒取（player 同款），避免为这一个依赖改构造签名。
     */
    private fun getNeteaseFmBatch() {
        if (queueData.value.queueState == QueueData.StateSource.STATE_INITIALIZING) return
        coroutineScope.launch {
            _queueData.update {
                it.copy(queueState = QueueData.StateSource.STATE_INITIALIZING)
            }
            val repository = runCatching { getKoin().get<NeteaseRepositoryImpl>() }.getOrNull()
            if (repository == null) {
                Logger.w(TAG, "getNeteaseFmBatch: repository unavailable")
                _queueData.update {
                    it.copy(
                        queueState = QueueData.StateSource.STATE_INITIALIZED,
                        data = it.data.copy(continuation = null),
                    )
                }
                return@launch
            }
            var fresh: List<Track> = emptyList()
            // SERVICE_SCOPE 是 Dispatchers.Main:YT 各路径靠仓库内部 flowOn(IO) 兜底,
            // personalRadio 是裸 suspend,必须自己切 IO,否则网络卡主线程。
            withContext(Dispatchers.IO) {
                // 拿到非空批即停——return@repeat 只结束当次迭代,会让首批成功后仍固定多打两次请求
                for (attempt in 0 until 3) {
                    val existingIds = _queueData.value.data.listTracks.map { track -> track.videoId }.toSet()
                    val batch =
                        repository.getPersonalRadio()
                            ?.songs
                            ?.map { it.toTrack() }
                            .orEmpty()
                            .filter { track -> track.videoId !in existingIds }
                    if (batch.isNotEmpty()) {
                        fresh = batch
                        break
                    }
                }
            }
            if (fresh.isNotEmpty()) {
                loadMoreCatalog(fresh.toCollection(arrayListOf()))
            } else {
                Logger.w(TAG, "getNeteaseFmBatch: no fresh songs after retries, stop extending this round")
                _queueData.update {
                    it.copy(
                        queueState = QueueData.StateSource.STATE_INITIALIZED,
                        data = it.data.copy(continuation = null),
                    )
                }
                reorderShuffledQueue(player.getCurrentMediaTimeLine())
            }
        }
    }

    /** 网易艺人电台每页各取艺人歌曲与相似歌曲，再交错追加。 */
    private fun getNeteaseArtistRadioBatch() {
        if (queueData.value.queueState == QueueData.StateSource.STATE_INITIALIZING) return
        val queueId = queueData.value.data.playlistId ?: return
        val (artistId, seedId) = NeteaseArtistRadio.idsFromQueueId(queueId) ?: return
        val initialToken = queueData.value.data.continuation
        if (initialToken == null) {
            startEndlessRadio()
            return
        }
        coroutineScope.launch {
            _queueData.update { it.copy(queueState = QueueData.StateSource.STATE_INITIALIZING) }
            var token: String? = initialToken
            var fresh: List<Track> = emptyList()
            var failed = false
            val existingIds = queueData.value.data.listTracks.map { it.videoId }.toHashSet()
            var attempts = 0
            while (token != null && fresh.isEmpty() && attempts++ < 3) {
                val cursor = NeteaseArtistRadio.Cursor.parse(token)
                if (cursor == null) { failed = true; break }
                val previous = token
                val page = NeteaseArtistRadio.nextPage(artistId, seedId, cursor, neteaseRepository)
                if (page == null) { failed = true; break }
                token = page.continuation
                fresh = page.tracks.filter { existingIds.add(it.videoId) }
                if (token == previous) break
            }
            if (queueData.value.data.playlistId != queueId) return@launch
            if (fresh.isNotEmpty()) loadMoreCatalog(fresh.toCollection(arrayListOf()))
            _queueData.update {
                it.copy(
                    queueState = QueueData.StateSource.STATE_INITIALIZED,
                    data = it.data.copy(continuation = if (failed) initialToken else token),
                )
            }
            if (!failed && token == null && fresh.isEmpty()) startEndlessRadio()
        }
    }

    /** 网易单曲电台按相似歌 offset 续批；无尽模式见底时改用队尾歌曲重新播种。 */
    private fun getNeteaseRadioBatch() {
        if (queueData.value.queueState == QueueData.StateSource.STATE_INITIALIZING) return
        val songId =
            queueData.value.data.playlistId
                ?.removePrefix(NETEASE_RADIO_PLAYLIST_ID_PREFIX)
                ?: return
        coroutineScope.launch {
            _queueData.update {
                it.copy(queueState = QueueData.StateSource.STATE_INITIALIZING)
            }
            val repository = runCatching { getKoin().get<NeteaseRepositoryImpl>() }.getOrNull()
            if (repository == null) {
                Logger.w(TAG, "getNeteaseRadioBatch: repository unavailable")
                _queueData.update {
                    it.copy(
                        queueState = QueueData.StateSource.STATE_INITIALIZED,
                        data = it.data.copy(continuation = null),
                    )
                }
                return@launch
            }
            val offset = queueData.value.data.continuation?.toIntOrNull()
            if (offset == null) {
                // 已收尾的电台再次触底：先复位状态，再由无尽钩子决定是否换尾曲种子续链
                _queueData.update {
                    it.copy(queueState = QueueData.StateSource.STATE_INITIALIZED)
                }
                reseedNeteaseRadioIfEndless()
                return@launch
            }
            var batch: List<Track> = emptyList()
            // 原生电台按首批规模续页；普通队列开启无尽后仍只追加少量歌曲。
            val batchSize = if (endlessRestore == null) NETEASE_RADIO_BATCH_SIZE else NETEASE_RADIO_APPEND_BATCH
            // SERVICE_SCOPE 是 Dispatchers.Main,getSongRadio 是裸 suspend,必须自己切 IO
            val session =
                withContext(Dispatchers.IO) {
                    repository.getSongRadio(songId, limit = batchSize, offset = offset)
                }
            if (session == null) {
                // 拉取失败≠电台见底:保留 offset,复位后等下次触发按同一 offset 重试
                // (之前落进 exhausted 分支把 continuation 清了,网络抖一下电台就永久停摆)
                Logger.w(TAG, "getNeteaseRadioBatch: fetch failed at offset $offset, offset kept for retry")
                _queueData.update {
                    it.copy(queueState = QueueData.StateSource.STATE_INITIALIZED)
                }
                return@launch
            }
            batch = session.songs?.map { it.toTrack() } ?: emptyList()
            val existingIds = _queueData.value.data.listTracks.map { track -> track.videoId }.toSet()
            val fresh = batch.filter { track -> track.videoId !in existingIds }
            if (fresh.isNotEmpty()) {
                loadMoreCatalog(fresh.toCollection(arrayListOf()))
                // loadMoreCatalog 末尾已把状态复位为 INITIALIZED,这里只推进偏移
                _queueData.update {
                    it.copy(
                        data =
                            it.data.copy(
                                continuation =
                                    if (batch.size >= batchSize) {
                                        (offset + batch.size).toString()
                                    } else {
                                        null
                                    },
                            ),
                    )
                }
            } else {
                Logger.w(TAG, "getNeteaseRadioBatch: exhausted at offset $offset, radio ends")
                _queueData.update {
                    it.copy(
                        queueState = QueueData.StateSource.STATE_INITIALIZED,
                        data = it.data.copy(continuation = null),
                    )
                }
                reorderShuffledQueue(player.getCurrentMediaTimeLine())
                // 无尽队列开着：simiSong 见底不收摊，换尾曲种子接着续
                reseedNeteaseRadioIfEndless()
            }
        }
    }

    /**
     * 网易播客电台队列续页：起播只带组队时已载的节目（第一页 30 条），这里按 continuation
     * 令牌（POD{A|D}_<offset>，A=最早在前）拉本台下一页追加——排序方向必须与组队时一致，
     * 否则追加页顺序与队首颠倒。整台节目拉完=播完即止，绝不转无尽电台。令牌缺失（旧会话/
     * 恢复队列）按默认新→旧、offset=当前队列长度续。拉取失败保留令牌，下次触发原 offset 重试。
     */
    private fun appendNeteasePodcastRadioPage() {
        if (queueData.value.queueState == QueueData.StateSource.STATE_INITIALIZING) return
        val radioId =
            queueData.value.data.playlistId
                ?.removePrefix(NETEASE_PODCAST_RADIO_QUEUE_PREFIX)
                ?.toLongOrNull() ?: return
        val token = queueData.value.data.continuation
        val ascending = token?.getOrNull(3) == 'A'
        val offset = token?.substringAfter('_')?.toIntOrNull() ?: queueData.value.data.listTracks.size
        coroutineScope.launch {
            _queueData.update {
                it.copy(queueState = QueueData.StateSource.STATE_INITIALIZING)
            }
            val repository = runCatching { getKoin().get<NeteaseRepositoryImpl>() }.getOrNull()
            if (repository == null) {
                Logger.w(TAG, "appendNeteasePodcastRadioPage: repository unavailable")
                _queueData.update {
                    it.copy(queueState = QueueData.StateSource.STATE_INITIALIZED)
                }
                return@launch
            }
            // SERVICE_SCOPE 是 Dispatchers.Main,getDjRadioProgramsPage 是裸 suspend,必须自己切 IO
            val page =
                withContext(Dispatchers.IO) {
                    repository.getDjRadioProgramsPage(radioId, offset = offset, asc = ascending).getOrNull()
                }
            if (page == null) {
                Logger.w(TAG, "appendNeteasePodcastRadioPage: fetch failed at offset $offset, token kept for retry")
                _queueData.update {
                    it.copy(queueState = QueueData.StateSource.STATE_INITIALIZED)
                }
                return@launch
            }
            val (programs, hasMore) = page
            val existingIds = queueData.value.data.listTracks.map { it.videoId }.toSet()
            val fresh =
                programs
                    .mapNotNull { it.toResultSong() }
                    .map { it.toTrack() }
                    .filter { it.videoId !in existingIds }
            if (fresh.isNotEmpty()) {
                loadMoreCatalog(fresh.toCollection(arrayListOf()))
                // loadMoreCatalog 末尾已把状态复位为 INITIALIZED,这里只推进令牌
            } else {
                _queueData.update {
                    it.copy(queueState = QueueData.StateSource.STATE_INITIALIZED)
                }
                reorderShuffledQueue(player.getCurrentMediaTimeLine())
            }
            // offset 按服务端原始页大小推进(过滤掉的不可播节目也占服务端分页位)
            val nextToken =
                if (hasMore && programs.isNotEmpty()) {
                    "POD${if (ascending) 'A' else 'D'}_${offset + programs.size}"
                } else {
                    null
                }
            _queueData.update {
                it.copy(data = it.data.copy(continuation = nextToken))
            }
        }
    }

    override fun setQueueData(queueData: QueueData.Data) {
        // 新队列装载=上一队列的无尽快照作废(不清理的话,之后关开关会把新队列裁成旧队列的形状)
        endlessRestore = null
        _queueData.update {
            it.copy(
                // 云盘标记纪元在此定型(后续续批/移除不再翻动,见字段注释):UI 用它区分
                // "无标记行=插入的普通歌"(纪元队列)与"无标记行=旧快照的云盘歌"(旧队列)
                data = queueData.copy(cloudDiskFlagEra = queueData.listTracks.any { it.neteaseCloudDiskMounted != null }),
            )
        }
        // 播种会话级"已知不可播"注册表(getStreamInfo 单档优化的依据)。异步播种与首曲装载
        // 有一拍竞态,两个方向的误命中都无害:漏播=走完整降级链(旧行为);上一队列残留=
        // 可播的歌单档也能拿到 url(服务端按权益回落),失败再走探针分流,结论不变。
        coroutineScope.launch { neteaseRepository.resetKnownUnavailableNeteaseIds(queueData.listTracks) }
        // Snapshot which tracks came from the album, for the crossfade rule. Taken at load time
        // because endless queue appends to this same queue afterwards, and those additions are not
        // album tracks — that boundary is exactly where crossfade should resume.
        player.albumTrackIds =
            if (queueData.playlistType == PlaylistType.ALBUM) {
                queueData.listTracks.map { it.videoId }.toSet()
            } else {
                emptySet()
            }
        Logger.d(TAG, "setQueueData: ${queueData.listTracks.size} tracks")
    }

    override fun getCurrentMediaItem(): GenericMediaItem? = player.currentMediaItem

    override suspend fun moveItemUp(position: Int) = moveQueueItem(position, position - 1)

    override suspend fun moveItemDown(position: Int) = moveQueueItem(position, position + 1)

    override suspend fun moveItemToPlayNext(position: Int) {
        val current = currentOrderIndex()
        // Already playing, or already next: nothing to move.
        if (current < 0 || position == current || position == current + 1) return
        // Once the track leaves its slot, everything after that slot shifts up by one: the slot
        // right after the current track is `current` for a track coming from behind it.
        moveQueueItem(position, if (position < current) current else current + 1)
    }

    /**
     * Moves the queue track at [from] to [to], in the player and in queueData alike.
     *
     * The positions are the ones the queue shows, and with shuffle on that is the shuffled order:
     * the move then goes to the player's shuffle order. Moving the playlist instead touched a
     * different track than the one picked, and rebuilt the whole shuffle on top.
     */
    private fun moveQueueItem(
        from: Int,
        to: Int,
    ) {
        val tracks = queueData.value.data.listTracks
        // Checked against the queue as it is now, for the reason in removeMediaItem.
        if (from !in tracks.indices || to !in tracks.indices || from == to) return
        val movedId = tracks[from].videoId
        if (player.shuffleModeEnabled) player.moveShuffledItem(from, to) else moveMediaItem(from, to)
        _queueData.update {
            val list = it.data.listTracks.toMutableList()
            // The player's own timeline event rebuilds the queue in the moved order too. If it got
            // here first, the track is no longer at `from`, and moving again would move it twice.
            if (list.getOrNull(from)?.videoId != movedId || to !in list.indices) return@update it
            list.add(to, list.removeAt(from))
            it.copy(
                data = it.data.copy(listTracks = list),
            )
        }
        _currentSongIndex.value = player.currentMediaItemIndex
    }

    override fun addFirstMediaItemToIndex(
        mediaItem: GenericMediaItem?,
        index: Int,
    ) {
        if (mediaItem != null) {
            Logger.d("MusicSource", "addFirstMediaItem: ${mediaItem.mediaId}")
            moveMediaItem(0, index)
        }
    }

    override fun reset() {
        _queueData.value = QueueData()
    }

    override suspend fun load(
        downloaded: Int,
        index: Int?,
    ) {
        updateCatalog(downloaded, index).let {
            if (index != 0 && index != null) {
                moveMediaItem(0, index)
            }
            updateNextPreviousTrackAvailability()
            _queueData.update {
                it.copy(
                    queueState = QueueData.StateSource.STATE_INITIALIZED,
                )
            }
            // 装载完成即落盘(recent+全队列原子一致):周期位置保存(mayBeSaveRecentPosition)
            // 只更新 recentMediaId 不写 saved queue——装载完成后若从未触发暂停/切歌保存
            // (直接被系统杀),重启恢复=新当前曲前插旧会话残队,即"重启后队列少歌"
            // (2026-10-07 实测:点歌单最后一首装载完强杀,恢复=[当前曲, 旧单曲] 仅 2 首)。
            mayBeSaveRecentSong()
            reorderShuffledQueue(player.getCurrentMediaTimeLine())
            // 随机开着(恢复哨兵或上轮未关):新队列装载完成后物理洗牌。
            // 追加型 loadMore 不走 load(),已洗牌队列的追加歌保持队尾,不触发重洗。
            if (shuffleRestoreListTracks != null) {
                shuffleQueuePhysical()
            }
        }
    }

    override suspend fun loadMoreCatalog(
        listTrack: ArrayList<Track>,
        isAddToQueue: Boolean,
    ): Boolean {
        Logger.d("Queue", listTrack.map { it.title }.toString())
        _queueData.update {
            it.copy(
                queueState = QueueData.StateSource.STATE_INITIALIZING,
            )
        }
        val catalogMetadata: ArrayList<Track> = arrayListOf()
        // Add-to-queue dedup (2026-10-08): a track already queued stays where it is — adding a
        // second copy of the same id would play it twice. The set doubles as the batch-local
        // registry because addMediaItemNotSet lands asynchronously, so entries added earlier
        // in this same loop are not in the timeline snapshot yet.
        val queuedIds: MutableSet<String>? =
            if (isAddToQueue) {
                player
                    .getCurrentMediaTimeLine()
                    .mapTo(HashSet()) { it.mediaId.removePrefix(MERGING_DATA_TYPE.VIDEO) }
            } else {
                null
            }
        for (i in 0 until listTrack.size) {
            val track = listTrack[i]
            if (queuedIds != null && !queuedIds.add(track.videoId)) continue
            var thumbUrl =
                track.thumbnails?.lastOrNull()?.url
                    ?: "http://i.ytimg.com/vi/${track.videoId}/maxresdefault.jpg"
            thumbUrl = Regex("=w\\d+-h\\d+").replace(thumbUrl, "=w544-h544")
            val artistName: String = track.artists.toListName().connectArtists()
            val isSong =
                (
                    track.thumbnails?.lastOrNull()?.height != 0 &&
                        track.thumbnails?.lastOrNull()?.height == track.thumbnails?.lastOrNull()?.width &&
                        track.thumbnails?.lastOrNull()?.height != null
                ) &&
                    (
                        !thumbUrl
                            .contains("hq720") &&
                            !thumbUrl
                                .contains("maxresdefault") &&
                            !thumbUrl.contains("sddefault")
                    )
            if (track.artists.isNullOrEmpty()) {
                songRepository
                    .getSongInfo(track.videoId)
                    .lastOrNull()
                    .let { songInfo ->
                        if (songInfo != null) {
                            catalogMetadata.add(
                                track.copy(
                                    artists =
                                        listOf(
                                            Artist(
                                                songInfo.authorId,
                                                songInfo.author ?: "",
                                            ),
                                        ),
                                ),
                            )
                            addMediaItemNotSet(
                                GenericMediaItem(
                                    mediaId = track.videoId,
                                    uri = track.videoId,
                                    metadata =
                                        GenericMediaMetadata(
                                            title = track.title,
                                            artist = songInfo.author ?: "",
                                            albumTitle = track.album?.name,
                                            artworkUri = thumbUrl,
                                            description = if (isSong) MERGING_DATA_TYPE.SONG else MERGING_DATA_TYPE.VIDEO,
                                        ),
                                    customCacheKey = track.videoId,
                                ),
                            )
                        } else {
                            val mediaItem =
                                GenericMediaItem(
                                    mediaId = track.videoId,
                                    uri = track.videoId,
                                    metadata =
                                        GenericMediaMetadata(
                                            title = track.title,
                                            artist = "Various Artists",
                                            albumTitle = track.album?.name,
                                            artworkUri = thumbUrl,
                                            description = if (isSong) MERGING_DATA_TYPE.SONG else MERGING_DATA_TYPE.VIDEO,
                                        ),
                                    customCacheKey = track.videoId,
                                )
                            addMediaItemNotSet(mediaItem)
                            catalogMetadata.add(
                                track.copy(
                                    artists = listOf(Artist("", "Various Artists")),
                                ),
                            )
                        }
                    }
            } else {
                addMediaItemNotSet(
                    GenericMediaItem(
                        mediaId = track.videoId,
                        uri = track.videoId,
                        metadata =
                            GenericMediaMetadata(
                                title = track.title,
                                artist = artistName,
                                albumTitle = track.album?.name,
                                artworkUri = thumbUrl,
                                description = if (isSong) MERGING_DATA_TYPE.SONG else MERGING_DATA_TYPE.VIDEO,
                            ),
                        customCacheKey = track.videoId,
                    ),
                )
                catalogMetadata.add(track)
            }
            Logger.d(
                "MusicSource",
                "updateCatalog: ${track.title}, ${catalogMetadata.size}",
            )
            Logger.d("MusicSource", "updateCatalog: ${track.title}")
        }
        // Intent, not observed: isPlaying is also false while paused OR while the next track
        // is still preparing, so reading it here let a background queue append strip a live
        // play-intent mid-load and the incoming track came up silent.
        if (!player.playWhenReady && isAddToQueue) {
            player.playWhenReady = false
        }
        _queueData.update {
            it
                .copy(
                    queueState = QueueData.StateSource.STATE_INITIALIZED,
                ).addTrackList(catalogMetadata)
        }
        // Right after a batch is the only moment the queue grows, and the moment both lists are
        // known to be aligned again.
        trimRadioHistoryIfNeeded()
        reorderShuffledQueue(player.getCurrentMediaTimeLine())
        return catalogMetadata.isNotEmpty()
    }

    override suspend fun updateCatalog(
        downloaded: Int,
        index: Int?,
    ): Boolean {
        _queueData.update {
            it.copy(
                queueState = QueueData.StateSource.STATE_INITIALIZING,
            )
        }
        val tempQueue: ArrayList<Track> = arrayListOf()
        tempQueue.addAll(queueData.value.data.listTracks)
        val chunkedList = tempQueue.chunked(100)
        // Reset queue
        _queueData.update {
            it.copy(
                data =
                    it.data.copy(
                        listTracks = arrayListOf(),
                    ),
            )
        }
        val current = if (index != null) tempQueue.getOrNull(index) else null
        chunkedList.forEach { list ->
            val catalogMetadata: ArrayList<Track> = arrayListOf()
            Logger.w("SimpleMediaServiceHandler", "Catalog size: ${tempQueue.size}")
            Logger.w("SimpleMediaServiceHandler", "Skip index: $index")
            for (i in list.indices) {
                val track = list[i]
                if (track == current) continue
                var thumbUrl =
                    track.thumbnails?.lastOrNull()?.url
                        ?: "http://i.ytimg.com/vi/${track.videoId}/maxresdefault.jpg"
                thumbUrl = Regex("=w\\d+-h\\d+").replace(thumbUrl, "=w544-h544")
                val isSong =
                    (
                        track.thumbnails?.lastOrNull()?.height != 0 &&
                            track.thumbnails?.lastOrNull()?.height == track.thumbnails?.lastOrNull()?.width &&
                            track.thumbnails?.lastOrNull()?.height != null
                    ) &&
                        (
                            !thumbUrl
                                .contains("hq720") &&
                                !thumbUrl
                                    .contains("maxresdefault") &&
                                !thumbUrl.contains("sddefault")
                        )
                if (downloaded == 1) {
                    if (track.artists.isNullOrEmpty()) {
                        songRepository.getSongInfo(track.videoId).lastOrNull().let { songInfo ->
                            if (songInfo != null) {
                                val mediaItem =
                                    GenericMediaItem(
                                        mediaId = track.videoId,
                                        uri = track.videoId,
                                        metadata =
                                            GenericMediaMetadata(
                                                title = track.title,
                                                artist = songInfo.author ?: "",
                                                albumTitle = track.album?.name,
                                                artworkUri = thumbUrl,
                                                description = if (isSong) MERGING_DATA_TYPE.SONG else MERGING_DATA_TYPE.VIDEO,
                                            ),
                                        customCacheKey = track.videoId,
                                    )
                                addMediaItemNotSet(mediaItem)
                                catalogMetadata.add(
                                    track.copy(
                                        artists =
                                            listOf(
                                                Artist(
                                                    songInfo.authorId,
                                                    songInfo.author ?: "",
                                                ),
                                            ),
                                    ),
                                )
                            } else {
                                val mediaItem =
                                    GenericMediaItem(
                                        mediaId = track.videoId,
                                        uri = track.videoId,
                                        metadata =
                                            GenericMediaMetadata(
                                                title = track.title,
                                                artist = "Various Artists",
                                                albumTitle = track.album?.name,
                                                artworkUri = thumbUrl,
                                                description = if (isSong) MERGING_DATA_TYPE.SONG else MERGING_DATA_TYPE.VIDEO,
                                            ),
                                        customCacheKey = track.videoId,
                                    )
                                addMediaItemNotSet(mediaItem)
                                catalogMetadata.add(
                                    track.copy(
                                        artists = listOf(Artist("", "Various Artists")),
                                    ),
                                )
                            }
                        }
                    } else {
                        val mediaItem =
                            GenericMediaItem(
                                mediaId = track.videoId,
                                uri = track.videoId,
                                metadata =
                                    GenericMediaMetadata(
                                        title = track.title,
                                        artist = track.artists.toListName().connectArtists(),
                                        albumTitle = track.album?.name,
                                        artworkUri = thumbUrl,
                                        description = if (isSong) MERGING_DATA_TYPE.SONG else MERGING_DATA_TYPE.VIDEO,
                                    ),
                                customCacheKey = track.videoId,
                            )
                        addMediaItemNotSet(mediaItem)
                        catalogMetadata.add(track)
                    }
                    Logger.d("MusicSource", "updateCatalog: ${track.title}, ${catalogMetadata.size}")
                } else {
                    val artistName: String = track.artists.toListName().connectArtists()
                    if (track.artists.isNullOrEmpty()) {
                        songRepository
                            .getSongInfo(track.videoId)
                            .cancellable()
                            .lastOrNull()
                            .let { songInfo ->
                                if (songInfo != null) {
                                    catalogMetadata.add(
                                        track.copy(
                                            artists =
                                                listOf(
                                                    Artist(
                                                        songInfo.authorId,
                                                        songInfo.author ?: "",
                                                    ),
                                                ),
                                        ),
                                    )
                                    addMediaItemNotSet(
                                        GenericMediaItem(
                                            mediaId = track.videoId,
                                            uri = track.videoId,
                                            metadata =
                                                GenericMediaMetadata(
                                                    title = track.title,
                                                    artist = songInfo.author ?: "",
                                                    albumTitle = track.album?.name,
                                                    artworkUri = thumbUrl,
                                                    description = if (isSong) MERGING_DATA_TYPE.SONG else MERGING_DATA_TYPE.VIDEO,
                                                ),
                                            customCacheKey = track.videoId,
                                        ),
                                    )
                                } else {
                                    val mediaItem =
                                        GenericMediaItem(
                                            mediaId = track.videoId,
                                            uri = track.videoId,
                                            metadata =
                                                GenericMediaMetadata(
                                                    title = track.title,
                                                    artist = "Various Artists",
                                                    albumTitle = track.album?.name,
                                                    artworkUri = thumbUrl,
                                                    description = if (isSong) MERGING_DATA_TYPE.SONG else MERGING_DATA_TYPE.VIDEO,
                                                ),
                                            customCacheKey = track.videoId,
                                        )
                                    addMediaItemNotSet(mediaItem)
                                    catalogMetadata.add(
                                        track.copy(
                                            artists = listOf(Artist("", "Various Artists")),
                                        ),
                                    )
                                }
                            }
                    } else {
                        addMediaItemNotSet(
                            GenericMediaItem(
                                mediaId = track.videoId,
                                uri = track.videoId,
                                metadata =
                                    GenericMediaMetadata(
                                        title = track.title,
                                        artist = artistName,
                                        albumTitle = track.album?.name,
                                        artworkUri = thumbUrl,
                                        description = if (isSong) MERGING_DATA_TYPE.SONG else MERGING_DATA_TYPE.VIDEO,
                                    ),
                                customCacheKey = track.videoId,
                            ),
                        )
                        catalogMetadata.add(track)
                    }
                    Logger.d(
                        "MusicSource",
                        "updateCatalog: ${track.title}, ${catalogMetadata.size}",
                    )
                    Logger.d("MusicSource", "updateCatalog: ${track.title}")
                }
            }
            _queueData.update {
                it.addTrackList(catalogMetadata)
            }
            delay(200)
        }
        if (current != null && index != null) {
            _queueData.update {
                it.addToIndex(current, index)
            }
        }
        Logger.w("SimpleMediaServiceHandler", "current queue: ${player.mediaItemCount}")
        return true
    }

    override fun addQueueToPlayer() {
        loadJob?.cancel()
        loadJob =
            coroutineScope.launch {
                load()
            }
    }

    override fun loadPlaylistOrAlbum(index: Int?) {
        loadJob?.cancel()
        loadJob =
            coroutineScope.launch {
                load(index = index)
            }
    }

    override fun currentOrderIndex(): Int =
        if (shuffleRestoreListTracks != null) {
            queueData.value.data.listTracks.indexOfLast {
                it.videoId == player.currentMediaItem?.mediaId?.removePrefix(MERGING_DATA_TYPE.VIDEO)
            }
        } else {
            currentSongIndex()
        }

    override fun setCurrentSongIndex(index: Int) {
        _currentSongIndex.value = index
    }

    override suspend fun playNext(track: Track) {
        // Already queued: move the existing entry up instead of inserting a second copy of
        // the same id (it would otherwise play twice). The timeline change realigns
        // queueData.listTracks via reorderShuffledQueue, same as the insert path below.
        val timeline = player.getCurrentMediaTimeLine()
        val existingIndex =
            timeline.indexOfFirst {
                it.mediaId.removePrefix(MERGING_DATA_TYPE.VIDEO) == track.videoId
            }
        if (existingIndex >= 0) {
            val current = player.currentMediaItemIndex
            if (existingIndex != current) {
                // Media3 takes newIndex in the post-removal numbering: an upcoming entry
                // slots straight at current+1, an already-played one lands at current
                // (removing it first shifts the current track and everything after up).
                val target = if (existingIndex > current) current + 1 else current
                moveMediaItem(existingIndex, target)
            }
            _queueData.update {
                it.copy(
                    queueState = QueueData.StateSource.STATE_INITIALIZED,
                )
            }
            return
        }
        _queueData.update {
            it.copy(
                queueState = QueueData.StateSource.STATE_INITIALIZING,
            )
        }
        // Only the insertion is recorded, never a copy of the whole queue: getSongInfo below can
        // suspend, and a radio may trim its played history meanwhile. Writing an older copy back
        // would undo that trim in queueData but not in the player, leaving the two offset for good.
        var inserted: Pair<Int, Track>? = null
        var thumbUrl =
            track.thumbnails?.lastOrNull()?.url
                ?: "http://i.ytimg.com/vi/${track.videoId}/maxresdefault.jpg"
        thumbUrl = Regex("=w\\d+-h\\d+").replace(thumbUrl, "=w544-h544")
        val artistName: String = track.artists.toListName().connectArtists()
        val isSong =
            (
                track.thumbnails?.lastOrNull()?.height != 0 &&
                    track.thumbnails?.lastOrNull()?.height == track.thumbnails?.lastOrNull()?.width &&
                    track.thumbnails?.lastOrNull()?.height != null
            ) &&
                (
                    !thumbUrl
                        .contains("hq720") &&
                        !thumbUrl
                            .contains("maxresdefault") &&
                        !thumbUrl.contains("sddefault")
                )
        if ((player.currentMediaItemIndex + 1 in 0..queueData.value.data.listTracks.size)) {
            if (track.artists.isNullOrEmpty()) {
                songRepository.getSongInfo(track.videoId).cancellable().lastOrNull().let { songInfo ->
                    if (songInfo != null) {
                        val withArtist =
                            track.copy(
                                artists =
                                    listOf(
                                        Artist(
                                            songInfo.authorId,
                                            songInfo.author ?: "",
                                        ),
                                    ),
                            )
                        inserted = (player.currentMediaItemIndex + 1) to withArtist
                        addMediaItemNotSet(
                            GenericMediaItem(
                                mediaId = track.videoId,
                                uri = track.videoId,
                                metadata =
                                    GenericMediaMetadata(
                                        title = track.title,
                                        artist = songInfo.author ?: "",
                                        albumTitle = track.album?.name,
                                        artworkUri = thumbUrl,
                                        description = if (isSong) MERGING_DATA_TYPE.SONG else MERGING_DATA_TYPE.VIDEO,
                                    ),
                                customCacheKey = track.videoId,
                            ),
                            player.currentMediaItemIndex + 1,
                        )
                    } else {
                        val mediaItem =
                            GenericMediaItem(
                                mediaId = track.videoId,
                                uri = track.videoId,
                                metadata =
                                    GenericMediaMetadata(
                                        title = track.title,
                                        artist = "Various Artists",
                                        albumTitle = track.album?.name,
                                        artworkUri = thumbUrl,
                                        description = if (isSong) MERGING_DATA_TYPE.SONG else MERGING_DATA_TYPE.VIDEO,
                                    ),
                                customCacheKey = track.videoId,
                            )
                        addMediaItemNotSet(mediaItem, player.currentMediaItemIndex + 1)
                        val withArtist = track.copy(artists = listOf(Artist("", "Various Artists")))
                        inserted = (player.currentMediaItemIndex + 1) to withArtist
                    }
                }
            } else {
                addMediaItemNotSet(
                    GenericMediaItem(
                        mediaId = track.videoId,
                        uri = track.videoId,
                        metadata =
                            GenericMediaMetadata(
                                title = track.title,
                                artist = artistName,
                                albumTitle = track.album?.name,
                                artworkUri = thumbUrl,
                                description = if (isSong) MERGING_DATA_TYPE.SONG else MERGING_DATA_TYPE.VIDEO,
                            ),
                        customCacheKey = track.videoId,
                    ),
                    player.currentMediaItemIndex + 1,
                )
                inserted = (player.currentMediaItemIndex + 1) to track
            }
            Logger.d(
                "MusicSource",
                "updateCatalog: ${track.title}, at ${inserted?.first}",
            )
            Logger.d("MusicSource", "updateCatalog: ${track.title}")
        }
        _queueData.update {
            val tracks = it.data.listTracks
            it
                .copy(
                    data =
                        it.data.copy(
                            listTracks =
                                inserted?.let { (at, next) ->
                                    tracks.toMutableList().apply { add(at.coerceIn(0, size), next) }
                                } ?: tracks,
                        ),
                    queueState = QueueData.StateSource.STATE_INITIALIZED,
                )
        }
        reorderShuffledQueue(player.getCurrentMediaTimeLine())
    }

    override suspend fun <T> loadMediaItem(
        anyTrack: T,
        type: String,
        index: Int?,
    ) {
        val track =
            when (anyTrack) {
                is Track -> anyTrack
                is SongEntity -> anyTrack.toTrack()
                else -> return
            }
        if (track.isExplicit && dataStoreManager.explicitContentEnabled.first() == FALSE) {
            showToast(ToastType.ExplicitContent)
            return
        }
        songRepository.insertSong(track.toSongEntity()).singleOrNull()?.let {
            Logger.d(TAG, "Inserted song: ${track.title}")
        }
        clearMediaItems()
        track.durationSeconds?.let {
            songRepository.updateDurationSeconds(it, track.videoId)
        }
        addMediaItem(track.toGenericMediaItem(), playWhenReady = type != RECOVER_TRACK_QUEUE)
        when (type) {
            SONG_CLICK, VIDEO_CLICK, SHARE -> {
                getRelated(track.videoId)
            }

            PLAYLIST_CLICK, ALBUM_CLICK, RADIO_CLICK -> {
                loadPlaylistOrAlbum(index)
            }
        }
    }

    override fun getPlayerDuration(): Long = player.duration

    override fun getProgress(): Long = player.currentPosition

    // 保存串行化+序列号丢弃过期写:多个异步保存(暂停/切歌/release 高频触发)并发时,
    // 调度乱序会让"较旧快照"的保存在较新的之后落盘,DB 停在过期队列。每个保存在发起
    // 时领号,mutex 内执行;执行前发现已有更新保存落盘(号更小)则整笔跳过——recentMediaId
    // 与队列是同一笔一致快照,跳过即跳过整笔,不会出现新旧混写
    private val saveRecentSongMutex = Mutex()
    private val saveRecentSongSeq = java.util.concurrent.atomic.AtomicLong(0L)
    private var saveRecentSongLastWrittenSeq = 0L // 仅 mutex 内读写

    /**
     * The queue in the playlist's own order, for saving. With shuffle on, listTracks follows the
     * shuffled order (reorderShuffledQueue), and saving it that way froze one shuffle: the next launch
     * restored the queue with shuffle off (shuffle is only remembered with Save playback state on) and
     * played that shuffle again, in the same order every day (#2814). Kept as it is whenever a track
     * is not the one the player holds at its unshuffled position: right after shuffle is toggled or a
     * row is moved, listTracks and the player's order are briefly out of step.
     */
    private fun inPlaylistOrder(tracks: List<Track>): List<Track> {
        if (!player.shuffleModeEnabled || tracks.size != player.mediaItemCount) return tracks
        val original = arrayOfNulls<Track>(tracks.size)
        try {
            tracks.forEachIndexed { shuffled, track ->
                val index = player.getUnshuffledIndex(shuffled)
                if (index !in original.indices || original[index] != null) return tracks
                if (player.getMediaItemAt(index)?.mediaId != track.videoId) return tracks
                original[index] = track
            }
        } catch (e: IndexOutOfBoundsException) {
            // Desktop reads the player's lists from another thread; one changing mid-read is "out of step" too.
            return tracks
        }
        return original.filterNotNull()
    }

    override fun mayBeSaveRecentSong(runBlocking: Boolean) {
        val seq = saveRecentSongSeq.incrementAndGet()
        // player/当前曲状态必须在调用线程先读(ExoPlayer 非线程安全),且位置与曲 id
        // 同刻捕获——锁内晚读快照时若已切歌,晚读的 id 会配上早读的位置,把上一首的
        // 进度配给下一首保存;锁段整体挪 IO——锁内要挂起等 DataStore/Room,若持锁
        // 协程在主线程作用域里恢复,而 release() 恰在主线程 runBlocking 等同一把锁:
        // 持锁协程恢复所需的主线程被占死,锁永远不释放,release 死锁。挪 IO 后持锁/
        // 恢复全在 IO 线程,release 的 runBlocking 只等 IO 上确可推进的工作
        val savedPosition = player.contentPosition
        val savedTitle = player.currentMediaItem?.metadata?.title.toString()
        val savedVideoId = nowPlayingState.value.songEntity?.videoId
        val unit =
            suspend {
                withContext(Dispatchers.IO) {
                    saveRecentSongMutex.withLock {
                        if (seq <= saveRecentSongLastWrittenSeq) {
                            return@withLock // 过期保存:更新的快照已落盘,这笔作废
                        }
                        // Skip while the playing song is unknown or the queue is mid-rebuild:
                        // updateCatalog clears listTracks and re-inserts the current track only at
                        // the end, so saving in that window persists a queue missing the current
                        // track (plus a blank media id), which desyncs the next restore.
                        // "不在当前队列"同理跳过:换队后 setQueueData 已写入新 listTracks 而
                        // songEntity 还是旧曲的窗口里落盘,会写出"新队列+旧曲 id"的错位对——
                        // 恢复时旧曲被前插成混入队列(2026-09-29 实证的拼接队列即此),等下一个
                        // 一致状态再存。
                        // ⚠️ 校验与落盘必须吃同一份快照:下方有两个 DataStore 挂起点,校验后
                        // 协程可能挂起很久,期间换队/重建把 listTracks 清空或截成分块回填的
                        // 半截——恢复执行时再读 queueData 会把不完整队列存进 DB(实测存过
                        // 仅 1-2 首的快照,"保存撞重建窗口存不完整队列"的终因)。单读快照后,
                        // 落盘的永远是通过校验的那一份;身份三键+纪元同快照取,不产生新旧混搭对。
                        val snapshot = queueData.value
                        val snapshotTracks = snapshot.data.listTracks
                        // 用同刻捕获的 id 校验与落盘:锁内快照若已换队/重建,捕获 id
                        // 不在新列=跳过,杜绝"新队列+旧曲进度"的错位对
                        if (savedVideoId != null &&
                            snapshot.queueState == QueueData.StateSource.STATE_INITIALIZED &&
                            snapshotTracks.any { it.videoId == savedVideoId }
                        ) {
                            dataStoreManager.saveRecentSong(
                                savedVideoId,
                                savedPosition,
                            )
                            dataStoreManager.setPlaylistFromSaved(snapshot.data.playlistName ?: "")
                        dataStoreManager.setSavedQueueIdentity(
                            playlistId = snapshot.data.playlistId ?: "",
                            playlistType = (snapshot.data.playlistType ?: PlaylistType.PLAYLIST).name,
                            continuation = snapshot.data.continuation,
                            // 纪元+回填出处+原始行注册表随身份同批原子写:恢复时按持久值
                            // 还原,不按现存曲目重算(云盘歌被移光只剩普通歌的队列,重算会把
                            // 纪元翻回旧快照模式,普通歌重启后重新受云盘菜单门控);回填出处
                            // 跨重启跟着走——回填标记经一次保存落盘后,下轮恢复仍能读回
                            // "这些标记不是页面出处"的事实,删除入口持续抑制;注册表同样
                            // 持久——上一轮会话插入并保存的普通歌永远在表外
                            cloudDiskFlagEra = snapshot.data.cloudDiskFlagEra,
                            cloudDiskRestoreBackfilled = snapshot.data.cloudDiskRestoreBackfilled,
                            cloudDiskRestoredOriginalIds = snapshot.data.cloudDiskRestoredOriginalIds,
                        )
                            Logger.d("Check saved", savedTitle)
                            Logger.w(TAG, "Check recover queue size: ${snapshotTracks.size}")
                            // 上游 #2814:随机开着时 listTracks 是洗牌后的顺序,照存会把一次
                            // 洗牌冻结(重启恢复关随机重放同一洗牌序)。对快照还原歌单原序;
                            // IO 线程读 player 状态包 runCatching,任何异常按原样保存
                            songRepository.recoverQueue(
                                ArrayList(
                                    runCatching { inPlaylistOrder(snapshotTracks) }.getOrDefault(snapshotTracks),
                                ),
                            )
                            saveRecentSongLastWrittenSeq = seq
                        }
                        }
                }
            }
        if (runBlocking) {
            runBlocking { unit() }
        } else {
            coroutineScope.launch { unit() }
        }
    }

    /**
     * Lightweight periodic persistence of just the playback position (#2152).
     * Unlike [mayBeSaveRecentSong] this does NOT rewrite the whole saved queue, so it is
     * cheap enough to call every few seconds while a track plays uninterrupted. The saved
     * media id + position are what [mayBeRestoreQueue] reads to resume after a process kill.
     */
    private fun mayBeSaveRecentPosition() {
        coroutineScope.launch {
            val videoId = nowPlayingState.value.songEntity?.videoId ?: return@launch
            dataStoreManager.saveRecentSong(videoId, player.contentPosition)
        }
    }

    override fun mayBeNormalizeVolume() {
        runBlocking {
            normalizeVolume = dataStoreManager.normalizeVolume.first() == TRUE
        }
        if (!normalizeVolume) {
            loudnessEnhancer?.enabled = false
            loudnessEnhancer?.release()
            loudnessEnhancer = null
            volumeNormalizationJob?.cancel()
            player.volume = 1f
            return
        }

        // Always recreate LoudnessEnhancer because CrossfadeExoPlayerAdapter creates new
        // ExoPlayer instances per track, each with a different audio session ID.
        // The old LoudnessEnhancer becomes attached to a released session and has no effect.
        // Skip entirely while casting: a Cast session has no local audio session, and
        // constructing a LoudnessEnhancer with session id 0 (AUDIO_SESSION_ID_UNSET) throws.
        if (!_castState.value.isRemote && player.audioSessionId != PlayerConstants.AUDIO_SESSION_ID_UNSET) {
            try {
                loudnessEnhancer?.release()
            } catch (_: Exception) {
            }
            try {
                loudnessEnhancer = LoudnessEnhancer(player.audioSessionId)
            } catch (e: Exception) {
                Logger.e(TAG, "mayBeNormalizeVolume: ${e.message}")
                e.printStackTrace()
            }
        }

        player.currentMediaItem?.mediaId?.let { songId ->
            val videoId =
                if (songId.contains("Video")) {
                    songId.removePrefix("Video")
                } else {
                    songId
                }
            volumeNormalizationJob?.cancel()
            volumeNormalizationJob =
                coroutineScope.launch(Dispatchers.Main) {
                    fun Float?.toMb() = ((this ?: 0f) * 100).toInt()
                    streamRepository
                        .getFormatFlow(videoId)
                        .cancellable()
                        .distinctUntilChanged()
                        .collectLatest { format ->
                            if (format != null) {
                                val loudnessMb =
                                    format.loudnessDb.toMb().let {
                                        if (it !in -2000..2000) {
                                            0
                                        } else {
                                            it
                                        }
                                    }
                                Logger.d(TAG, "Loudness: ${format.loudnessDb} db, $loudnessMb")
                                try {
                                    loudnessEnhancer?.setTargetGain(0f.toMb() - loudnessMb)
                                    loudnessEnhancer?.enabled = true
                                    Logger.w(
                                        TAG,
                                        "mayBeNormalizeVolume: ${loudnessEnhancer?.targetGain}",
                                    )
                                } catch (e: Exception) {
                                    Logger.e(TAG, "mayBeNormalizeVolume: ${e.message}")
                                    e.printStackTrace()
                                }
                                try {
                                    secondLoudnessEnhancer?.setTargetGain(0f.toMb() - loudnessMb)
                                    secondLoudnessEnhancer?.enabled = true
                                    Logger.w(
                                        TAG,
                                        "mayBeNormalizeVolume: ${secondLoudnessEnhancer?.targetGain}",
                                    )
                                } catch (e: Exception) {
                                    Logger.e(TAG, "mayBeNormalizeVolume: ${e.message}")
                                    e.printStackTrace()
                                }
                            }
                        }
                }
        }
    }

    override fun mayBeSavePlaybackState(runBlocking: Boolean) {
        // onIsPlayingChanged(false) lands on the main thread on every pause and crossfade
        // transition; blocking there on DataStore's serialized write queue ANRs the app
        // (5s+ while writes pile up). Default path defers to the service scope (Main,
        // suspending); release() passes runBlocking = true so the state is on disk before
        // the process can go away.
        val unit = suspend {
            if (dataStoreManager.saveStateOfPlayback.first() == TRUE) {
                dataStoreManager.recoverShuffleAndRepeatKey(
                    shuffleRestoreListTracks != null,
                    player.repeatMode,
                )
            }
        }
        if (runBlocking) {
            runBlocking { unit() }
        } else {
            coroutineScope.launch { unit() }
        }
    }

    override fun mayBeRestoreQueue() {
        coroutineScope.launch { restoreSavedQueue(playWhenReady = false) }
    }

    override suspend fun restoreQueueAndPlay(): Boolean {
        playRequestedDuringRestore = true
        // A restore that is already past its addMediaItem has the saved track in the player, so
        // the request is served right here instead of queueing behind restoreQueueMutex. That
        // restore is sitting on loadJob.join(), and the load it joins paces itself in chunks and
        // can reach for the network, so waiting for the lock would put the whole queue in front
        // of the first note - and in front of the BUFFERING/READY that lets Media3 call
        // startForeground() before the system's deadline. Falling through is still correct when
        // the player has not been primed yet: the restore has not read the flag either, so it
        // starts the track playing itself.
        if (restoreHasPrimedPlayer && player.mediaItemCount > 0) {
            requestPlayWhenReady()
            return true
        }
        return restoreSavedQueue(playWhenReady = true)
    }

    /**
     * Asks the player to start, in a way that survives the track still being mid-load.
     *
     * [MediaPlayerInterface.play] alone does not. The adapter answers it out of its own state
     * machine and drops it outright while the track is still being set up, and a load that was
     * started with "do not play" ends by pausing whatever intent arrived during it. Writing
     * `playWhenReady` records the intent synchronously instead, and both the load and the READY
     * transition it ends on honour it - which is the whole point on the resumption path, where
     * the request routinely lands on a track the restore only just handed to the player.
     */
    private fun requestPlayWhenReady() {
        player.playWhenReady = true
    }

    /**
     * Loads the persisted queue back into the player.
     *
     * [playWhenReady] is what separates the two callers. Startup restore only primes the
     * player, but playback resumption (`MediaSession.Callback.onPlaybackResumption`, reached
     * from a media button - a headset, a Bluetooth remote, a Samsung Routine) has to end up
     * actually playing, and fast: `MediaButtonReceiver` started the service with
     * `startForegroundService()`, and Media3 only calls `startForeground()` once the player
     * reports BUFFERING or READY with `playWhenReady` set. Miss the system's foreground-start
     * deadline and the service is torn down with "did not then call Service.startForeground()",
     * which is reported as a background ANR with an idle main thread.
     *
     * That deadline is also why the resumption path starts the track loading before the rest of
     * the queue: [load] paces itself in 100-track chunks and can reach for the network to fill
     * in missing artists, so holding playback until it finishes is not safe here.
     *
     * Serialized because both callers can be in flight at once - the same service start that
     * dispatches the media button event also creates this handler, whose init calls
     * [mayBeRestoreQueue] - and a second unguarded pass would load the queue twice. That is the
     * normal ordering rather than an edge case, which is why the play request is handed to the
     * restore already in flight instead of queueing behind the lock, which would put the whole
     * queue load in front of the first note. The handoff runs in both directions, because the
     * request can arrive at any point of a restore that suspends repeatedly: before the track
     * reaches the player it is read out of [playRequestedDuringRestore] here, and after that
     * point [restoreHasPrimedPlayer] lets [restoreQueueAndPlay] start the track itself and
     * return without touching the lock at all.
     */
    private suspend fun restoreSavedQueue(playWhenReady: Boolean): Boolean =
        restoreQueueMutex.withLock {
            if (player.mediaItemCount > 0) {
                // Already restored, or the app was running all along.
                if (playWhenReady || playRequestedDuringRestore) requestPlayWhenReady()
                return@withLock true
            }
            val currentPlayingTrack =
                songRepository
                    .getSongById(dataStoreManager.recentMediaId.first())
                    .lastOrNull()
                    ?.toTrack() ?: return@withLock false
            // Cross-source backstop: the saved playback state must belong to the
            // currently selected source. Source switches no longer clear the saved
            // queue (they keep playing), so this guard is what skips restoring a
            // queue left over from the other music source.
            val savedIsNetease = currentPlayingTrack.videoId.toLongOrNull() != null
            if (savedIsNetease != (dataStoreManager.selectedSource.first() == MusicSource.NETEASE.name)) {
                Logger.w(TAG, "Skip queue restore: saved track ${currentPlayingTrack.videoId} is from the other music source")
                return@withLock false
            }
            // Snapshot the position before touching the player: loading the queue fires
            // onMediaItemTransition -> mayBeSaveRecentSong, which rewrites the stored
            // position before the seek below would otherwise read it.
            val savedPosition = dataStoreManager.recentPosition.first().toLongOrNull() ?: 0L
            val savedTracks =
                songRepository
                    .getSavedQueue()
                    .singleOrNull()
                    ?.firstOrNull()
                    ?.listTrack
                    .orEmpty()
            // The saved queue may not contain the saved track (e.g. persisted while the
            // queue was being rebuilt). Put the track at the front then: updateCatalog
            // skips listTracks[index] as "already in the player", so index must point at
            // the playing track or the UI queue and the player playlist end up shifted
            // against each other.
            var index = savedTracks.indexOfFirst { it.videoId == currentPlayingTrack.videoId }
            val savedPlaylistId =
                dataStoreManager.playlistIdFromSaved.first().ifEmpty { LOCAL_PLAYLIST_ID_SAVED_QUEUE }
            val savedFlagEra = dataStoreManager.savedQueueCloudDiskFlagEra.first()
            // 旧快照(升级前保存,纪元 false)的云盘队列回填——只给"形状铁定的私人行"
            // 断 false(③:durationSeconds==0/空艺人;时长不被 catalog 重建回填污染):
            // ③在云盘常见、元数据残缺的插入普通歌罕见,先验压倒性;**其余行保持
            // null(归属未知)**——升级前的保存可能混着"添加到队列"插入的普通歌,
            // 队列级出处证明不了逐行归属。⚠️ 回填不翻纪元:纪元是"队列以标记纪元
            // 建立"的出处事实,恢复队列一律按持久值还原(旧快照恒 false)——若按
            // 行内容重算,③ 标记会把旧快照翻成纪元队列,其余无标记的真实云盘歌
            // (①②)被当插入普通歌绕开菜单门控;没有③的旧快照则纪元仍 false,
            // 原始行与插入行靠 restoredOriginalIds 注册表区分(恢复那一刻就在=原始
            // 行按云盘对待;恢复后才进=插入普通歌)。逐行归属未证明的代价由
            // cloudDiskRestoreBackfilled 承担:不可逆删除全队列抑制,云盘页重载恢复
            val restoreLegacyCloudQueue =
                !savedFlagEra && savedPlaylistId == NETEASE_CLOUD_DISK_PLAYLIST_ID
            val listTracks =
                if (index == -1) {
                    index = 0
                    (listOf(currentPlayingTrack) + savedTracks).toCollection(arrayListOf())
                } else {
                    savedTracks.toCollection(arrayListOf())
                }
            val restoredTracks =
                if (restoreLegacyCloudQueue) {
                    listTracks.map { row ->
                        if (row.neteaseCloudDiskMounted == null &&
                            (row.durationSeconds == 0 || row.artists.isNullOrEmpty())
                        ) {
                            row.copy(neteaseCloudDiskMounted = false)
                        } else {
                            row
                        }
                    }
                } else {
                    listTracks
                }
            // 原始行注册表:优先吃持久值(上一轮会话插入并保存的普通歌在表外,跨重启
            // 不被重新纳入"原始行");只有首次恢复(键缺席)按"整队=原始行"建档
            val restoredOriginalIds =
                if (restoreLegacyCloudQueue) {
                    dataStoreManager.savedQueueCloudDiskOriginalIds.first()
                        .takeIf { it.isNotEmpty() }
                        ?.split(',')
                        ?.toSet()
                        ?: restoredTracks.map { it.videoId }.toSet()
                } else {
                    emptySet()
                }
            setQueueData(
                QueueData.Data(
                    listTracks = restoredTracks,
                    firstPlayedTrack = currentPlayingTrack,
                    // 回填出处标记:删除入口据此抑制(回填证明不了逐行归属)
                    cloudDiskRestoreBackfilled = restoreLegacyCloudQueue,
                    // 原始行注册表:旧快照 null 行的"原始 vs 会话内插入"判定依据
                    cloudDiskRestoredOriginalIds = restoredOriginalIds,
                    // 还原保存时的真实队列身份(NETEASE_PODCAST_/FM/RADIO 前缀+续页令牌):
                    // SAVED_QUEUE 占位 id 会让无尽钩子误转电台、播客 UI 门控(红心/歌词隐藏)
                    // 全失效;旧数据没写过身份键时回退占位 id(旧行为)
                    playlistId = savedPlaylistId,
                    playlistName = dataStoreManager.playlistFromSaved.first(),
                    playlistType =
                        runCatching {
                            PlaylistType.valueOf(dataStoreManager.playlistTypeFromSaved.first())
                        }.getOrDefault(PlaylistType.PLAYLIST),
                    continuation = dataStoreManager.continuationFromSaved.first().ifEmpty { null },
                ),
            )
            // 纪元+回填出处一律按保存时的持久值还原(setQueueData 的按曲目重算对
            // 恢复场景是错的:旧快照的③回填标记会把它翻成 true,其余无标记原始行
            // (①②)随之被当插入普通歌绕开菜单门控;标记纪元队列的云盘歌被移光只剩
            // 普通歌时,重算又会翻回 false)。旧数据没写过纪元键→false=旧快照,自洽。
            // 回填出处取"本轮回填或持久值"之或:首次回填的会话持久键还没写,不能把
            // 刚置上的标记冲掉
            val savedBackfilled = dataStoreManager.savedQueueCloudDiskBackfilled.first()
            _queueData.update {
                it.copy(
                    data =
                        it.data.copy(
                            cloudDiskFlagEra = savedFlagEra,
                            cloudDiskRestoreBackfilled = restoreLegacyCloudQueue || savedBackfilled,
                        ),
                )
            }
            // Playing is the whole difference: the track starts loading (and so reaches
            // BUFFERING) right here, before the queue behind it. The flag is re-read at each use
            // because a resumption request can arrive while the reads above are still running.
            addMediaItem(
                currentPlayingTrack.toGenericMediaItem(),
                playWhenReady = playWhenReady || playRequestedDuringRestore,
            )
            // Land on the saved position now, not after the load: the track may already be
            // playing (or start the moment it is primed below), and the queue load can take
            // seconds. load() moves this item to [index] with moveMediaItem, which keeps both the
            // item and its position, so nothing has to seek again afterwards.
            player.seekTo(0, savedPosition)
            // From here the track is in the player, so [restoreQueueAndPlay] can start it itself
            // rather than waiting for the load below. Publishing that first and then re-reading
            // the request is what closes the window between the two: a request that arrived
            // while addMediaItem was running - too late for the line above - is picked up here,
            // and one that arrives after this point finds the player primed and starts it there.
            restoreHasPrimedPlayer = true
            if (playWhenReady || playRequestedDuringRestore) requestPlayWhenReady()
            loadPlaylistOrAlbum(index = index)
            loadJob?.join()
            resetCrossfade()
            // Only a paused restore still needs this. While playing, the position set above has
            // moved on during the load, and seeking back to savedPosition would rewind it.
            if (!(playWhenReady || playRequestedDuringRestore)) player.seekTo(index, savedPosition)
            // Announce the restored position once. Nothing plays after a restore
            // (playWhenReady = false above), and startProgressUpdate only runs while
            // isPlaying — so no state is ever published and the UI sits at 0:00 on a
            // queue the user left half-finished, until they press play.
            _simpleMediaState.value = SimpleMediaState.Progress(savedPosition)
            // Backstop: playback has normally started well before this, above. It still matters
            // for the startup restore, which reaches here with the request already set only when
            // it lost the race described there.
            if (playWhenReady || playRequestedDuringRestore) requestPlayWhenReady()
            true
        }

    override fun shouldReleaseOnTaskRemoved() =
        runBlocking {
            dataStoreManager.killServiceOnExit.first() == TRUE
        }

    override fun release() {
        Logger.w("ServiceHandler", "Starting release process")
        try {
            if (discordRPC?.isRpcRunning() == true) {
                discordRPC?.closeRPC()
            }
            discordRPC = null
            // Save state first
            mayBeSaveRecentSong(true)
            mayBeSavePlaybackState(true)

            // Stop and release player
            player.removeListener(this)

            // Release audio effects
            try {
                loudnessEnhancer?.enabled = false
                loudnessEnhancer?.release()
                loudnessEnhancer = null

                secondLoudnessEnhancer?.enabled = false
                secondLoudnessEnhancer?.release()
                secondLoudnessEnhancer = null
            } catch (e: Exception) {
                Logger.e("ServiceHandler", "Error releasing audio effects ${e.message}")
            }

            // Send close equalizer intent
            sendCloseEqualizerIntent()

            // Cancel all jobs
            progressJob?.cancel()
            progressJob = null
            bufferedJob?.cancel()
            bufferedJob = null
            sleepTimerJob?.cancel()
            sleepTimerJob = null
            volumeNormalizationJob?.cancel()
            volumeNormalizationJob = null
            toggleLikeJob?.cancel()
            toggleLikeJob = null
            updateNotificationJob?.cancel()
            updateNotificationJob = null
            loadJob?.cancel()
            loadJob = null
            songEntityJob?.cancel()
            songEntityJob = null
            getSkipSegmentsJob?.cancel()
            getSkipSegmentsJob = null
            getFormatJob?.cancel()
            getFormatJob = null
            jobWatchtime?.cancel()
            jobWatchtime = null
            getDataOfNowPlayingTrackStateJob?.cancel()
            getDataOfNowPlayingTrackStateJob = null
            rpcSenderJob?.cancel()
            rpcSenderJob = null

            // Cancel coroutine scope
            coroutineScope.cancel()
            backgroundScope.cancel()

            Logger.w("ServiceHandler", "Handler released successfully. Scope active: ${coroutineScope.isActive}")
        } catch (e: Exception) {
            Logger.e("ServiceHandler", "Error during release ${e.message}")
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        val loaded =
            player.bufferedPosition.let {
                if (it > 0) {
                    it
                } else {
                    0
                }
            }
        val current =
            player.currentPosition.let {
                if (it > 0) {
                    it
                } else {
                    0
                }
            }
        when (playbackState) {
            PlayerConstants.STATE_IDLE -> {
                // 错误后的 IDLE(灰歌动作/legacy 暂停)发 Stopped:UI 停转圈保持现场;
                // 装载起步的 IDLE 维持 Initial(转圈)。Initial 分支曾让灰歌暂停后永远转圈
                if (sawPlaybackError) {
                    sawPlaybackError = false
                    _simpleMediaState.value = SimpleMediaState.Stopped
                    Logger.d(TAG, "onPlaybackStateChanged: Idle (after error) -> Stopped")
                } else {
                    _simpleMediaState.value = SimpleMediaState.Initial
                    Logger.d(TAG, "onPlaybackStateChanged: Idle")
                }
            }

            PlayerConstants.STATE_ENDED -> {
                _simpleMediaState.value = SimpleMediaState.Ended
                Logger.d(TAG, "onPlaybackStateChanged: Ended")
            }

            PlayerConstants.STATE_READY -> {
                Logger.d(TAG, "onPlaybackStateChanged: Ready")
                // 有歌真的播起来了:灰歌连续跳过/换源的护栏计数归零。
                // 换源标记不在 READY 清(装载启动时的乐观 READY 会误清),由 30s 时间窗自愈
                unavailableChainCount = 0
                sawPlaybackError = false
                markNeteaseTrackPlayableIfGray()
                _simpleMediaState.value = SimpleMediaState.Ready(player.duration)
            }

            else -> {
                if (current >= loaded) {
                    _simpleMediaState.value = SimpleMediaState.Buffering(player.currentPosition)
                    Logger.d(TAG, "onPlaybackStateChanged: Buffering")
                }
            }
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        _controlState.value = _controlState.value.copy(isPlaying = isPlaying)
        if (isPlaying) {
            startProgressUpdate()
            nowPlayingState.value.songEntity?.let { updateDiscordRpc(it) }
        } else {
            stopProgressUpdate()
            mayBeSaveRecentSong()
            mayBeSavePlaybackState()
            if (discordRPC?.isRpcRunning() == true) {
                discordRPC?.closeRPC()
            }
        }
        updateNextPreviousTrackAvailability()
    }

    override fun onSeeked(positionMs: Long) {
        // System-panel / notification seeks bypass the handler and land straight on ExoPlayer;
        // refresh the RPC timestamps so Discord's progress bar follows the new position.
        if (player.isPlaying) {
            nowPlayingState.value.songEntity?.let { updateDiscordRpc(it) }
        } else {
            // Paused, the progress ticker is stopped, so nothing else tells the UI the position
            // moved: every seek bar, clock and lyric line would wait for play to catch up (#2480).
            _simpleMediaState.value = SimpleMediaState.Progress(positionMs)
        }
    }

    override fun onMediaItemTransition(
        mediaItem: GenericMediaItem?,
        reason: Int,
    ) {
        Logger.w(TAG, "Checking current state before transition ${simpleMediaState.value}")
        val lastPlayed = nowPlayingState.value.songEntity
        val currentState = simpleMediaState.value
        if (currentState is SimpleMediaState.Progress && lastPlayed != null && lastPlayed.durationSeconds > 0) {
            mayBeTrackingListeningLocal(lastPlayed, currentState.progress)
        }
        Logger.w(TAG, "Smooth Switching Transition Current Position: ${player.currentPosition}")
        mayBeNormalizeVolume()
        Logger.w(TAG, "REASON onMediaItemTransition: $reason")
        Logger.d(TAG, "Media Item Transition Media Item: ${mediaItem?.metadata?.title}")
        resetLyricLineForNewTrack(mediaItem)
        if (mediaItem?.mediaId != _nowPlaying.value?.mediaId) {
            _nowPlaying.value = mediaItem
        }
        if (mediaItem?.mediaId != nowPlayingState.value.mediaItem.mediaId) {
            Logger.w(TAG, "onMediaItemTransition: ${mediaItem?.mediaId}")
            if (mediaItem != null) {
                getDataOfNowPlayingState(mediaItem)
            } else {
                _nowPlayingState.update {
                    NowPlayingTrackState
                        .initial()
                }
            }
        } else if (mediaItem != null) {
            // Repeat-one replays the same mediaId without reloading now-playing data, so the RPC
            // timestamps would otherwise keep the previous play's start/end. Refresh them so Discord's
            // progress bar restarts with the track.
            nowPlayingState.value.songEntity?.let { updateDiscordRpc(it) }
        }
        queueData.value.data.listTracks.let { list ->
            // 网易私人FM 一批只有 3 首,天然过不了 list.size > 3 的门;电台形态(FM/网易电台
            // 哨兵/YT 电台前缀)语义即无限,不依赖 endlessQueue 开关,凭 playlistId 放行。
            if ((list.size > 3 ||
                    queueData.value.data.playlistId?.isEndlessRadioQueueId() == true ||
                    runBlocking { dataStoreManager.endlessQueue.first() == TRUE }) &&
                list.size - player.currentMediaItemIndex < 3 &&
                list.size - player.currentMediaItemIndex >= 0 &&
                queueData.value.queueState == QueueData.StateSource.STATE_INITIALIZED
            ) {
                Logger.d("Check loadMore", "loadMore")
                loadMore()
            }
        }
        updateNextPreviousTrackAvailability()
        updateNotification()
        if (player.currentMediaItemIndex == 0) {
            resetCrossfade()
        }
        mayBeSaveRecentSong()
    }

    private fun mayBeTrackingListeningLocal(
        song: SongEntity,
        currentPositionMillis: Long,
    ) {
        coroutineScope.launch {
            val trackingEnabled = dataStoreManager.localTrackingEnabled.first() == TRUE
            val percent = (currentPositionMillis / (song.durationSeconds * 1000f))
            // 网易播放上报:与本地统计同阈值(听满 20%),但不依赖 localTrackingEnabled——
            // 云端推荐数据,开关独立(neteasePlayReport);repo 懒取同 getNeteaseFmBatch,
            // 未注册/未登录/失败一律静默跳过
            if (percent >= 0.2f && song.videoId.toLongOrNull() != null &&
                dataStoreManager.neteasePlayReport.first() == TRUE
            ) {
                runCatching { getKoin().get<NeteaseRepositoryImpl>() }.getOrNull()
                    ?.takeIf { it.isLoggedIn.first() }
                    ?.let { repo ->
                        try {
                            val reported =
                                repo.scrobble(
                                    songId = song.videoId,
                                    timeMs = if (percent >= 0.8f) song.durationSeconds * 1000L else currentPositionMillis,
                                ).getOrDefault(false)
                            if (!reported) Logger.w(TAG, "netease scrobble rejected for ${song.videoId}")
                        } catch (e: Exception) {
                            Logger.w(TAG, "netease scrobble failed for ${song.videoId}: ${e.message}")
                        }
                    }
            }
            if (!trackingEnabled) {
                return@launch
            }
            Logger.w(TAG, "${song.title} - $currentPositionMillis ms listened, duration: ${song.durationSeconds * 1000} ms, percent: $percent")
            if (percent < 0.2f) {
                Logger.d(TAG, "Not enough listening time for ${song.title}, skipping tracking")
                return@launch
            }
            Logger.d(TAG, "Tracking listening for ${song.title} at position $currentPositionMillis ms")
            analyticsRepository
                .insertPlaybackEvent(
                    videoId = song.videoId,
                    channelIds = song.artistId ?: emptyList(),
                    albumBrowseId = song.albumId,
                    durationSecond = song.durationSeconds.toLong(),
                    listenedSecond =
                        if (percent >= 0.8f) {
                            song.durationSeconds.toLong()
                        } else {
                            (currentPositionMillis / 1000)
                        },
                ).collect {
                    Logger.d(TAG, "Inserted playback event for ${song.title}: $it")
                }
        }
    }

    private fun updateDiscordRpc(song: SongEntity) {
        coroutineScope.launch {
            // Grab the sequence number as the FIRST statement — before any suspension point — so it
            // reflects true event order. A monotonic counter (not wall-clock time) so an NTP/manual
            // clock step backward can't freeze the ordering guard in the sender (Fix A).
            val seq = rpcEventSeq.incrementAndGet()
            val snapshot =
                RpcSnapshot(
                    song = song,
                    progressMs = getProgress(),
                    durationMs = getPlayerDuration(),
                    speed = dataStoreManager.playbackSpeed.first(),
                    seq = seq,
                )
            // Compare-and-keep-newest: the playbackSpeed.first() suspend above means two calls to
            // updateDiscordRpc() can interleave and resolve out of order, so a plain `.value = ...`
            // write could let an older call clobber a newer one. Keep whichever has the higher seq.
            rpcSnapshotFlow.update { cur -> if (cur == null || seq >= cur.seq) snapshot else cur }
        }
    }

    override fun onTracksChanged(tracks: GenericTracks) {
        Logger.d(TAG, "onTracksChanged: ${tracks.groups.size}")
    }

    override fun onPlayerError(error: PlayerError) {
        sawPlaybackError = true
        when (error.errorCode) {
            PlayerConstants.ERROR_CODE_TIMEOUT -> {
                Logger.e("Player Error", "onPlayerError (${error.errorCode}): ${error.message}")
                if (isAppInForeground()) {
                    showToast(ToastType.PlayerError(error.errorCodeName))
                } else {
                    Logger.w("Player Error", "App is not in foreground, skipping toast")
                }
                player.pause()
            }

            else -> {
                Logger.e("Player Error", "onPlayerError (${error.errorCode}): ${error.message}")
                // 换源失败短路:SWITCH_YT 刚换上的那首 YT 曲的第一声失败=换源流没起来
                // (风控/取流抖动)。别落到 legacy 的超时文案+死暂停——按"回退失败,跳下一首"说人话
                val currentId = player.currentMediaItem?.mediaId?.removePrefix(MERGING_DATA_TYPE.VIDEO)
                if (currentId != null &&
                    currentId == switchedReplacementMediaId &&
                    android.os.SystemClock.elapsedRealtime() - switchedReplacementAt < 30_000
                ) {
                    switchedReplacementMediaId = null
                    Logger.w(TAG, "switched YouTube track $currentId failed to load, skipping instead")
                    showUnavailableToast(ToastType.UnavailableSongSwitchFailed)
                    skipForwardOrPause()
                    return
                }
                // 网易歌取不到流:resolver 对灰歌/付费墙抛 IOException(→IO_UNSPECIFIED 2000,
                // 不进适配器重试集);其余 IO/解析错误也可能在适配器重试耗尽后到这。
                // 探针分流后才决定按"无版权歌曲动作"设置处理(网络故障别误跳歌)。
                val mediaId = currentId
                val isNeteaseSourceError =
                    mediaId?.toLongOrNull() != null && error.errorCode in NETEASE_UNAVAILABLE_ERROR_CODES
                if (isNeteaseSourceError && mediaId != null) {
                    coroutineScope.launch { handleNeteaseUnavailableSong(mediaId, error) }
                } else {
                    legacyPlaybackError(error)
                }
            }
        }
    }

    /** 既有播放错误路径:上报 + 前台 toast + 暂停 */
    private fun legacyPlaybackError(error: PlayerError) {
        pushPlayerError(error)
        if (isAppInForeground()) {
            showToast(ToastType.PlayerError(error.errorCodeName))
        } else {
            Logger.w("Player Error", "App is not in foreground, skipping toast")
        }
        player.pause()
    }

    /** 视作"网易歌取不到流"的错误码(与适配器可重试集同族 + 直通的 IO_UNSPECIFIED) */
    private val NETEASE_UNAVAILABLE_ERROR_CODES =
        setOf(
            2000, // ERROR_CODE_IO_UNSPECIFIED — resolver 抛 IOException(灰歌主路径)
            2001, // ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
            2004, // ERROR_CODE_IO_BAD_HTTP_STATUS
            2005, // ERROR_CODE_IO_FILE_NOT_FOUND
            3001, // ERROR_CODE_PARSING_CONTAINER_MALFORMED
        )

    /** STATE_READY:网易歌真播起来了(版权恢复/队列快照过期)——播放实证优先于旧快照,
     *  队列行+song 行回写 isAvailable=true,注册表摘除(该歌恢复完整降级链待遇)。
     *  按 videoId 查行而非 index:装载早期的 READY 可能落在队列重建(updateCatalog)窗口,
     *  index 与 listTracks 错位会取错行(免重试后错误提前到 ~200ms,该窗口必中) */
    private fun markNeteaseTrackPlayableIfGray() {
        val mediaId =
            player.currentMediaItem?.mediaId?.removePrefix(MERGING_DATA_TYPE.VIDEO) ?: return
        val track = queueData.value.data.listTracks.firstOrNull { it.videoId == mediaId } ?: return
        val id = track.videoId.toLongOrNull() ?: return
        if (!track.isAvailable) {
            Logger.w(TAG, "queue-marked unavailable song ${track.videoId} actually plays, writing back isAvailable=true")
        }
        coroutineScope.launch {
            neteaseRepository.markNeteaseSongPlayable(id)
            if (!track.isAvailable) patchQueueTrackIsAvailable(track, available = true)
        }
    }

    /** 探针实证不可播:注册表追加(PAYWALLED 也在内——本会话取流单档,全链不会有别的结果);
     *  仅 NO_COPYRIGHT 回写行级 isAvailable=false(与列表置灰同语义;PAYWALLED 是账号
     *  权益问题,不改显示),后续命中免探针+取流单档。按 videoId 查行,理由同上 */
    private suspend fun markNeteaseTrackUnavailableAfterProbe(
        mediaId: String,
        probe: NeteasePlayability,
    ) {
        mediaId.toLongOrNull()?.let { neteaseRepository.markNeteaseSongUnavailable(it) }
        if (probe != NeteasePlayability.NO_COPYRIGHT) return
        val track = queueData.value.data.listTracks.firstOrNull { it.videoId == mediaId } ?: return
        if (track.isAvailable) {
            Logger.w(TAG, "probe confirmed NO_COPYRIGHT for ${track.videoId}, writing back isAvailable=false")
            patchQueueTrackIsAvailable(track, available = false)
        }
    }

    /** 队列内存行+song 行回写 isAvailable。song 行走 UPDATE(insertSong 是 IGNORE,
     *  行已存在时静默 no-op——回写曾因此全部丢失,列表灰态永不自愈);行不存在才补插。
     *  saved queue 由暂停/停止时的 mayBeSaveRecentSong 用已补丁的 queueData 落盘,无需在此重写 */
    private suspend fun patchQueueTrackIsAvailable(
        track: Track,
        available: Boolean,
    ) {
        val patched = track.copy(isAvailable = available)
        _queueData.update { qd ->
            val index = qd.data.listTracks.indexOfFirst { it.videoId == track.videoId }
            if (index == -1) {
                qd
            } else {
                val list = ArrayList(qd.data.listTracks)
                list[index] = patched
                qd.copy(data = qd.data.copy(listTracks = list))
            }
        }
        runCatching {
            if (songRepository.updateIsAvailable(available, track.videoId) == 0) {
                songRepository.insertSong(patched.toSongEntity()).first()
            }
        }
    }


    /**
     * 网易灰歌/付费墙的处理(neteaseUnavailableAction 设置):自动跳过 / 暂停 /
     * 跨源回退 YT 同名曲。探针(songDetail privilege)失败或判可播 → 走既有错误路径。
     */
    private suspend fun handleNeteaseUnavailableSong(
        mediaId: String,
        error: PlayerError,
    ) {
        // 队列里已标灰的歌(歌单管线 privileges 合并落下的 isAvailable,与置灰显示同源)
        // 不再发探针请求——动作立即执行,弱网下也不会因探针超时误走"网络故障"分支。
        // 按 videoId 查行而非 currentMediaItemIndex:免重试后错误 ~200ms 即达,常落在
        // 队列重建(updateCatalog)窗口,index 与 listTracks 错位会取错行(实测踩过)
        val queueMarkedUnavailable =
            queueData.value.data.listTracks
                .firstOrNull { it.videoId == mediaId }
                ?.let { !it.isAvailable } == true
        val probe =
            if (queueMarkedUnavailable) {
                Logger.w(TAG, "queue marks $mediaId unavailable, skipping probe")
                NeteasePlayability.NO_COPYRIGHT
            } else {
                runCatching { neteaseRepository.probeNeteasePlayable(mediaId) }.getOrNull()
            }
        if (probe != NeteasePlayability.NO_COPYRIGHT && probe != NeteasePlayability.PAYWALLED) {
            Logger.w(TAG, "netease unavailable probe=$probe for $mediaId, falling back to legacy error path")
            legacyPlaybackError(error)
            return
        }
        Logger.w(TAG, "netease song unplayable ($probe): $mediaId, applying unavailable action")
        // 实证不可播:回写注册表+行级状态,后续同一首命中免探针+取流单档(自愈收敛)
        markNeteaseTrackUnavailableAfterProbe(mediaId, probe)
        val queueSize = maxOf(queueData.value.data.listTracks.size, player.mediaItemCount)
        // 防循环护栏:整队连续不可播(REPEAT_ALL 会绕圈,或全是灰歌的电台队列)时停下
        if (unavailableChainCount >= queueSize) {
            unavailableChainCount = 0
            Logger.w(TAG, "unavailable chain guard hit ($queueSize consecutive), pausing")
            player.pause()
            showUnavailableToast(ToastType.UnavailableQueueExhausted)
            return
        }
        unavailableChainCount++
        when (dataStoreManager.neteaseUnavailableAction.first()) {
            DataStoreManager.Values.NETEASE_UNAVAILABLE_ACTION_PAUSE -> {
                player.pause()
                pausedUnavailableMediaId = mediaId
                showUnavailableToast(ToastType.UnavailableSongPaused)
            }

            DataStoreManager.Values.NETEASE_UNAVAILABLE_ACTION_SWITCH_YT -> {
                val index = player.currentMediaItemIndex
                val current = queueData.value.data.listTracks.getOrNull(index)
                val replacement = current?.let { searchYouTubeReplacement(it) }
                if (replacement == null) {
                    Logger.w(TAG, "no YouTube Music match for \"${current?.title}\", skipping instead")
                    showUnavailableToast(ToastType.UnavailableSongSwitchFailed)
                    skipForwardOrPause()
                } else {
                    Logger.w(TAG, "switching \"${current?.title}\" to YouTube Music ${replacement.videoId}")
                    _queueData.update { q ->
                        q.copy(
                            data =
                                q.data.copy(
                                    listTracks =
                                        q.data.listTracks.toMutableList().apply {
                                            set(index, replacement)
                                        },
                                ),
                        )
                    }
                    // 落库供队列恢复/统计读;失败不阻塞换源播放
                    runCatching { songRepository.insertSong(replacement.toSongEntity()).first() }
                    // replaceMediaItem 对当前曲自动重载续播(尊重 playWhenReady)
                    player.replaceMediaItem(index, replacement.toGenericMediaItem())
                    // 记换源标记:换上后若第一声失败按"换源失败"处理(见 onPlayerError)
                    switchedReplacementMediaId = replacement.videoId
                    switchedReplacementAt = android.os.SystemClock.elapsedRealtime()
                    showUnavailableToast(ToastType.UnavailableSongSwitched)
                }
            }

            else -> {
                // 有下一首才说"已跳过";搜索点击这类单曲队列跳无可跳(退化为暂停),
                // 按不可播放提示,别说"跳过了"什么都没跳
                if (player.hasNextMediaItem()) {
                    showUnavailableToast(ToastType.UnavailableSongSkipped)
                } else {
                    showUnavailableToast(ToastType.UnavailableSongPaused)
                }
                skipForwardOrPause()
            }
        }
    }

    /** 队列里还有下一首就跳,没有(单曲/队尾+REPEAT_OFF)就停下 */
    private fun skipForwardOrPause() {
        if (player.hasNextMediaItem()) {
            player.seekToNext()
        } else {
            player.pause()
        }
    }

    private fun showUnavailableToast(type: ToastType) {
        if (isAppInForeground()) {
            showToast(type)
        } else {
            Logger.w("Player Error", "App is not in foreground, skipping toast")
        }
    }

    /** 按网易云歌的 标题+艺人 搜 YT 同名曲:时长 ±4s 过滤 + 艺人/标题相似度择优 */
    private suspend fun searchYouTubeReplacement(track: Track): Track? {
        val query =
            buildString {
                append(track.title)
                track.artists?.firstOrNull()?.name?.takeIf { it.isNotBlank() }?.let {
                    append(" ")
                    append(it)
                }
            }
        val candidates =
            runCatching { searchRepository.searchYouTubeSongsOnce(query) }.getOrNull()
                ?.takeIf { it.isNotEmpty() } ?: return null
        val wantedSeconds = track.durationSeconds ?: 0
        val normalizedWant = normalizeTitleForMatch(track.title)
        val artistWant =
            track.artists?.firstOrNull()?.name?.takeIf { it.isNotBlank() }?.let(::normalizeTitleForMatch)
        var best: com.maxrave.domain.data.model.searchResult.songs.SongsResult? = null
        var bestArtistHit = false
        var bestScore = -1
        var bestDelta = Int.MAX_VALUE
        for (candidate in candidates) {
            val seconds = candidate.durationSeconds ?: continue
            val delta = kotlin.math.abs(seconds - wantedSeconds)
            if (wantedSeconds > 0 && delta > 4) continue
            val normalized = normalizeTitleForMatch(candidate.title ?: continue)
            val score =
                when {
                    normalized == normalizedWant -> 3
                    normalized.contains(normalizedWant) || normalizedWant.contains(normalized) -> 2
                    else -> 1
                }
            // 无时长参照(=0)时只信标题精确/包含匹配,防换到 live/合集/串烧
            if (wantedSeconds <= 0 && score < 2) continue
            // 艺人校验:同名不同歌手是回退最常见的错配;候选艺人名与目标互相包含才算命中。
            // 无艺人信息的结果(音乐合集频道等)不算命中——只有标题精确匹配时才容忍
            val artistHit =
                if (artistWant == null) {
                    true
                } else {
                    candidate.artists.orEmpty().any { artist ->
                        val a = artist.name?.takeIf { it.isNotBlank() }?.let(::normalizeTitleForMatch)
                        a != null && (a.contains(artistWant) || artistWant.contains(a))
                    }
                }
            if (!artistHit && score < 3) continue
            // 优先级:艺人命中 > 标题相似分 > 时长差
            val better =
                best == null ||
                    (artistHit && !bestArtistHit) ||
                    (artistHit == bestArtistHit && score > bestScore) ||
                    (artistHit == bestArtistHit && score == bestScore && delta < bestDelta)
            if (better) {
                best = candidate
                bestArtistHit = artistHit
                bestScore = score
                bestDelta = delta
            }
        }
        return best?.toTrack()
    }

    /** 标题匹配前归一:去括号段/版本噪声词/标点空白,全小写 */
    private fun normalizeTitleForMatch(value: String): String =
        value
            .lowercase()
            .replace(Regex("""\([^)]*\)|\[[^\]]*\]"""), " ")
            .replace(
                Regex("""(?<![\p{L}\p{N}_])(official|audio|video|music|lyrics?|mv|visualizer|hd|hq|4k)(?![\p{L}\p{N}_])"""),
                " ",
            )
            .replace(Regex("""[\p{Punct}\p{IsWhite_Space}]+"""), "")

    override fun shouldOpenOrCloseEqualizerIntent(shouldOpen: Boolean) {
        // Built-in selected: the session is never handed to a system equalizer, so the two cannot run together.
        if (!systemEqualizerSelected) return
        if (shouldOpen) sendOpenEqualizerIntent() else sendCloseEqualizerIntent()
    }

    override fun onShuffleModeEnabledChanged(
        shuffleModeEnabled: Boolean,
        list: List<GenericMediaItem>,
    ) {
        when (shuffleModeEnabled) {
            true -> {
                _controlState.value = _controlState.value.copy(isShuffle = true)
            }

            false -> {
                _controlState.value = _controlState.value.copy(isShuffle = false)
            }
        }
        reorderShuffledQueue(list)
        updateNextPreviousTrackAvailability()
    }

    override fun onRepeatModeChanged(repeatMode: Int) {
        updateNextPreviousTrackAvailability()
        when (repeatMode) {
            PlayerConstants.REPEAT_MODE_OFF -> {
                _controlState.value =
                    _controlState.value.copy(repeatState = RepeatState.None)
            }

            PlayerConstants.REPEAT_MODE_ONE -> {
                _controlState.value =
                    _controlState.value.copy(repeatState = RepeatState.One)
            }

            PlayerConstants.REPEAT_MODE_ALL -> {
                _controlState.value =
                    _controlState.value.copy(repeatState = RepeatState.All)
            }
        }
    }

    /**
     * Publishes exactly one state, and it matches the argument.
     *
     * It used to write Loading unconditionally and then call stopBufferedUpdate, which wrote
     * Loading again. `_simpleMediaState` is a StateFlow collected from another thread, so those
     * writes conflate and the UI settled on Loading even when buffering had just *finished* —
     * leaving a spinner over playback that was already running.
     */
    override fun onIsLoadingChanged(isLoading: Boolean) {
        if (isLoading) {
            startBufferedUpdate()
            // Already holding more than the playhead needs: the stall is nominal, so do not put a
            // spinner over playback that is about to continue.
            if (player.bufferedPosition > player.currentPosition) {
                _simpleMediaState.value = SimpleMediaState.Ready(player.duration)
            } else {
                _simpleMediaState.value =
                    SimpleMediaState.Loading(player.bufferedPercentage, player.duration)
            }
        } else {
            stopBufferedUpdate()
            _simpleMediaState.value = SimpleMediaState.Ready(player.duration)
        }
    }

    override fun onCrossfadeStateChanged(isCrossfading: Boolean) {
        _controlState.update {
            it.copy(isCrossfading = isCrossfading)
        }
        // A radio batch lands 1–3 s after the transition that asked for it, which with crossfade on
        // is mid-fade, and the adapters refuse to trim while fading (the fade remembers the track it
        // may revert to as a playlist POSITION). Retry the moment the fade ends, or users with
        // crossfade on would never have their radio history trimmed at all.
        //
        // Posted, never run inline: this is called from INSIDE the adapter — e.g. while Next commits
        // the incoming track mid-fade and then posts a seek to an index it has just computed. Asking
        // for the removal right here would queue it AHEAD of that seek, shift the playlist under it,
        // and the seek would land ~47 tracks later.
        if (!isCrossfading) coroutineScope.launch { trimRadioHistoryIfNeeded() }
    }

    override fun onTimelineChanged(
        list: List<GenericMediaItem>,
        reason: String,
    ) {
        super.onTimelineChanged(list, reason)
        Logger.d(TAG, "onTimelineChanged: Reason: $reason, Items: ${list.size}")
        reorderShuffledQueue(list)
        // 可用性补算:adapter 的 clear/set/move 等都是 launch 异步改镜像 index,而 load() 尾的
        // updateNextPreviousTrackAvailability 是同步快照——点最后一首时快照落在 move 协程前,
        // 读到移动前 index(下一首亮)/点第一首落到旧队列 index 残值(上一首亮),偶发错位
        // (2026-10-07 用户反馈)。timeline 变化必在镜像更新之后到达,这里补算保证终态正确。
        updateNextPreviousTrackAvailability()
    }

    override fun onCastStateChanged(castState: GenericCastState) {
        _castState.value = castState
    }

    private fun reorderShuffledQueue(list: List<GenericMediaItem>) {
        val listTrack = queueData.value.data.listTracks
        if (list.isEmpty()) {
            run {
                Logger.d(TAG, "Reordering shuffled queue: empty list")
                return
            }
        }
        // 消费式匹配:队列里同 videoId 的重复条目按 player 顺序逐个取用,不因 firstOrNull
        // 重复命中同一条导致 size 对不上而整次放弃(旧实现=随机对含重复歌的队列静默失效)。
        // Also runs once per appended track — about 50 times per radio batch — so it is written
        // to stay cheap as the queue grows (#2504): a per-id deque instead of a nested search,
        // and sizes in the log instead of every title.
        val poolById = HashMap<String, ArrayDeque<Track>>(listTrack.size)
        listTrack.forEach { track ->
            poolById.getOrPut(track.videoId) { ArrayDeque() }.addLast(track)
        }
        val sorted = list.mapNotNull { item -> poolById[item.mediaId]?.removeFirstOrNull() }
        if (sorted.size != listTrack.size) return
        Logger.d(TAG, "Reordering shuffled queue: player ${list.size}, queue ${listTrack.size}")
        _queueData.update {
            // Only over the list this was computed from. On Desktop this can run on the UI thread (Add
            // to queue) while a radio trim cuts the queue on the player thread, and writing `sorted`
            // over the cut list would put the trimmed tracks back — for good, since the player no
            // longer has them. Whatever changed the list fires a timeline event that reorders again.
            if (it.data.listTracks !== listTrack) {
                it
            } else {
                it.copy(
                    data =
                        it.data.copy(
                            listTracks = sorted,
                        ),
                )
            }
        }
    }

    /**
     * True from the moment a radio trim is asked for until the player answers it. Two requests in
     * flight would both be computed from the same untrimmed queue, and the second would pass every
     * guard in the adapter and cut again. An atomic rather than a plain flag so this mirrors the
     * Desktop handler, where Add to queue calls in from the UI thread while the player thread does
     * too; here both run on the main thread.
     */
    private val radioTrimInFlight = AtomicBoolean(false)

    /**
     * Asks the player to drop the oldest played tracks of a radio queue.
     *
     * A radio grows without end and everything that walks the queue gets more expensive with it
     * (#2504). A playlist or album is only trimmed once endless queue has carried it past the list
     * the user picked, at which point it is re-typed as radio; see [RadioQueueTrim.appliesTo] for
     * why the type alone does not decide it.
     *
     * Nothing is asked unless the player's list and [queueData] are aligned and the ids at the
     * front match. [queueData] is not touched here at all: the adapter applies the removal later on
     * its own thread, may refuse it there, and reports what it actually did to
     * [onRadioHistoryRemoved] from inside the removal.
     */
    private fun trimRadioHistoryIfNeeded() {
        if (radioTrimInFlight.get()) return
        val data = queueData.value.data
        if (!RadioQueueTrim.appliesTo(data.playlistType, data.playlistId)) return
        // Shuffle splits the two index spaces: `currentMediaItemIndex` and the indices
        // `removeMediaItems` takes both count the player's UNSHUFFLED playlist, while the timeline
        // and `listTracks` are in shuffled order. The oldest-played tracks are then not a range in
        // the playlist at all, so trimming by index there would delete upcoming tracks. Radio with
        // shuffle on simply keeps its full history.
        if (player.shuffleModeEnabled) return
        val listTracks = data.listTracks
        val playerItems = player.getCurrentMediaTimeLine()
        if (playerItems.size != listTracks.size) return
        val drop = RadioQueueTrim.countToDropFromFront(player.currentMediaItemIndex, listTracks.size)
        if (drop <= 0) return
        if (playerItems.take(drop).map { it.mediaId } != listTracks.take(drop).map { it.videoId }) return
        if (!radioTrimInFlight.compareAndSet(false, true)) return
        Logger.d(TAG, "Radio trim requested: dropping $drop of ${listTracks.size}")
        player.removeMediaItems(0, drop) { removedIds -> onRadioHistoryRemoved(removedIds) }
    }

    /**
     * The player's answer to [trimRadioHistoryIfNeeded], called on its thread from inside the
     * removal — so [queueData] is cut in the same step as the player's list, and never on a guess
     * made from a later timeline event.
     */
    private fun onRadioHistoryRemoved(removedIds: List<String>) {
        radioTrimInFlight.set(false)
        if (removedIds.isEmpty()) return
        var cut = false
        _queueData.update { state ->
            val remaining = RadioQueueTrim.afterFrontRemoved(state.data.listTracks, removedIds) { it.videoId }
            cut = remaining != null
            if (remaining == null) state else state.copy(data = state.data.copy(listTracks = remaining))
        }
        if (cut) {
            Logger.d(TAG, "Trimmed radio history: dropped ${removedIds.size}")
        } else {
            // ponytail: only a queue edited in the few ms between the request and the removal lands
            // here, and it is left alone — rebuilding it from the player could clobber a queue the
            // user has just started. If this log shows up in practice, reconcile by id once it settles.
            Logger.e(TAG, "Radio trim: the ${removedIds.size} tracks the player dropped no longer lead the queue")
        }
    }

/**
     * 开随机(NeriPlayer 同款):快照当前队列原序 → 当前曲置首、其余随机 → player 与
     * queueData 同步物理重排。不打断正在播放的曲目。
     */
    private fun shuffleQueuePhysical() {
        val tracks = queueData.value.data.listTracks
        if (tracks.size < 2) return
        val currentId = player.currentMediaItem?.mediaId
        if (shuffleRestoreListTracks.isNullOrEmpty()) {
            // 哨兵(空)或首次进入才记快照;恢复流程 467 处只置哨兵,由这里补真快照
            shuffleRestoreListTracks = tracks.toList()
        }
        val currentTrack = tracks.firstOrNull { it.videoId == currentId }
        val shuffled =
            listOfNotNull(currentTrack) + tracks.filter { it !== currentTrack }.shuffled()
        player.reorderQueueByMediaIds(shuffled.map { it.videoId })
        _controlState.value = _controlState.value.copy(isShuffle = true)
        updateNextPreviousTrackAvailability()
    }

/** 关随机:恢复洗牌前的队列原序,当前曲用最新播放状态回填。 */
    private fun restoreQueueFromShuffle() {
        val snapshot = shuffleRestoreListTracks
        shuffleRestoreListTracks = null
        // 恢复哨兵(随机开着但从未真正洗过牌,如恢复播放后队列一直没装载)只关开关
        if (snapshot.isNullOrEmpty()) {
            _controlState.value = _controlState.value.copy(isShuffle = false)
            return
        }
        val currentId = player.currentMediaItem?.mediaId
        val currentTrack = queueData.value.data.listTracks.firstOrNull { it.videoId == currentId }
        val restored =
            snapshot.map { track ->
                if (currentTrack != null && track.videoId == currentId) currentTrack else track
            }
        player.reorderQueueByMediaIds(restored.map { it.videoId })
        _controlState.value = _controlState.value.copy(isShuffle = false)
        updateNextPreviousTrackAvailability()
    }

}

private fun isAppInForeground(): Boolean {
    val appProcessInfo = RunningAppProcessInfo()
    ActivityManager.getMyMemoryState(appProcessInfo)
    return appProcessInfo.importance == RunningAppProcessInfo.IMPORTANCE_FOREGROUND
}
