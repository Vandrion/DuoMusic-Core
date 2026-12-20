package com.maxrave.data.repository

import com.maxrave.common.ITAG
import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.common.NETEASE_MV_MEDIA_ID_PREFIX
import com.maxrave.common.QUALITY
import com.maxrave.common.VIDEO_QUALITY
import com.maxrave.data.db.datasource.LocalDataSource
import com.maxrave.data.mapping.toSponsorSkipSegments
import com.maxrave.data.mapping.toTrack
import com.maxrave.domain.data.entities.NewFormatEntity
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.mediaService.SponsorSkipSegments
import com.maxrave.domain.data.player.LiveStreamRegistry
import com.maxrave.domain.extension.isBefore
import com.maxrave.domain.extension.now
import com.maxrave.domain.extension.plusSeconds
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.manager.audioDownloadItag
import com.maxrave.domain.repository.StreamRepository
import com.maxrave.domain.utils.Resource
import com.maxrave.kotlinytmusicscraper.YouTube
import com.maxrave.kotlinytmusicscraper.extractor.ExtractSource
import com.maxrave.kotlinytmusicscraper.models.MediaType
import com.maxrave.kotlinytmusicscraper.models.response.PlayerResponse
import com.maxrave.logger.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.maxrave.data.network.isOnMeteredNetwork
import com.maxrave.domain.manager.NetworkPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal class StreamRepositoryImpl(
    private val localDataSource: LocalDataSource,
    private val youTube: YouTube,
    private val neteaseRepository: NeteaseRepositoryImpl,
) : StreamRepository {
    /**
     * The quality the links stored in a song's row were resolved for, so a quality changed on the same
     * network is caught too: under the videoId the audio itag it asked for, under the video-prefixed id
     * the video itag. Recorded from the itags the request was made with, never from settings read again
     * after it (they may have changed while it ran).
     */
    private val resolvedQuality = MutableStateFlow<Map<String, String>>(emptyMap())

    private suspend fun qualityFor(
        dataStoreManager: DataStoreManager,
        isVideo: Boolean,
        metered: Boolean,
    ): String =
        if (isVideo) {
            "v:" + videoItagFor(videoQualityLabel(dataStoreManager, metered))
        } else {
            "a:" + QUALITY.itagOf(audioQualityLabel(dataStoreManager, metered))
        }

    /** The video itag a "Video" quality label asks for. */
    private fun videoItagFor(label: String): Int = VIDEO_QUALITY.itags.getOrNull(VIDEO_QUALITY.items.indexOf(label)) ?: ITAG.VIDEO_360P

    init {
        // iOS learns the network from a path monitor that answers a moment after it starts.
        isOnMeteredNetwork()
    }

    /** The audio label in use on the current network: the mobile-data one when set and the network is metered. */
    private suspend fun audioQualityLabel(
        dataStoreManager: DataStoreManager,
        metered: Boolean,
    ): String =
        dataStoreManager.getString(NetworkPrefs.MOBILE_QUALITY).first()?.takeIf { metered && it.isNotEmpty() }
            ?: dataStoreManager.quality.first()

    private suspend fun videoQualityLabel(
        dataStoreManager: DataStoreManager,
        metered: Boolean,
    ): String =
        dataStoreManager.getString(NetworkPrefs.MOBILE_VIDEO_QUALITY).first()?.takeIf { metered && it.isNotEmpty() }
            ?: dataStoreManager.videoQuality.first()

    override suspend fun storedFormatFitsNetwork(
        dataStoreManager: DataStoreManager,
        videoId: String,
        isVideo: Boolean,
    ): Boolean {
        val key = if (isVideo) "${MERGING_DATA_TYPE.VIDEO}$videoId" else videoId
        val now = isOnMeteredNetwork()
        val wanted = qualityFor(dataStoreManager, isVideo, now)
        // Unknown after a restart (the map lives in memory): the stored row answers by its own itag.
        val stored = resolvedQuality.value[key] ?: return storedRowMatches(dataStoreManager, videoId, isVideo, now)
        return stored == wanted
    }

    /**
     * The song's stored row carries the itag of the link it holds: it fits when that is the itag the
     * current choice asks for (or its 256 kbps twin), whatever the choice was when it was resolved.
     * A link from a fallback stream fails this and is resolved once more, after which the map knows it.
     */
    private suspend fun storedRowMatches(
        dataStoreManager: DataStoreManager,
        videoId: String,
        isVideo: Boolean,
        metered: Boolean,
    ): Boolean {
        val row = localDataSource.getNewFormat(videoId) ?: return false
        return if (isVideo) {
            val wanted = videoItagFor(videoQualityLabel(dataStoreManager, metered))
            row.videoUrl?.let { url -> Regex("[?&]itag=(\\d+)").find(url)?.groupValues?.get(1)?.toIntOrNull() } == wanted
        } else {
            val wanted = QUALITY.itagOf(audioQualityLabel(dataStoreManager, metered))
            row.itag == wanted || row.itag == ITAG.highQualityTwinOf(wanted)
        }
    }
    override suspend fun insertNewFormat(newFormat: NewFormatEntity) =
        withContext(Dispatchers.IO) {
            localDataSource.insertNewFormat(newFormat)
        }

    override fun getNewFormat(videoId: String): Flow<NewFormatEntity?> = flow { emit(localDataSource.getNewFormat(videoId)) }.flowOn(Dispatchers.Main)

    override suspend fun getFormatFlow(videoId: String) = localDataSource.getNewFormatAsFlow(videoId)

    override fun getExtractSource(videoId: String): String? = youTube.getExtractSource(videoId)

    /** Tidal 检索词清洗:剥 feat/连接词/标点,YT 分支与网易富化共享同一规则 */
    private fun tidalSearchQuery(title: String, author: String): String =
        "$title $author"
            .replace(
                Regex("\\((feat\\.|ft.|cùng với|con|mukana|com|avec|合作音乐人: ) "),
                " ",
            ).replace(
                Regex("( và | & | и | e | und |, |和| dan)"),
                " ",
            ).replace("  ", " ")
            .replace(Regex("([()])"), "")
            .replace(".", " ")
            .replace("  ", " ")

    /** 网易歌 BPM/调性/调式富化:与 YT 歌同一套 Tidal 搜索(标题+艺人+时长±1s 匹配)。
     *  必须走旁路 scope——播放 resolver 用 lastOrNull() 等整条流收完,内联会把起播
     *  拖住 Tidal 往返(凭证在但网络不通时最长 30s);回写 new_format 行后 Room 流
     *  活通知 Info 面板。Tidal 凭证未装载(大陆无代理拉不到 GitHub raw 的常态)直接
     *  短路,不白烧请求。命中不了(中文歌 Tidal 曲库没有/时长不匹配)静默保持未知。 */
    private val tidalEnrichmentScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun enrichNeteaseTidalMetadata(videoId: String) {
        if (youTube.tidalClientId.isBlank()) return
        tidalEnrichmentScope.launch {
            runCatching {
                val song = localDataSource.getSong(videoId) ?: return@launch
                if (song.durationSeconds <= 0) return@launch
                val metadata =
                    youTube
                        .searchTidalMetadata(
                            tidalSearchQuery(song.title, song.artistName?.joinToString(" ") ?: ""),
                            song.durationSeconds,
                        ).getOrNull() ?: return@launch
                localDataSource.getNewFormat(videoId)?.let { row ->
                    localDataSource.updateNewFormat(
                        row.copy(bpm = metadata.bpm, musicKey = metadata.musicKey, keyScale = metadata.keyScale),
                    )
                    Logger.w("Stream", "netease tidal enriched $videoId: bpm=${metadata.bpm} key=${metadata.musicKey} scale=${metadata.keyScale}")
                }
            }.onFailure { Logger.e("Stream", "netease tidal enrichment failed: ${it.message}") }
        }
    }

    override fun isKnownUnresolvable(videoId: String): Boolean =
        videoId.toLongOrNull()?.let { neteaseRepository.isKnownUnavailableNetease(it) } == true

    override suspend fun updateFormat(videoId: String) {
        localDataSource.getNewFormat(videoId)?.let { oldFormat ->
            Logger.d("Stream", "oldFormatExpired: ${oldFormat.expiredTime}")
            Logger.d("Stream", "now: ${now()}")
            Logger.d("Stream", "isExpired: ${oldFormat.expiredTime.isBefore(now())}")
            if (oldFormat.expiredTime.isBefore(now())) {
                youTube
                    .player(videoId)
                    .onSuccess { triple ->
                        val response = triple.second
                        localDataSource.updateNewFormat(
                            oldFormat.copy(
                                expiredTime = now().plusSeconds(response.streamingData?.expiresInSeconds?.toLong() ?: 0L),
                                playbackTrackingVideostatsPlaybackUrl =
                                    response.playbackTracking?.videostatsPlaybackUrl?.baseUrl?.replace(
                                        "https://s.youtube.com",
                                        "https://music.youtube.com",
                                    ),
                                playbackTrackingAtrUrl =
                                    response.playbackTracking?.atrUrl?.baseUrl?.replace(
                                        "https://s.youtube.com",
                                        "https://music.youtube.com",
                                    ),
                                playbackTrackingVideostatsWatchtimeUrl =
                                    response.playbackTracking?.videostatsWatchtimeUrl?.baseUrl?.replace(
                                        "https://s.youtube.com",
                                        "https://music.youtube.com",
                                    ),
                                cpn = triple.first,
                            ),
                        )
                        Logger.w("UpdateFormat", "Updated format for $videoId")
                    }.onFailure { throwable ->
                        // best-effort 遥测刷新:失败仅沿用旧 tracking URL,不影响播放。
                        // d 级=只进控制台,不进导出日志——手机网络环境下 player() 常态
                        // 失败(无固定流/live/被拒 "No URL found"/超时),e 级曾把
                        // error.log 刷满纯噪音(2026-10-28 用户日志盘点定案降噪)
                        Logger.d("UpdateFormat", "Refresh failed: ${throwable.message}")
                    }
            }
        }
    }

    override fun getStream(
        dataStoreManager: DataStoreManager,
        videoId: String,
        isDownloading: Boolean,
        isVideo: Boolean,
        muxed: Boolean,
        audioMimeType: String?,
        keepItag: Int?,
    ): Flow<String?> =
        flow {
            // 网易 MV(NETEASE_MV_<mvid> 哨兵):mv/detail 的 brs 分辨率直链,单文件 mp4 自带
            // 音轨(播放/下载同一 URL,无需 YT 式双流)。链接带 wsSecret 签名有时效 → 每次播放
            // 现取(与网易音频 10 分钟窗口同语义)。2026-10-07 明文探针实证:brs 206+video/mp4。
            if (videoId.startsWith(NETEASE_MV_MEDIA_ID_PREFIX)) {
                val mvid = videoId.removePrefix(NETEASE_MV_MEDIA_ID_PREFIX).toLongOrNull()
                val detail = mvid?.let { neteaseRepository.getMvDetail(it).getOrNull() }
                val brs = detail?.brs
                if (brs.isNullOrEmpty()) {
                    Logger.w("Stream", "MV stream unavailable for $videoId")
                    emit(null)
                    return@flow
                }
                // 按视频清晰度设置选 ≤ 偏好的最大档;MV 无 360p 档,选不到就取最小可用档。
                // 下载读「视频·下载」档,播放按网络读 Wi-Fi/移动网络视频档——三项都与 YT 视频共用同一组设置
                val qualityLabel =
                    if (isDownloading) {
                        dataStoreManager.videoDownloadQuality.first()
                    } else {
                        videoQualityLabel(dataStoreManager, isOnMeteredNetwork())
                    }
                val wanted = qualityLabel.removeSuffix("p").toIntOrNull() ?: 720
                val candidates = brs.keys.filter { it in 240..1080 }.sorted()
                val pick = candidates.lastOrNull { it <= wanted } ?: candidates.firstOrNull()
                val url = pick?.let { brs[it] }
                // Never the URL: it is signed (wsSecret/wsTime) and file logging (Info+) persists
                // WARN lines, so a shared log export would hand out a playable link.
                Logger.w("Stream", "MV $videoId picked ${pick}p, url withheld")
                emit(url)
                return@flow
            }
            // 网易歌曲:videoId 为纯数字(YT id 固定 11 位含字母,不会撞)。数字即网易,
            // 走网易取流 —— 音质降级链/试听判定在 NeteaseRepositoryImpl.getStreamUrl 内。
            // null(灰歌/仅试听)的后续动作在 MediaServiceHandler 按设置分流:
            // 自动跳过/暂停/按 title+artist 搜 YT 同名曲回退(NETEASE_M9,2026-09-22 落地)。
            if (videoId.toLongOrNull() != null) {
                // 移动网络下在线播放读网易云的移动网络档(媒体音质页「网易云 · 移动网络」),没设 =
                // 与 Wi-Fi 相同;下载不看网络档。
                val neteaseMobileLevel =
                    if (isDownloading) {
                        null
                    } else {
                        dataStoreManager
                            .getString(NetworkPrefs.NETEASE_MOBILE_QUALITY)
                            .first()
                            ?.takeIf { it.isNotEmpty() && isOnMeteredNetwork() }
                    }
                val stream =
                    neteaseRepository
                        .getStreamInfo(videoId, isDownloading, neteaseMobileLevel)
                        .getOrNull()
                if (stream == null) {
                    emit(null)
                } else {
                    // 落一条网易版 NewFormat:codecs 喂播放页 codec 徽章 + Info 面板,
                    // bitrate(br 字段)喂 Info 面板比特率;audioUrl 让下载解析器在
                    // 链接有效期内复用本次取流(省一次接口);tracking 三字段留 null,
                    // watchtime 采集端全非空才发,网易天然不回传
                    runCatching {
                        localDataSource.insertNewFormat(
                            NewFormatEntity(
                                videoId = videoId,
                                itag = 0,
                                mimeType = stream.mimeType,
                                codecs =
                                    when {
                                        stream.mimeType?.contains("flac", ignoreCase = true) == true -> "flac"
                                        else -> "mp3"
                                    },
                                bitrate = stream.bitrate?.toInt(),
                                sampleRate = null,
                                contentLength = null,
                                loudnessDb = null,
                                lengthSeconds = null,
                                playbackTrackingVideostatsPlaybackUrl = null,
                                playbackTrackingAtrUrl = null,
                                playbackTrackingVideostatsWatchtimeUrl = null,
                                expiredTime = now().plusSeconds(600),
                                cpn = null,
                                audioUrl = stream.url,
                            ),
                        )
                    }
                    // 提取来源:网易不走 YT extractor 管线,记 CDN 语义,Info 面板不再恒"未知"
                    ExtractSource.record(videoId, "NetEase CDN")
                    emit(stream.url)
                    // BPM/调性/调式富化走旁路(见 enrichNeteaseTidalMetadata),不阻塞 emit
                    enrichNeteaseTidalMetadata(videoId)
                }
                return@flow
            }

            // Playback on mobile data takes the mobile-data quality when one is set (Media quality page).
            val metered = !isDownloading && isOnMeteredNetwork()
            val itag =
                when {
                    keepItag != null && !isVideo -> keepItag
                    // 文件式下载(2026-10):8 档折 itag,尺子在 audioDownloadItag(与下载 resolver 同一把)
                    isDownloading -> dataStoreManager.audioDownloadItag()
                    else -> QUALITY.itagOf(audioQualityLabel(dataStoreManager, metered))
                }
            val videoItag =
                if (!muxed) {
                    if (keepItag != null && isVideo) {
                        keepItag
                    } else {
                        videoItagFor(
                            if (isDownloading) {
                                dataStoreManager.videoDownloadQuality.first()
                            } else {
                                videoQualityLabel(dataStoreManager, metered)
                            },
                        )
                    }
                } else {
                    ITAG.MUXED_360P
                }
            youTube
                .player(
                    videoId,
                    noLogIn = muxed,
                    preferredAudioLanguage = dataStoreManager.preferredAudioLanguage.first(),
                )
                .onSuccess { data ->
                    val response = data.second
                    val isLive = response.videoDetails?.isLive == true
                    LiveStreamRegistry.recordLiveStatus(videoId, isLive)
                    // The song row follows, so the LIVE badge and the download gate know too —
                    // including when a broadcast has ended and its recording downloads normally.
                    localDataSource.updateSongLiveStatus(videoId, isLive)
                    if (isLive && isDownloading) {
                        // Nothing to save: handing an endless HLS playlist to a downloader stores
                        // the playlist text as if it were the song. Emitting nothing fails the
                        // download where the caller resolves its URL.
                        Logger.i("Stream", "$videoId: live stream, refusing download")
                        return@onSuccess
                    }
                    if (isLive) {
                        // A live broadcast plays from its HLS playlist alone, so none of the itag
                        // choice below applies. Nothing about it goes into the format table either:
                        // the playlist URL is good for a few hours and the broadcast may be over by
                        // the next run, so every play resolves it afresh — and the players learn
                        // that it is live from LiveStreamRegistry, recorded just above.
                        val liveHlsUrl = response.streamingData?.hlsManifestUrl
                        Logger.i("Stream", "$videoId: live stream, HLS URL ${if (liveHlsUrl == null) "missing" else "found"}")
                        emit(liveHlsUrl)
                        return@onSuccess
                    }
                    Logger.d(
                        "Stream",
                        response.streamingData
                            ?.formats
                            ?.map { it.itag }
                            .toString() + " " +
                            response.streamingData
                                ?.adaptiveFormats
                                ?.map { it.itag }
                                .toString(),
                    )
                    val formatList = mutableListOf<PlayerResponse.StreamingData.Format>()
                    formatList.addAll(
                        response.streamingData?.formats?.filter { it.url.isNullOrEmpty().not() } ?: emptyList(),
                    )
                    formatList.addAll(
                        response.streamingData?.adaptiveFormats?.filter { it.url.isNullOrEmpty().not() }
                            ?: emptyList(),
                    )
                    val videoFormat =
                        formatList.find { it.itag == videoItag }
                            ?: formatList.find { it.itag == ITAG.VIDEO_720P }
                            ?: formatList.find { it.itag == ITAG.VIDEO_360P }
                            ?: formatList.find { !it.isAudio && it.url.isNullOrEmpty().not() }
                    val audioTwinItag = ITAG.highQualityTwinOf(itag)
                    // Only a caller that names a decodable audio type (iOS/AVFoundation) narrows the choice;
                    // with none, Android and Desktop pick exactly as before.
                    val compatibleAudio = if (audioMimeType == null) formatList else
                        formatList.filter { it.isAudio && it.mimeType?.startsWith(audioMimeType) == true }
                    val audioFormat =
                        if (audioMimeType == null) {
                            formatList.find { it.itag == itag } ?: if (audioTwinItag != null) {
                                formatList.find { it.itag == audioTwinItag }
                            } else {
                                formatList.find { it.isAudio && it.url.isNullOrEmpty().not() }
                            }
                        } else {
                            // The Opus itags the settings name are not AAC, so each step maps to its AAC
                            // rendition: Low 139 (~48 kbps), Medium 140 (~128 kbps), High 141 (256 kbps).
                            // Missing that one, the stream nearest the step's rate is taken, so a
                            // non-Premium "High" lands on 140 and a "Low" never jumps to the top rate.
                            val aacItag = ITAG.aacStepOf(itag)
                            val targetBps = ITAG.aacKbpsOf(itag) * 1000
                            compatibleAudio.find { it.itag == aacItag }
                                ?: compatibleAudio
                                    .filter { it.url.isNullOrEmpty().not() }
                                    .minByOrNull { kotlin.math.abs((it.bitrate ?: 0) - targetBps) }
                        }
                    var format =
                        if (isVideo) {
                            videoFormat
                        } else {
                            audioFormat
                        }
                    if (format == null && audioMimeType != null && !isVideo && !muxed) {
                        format = compatibleAudio.maxByOrNull { it.bitrate ?: 0 }
                        if (format == null) { emit(null); return@onSuccess }
                    }
                    if (format == null && !isVideo) {
                        // 音频可兜底任意流;视频不能——ATV 纯音频曲目没有视频流,拿音频
                        // 冒充视频会 merge 出"只有声音的 mp4"(2026-10-01 用户反馈"下载
                        // 视频下出来是音乐"),宁可使任务失败
                        format = formatList.lastOrNull { it.url.isNullOrEmpty().not() }
                    }
                    if (muxed) {
                        format = formatList
                            .filter {
                                val url = it.url
                                url != null && youTube.isManifestUrl(url)
                            }.maxByOrNull { it.width ?: 0 } ?: formatList.find { it.itag == videoItag }
                    }
                    // One line per resolved stream and never the URL: a googlevideo URL carries the
                    // listener's IP address.
                    Logger.i(
                        "Stream",
                        "$videoId: ${data.third}, itag ${format?.itag} ${format?.mimeType?.substringBefore(';')}" +
                            (if (muxed) ", HLS" else "") +
                            ", expires in ${response.streamingData?.expiresInSeconds}s",
                    )
                    val durationSecond = response.videoDetails?.lengthSeconds?.toIntOrNull()
                    // AutoMix metadata from Tidal. What an earlier lookup found is kept: it is never asked
                    // for again and never wiped by a failed lookup, which is what a 429 used to do on every
                    // re-resolution. Asked only while AutoMix (crossfade on Auto) is on, the one thing that
                    // uses it.
                    val stored = if (isVideo) null else localDataSource.getNewFormat(videoId)
                    var tidalBpm: Int? = stored?.bpm
                    var tidalMusicKey: String? = stored?.musicKey
                    var tidalKeyScale: String? = stored?.keyScale
                    val autoMixOn =
                        dataStoreManager.crossfadeEnabled.first() == DataStoreManager.TRUE &&
                            dataStoreManager.crossfadeDuration.first() == DataStoreManager.CROSSFADE_DURATION_AUTO
                    if (tidalBpm == null && autoMixOn && !isVideo && durationSecond != null && data.third == MediaType.Song) {
                        val title = response.videoDetails?.title ?: ""
                        val author = response.videoDetails?.author ?: ""
                        val q = tidalSearchQuery(title, author)
                        Logger.d("Stream", "Search Tidal metadata for: $q")
                        youTube
                            .searchTidalMetadata(q, durationSecond)
                            .onSuccess { metadata ->
                                Logger.d("Stream", "Tidal metadata: $metadata")
                                tidalBpm = metadata.bpm
                                tidalMusicKey = metadata.musicKey
                                tidalKeyScale = metadata.keyScale
                            }.onFailure {
                                Logger.e("Stream", "Tidal metadata error: ${it.message}", it)
                            }
                    }
                    insertNewFormat(
                        NewFormatEntity(
                            videoId = if (VIDEO_QUALITY.itags.contains(format?.itag)) "${MERGING_DATA_TYPE.VIDEO}$videoId" else videoId,
                            itag = format?.itag ?: itag,
                            mimeType =
                                Regex("""([^;]+);\s*codecs=["']([^"']+)["']""")
                                    .find(
                                        format?.mimeType ?: "",
                                    )?.groupValues
                                    ?.getOrNull(1) ?: format?.mimeType ?: "",
                            codecs =
                                Regex("""([^;]+);\s*codecs=["']([^"']+)["']""")
                                    .find(
                                        format?.mimeType ?: "",
                                    )?.groupValues
                                    ?.getOrNull(2) ?: format?.mimeType ?: "",
                            bitrate = format?.bitrate,
                            sampleRate = format?.audioSampleRate,
                            contentLength = format?.contentLength,
                            loudnessDb =
                                response.playerConfig
                                    ?.audioConfig
                                    ?.loudnessDb
                                    ?.toFloat(),
                            lengthSeconds = response.videoDetails?.lengthSeconds?.toInt(),
                            playbackTrackingVideostatsPlaybackUrl =
                                response.playbackTracking?.videostatsPlaybackUrl?.baseUrl?.replace(
                                    "https://s.youtube.com",
                                    "https://music.youtube.com",
                                ),
                            playbackTrackingAtrUrl =
                                response.playbackTracking?.atrUrl?.baseUrl?.replace(
                                    "https://s.youtube.com",
                                    "https://music.youtube.com",
                                ),
                            playbackTrackingVideostatsWatchtimeUrl =
                                response.playbackTracking?.videostatsWatchtimeUrl?.baseUrl?.replace(
                                    "https://s.youtube.com",
                                    "https://music.youtube.com",
                                ),
                            cpn = data.first,
                            expiredTime = now().plusSeconds(response.streamingData?.expiresInSeconds?.toLong() ?: 0L),
                            audioUrl = if (muxed) response.streamingData?.hlsManifestUrl else format?.url,
                            videoUrl = if (muxed) response.streamingData?.hlsManifestUrl else videoFormat?.url,
                            bpm = tidalBpm,
                            musicKey = tidalMusicKey,
                            keyScale = tidalKeyScale,
                        ),
                    )
                    // Recorded with the row it describes, so a failed resolution never vouches for an older link.
                    // Only the song's own row: besides its audio link it carries the video link the player
                    // reads (the video-prefixed row is never played from), so it answers for both keys. A
                    // download writes the same row with its own quality, so it is recorded too.
                    if (!VIDEO_QUALITY.itags.contains(format?.itag)) {
                        // Bounded: one entry per video played this run is plenty to remember.
                        resolvedQuality.update {
                            (if (it.size > 500) emptyMap() else it) + (videoId to "a:$itag") + ("${MERGING_DATA_TYPE.VIDEO}$videoId" to "v:$videoItag")
                        }
                    }
                    if (data.first != null) {
                        emit(
                            if (muxed) {
                                response.streamingData?.hlsManifestUrl
                            } else {
                                format?.url?.let { url ->
                                    if (youTube.isManifestUrl(url)) {
                                        url.plus("&cpn=${data.first}")
                                    } else {
                                        url.plus("&cpn=${data.first}&range=0-${format.contentLength ?: 10000000}")
                                    }
                                }
                            },
                        )
                    } else {
                        emit(
                            if (muxed) {
                                response.streamingData?.hlsManifestUrl
                            } else {
                                format?.url?.let { url ->
                                    if (youTube.isManifestUrl(url)) {
                                        url
                                    } else {
                                        url.plus("&range=0-${format.contentLength ?: 10000000}")
                                    }
                                }
                            },
                        )
                    }
                }.onFailure {
                    it.printStackTrace()
                    Logger.e("Stream", "Error: ${it.message}")
                    emit(null)
                }
        }.flowOn(Dispatchers.IO)

    override fun initPlayback(
        playback: String,
        atr: String,
        watchTime: String,
        cpn: String,
        playlistId: String?,
    ): Flow<Pair<Int, Float>> =
        flow {
            youTube
                .initPlayback(playback, atr, watchTime, cpn, playlistId)
                .onSuccess { response ->
                    emit(response)
                }.onFailure {
                    Logger.e("InitPlayback", "Error: ${it.message}")
                    emit(Pair(0, 0f))
                }
        }.flowOn(Dispatchers.IO)

    override fun updateWatchTimeFull(
        watchTime: String,
        cpn: String,
        playlistId: String?,
    ): Flow<Int> =
        flow {
            runCatching {
                youTube
                    .updateWatchTimeFull(watchTime, cpn, playlistId)
                    .onSuccess { response ->
                        emit(response)
                    }.onFailure {
                        it.printStackTrace()
                        emit(0)
                    }
            }
        }.flowOn(Dispatchers.IO)

    override fun updateWatchTime(
        playbackTrackingVideostatsWatchtimeUrl: String,
        watchTimeList: ArrayList<Float>,
        cpn: String,
        playlistId: String?,
    ): Flow<Int> =
        flow {
            runCatching {
                youTube
                    .updateWatchTime(
                        playbackTrackingVideostatsWatchtimeUrl,
                        watchTimeList,
                        cpn,
                        playlistId,
                    ).onSuccess { response ->
                        emit(response)
                    }.onFailure {
                        it.printStackTrace()
                        emit(0)
                    }
            }
        }.flowOn(Dispatchers.IO)

    override fun getSkipSegments(videoId: String): Flow<Resource<List<SponsorSkipSegments>>> =
        flow {
            youTube
                .getSkipSegments(videoId)
                .onSuccess { data ->
                    emit(Resource.Success(data.map { it.toSponsorSkipSegments() }))
                }.onFailure {
                    emit(Resource.Error(it.message ?: "Unknown error"))
                }
        }.flowOn(Dispatchers.IO)

    override fun getFullMetadata(videoId: String): Flow<Resource<Track>> =
        flow {
            Logger.w("getFullMetadata", "videoId: $videoId")
            youTube
                .getFullMetadata(videoId)
                .onSuccess {
                    emit(Resource.Success(it.toTrack()))
                }.onFailure {
                    Logger.e("getFullMetadata", "Error: ${it.message}")
                    emit(Resource.Error(it.message ?: "Unknown error"))
                }
        }.flowOn(Dispatchers.IO)

    override fun is403Url(url: String) = flow { emit(youTube.is403Url(url)) }.flowOn(Dispatchers.IO)

    override suspend fun invalidateFormat(videoId: String) {
        withContext(Dispatchers.IO) {
            localDataSource.getNewFormat(videoId)?.let { format ->
                Logger.d("Stream", "Invalidating cached format for $videoId")
                localDataSource.updateNewFormat(
                    format.copy(expiredTime = now().plusSeconds(-1)),
                )
            }
        }
    }
}