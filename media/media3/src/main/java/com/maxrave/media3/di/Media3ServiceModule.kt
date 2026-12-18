package com.maxrave.media3.di

import android.app.Activity
import android.content.Context
import android.content.Context.BIND_AUTO_CREATE
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultLoadControl.DEFAULT_MAX_BUFFER_MS
import androidx.media3.exoplayer.DefaultLoadControl.DEFAULT_MIN_BUFFER_MS
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.flac.FlacExtractor
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.extractor.mp4.FragmentedMp4Extractor
import androidx.media3.extractor.mp4.Mp4Extractor
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import com.maxrave.common.Config.CANVAS_CACHE
import com.maxrave.common.Config.DOWNLOAD_CACHE
import com.maxrave.common.Config.MAIN_PLAYER
import com.maxrave.common.Config.PLAYER_CACHE
import com.maxrave.common.Config.SERVICE_SCOPE
import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.domain.data.player.LiveStreamRegistry
import com.maxrave.domain.extension.now
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.mediaservice.handler.DownloadHandler
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.mediaservice.player.MediaPlayerInterface
import com.maxrave.domain.repository.CacheRepository
import com.maxrave.domain.repository.HomeRepository
import com.maxrave.domain.repository.LocalPlaylistRepository
import com.maxrave.domain.repository.PlaylistRepository
import com.maxrave.domain.repository.SearchRepository
import com.maxrave.domain.repository.SongRepository
import com.maxrave.domain.repository.StreamRepository
import com.maxrave.logger.Logger
import com.maxrave.media3.cast.CastHandoffManager
import com.maxrave.media3.waveform.WaveformReader
import com.maxrave.media3.cast.CastStreamResolver
import com.maxrave.media3.cast.DlnaHandoffManager
import com.maxrave.media3.exoplayer.CrossfadeExoPlayerAdapter
import com.maxrave.media3.extension.isFullyCached
import com.maxrave.media3.repository.CacheRepositoryImpl
import com.maxrave.media3.service.SimpleMediaService
import com.maxrave.media3.service.callback.SimpleMediaSessionCallback
import com.maxrave.media3.service.download.DownloadUtils
import com.maxrave.media3.service.mediasourcefactory.LiveStreamAwareLoadErrorHandlingPolicy
import com.maxrave.media3.service.mediasourcefactory.LiveStreamDetectedException
import com.maxrave.media3.service.mediasourcefactory.MergingMediaSourceFactory
import com.maxrave.media3.service.mediasourcefactory.isLiveStreamDetected
import com.maxrave.media3.service.mediasourcefactory.liveStreamDataSourceFactory
import com.maxrave.media3.utils.CoilBitmapLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import com.maxrave.ktorext.network.applyAppNetwork
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import org.koin.android.ext.koin.androidApplication
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.loadKoinModules
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.simpmusic.cast.initCast
import org.simpmusic.cast.wrapWithCastPlayer
import kotlin.time.Duration.Companion.seconds
import com.maxrave.common.ITAG

/**
 * Required repository first initialization
 */
@UnstableApi
private val mediaServiceModule =
    module {
        // Service
        // CoroutineScope for service
        single<CoroutineScope>(
            createdAtStart = true,
            qualifier = named(SERVICE_SCOPE),
        ) {
            CoroutineScope(Dispatchers.Main + SupervisorJob())
        }
        // Cache
        single<DatabaseProvider>(
            createdAtStart = true,
        ) {
            provideDatabaseProvider(androidContext())
        }
        // Player Cache
        single<SimpleCache>(qualifier = named(PLAYER_CACHE), createdAtStart = true) {
            provideSimpleCache(
                context = androidContext(),
                cacheName = "exoplayer",
                cacheSize = runBlocking { get<DataStoreManager>().maxSongCacheSize.first() },
                databaseProvider = get<DatabaseProvider>(),
            )
        }
        // Download Cache
        single<SimpleCache>(qualifier = named(DOWNLOAD_CACHE), createdAtStart = true) {
            provideSimpleCache(
                context = androidContext(),
                cacheName = "download",
                cacheSize = -1,
                databaseProvider = get<DatabaseProvider>(),
            )
        }
        // Spotify Canvas Cache
        single<SimpleCache>(qualifier = named(CANVAS_CACHE), createdAtStart = true) {
            provideSimpleCache(
                context = androidContext(),
                cacheName = "spotifyCanvas",
                cacheSize = -1,
                databaseProvider = get<DatabaseProvider>(),
            )
        }
        // DownloadUtils
        single<DownloadHandler>(createdAtStart = true) {
            DownloadUtils(
                context = androidContext(),
                playerCache = get(named(PLAYER_CACHE)),
                downloadCache = get(named(DOWNLOAD_CACHE)),
                dataStoreManager = get(),
                databaseProvider = get(),
                streamRepository = get(),
                songRepository = get(),
            )
        }

        // AudioAttributes
        single<AudioAttributes>(createdAtStart = true) {
            provideAudioAttributes()
        }

        single<MergingMediaSourceFactory>(createdAtStart = true) {
            provideMergingMediaSource(
                androidContext(),
                get(named(DOWNLOAD_CACHE)),
                get(named(PLAYER_CACHE)),
                get(),
                get(named(SERVICE_SCOPE)),
                get(),
            )
        }

        single<DefaultRenderersFactory>(createdAtStart = true) {
            provideRendererFactory(androidContext())
        }

        // Player exposed for MediaSession + UI (video rendering via PlayerView/PlayerSurface).
        // The adapter's ForwardingPlayer (delegating to the active ExoPlayer) is wrapped with
        // Cast support in the full build; org.simpmusic.cast no-ops back to the same instance
        // in the FOSS build, so this stays the stable session-level player either way.
        single<Player>(qualifier = named(MAIN_PLAYER)) {
            val adapter = get<MediaPlayerInterface>() as CrossfadeExoPlayerAdapter
            initCast(androidContext())
            wrapWithCastPlayer(androidContext(), adapter.forwardingPlayer)
        }

        // CoilBitmapLoader
        single<CoilBitmapLoader>(createdAtStart = true) {
            provideCoilBitmapLoader(androidContext(), get(named(SERVICE_SCOPE)))
        }

        // Reads a track's audio through the player's own resolving, cache-backed chain, so the
        // waveform costs no second download of what the player streams anyway.
        single<WaveformReader> {
            WaveformReader(
                context = androidContext(),
                dataSourceFactory =
                    provideResolvingDataSourceFactory(
                        provideCacheDataSource(get(named(DOWNLOAD_CACHE)), get(named(PLAYER_CACHE)), androidContext()),
                        get(named(DOWNLOAD_CACHE)),
                        get(named(PLAYER_CACHE)),
                        get(),
                        get(),
                        androidContext(),
                        get(named(SERVICE_SCOPE)),
                    ),
                streamRepository = get(),
            )
        }

        single<MediaPlayerInterface>(createdAtStart = true) {
            CrossfadeExoPlayerAdapter(
                context = androidContext(),
                coroutineScope = get(named(SERVICE_SCOPE)),
                dataStoreManager = get(),
                mediaSourceFactory = get(),
                audioAttributes = get(),
                streamRepository = get(),
                waveformReader = get(),
            )
        }

        // Local ↔ Cast receiver handoff. No-op when wrapWithCastPlayer returned the plain
        // ForwardingPlayer (FOSS build or no GMS on the device).
        single<CastHandoffManager>(createdAtStart = true) {
            CastHandoffManager(
                adapter = get<MediaPlayerInterface>() as CrossfadeExoPlayerAdapter,
                sessionPlayer = get(qualifier = named(MAIN_PLAYER)),
                resolver = CastStreamResolver(get(), get()),
                coroutineScope = get(qualifier = named(SERVICE_SCOPE)),
            ).also { it.start() }
        }

        single<DlnaHandoffManager>(createdAtStart = true) {
            DlnaHandoffManager(
                adapter = get<MediaPlayerInterface>() as CrossfadeExoPlayerAdapter,
                resolver = CastStreamResolver(get(), get()),
                coroutineScope = get(qualifier = named(SERVICE_SCOPE)),
            ).also { it.start() }
        }

        // MediaSession Callback for main player
        single<MediaLibrarySession.Callback>(createdAtStart = true) {
            SimpleMediaSessionCallback(
                androidApplication(),
                get<CoroutineScope>(named(SERVICE_SCOPE)),
                get<MediaPlayerHandler>(),
                get<SearchRepository>(),
                get<SongRepository>(),
                get<LocalPlaylistRepository>(),
                get<PlaylistRepository>(),
                get<HomeRepository>(),
                get<StreamRepository>(),
                get<DataStoreManager>(),
            )
        }

        single<CacheRepository>(createdAtStart = true) {
            CacheRepositoryImpl(
                playerCache = get(named(PLAYER_CACHE)),
                downloadCache = get(named(DOWNLOAD_CACHE)),
                canvasCache = get(named(CANVAS_CACHE)),
            )
        }
    }

@UnstableApi
private fun provideResolvingDataSourceFactory(
    cacheDataSourceFactory: CacheDataSource.Factory,
    downloadCache: SimpleCache,
    playerCache: SimpleCache,
    dataStoreManager: DataStoreManager,
    streamRepository: StreamRepository,
    context: android.content.Context,
    coroutineScope: CoroutineScope,
): DataSource.Factory {
    return ResolvingDataSource.Factory(cacheDataSourceFactory) { dataSpec ->
        val mediaId = dataSpec.key ?: error("No media id")
        val videoId = mediaId.removePrefix(MERGING_DATA_TYPE.VIDEO)
        // A live broadcast reached a progressive source that was built before it was known to be
        // live; failing it is what gets the track rebuilt as HLS — see LiveStreamDetectedException.
        if (LiveStreamRegistry.isLive(videoId)) throw LiveStreamDetectedException(videoId)
        Logger.w("Stream", mediaId)
        Logger.w("Stream", mediaId.startsWith(MERGING_DATA_TYPE.VIDEO).toString())
        // 文件式下载(第二代)直读:Room 记了文件路径且文件在→直接 file://,零网络零缓存。
        // 音频条目优先音频文件,缺失时用视频 mp4 兜底(音轨可直接解);视频条目用视频文件。
        // 投屏不走这里(Cast/DLNA 的 CastStreamResolver 独立取流),本地文件天然不外发。
        runCatching {
            val songId = if (mediaId.contains(MERGING_DATA_TYPE.VIDEO)) {
                mediaId.removePrefix(MERGING_DATA_TYPE.VIDEO)
            } else {
                mediaId
            }
            val song = runBlocking(Dispatchers.IO) {
                org.koin.core.context.GlobalContext.get().get<SongRepository>().getSongById(songId).firstOrNull()
            }
            val localFile =
                if (mediaId.contains(MERGING_DATA_TYPE.VIDEO)) {
                    song?.downloadedVideoFilePath
                } else {
                    song?.downloadedFilePath ?: song?.downloadedVideoFilePath
                }
            // canRead 而非 exists:归属判定失效的文件(OEM FUSE 怪癖/外部恢复,视频 mp4
            // 实测)exists() 通过但 FileDataSource open 被拒 EACCES——装载错误会以 legacy
            // "网络错误" toast 冒出来极具误导性。直读不行先试 MediaStore content://
            // (app 自贡献的行凭归属恒可读,不受路径层怪癖影响,DefaultDataSource 原生
            // 支持 content scheme 且可 seek);再不行放弃本地分支走网络,歌还能播。
            if (localFile != null && java.io.File(localFile).let { it.exists() && it.canRead() }) {
                Logger.w("Stream", "Local file for $mediaId: $localFile")
                return@Factory dataSpec.withUri(android.net.Uri.fromFile(java.io.File(localFile)))
            }
            if (localFile != null && java.io.File(localFile).exists()) {
                contentUriForPath(context, localFile)?.let { uri ->
                    Logger.w("Stream", "Local file via MediaStore for $mediaId: $localFile")
                    return@Factory dataSpec.withUri(uri)
                }
            }
        }.onFailure { Logger.w("Stream", "local-file lookup failed for $mediaId: ${it.message}") }
        val fullyCached =
            downloadCache.isFullyCached(mediaId, dataSpec.position) ||
                playerCache.isFullyCached(mediaId, dataSpec.position)
        if (fullyCached) {
            // Once per track, not once per open: updateFormat is a fire-and-forget
            // youTube.player() call with no in-flight dedup.
            if (dataSpec.position == 0L) {
                coroutineScope.launch(Dispatchers.IO) {
                    streamRepository.updateFormat(
                        if (mediaId.contains(MERGING_DATA_TYPE.VIDEO)) {
                            mediaId.removePrefix(MERGING_DATA_TYPE.VIDEO)
                        } else {
                            mediaId
                        },
                    )
                }
            }
            Logger.w("Stream", "Cached $mediaId")
            // 缓存命中也不提前返回:和下面的网络路径一样解析出真实 URL 且**不封顶**。
            // 曾经这里 subrange 截 5MiB 分块——Media3 把"读满声明长度"当流结束(与网络路径
            // 7532dec 修掉的病同源),整首被缓存的歌(网易 320k mp3/flac 全部 >5MiB)在
            // chunk1 解码完后就静音到曲尾,"缓存过的歌反而没声音"即此。缓存命中时
            // CacheDataSource(dataSpec.key=mediaId)全程读盘不走网络;中途被 LRU 驱逐则
            // 透明回退 OkHttp 上游——比裸 id(驱逐时 FileNotFound 不可恢复)更稳。
        }
        var dataSpecReturn: DataSpec = dataSpec
        var resolved = false
        runBlocking(Dispatchers.IO) {
            fun networkSpec(url: String): DataSpec =
                // 网络路径不封顶:一次 open 流完剩余整首。曾经这里像缓存路径一样截成 5MiB
                // 分块,但 Media3 把"读满截断长度的 EOF"当流结束,第二个分块永远不会装载
                // ——网易 320k mp3 普遍 9-12MB(>5MiB),每首歌在 ~2 分钟(chunk1 解码完)
                // 静音到曲尾,表现即"播放一会就没声音"(OkHttp 日志实锤:每曲仅发
                // Range:0-5242879 一个请求)。YT 多数曲 <5MiB 故长期未暴露。
                dataSpec.withUri(url.toUri())
            if (mediaId.contains(MERGING_DATA_TYPE.VIDEO)) {
                val id = mediaId.removePrefix(MERGING_DATA_TYPE.VIDEO)
                // 2026-09-22:new_format 表退役为纯记录(下载/watchtime/投屏/Info 面板读),
                // 播放取流一律现拉——三方客户端语义:URL 有时效,本地命中分支省下的一次
                // player 请求换来取流路径单一化(不再有"表里 URL 过期/403 判定失效"一类
                // 缓存不一致问题;getStream 成功后照常写表)
                streamRepository
                    .getStream(
                        dataStoreManager,
                        id,
                        isDownloading = false,
                        isVideo = true,
                        keepItag = null,
                    ).lastOrNull()
                    ?.let {
                        Logger.d("Stream", it)
                        Logger.w("Stream", "Video")
                        dataSpecReturn = networkSpec(it)
                        resolved = true
                    }
            } else {
                // 同上:播放不读表,现拉
                streamRepository
                    .getStream(
                        dataStoreManager,
                        mediaId,
                        isDownloading = false,
                        isVideo = false,
                        keepItag = null,
                    ).lastOrNull()
                    ?.let {
                        Logger.d("Stream", it)
                        Logger.w("Stream", "Audio")
                        dataSpecReturn = networkSpec(it)
                        resolved = true
                    }
            }
        }
        // getStream above is where a live broadcast is first recognised. Its HLS playlist URL must
        // not be read as a file, so this source fails and the track is rebuilt as HLS.
        if (LiveStreamRegistry.isLive(videoId)) throw LiveStreamDetectedException(videoId)
        if (!resolved) {
            // 会话内已实证取不到流(灰歌/付费占位试听)的歌最先判:连缓存都不读——缓存里
            // 可能躺着历史上当真播过的占位试听(26KB),读出来又能"成功播放"触发 READY
            // 自愈写回 isAvailable=true,把注册表判定整个翻掉(2026-09-28 短剧实测踩过)。
            if (streamRepository.isKnownUnresolvable(mediaId.removePrefix(MERGING_DATA_TYPE.VIDEO))) {
                Logger.e("Stream", "known-unresolvable, refusing even cache: $mediaId")
                throw UnresolvableTrackException(mediaId)
            }
            if (fullyCached) {
                // 灰歌等取不到流但整首还在缓存:裸 id 不封顶兜底直读缓存(仅此兜底路径
                // 存在"读盘中被驱逐"风险,可接受——取不到 URL 的歌没别的播法)
                Logger.w("Stream", "unresolved but fully cached, serving cache: $mediaId")
                return@Factory dataSpec
            }
            Logger.e("Stream", "Failed to resolve stream URL for $mediaId")
            // 确定性失败抛专属异常,装载错误策略对它不重试——默认重试梯(0/1/2s 三连,
            // 每轮都重新 resolve)纯属浪费,占灰歌跳过前转圈的大头
            throw java.io.IOException("Failed to resolve stream URL for $mediaId")
        }
        return@Factory dataSpecReturn
    }
}

/** 会话内已实证取不到流的歌(网易灰歌/付费墙)。语义=确定性失败,装载层不该重试 */
private class UnresolvableTrackException(
    mediaId: String,
) : java.io.IOException("Track $mediaId is confirmed unresolvable this session")

/** 按绝对路径查 MediaStore 行(Audio/Video 两集合),返回 content 条目 URI;无行=null */
private fun contentUriForPath(
    context: android.content.Context,
    path: String,
): android.net.Uri? =
    runCatching {
        val resolver = context.contentResolver
        listOf(
            android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        ).forEach { collection ->
            resolver.query(
                collection,
                arrayOf(android.provider.MediaStore.MediaColumns._ID),
                "${android.provider.MediaStore.MediaColumns.DATA}=?",
                arrayOf(path),
                null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    return android.net.Uri.withAppendedPath(collection, c.getLong(0).toString())
                }
            }
        }
        null
    }.getOrNull()

/**
 * 已实证不可解的歌与直播流探测异常都不重试(重试必败,默认退避梯只是白等几秒);
 * 其余 IO 错误沿用默认策略(网络抖动的退避重试仍是有效语义)。上游的
 * LiveStreamAwareLoadErrorHandlingPolicy 不是 open,故在此并列复用其判定而非继承。
 */
@OptIn(UnstableApi::class)
private class KnownUnresolvableNoRetryPolicy : androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(
        loadErrorInfo: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo,
    ): Long =
        if (loadErrorInfo.exception is UnresolvableTrackException || loadErrorInfo.exception.isLiveStreamDetected()) {
            C.TIME_UNSET
        } else {
            super.getRetryDelayMsFor(loadErrorInfo)
        }
}

@UnstableApi
private fun provideExtractorFactory(): ExtractorsFactory =
    ExtractorsFactory {
        arrayOf(
            FlacExtractor(
                FlacExtractor.FLAG_DISABLE_ID3_METADATA,
            ),
            // 网易云取流是 mp3(320k)/flac(无损档),YT 从不下发 mp3,上游因此没注册
            Mp3Extractor(),
            MatroskaExtractor(
                DefaultSubtitleParserFactory(),
            ),
            FragmentedMp4Extractor(
                DefaultSubtitleParserFactory(),
            ),
            Mp4Extractor(
                DefaultSubtitleParserFactory(),
            ),
        )
    }

@UnstableApi
private fun provideMediaSourceFactory(
    context: Context,
    downloadCache: SimpleCache,
    playerCache: SimpleCache,
    streamRepository: StreamRepository,
    dataStoreManager: DataStoreManager,
    coroutineScope: CoroutineScope,
): DefaultMediaSourceFactory =
    DefaultMediaSourceFactory(
        provideResolvingDataSourceFactory(
            provideCacheDataSource(
                downloadCache,
                playerCache,
                context,
            ),
            downloadCache,
            playerCache,
            dataStoreManager,
            streamRepository,
            context,
            coroutineScope,
        ),
        provideExtractorFactory(),
        // 灰歌等已实证不可解的装载失败立刻上报,别吃三连重试梯(灰歌跳过前转圈的大头)
    ).setLoadErrorHandlingPolicy(KnownUnresolvableNoRetryPolicy())

/**
 * HLS for live broadcasts. The playlist placeholder is resolved through the same getStream every
 * other track uses, which answers with the broadcast's HLS playlist once it knows the video is live.
 */
@UnstableApi
private fun provideLiveStreamMediaSourceFactory(
    context: Context,
    streamRepository: StreamRepository,
    dataStoreManager: DataStoreManager,
): HlsMediaSource.Factory =
    HlsMediaSource.Factory(
        liveStreamDataSourceFactory(provideHttpDataSourceFactory(context)) { videoId ->
            runBlocking(Dispatchers.IO) {
                streamRepository
                    .getStream(
                        dataStoreManager,
                        videoId,
                        isDownloading = false,
                        isVideo = false,
                    ).lastOrNull()
            }
        },
    )

@OptIn(UnstableApi::class)
private fun provideMergingMediaSource(
    context: Context,
    downloadCache: SimpleCache,
    playerCache: SimpleCache,
    streamRepository: StreamRepository,
    coroutineScope: CoroutineScope,
    dataStoreManager: DataStoreManager,
): MergingMediaSourceFactory =
    MergingMediaSourceFactory(
        provideMediaSourceFactory(
            context,
            downloadCache,
            playerCache,
            streamRepository,
            dataStoreManager,
            coroutineScope,
        ),
        provideLiveStreamMediaSourceFactory(context, streamRepository, dataStoreManager),
        dataStoreManager,
        context,
        downloadCache,
    )

@UnstableApi
private fun provideRendererFactory(context: Context): DefaultRenderersFactory =
    object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean,
        ): AudioSink =
            DefaultAudioSink
                .Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .setAudioProcessorChain(
                    DefaultAudioSink.DefaultAudioProcessorChain(
                        emptyArray(),
                        SilenceSkippingAudioProcessor(
                            2_000_000,
                            (20_000 / 2_000_000).toFloat(),
                            2_000_000,
                            0,
                            256,
                        ),
                        SonicAudioProcessor(),
                    ),
                ).build()
    }

@UnstableApi
private fun provideCacheDataSource(
    downloadCache: SimpleCache,
    playerCache: SimpleCache,
    context: Context,
): CacheDataSource.Factory =
    CacheDataSource
        .Factory()
        .setCache(downloadCache)
        .setUpstreamDataSourceFactory(
            CacheDataSource
                .Factory()
                .setCache(playerCache)
                .setUpstreamDataSourceFactory(provideHttpDataSourceFactory(context)),
        ).setCacheWriteDataSinkFactory(null)
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

/**
 * The network underneath every player source: OkHttp with the app's network settings, with header
 * logging. The proxy comes from applyAppNetwork's selector, read per connection: a fixed `.proxy()`
 * here would keep the proxy saved when the player was built, through any later change or switch-off.
 */
@UnstableApi
private fun provideHttpDataSourceFactory(context: Context): DataSource.Factory =
    DefaultDataSource.Factory(
        context,
        OkHttpDataSource.Factory(
            OkHttpClient
                .Builder()
                .applyAppNetwork()
                .connectTimeout(30.seconds)
                .readTimeout(30.seconds)
                .addInterceptor(
                    HttpLoggingInterceptor()
                        .apply {
                            level = HttpLoggingInterceptor.Level.HEADERS
                        },
                ).build(),
        ),
    )

@UnstableApi
private fun provideLoadControl(): LoadControl =
    DefaultLoadControl
        .Builder()
        .setBufferDurationsMs(
            DEFAULT_MIN_BUFFER_MS * 4,
            DEFAULT_MAX_BUFFER_MS * 4,
            // bufferForPlaybackMs=
            0,
            // bufferForPlaybackAfterRebufferMs=
            0,
        ).build()

@UnstableApi
private fun provideAudioAttributes(): AudioAttributes =
    AudioAttributes
        .Builder()
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .setUsage(C.USAGE_MEDIA)
        .build()

@UnstableApi
private fun provideDatabaseProvider(context: Context) = StandaloneDatabaseProvider(context)

@UnstableApi
private fun provideSimpleCache(
    context: Context,
    cacheName: String,
    cacheSize: Int = -1,
    databaseProvider: DatabaseProvider,
) = SimpleCache(
    context.filesDir.resolve(cacheName),
    when (cacheSize) {
        -1 -> NoOpCacheEvictor()
        else -> LeastRecentlyUsedCacheEvictor(cacheSize * 1024 * 1024L)
    },
    databaseProvider,
)

@UnstableApi
private fun provideCoilBitmapLoader(
    context: Context,
    coroutineScope: CoroutineScope,
): CoilBitmapLoader = CoilBitmapLoader(context, coroutineScope)

@OptIn(UnstableApi::class)
fun loadMediaService() {
    loadKoinModules(mediaServiceModule)
}

@OptIn(UnstableApi::class)
fun startService(
    context: Context,
    serviceConnection: ServiceConnection,
) {
    val intent = Intent(context, SimpleMediaService::class.java)
    try {
        context.startService(intent)
    } catch (e: IllegalStateException) {
        // BackgroundServiceStartNotAllowedException (Android 12+)
        ContextCompat.startForegroundService(context, intent)
    }
    context.bindService(intent, serviceConnection, BIND_AUTO_CREATE)
    Logger.d("Service", "Service started")
}

@OptIn(UnstableApi::class)
fun stopService(context: Context) {
    context.stopService(Intent(context, SimpleMediaService::class.java))
}

@OptIn(UnstableApi::class)
fun setServiceActivitySession(
    context: Context,
    cls: Class<out Activity>,
    musicService: IBinder?,
) {
    (musicService as? SimpleMediaService.MusicBinder)?.setActivitySession(context, cls)
}

private const val CACHED_ITAG_KEY = "simpmusic_itag"

/** The itag a googlevideo URL names in its query, or null. */
internal fun itagOfUrl(url: String): Int? = Regex("[?&]itag=(\\d+)").find(url)?.groupValues?.get(1)?.toIntOrNull()

/** The itag of the bytes cached under [key], audio or video, as recorded when they started; null if unknown. */
internal fun cachedStreamItag(
    cache: SimpleCache,
    key: String,
): Int? = cache.getContentMetadata(key).get(CACHED_ITAG_KEY, -1L).takeIf { it >= 0 }?.toInt()

/** Records the itag of [url] for [key] as its cache starts, in the cache's own index so it survives a restart. */
internal fun recordCachedStreamItag(
    cache: SimpleCache,
    key: String,
    url: String,
) {
    val itag = itagOfUrl(url) ?: return
    runCatching { cache.applyContentMetadataMutations(key, ContentMetadataMutations().set(CACHED_ITAG_KEY, itag.toLong())) }
}
