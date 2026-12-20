package com.maxrave.media3.service.download

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.MediaStore
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Requirements
import coil3.ImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.maxrave.common.ITAG
import com.maxrave.common.MERGING_DATA_TYPE
import com.maxrave.common.VIDEO_QUALITY
import com.maxrave.media3.di.cachedStreamItag
import com.maxrave.media3.di.itagOfUrl
import com.maxrave.media3.di.recordCachedStreamItag
import com.maxrave.domain.data.entities.DownloadState
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.player.LiveStreamRegistry
import com.maxrave.domain.extension.now
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.manager.audioDownloadItag
import com.maxrave.domain.mediaservice.handler.DownloadHandler
import com.maxrave.domain.repository.SongRepository
import com.maxrave.domain.repository.StreamRepository
import com.maxrave.domain.utils.isLive
import com.maxrave.logger.Logger
import com.maxrave.media3.extension.isFullyCached
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runBlocking
import com.maxrave.ktorext.network.applyAppNetwork
import okhttp3.OkHttpClient
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import com.maxrave.domain.data.entities.PendingDownloadEntity

@UnstableApi
internal class DownloadUtils(
    private val context: Context,
    private val playerCache: SimpleCache,
    private val downloadCache: SimpleCache,
    private val dataStoreManager: DataStoreManager,
    private val streamRepository: StreamRepository,
    private val songRepository: SongRepository,
    databaseProvider: DatabaseProvider,
) : DownloadHandler {
    private val coroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private companion object {
        const val TAG = "DownloadUtils"
        const val FILE_REQUEST_PREFIX = "FILEv1|"
        const val PROGRESS_REFRESH_INTERVAL_MS = 500L

        /** 单任务手动暂停的 stopReason 值(区别于移除过渡等 stopReason=0 的 STOPPED) */
        const val MANUAL_PAUSE_REASON = 1
    }

    /** 文件式转存端(COMPLETED 后缓存→真实文件);惰性避免构造期碰 Koin。
     *  onLanded 只在 exporter 内部通过代际门(转存未被删除作废)后才会回调 */
    private val exporter by lazy {
        FileDownloadExporter(context, downloadCache, songRepository, dataStoreManager, downloadManager) {
            landedFileIds.add(it)
        }
    }

    /** 文件式任务的 songId 集合(DownloadIndex 扫描+入队时填充):它们 COMPLETED≠已下载,要等转存 */
    private val fileBasedIds = ConcurrentHashMap.newKeySet<String>()

    /**
     * 文件已落地的文件式 songId 集(collect 写终态的唯一依据):exporter 成功回调+启动
     * 对账(Room 有路径)填充。没有它,并发期全量 collect 重放会把 exporter 刚写的 3
     * 打回 2/0(state 列多写者竞态,实测 52 条并发后全表错乱)——终态写入只认这个集合。
     */
    private val landedFileIds = ConcurrentHashMap.newKeySet<String>()

    /**
     * 删除代际(2026-10-02 CR P1-2):转存协程与删除并发——"转存中"删歌只清路径+移除
     * 条目,不取消已在跑的 export(缓存拷完/进 ffmpeg 的转存停不住),它随后写
     * MediaStore+回填路径+置 3 = 文件复活。代际表放 exporter 侧(见 FileDownloadExporter
     * onDeleted/isStale),DownloadUtils 删除路径统一 bumpDeleteGeneration 转发。
     */

    private fun bumpDeleteGeneration(videoId: String) {
        exporter.onDeleted(videoId)
    }

    /** 启动对账(landed 填充)是否完成——完成前 collect 不写"转存中(2)",防把 3 打成 2 后无人修 */
    private val landedInitialized = java.util.concurrent.atomic.AtomicBoolean(false)

    /** 仅 Wi-Fi 下载→DownloadManager requirements(原生排队语义:蜂窝下任务等待,回 Wi-Fi 自动续) */
    private fun applyNetworkRequirements() {
        runBlocking {
            val wifiOnly = dataStoreManager.downloadWifiOnly.firstOrNull() == DataStoreManager.TRUE
            downloadManager.requirements =
                if (wifiOnly) {
                    Requirements(Requirements.NETWORK_UNMETERED)
                } else {
                    Requirements(Requirements.NETWORK)
                }
        }
    }

    private fun applyParallelDownloads() {
        runBlocking {
            downloadManager.maxParallelDownloads = dataStoreManager.simultaneousDownloads.firstOrNull() ?: 3
        }
    }

    private val dataSourceFactory =
        ResolvingDataSource.Factory(
            CacheDataSource
                .Factory()
                .setCache(playerCache)
                .setUpstreamDataSourceFactory(
                    OkHttpDataSource.Factory(
                        OkHttpClient
                            .Builder()
                            .applyAppNetwork()
                            .build(),
                    ),
                ),
        ) { dataSpec ->
            val mediaId = dataSpec.key ?: error("No media id")
            Logger.d("Stream", mediaId)
            Logger.d("Stream", mediaId.startsWith(MERGING_DATA_TYPE.VIDEO).toString())
            // Already downloaded in full: hand the DataSpec back untouched so the enclosing
            // CacheDataSource reads straight off disk. Safe precisely because the whole track
            // is there — it never needs the upstream, which is the only thing the bare media id
            // in the URI cannot survive. Re-resolving here would re-fetch a track the user
            // already has.
            if (downloadCache.isFullyCached(mediaId, dataSpec.position)) {
                Logger.d("Stream", "Already downloaded $mediaId")
                return@Factory dataSpec
            }
            // Anything short of a full copy must resolve a real URL, and must never hand back
            // the incoming DataSpec: its URI is the bare media id. Skipping the bytes already on
            // disk is not this resolver's job — CacheWriter does that via cache.getCachedLength(),
            // and the CacheDataSource wrapping this resolver still serves whatever playerCache
            // holds.
            //
            // The upstream here is OkHttpDataSource (not DefaultDataSource, as on the playback
            // side), so a scheme-less URI dies in HttpUrl.parse as
            // HttpDataSourceException("Malformed URL", ERROR_CODE_FAILED_RUNTIME_CHECK) — a
            // misleading error for what is really "we could not get a stream URL". Fail loudly
            // instead, and let DownloadManager mark the download failed for the true reason.
            var dataSpecReturn: DataSpec = dataSpec
            var resolved = false
            // A download already part way (Pause all, then Resume) goes on in the quality its bytes are
            // in, whatever the download quality is now or whichever link the shared format row holds:
            // CacheWriter keeps those bytes and fetches only the rest.
            val partlyDownloaded = downloadCache.getCachedSpans(mediaId).isNotEmpty()
            val keptItag = if (partlyDownloaded) cachedStreamItag(downloadCache, mediaId) else null
            // A fresh download takes the stored link only when it is in the download quality: the format
            // row is shared with playback, which may have resolved it for another quality (mobile data).
            val wantedItag =
                when {
                    partlyDownloaded -> keptItag
                    mediaId.contains(MERGING_DATA_TYPE.VIDEO) ->
                        runBlocking {
                            VIDEO_QUALITY.itags.getOrNull(VIDEO_QUALITY.items.indexOf(dataStoreManager.videoDownloadQuality.first()))
                                ?: ITAG.VIDEO_360P
                        }
                    // The download quality is audioDownloadQuality folded to an itag (the upstream
                    // downloadQuality key has no setting in this fork, so it never matches anything).
                    else -> runBlocking { dataStoreManager.audioDownloadItag() }
                }

            fun fits(url: String): Boolean = wantedItag == null || itagOfUrl(url) == wantedItag

            fun useLink(url: String) {
                // The stream the saved bytes are in is no longer offered (getStream fell back to another):
                // appended, the file would not play, so this download fails instead (it can be removed
                // and downloaded again).
                if (partlyDownloaded && keptItag != null && itagOfUrl(url) != keptItag) {
                    throw java.io.IOException("Cannot resume $mediaId: its stream (itag $keptItag) is no longer offered")
                }
                if (!partlyDownloaded) recordCachedStreamItag(downloadCache, mediaId, url)
                dataSpecReturn = dataSpec.withUri(url.toUri())
                resolved = true
            }
            runBlocking(Dispatchers.IO) {
                if (mediaId.contains(MERGING_DATA_TYPE.VIDEO)) {
                    val id = mediaId.removePrefix(MERGING_DATA_TYPE.VIDEO)
                    streamRepository.getNewFormat(id).lastOrNull()?.let {
                        val videoUrl = it.videoUrl
                        if (videoUrl != null && it.expiredTime > now() && fits(videoUrl)) {
                            Logger.d("Stream", videoUrl)
                            Logger.d("Stream", "Video from format")
                            val is403Url = streamRepository.is403Url(videoUrl).firstOrNull() != false
                            if (!is403Url) {
                                useLink(videoUrl)
                                return@runBlocking
                            }
                        }
                    }
                    streamRepository
                        .getStream(
                            dataStoreManager,
                            id,
                            isDownloading = true,
                            true,
                            keepItag = keptItag,
                        ).lastOrNull()
                        ?.let { useLink(it) }
                } else {
                    streamRepository.getNewFormat(mediaId).lastOrNull()?.let {
                        val audioUrl = it.audioUrl
                        if (audioUrl != null && it.expiredTime > now() && fits(audioUrl)) {
                            Logger.d("Stream", audioUrl)
                            Logger.d("Stream", "Audio from format")
                            val is403Url = streamRepository.is403Url(audioUrl).firstOrNull() != false
                            if (!is403Url) {
                                useLink(audioUrl)
                                return@runBlocking
                            }
                        }
                    }
                    streamRepository
                        .getStream(
                            dataStoreManager,
                            mediaId,
                            isDownloading = true,
                            isVideo = false,
                            keepItag = keptItag,
                        ).lastOrNull()
                        ?.let {
                            if (it.contains("MPD")) {
                                DashManifestParser().parse(
                                    it.toUri(),
                                    ByteArrayInputStream(it.toByteArray()),
                                )
                            }
                            useLink(it)
                        }
                }
            }
            if (!resolved) {
                // getStream hands a live broadcast no URL here (StreamRepositoryImpl), so say
                // which case this is rather than a bare "failed to resolve".
                val reason =
                    if (LiveStreamRegistry.isLive(mediaId.removePrefix(MERGING_DATA_TYPE.VIDEO))) {
                        "it is a live stream"
                    } else {
                        "failed to resolve stream URL"
                    }
                Logger.e("Stream", "Cannot download $mediaId: $reason")
                throw java.io.IOException("Cannot download $mediaId: $reason")
            }
            return@Factory dataSpecReturn
        }
    val downloadNotificationHelper =
        DownloadNotificationHelper(
            context,
            MusicDownloadService.Companion.CHANNEL_ID,
        )
    val downloadManager: DownloadManager =
        DownloadManager(
            context,
            databaseProvider,
            downloadCache,
            dataSourceFactory,
            Executor(Runnable::run),
        ).apply {
            maxParallelDownloads = 20
            minRetryCount = 3
            addListener(
                MusicDownloadService.TerminalStateNotificationHelper(
                    context = context,
                    notificationHelper = downloadNotificationHelper,
                    nextNotificationId = MusicDownloadService.NOTIFICATION_ID + 1,
                    scope = coroutineScope,
                    isSmartDownload = { videoId ->
                        songRepository.getSongById(videoId).lastOrNull()?.category == SongEntity.SMART_DOWNLOAD
                    },
                ),
            )
        }
    private var _downloads = MutableStateFlow<Map<String, Pair<DownloadHandler.Download?, DownloadHandler.Download?>>>(emptyMap())

    // Audio / Video
    override val downloads: StateFlow<Map<String, Pair<DownloadHandler.Download?, DownloadHandler.Download?>>>
        get() = _downloads
    private val _downloadTask = MutableStateFlow<Map<String, Int>>(emptyMap())
    override val downloadTask: StateFlow<Map<String, Int>> get() = _downloadTask
    val downloadingVideoIds = MutableStateFlow<MutableSet<String>>(mutableSetOf())

    /** pending_download as last read (videoId → reason), so the collector writes only what changes. */
    private val pendingRows = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** Pause all 按下次数:downloadTrack 准备期间(封面探测可能耗时)新到的 Pause all 也要拦住 */
    private var pauseCount = 0

    init {
        // pending_download 表 → 内存行:downloadTrack 的 Pause-all 门与转存派发读它
        coroutineScope.launch {
            songRepository.getPendingDownloads().collect { rows ->
                pendingRows.value = rows.associate { it.videoId to it.reason }
            }
        }
    }

    private var stoppedRowsChecked = false

    /**
     * 文件式任务标记:DownloadRequest.data = "FILEv1|<标题>"。
     * 旧一代(SimpleCache)任务的 data 是纯标题文本——没有该前缀即按旧语义处理
     * (COMPLETED 直接置已下载,不触发转存),两代互不干扰。前缀而非 JSON:media3
     * 模块不带 kotlinx-serialization,别为两字节的元数据加依赖。
     */
    private fun isFileBasedRequest(data: ByteArray?): Boolean =
        data != null && runCatching { data.decodeToString().startsWith(FILE_REQUEST_PREFIX) }.getOrDefault(false)

    private fun buildFileRequestData(title: String): ByteArray = (FILE_REQUEST_PREFIX + title).toByteArray()

    /** media3 Download → 契约层(含进度/字节/暂停原因,下载管理页消费) */
    private fun toHandlerDownload(d: Download): DownloadHandler.Download =
        DownloadHandler.Download(
            state = d.state,
            stopReason = d.stopReason,
            bytesDownloaded = d.bytesDownloaded,
            contentLength = d.contentLength,
            percentDownloaded = d.percentDownloaded.toInt(),
        )

    private data class DownloadLifecycleSnapshot(
        val state: Int,
        val stopReason: Int,
    )

    private fun DownloadHandler.Download.toLifecycleSnapshot() =
        DownloadLifecycleSnapshot(state = state, stopReason = stopReason)

    /**
     * DownloadManager 的 Listener 只保证任务状态变化回调；下载中的 DownloadProgress 会在
     * Download 对象里原地增长，不会为每次字节变化触发 onDownloadChanged。管理页消费的是
     * 不可变的契约层快照，因此需要在确有活动任务时定时重新取样并发布。
     */
    private fun refreshActiveDownloadProgress() {
        val activeDownloads = downloadManager.currentDownloads
        if (activeDownloads.isEmpty()) return
        _downloads.update { current ->
            var changed = false
            val refreshed = current.toMutableMap()
            activeDownloads.forEach { download ->
                if (download.state != Download.STATE_DOWNLOADING && download.state != Download.STATE_RESTARTING) {
                    return@forEach
                }
                val rawId = download.request.id
                val isVideo = rawId.startsWith(MERGING_DATA_TYPE.VIDEO)
                val songId = if (isVideo) rawId.removePrefix(MERGING_DATA_TYPE.VIDEO) else rawId
                val oldPair = refreshed[songId]
                val snapshot = toHandlerDownload(download)
                val newPair =
                    if (isVideo) {
                        oldPair?.copy(second = snapshot) ?: Pair(null, snapshot)
                    } else {
                        oldPair?.copy(first = snapshot) ?: Pair(snapshot, null)
                    }
                if (newPair != oldPair) {
                    refreshed[songId] = newPair
                    changed = true
                }
            }
            if (changed) refreshed else current
        }
    }

    /** 磁盘预检:公共音乐卷剩余 <500MB 拒绝入队(无损 flac 单首几十 MB,写满=静默失败) */
    private fun hasEnoughDisk(): Boolean =
        runCatching {
            val stat = StatFs(FileDownloadExporter.AUDIO_ROOT_REL.let { android.os.Environment.getExternalStorageDirectory() }.absolutePath)
            stat.availableBytes > 500L * 1024 * 1024
        }.getOrDefault(true)

    /**
     * 音频文件下载(第二代):DownloadManager 打底下载进缓存,COMPLETED 后由
     * [FileDownloadExporter] 转存成真实文件。返回 false=磁盘预检未过(未入队)。
     */
    override suspend fun downloadTrack(
        videoId: String,
        title: String,
        thumbnail: String,
    ): Boolean {
        // Every download path ends here, so this is where a broadcast already known to be live
        // is turned away. One not known yet is refused when its stream resolves.
        if (songRepository.getSongById(videoId).lastOrNull()?.isLive == true) {
            Logger.i("Download", "$videoId is a live stream, not downloading")
            songRepository.updateDownloadState(videoId, DownloadState.STATE_NOT_DOWNLOADED)
            return false
        }
        if (!hasEnoughDisk()) {
            Logger.w(TAG, "downloadTrack rejected: low disk for $videoId")
            return false
        }
        // 重下场景(文件被外部删/转存失败残留):DownloadIndex 里的 COMPLETED 条目会挡住
        // addDownload 重跑(addDownload 对已存在条目不重启),先清——两个调用走同一内部
        // handler 队列,顺序有保证
        val existing = downloadManager.downloadIndex.getDownload(videoId)
        if (existing != null && existing.state == Download.STATE_COMPLETED) {
            runCatching { downloadManager.removeDownload(videoId) }
                .onFailure { Logger.w(TAG, "clear stale index entry failed: ${it.message}") }
        }
        // While Pause all holds, a new download is added stopped and waits for Resume with the rest.
        // (fork: simplified gate — the paused-rows table is the hold; upstream's pausesSince/honourPause
        // refinements belong to their startDownload signature this fork engine does not use.)
        val paused = songRepository.getPendingDownloads(PendingDownloadEntity.PAUSED).isNotEmpty()
        val stopReason = if (paused) MANUAL_PAUSE_REASON else Download.STOP_REASON_NONE
        if (paused) {
            songRepository.setPendingDownload(videoId, PendingDownloadEntity.PAUSED, title, thumbnail)
        } else if (videoId in pendingRows.value) {
            // Asked for again: it is no longer waiting for Retry.
            songRepository.clearPendingDownload(videoId)
        }
        val downloadRequest =
            DownloadRequest
                .Builder(videoId, videoId.toUri())
                .setData(buildFileRequestData(title))
                .setCustomCacheKey(videoId)
                .build()
        fileBasedIds.add(videoId)
        DownloadService.sendAddDownload(
            context,
            MusicDownloadService::class.java,
            downloadRequest,
            stopReason,
            false,
        )
        return true
    }

    /**
     * 视频文件下载(仅 YT):音视频两条任务,双双 COMPLETED 后 merge 成 mp4 落
     * Music/DuoMusic[/主艺人/专辑](与音频同树)。音频条目与纯音频下载共用同一 cacheKey——已下载过音频则
     * 该条目直接 COMPLETED,只补视频条目,对账逻辑天然兼容。
     */
    override suspend fun downloadVideo(
        videoId: String,
        title: String,
        thumbnail: String,
    ): Boolean {
        if (!hasEnoughDisk()) {
            Logger.w(TAG, "downloadVideo rejected: low disk for $videoId")
            return false
        }
        downloadTrack(videoId, title, thumbnail)
        val id = MERGING_DATA_TYPE.VIDEO + videoId
        val downloadRequestVideo =
            DownloadRequest
                .Builder(id, id.toUri())
                .setData(buildFileRequestData("Video $title"))
                .setCustomCacheKey(id)
                .build()
        DownloadService.sendAddDownload(
            context,
            MusicDownloadService::class.java,
            downloadRequestVideo,
            false,
        )
        return true
    }

    override suspend fun removeDownload(videoId: String) {
        removeAudioDownload(videoId)
        removeVideoDownload(videoId)
    }

    /** 删音频:有文件→删文件+MediaStore 行+Room 清列;缓存条目一并清(转存失败残留) */
    override suspend fun removeAudioDownload(videoId: String) {
        // 代际+1:在跑的转存落盘回写前会核对,旧代际的写回全部作废(防"转存中删除"幻影文件)
        bumpDeleteGeneration(videoId)
        withContext(Dispatchers.IO) {
            runCatching {
                songRepository.getSongById(videoId).firstOrNull()?.downloadedFilePath?.let { path ->
                    deleteMediaByPath(path)
                    File(path).delete()
                    deleteLrcAndEmptyDirs(path)
                    songRepository.updateDownloadedFilePath(videoId, null)
                }
                // 先落 0 再发移除:collect 对 REMOVING 过渡有"文件在→保 3"防线(见 NOT_DOWNLOADED
                // 分支),删除路径必须在条目移除事件到达前就把路径清掉+state 归 0,防误保 3
                songRepository.updateDownloadState(videoId, DownloadState.STATE_NOT_DOWNLOADED)
            }
            landedFileIds.remove(videoId)
            DownloadService.sendRemoveDownload(
                context,
                MusicDownloadService::class.java,
                videoId,
                false,
            )
        }
    }

    override suspend fun removeVideoDownload(videoId: String) {
        bumpDeleteGeneration(videoId)
        withContext(Dispatchers.IO) {
            runCatching {
                songRepository.getSongById(videoId).firstOrNull()?.downloadedVideoFilePath?.let { path ->
                    deleteMediaByPath(path)
                    File(path).delete()
                    songRepository.updateDownloadedVideoFilePath(videoId, null)
                }
                // 只删视频:音频文件还在则维持"已下载"(state 是歌曲级,音频仍是有效下载)
                val audioExists =
                    songRepository.getSongById(videoId).firstOrNull()?.downloadedFilePath
                        ?.let { File(it).exists() } == true
                songRepository.updateDownloadState(
                    videoId,
                    if (audioExists) DownloadState.STATE_DOWNLOADED else DownloadState.STATE_NOT_DOWNLOADED,
                )
                if (!audioExists) landedFileIds.remove(videoId)
            }
            DownloadService.sendRemoveDownload(
                context,
                MusicDownloadService::class.java,
                MERGING_DATA_TYPE.VIDEO + videoId,
                false,
            )
        }
    }

    /** 按 DATA 绝对路径删 MediaStore 行(自己贡献的行免权限);File.delete 兜底双清 */
    private fun deleteMediaByPath(path: String) {
        runCatching {
            val resolver = context.contentResolver
            listOf(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI).forEach { collection ->
                resolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.DATA}=?", arrayOf(path), null)?.use { c ->
                    while (c.moveToFirst()) {
                        resolver.delete(Uri.withAppendedPath(collection, c.getLong(0).toString()), null, null)
                        break
                    }
                }
            }
        }.onFailure { Logger.w(TAG, "deleteMediaByPath failed: ${it.message}") }
    }

    /**
     * 删除歌曲同名 .lrc 歌词 + 级联清理空目录(2026-10-02 用户定)。
     * 歌词与音频同名同目录(writeLrc 落的 nameWithoutExtension+".lrc");音频删除后,
     * 所在目录若已空则向上逐层删除(专辑层→艺人层),到所属世代的应用专属根为止——
     * 根保留不删。lrc 的 MediaStore Files 残行一并清(自己贡献的行免权限)。
     * 世代根两代(2026-10-30 落点改 DuoMusic):现役 Music/DuoMusic + 存量
     * Music/SimpMusic,按音频实际所在树取界,越界路径一律不动。
     */
    private fun deleteLrcAndEmptyDirs(audioPath: String) {
        runCatching {
            val audio = File(audioPath)
            val dir = audio.parentFile ?: return
            val musicRoot =
                android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MUSIC)
            val roots =
                listOf(
                    File(musicRoot, FileDownloadExporter.AUDIO_ROOT_REL.removePrefix("Music/")),
                    File(musicRoot, "SimpMusic"),
                )
            val root = roots.firstOrNull { dir.absolutePath.startsWith(it.absolutePath + File.separator) }
            val lrc = File(dir, audio.nameWithoutExtension + ".lrc")
            if (lrc.exists()) {
                // 先走 MediaStore 行删除(provider 连文件一起清,且自动同步自己的库);
                // 行不存在(残占/已清)退 File.delete。反过来先 File.delete 会留 E 级
                // "Couldn't find file" 噪音(provider 删行时文件已没了)
                val removedRow =
                    runCatching {
                        context.contentResolver.delete(
                            MediaStore.Files.getContentUri("external"),
                            "${MediaStore.MediaColumns.DATA}=?",
                            arrayOf(lrc.absolutePath),
                        )
                    }.getOrDefault(0) > 0
                if (removedRow || lrc.delete()) {
                    Logger.w(TAG, "lrc deleted with song: $lrc")
                } else {
                    Logger.w(TAG, "lrc delete failed: $lrc")
                }
            }
            // 从歌曲所在目录向上删空目录;根目录(及一切越界路径)不动
            var cur: File? = dir
            while (cur != null && root != null &&
                cur.absolutePath.startsWith(root.absolutePath + File.separator) &&
                cur != root
            ) {
                val children = cur.listFiles()
                if (children == null || children.isNotEmpty()) break
                if (!cur.delete()) break
                Logger.w(TAG, "removed empty download dir: $cur")
                cur = cur.parentFile
            }
        }.onFailure { Logger.w(TAG, "deleteLrcAndEmptyDirs failed: ${it.message}") }
    }

    override suspend fun removeAllDownloads() {
        withContext(Dispatchers.IO) {
            // 全删也过代际门:先给所有活动行 bump(在跑的转存回写前核对,作废旧代际)
            runCatching {
                songRepository.getDownloadActivitySongs().firstOrNull()?.forEach { song ->
                    bumpDeleteGeneration(song.videoId)
                }
            }
            // 文件式:遍历删文件+Room 清列(下载管理页/设置入口共用)。必须走全量活动查询
            // (state 1/2/3 OR 路径非空):getDownloadedSongs 只查 state=3,"音频已落地但视频
            // 在下"的 state2 行会被漏掉——文件不删+随后清空运行态/移除 index,留下卡死行
            // (CR P1-4)。顺序保持"先清路径+落 0+清 landed,再移除 index"——文件式移除
            // 事件不回写 state 的防线依赖这个顺序。
            runCatching {
                songRepository.getDownloadActivitySongs().firstOrNull()?.forEach { song ->
                    song.downloadedFilePath?.let {
                        deleteMediaByPath(it); File(it).delete(); deleteLrcAndEmptyDirs(it)
                        songRepository.updateDownloadedFilePath(song.videoId, null)
                    }
                    song.downloadedVideoFilePath?.let {
                        deleteMediaByPath(it); File(it).delete(); songRepository.updateDownloadedVideoFilePath(song.videoId, null)
                    }
                    songRepository.updateDownloadState(song.videoId, DownloadState.STATE_NOT_DOWNLOADED)
                    landedFileIds.remove(song.videoId)
                }
            }
            // 孤儿视频兜底清扫(2026-10-03 用户反馈"清除全部下载后视频文件仍有残留"):
            // 已无歌曲行路径引用的 mp4 一并删除——旧管线/路径列写入失败年代留下的
            // 文件按 Room 路径清不到。清空语义下这些应用专属树里的 mp4 恒为应用下载
            // 产物,可安全全扫;2026-10-30 起落点改 DuoMusic,两代树都要扫。
            runCatching {
                listOf(
                    android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES),
                    android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MUSIC),
                ).forEach { base ->
                    listOf("DuoMusic", "SimpMusic").forEach { gen ->
                        File(base, gen).walkTopDown()
                            .filter { it.isFile && it.extension.equals("mp4", ignoreCase = true) }
                            .forEach { f ->
                                deleteMediaByPath(f.absolutePath)
                                if (f.delete()) Logger.w(TAG, "orphan video swept: $f")
                            }
                    }
                }
            }.onFailure { Logger.w(TAG, "orphan video sweep failed: ${it.message}") }
            _downloads.value = emptyMap()
            _downloadTask.value = emptyMap()
            downloadingVideoIds.value = mutableSetOf()
            downloadManager.removeAllDownloads()
        }
    }

    override suspend fun isAudioFileDownloaded(videoId: String): Boolean =
        songRepository.getSongById(videoId).firstOrNull()?.downloadedFilePath
            ?.let { File(it).exists() } == true

    override suspend fun isVideoFileDownloaded(videoId: String): Boolean =
        songRepository.getSongById(videoId).firstOrNull()?.downloadedVideoFilePath
            ?.let { File(it).exists() } == true

    override fun isAudioQueuedOrDownloading(videoId: String): Boolean {
        val state = _downloads.value[videoId]?.first?.state ?: return false
        return state == Download.STATE_QUEUED || state == Download.STATE_DOWNLOADING ||
            state == Download.STATE_RESTARTING || state == Download.STATE_STOPPED
    }

    override fun isVideoQueuedOrDownloading(videoId: String): Boolean {
        val pair = _downloads.value[videoId] ?: return false
        val audioBusy = pair.first?.state?.let { it == Download.STATE_QUEUED || it == Download.STATE_DOWNLOADING || it == Download.STATE_RESTARTING || it == Download.STATE_STOPPED } == true
        val videoBusy = pair.second?.state?.let { it == Download.STATE_QUEUED || it == Download.STATE_DOWNLOADING || it == Download.STATE_RESTARTING || it == Download.STATE_STOPPED } == true
        // 只有视频条目在途才算"视频下载中";纯音频任务不算(视频入口的三态判定用)
        return videoBusy || (audioBusy && pair.second != null)
    }

    /** 视频歌判定:videoType 为真实视频类型(OMV/UGC);ATV=纯音频曲目,空=未知按音频 */
    private suspend fun isVideoSongEntity(songId: String): Boolean =
        runCatching { songRepository.getSongById(songId).firstOrNull()?.videoType }
            .getOrNull()?.let { it.isNotEmpty() && it != "MUSIC_VIDEO_TYPE_ATV" } == true

    /** 对单个条目(完整 id)发 stopReason;条目不在列表时跳过,避免 media3 侧 error log 噪音 */
    private fun sendStopReasonIfPresent(
        id: String,
        stopReason: Int,
        requireInFlight: Boolean,
    ) {
        val songId = id.removePrefix(MERGING_DATA_TYPE.VIDEO)
        val entry = _downloads.value[songId] ?: return
        val d = if (id.startsWith(MERGING_DATA_TYPE.VIDEO)) entry.second else entry.first
        if (d == null) return
        if (requireInFlight) {
            val s = d.state
            if (s != Download.STATE_QUEUED && s != Download.STATE_DOWNLOADING) return
        } else {
            // 恢复:只动"手动暂停"的条目,不碰其它状态
            if (d.state != Download.STATE_STOPPED || d.stopReason == 0) return
        }
        DownloadService.sendSetStopReason(context, MusicDownloadService::class.java, id, stopReason, false)
    }

    override fun pauseDownload(videoId: String) {
        sendStopReasonIfPresent(videoId, MANUAL_PAUSE_REASON, requireInFlight = true)
        sendStopReasonIfPresent(MERGING_DATA_TYPE.VIDEO + videoId, MANUAL_PAUSE_REASON, requireInFlight = true)
    }

    override fun resumeDownload(videoId: String) {
        sendStopReasonIfPresent(videoId, Download.STOP_REASON_NONE, requireInFlight = false)
        sendStopReasonIfPresent(MERGING_DATA_TYPE.VIDEO + videoId, Download.STOP_REASON_NONE, requireInFlight = false)
    }

    override suspend fun retryDownload(videoId: String) {
        listOf(videoId, MERGING_DATA_TYPE.VIDEO + videoId).forEach { id ->
            runCatching { downloadManager.downloadIndex.getDownload(id) }.getOrNull()
                ?.takeIf { it.state == Download.STATE_FAILED }
                ?.let { DownloadService.sendAddDownload(context, MusicDownloadService::class.java, it.request, false) }
        }
    }

    override fun pauseAllActiveDownloads() {
        _downloads.value.forEach { (songId, pair) ->
            val inFlight = { s: Int -> s == Download.STATE_QUEUED || s == Download.STATE_DOWNLOADING }
            if (pair.first?.state?.let(inFlight) == true) {
                DownloadService.sendSetStopReason(context, MusicDownloadService::class.java, songId, MANUAL_PAUSE_REASON, false)
            }
            if (pair.second?.state?.let(inFlight) == true) {
                DownloadService.sendSetStopReason(context, MusicDownloadService::class.java, MERGING_DATA_TYPE.VIDEO + songId, MANUAL_PAUSE_REASON, false)
            }
        }
    }

    override fun resumeAllPausedDownloads() {
        _downloads.value.forEach { (songId, pair) ->
            val paused = { d: DownloadHandler.Download -> d.state == Download.STATE_STOPPED && d.stopReason != 0 }
            if (pair.first?.let(paused) == true) {
                DownloadService.sendSetStopReason(context, MusicDownloadService::class.java, songId, Download.STOP_REASON_NONE, false)
            }
            if (pair.second?.let(paused) == true) {
                DownloadService.sendSetStopReason(context, MusicDownloadService::class.java, MERGING_DATA_TYPE.VIDEO + songId, Download.STOP_REASON_NONE, false)
            }
        }
    }

    // 上游 2.9 的 Pause all / Resume / Retry 入口(delegate 到 fork 的暂停机制):
    // upstream UI(下载页 Pause all/Retry 按钮)走这三个,fork 的批量方法承担实际工作。
    override suspend fun pauseAll() {
        pauseCount++
        val running =
            setOf(Download.STATE_QUEUED, Download.STATE_DOWNLOADING, Download.STATE_RESTARTING)
        _downloads.value
            .filterValues { (audio, video) -> audio?.state in running || video?.state in running }
            .keys
            .forEach { videoId ->
                listOf(videoId, MERGING_DATA_TYPE.VIDEO + videoId).forEach { id ->
                    sendStopReasonIfPresent(id, MANUAL_PAUSE_REASON, requireInFlight = false)
                }
                songRepository.setPendingDownload(videoId, PendingDownloadEntity.PAUSED)
            }
    }

    override suspend fun resumeAll() {
        pauseCount++
        resumeAllPausedDownloads()
        songRepository.clearPendingDownloads(PendingDownloadEntity.PAUSED)
    }

    override suspend fun retryFailed() {
        retryAllFailedDownloads()
    }

    override suspend fun retryAllFailedDownloads(): Int {
        var retried = 0
        runCatching {
            downloadManager.downloadIndex.getDownloads(Download.STATE_FAILED).use { cursor ->
                while (cursor.moveToNext()) {
                    DownloadService.sendAddDownload(context, MusicDownloadService::class.java, cursor.download.request, false)
                    retried++
                }
            }
        }.onFailure { Logger.w(TAG, "retryAllFailedDownloads failed: ${it.message}") }
        return retried
    }

    init {
        coroutineScope.launch {
            // 进度刷新会高频发布 bytes/percent；Room 这里只消费生命周期变化，避免每 500ms
            // 对所有活动歌曲重复写同一个 downloadState。
            val lifecycleDownloads =
                downloads
                    .map { rows ->
                        rows.mapValues { (_, pair) ->
                            pair.first?.toLifecycleSnapshot() to pair.second?.toLifecycleSnapshot()
                        }
                    }.distinctUntilChanged()
            // 上游 (e57f643e): A song that left the map was removed (onDownloadRemoved,
            // removeAllDownloads). Written here rather than in the listener so it lands after
            // any older snapshot that still listed the song as downloaded. 键集变化必然穿透
            // 上面的 distinctUntilChanged（键增删=生命周期快照必变）。
            var previousIds = emptySet<String>()
            lifecycleDownloads.collect { download ->
                (previousIds - download.keys).forEach { videoId ->
                    _downloadTask.update { it + (videoId to DownloadState.STATE_NOT_DOWNLOADED) }
                    downloadingVideoIds.update {
                        it.apply {
                            remove(videoId)
                        }
                    }
                    // Fork guard: file-based exports can legitimately outlive the Media3 record
                    // (podcast cleanup clears the record after the files landed). Only flip the
                    // song row when no exported file remains, same rule as onDownloadRemoved.
                    coroutineScope.launch {
                        runCatching {
                            val song = songRepository.getSongById(videoId).firstOrNull()
                            if (song?.downloadedFilePath == null && song?.downloadedVideoFilePath == null) {
                                songRepository.updateDownloadState(videoId, DownloadState.STATE_NOT_DOWNLOADED)
                            }
                        }
                    }
                }
                previousIds = download.keys.toSet()
                // Once, on the first full list: a download Pause all stopped whose row is gone (the process
                // died inside resumeAll before Media3 heard of it) gets its row back, so Resume can reach it.
                if (!stoppedRowsChecked && download.isNotEmpty()) {
                    stoppedRowsChecked = true
                    // From the table itself: pendingRows may not have been read yet this early.
                    val rows = songRepository.getPendingDownloads().first().map { row -> row.videoId }.toSet()
                    download.forEach { (videoId, parts) ->
                        // Only Pause all gives a download a stop reason in this app, so STOPPED is always its.
                        val stopped = listOfNotNull(parts.first, parts.second).any { it.state == Download.STATE_STOPPED }
                        if (stopped && videoId !in rows) songRepository.setPendingDownload(videoId, PendingDownloadEntity.PAUSED)
                    }
                }
                download.forEach {
                    val videoId = it.key
                    val audioDownload = it.value.first
                    val videoDownload = it.value.second
                    val audio = audioDownload?.state
                    val video = videoDownload?.state
                    // 手动暂停(stopReason!=0 的 STOPPED):保持可见,写成排队态——
                    // 下载管理页从 downloads 流读"已暂停",song 表只保证它不出"已下载"
                    val manuallyPaused =
                        (audioDownload?.state == Download.STATE_STOPPED && audioDownload.stopReason != 0) ||
                            (videoDownload?.state == Download.STATE_STOPPED && videoDownload.stopReason != 0)
                    val combineState =
                        // Removal transits through STOPPED/REMOVING/RESTARTING; classifying those
                        // as NOT_DOWNLOADED (rather than the "downloading" fall-through below)
                        // keeps removeDownload() from writing the song back as "downloading" —
                        // which container watchers read as a live download and re-queue.
                        // (Supersedes upstream's REMOVING-only guard, same intent.)
                        if (manuallyPaused) {
                            DownloadState.STATE_PREPARING
                        } else if (audio == Download.STATE_STOPPED ||
                            audio == Download.STATE_REMOVING ||
                            audio == Download.STATE_RESTARTING ||
                            video == Download.STATE_STOPPED ||
                            video == Download.STATE_REMOVING ||
                            video == Download.STATE_RESTARTING
                        ) {
                            DownloadState.STATE_NOT_DOWNLOADED
                        } else if (audio == Download.STATE_STOPPED || video == Download.STATE_STOPPED) {
                            // Paused by Pause all: waiting, with the bytes Media3 kept.
                            DownloadState.STATE_PREPARING
                        } else {
                            when (audio to video) {
                                Download.STATE_COMPLETED to Download.STATE_COMPLETED -> DownloadState.STATE_DOWNLOADED
                                Download.STATE_FAILED to Download.STATE_FAILED -> DownloadState.STATE_NOT_DOWNLOADED
                                Download.STATE_QUEUED to Download.STATE_QUEUED -> DownloadState.STATE_PREPARING
                                Download.STATE_COMPLETED to null -> DownloadState.STATE_DOWNLOADED
                                Download.STATE_FAILED to null -> DownloadState.STATE_NOT_DOWNLOADED
                                Download.STATE_QUEUED to null -> DownloadState.STATE_PREPARING
                                null to Download.STATE_COMPLETED -> DownloadState.STATE_DOWNLOADING
                                null to Download.STATE_QUEUED -> DownloadState.STATE_PREPARING
                                null to Download.STATE_FAILED -> DownloadState.STATE_NOT_DOWNLOADED
                                else -> DownloadState.STATE_DOWNLOADING
                            }
                        }
                    _downloadTask.update {
                        it.toMutableMap().apply {
                            set(videoId, combineState)
                        }
                    }
                    // Failed downloads wait for Retry in pending_download; a finished one leaves it.
                    val pendingReason = pendingRows.value[videoId]
                    val failed = audio == Download.STATE_FAILED || video == Download.STATE_FAILED
                    // Judged on the parts, not combineState: audio done with its video failed reads as
                    // downloading there, yet nothing is left running and only Retry can finish it.
                    val settled = audio !in UNSETTLED_STATES && video !in UNSETTLED_STATES
                    if (combineState == DownloadState.STATE_DOWNLOADED && pendingReason != null) {
                        songRepository.clearPendingDownload(videoId)
                    } else if (failed && settled && pendingReason != PendingDownloadEntity.FAILED) {
                        // Also over a PAUSED row: with nothing left running it is no longer paused (a part
                        // that failed before Pause all stays failed through Resume), and only Retry helps.
                        songRepository.setPendingDownload(videoId, PendingDownloadEntity.FAILED)
                    }
                    when (combineState) {
                        DownloadState.STATE_DOWNLOADED -> {
                            downloadingVideoIds.update {
                                it.apply {
                                    remove(videoId)
                                }
                            }
                            // 文件式:终态只认 landedFileIds(exporter 成功回调填充)——文件落地
                            // 前 state 保持"下载中"(UI 读作转存中);旧一代维持完成即 3。
                            if (videoId in fileBasedIds) {
                                if (videoId in landedFileIds) {
                                    if (_downloadTask.value[videoId] != DownloadState.STATE_DOWNLOADED) {
                                        songRepository.updateDownloadState(videoId, DownloadState.STATE_DOWNLOADED)
                                    }
                                } else if (landedInitialized.get()) {
                                    songRepository.updateDownloadState(videoId, DownloadState.STATE_DOWNLOADING)
                                }
                            } else {
                                songRepository.updateDownloadState(videoId, DownloadState.STATE_DOWNLOADED)
                            }
                        }
                        DownloadState.STATE_DOWNLOADING -> {
                            downloadingVideoIds.update {
                                it.apply {
                                    add(videoId)
                                }
                            }
                            songRepository.updateDownloadState(videoId, DownloadState.STATE_DOWNLOADING)
                        }
                        DownloadState.STATE_NOT_DOWNLOADED -> {
                            downloadingVideoIds.update {
                                it.apply {
                                    remove(videoId)
                                }
                            }
                            // 文件式:REMOVING/STOPPED 过渡不写终态——删除路径(removeAudio/Video
                            // Download)自己清路径+落 0;这里写会把"文件已落地"的歌打回 0(实测
                            // 转存完成清条目时触发,管理页误报文件已丢失)。旧一代维持原语义。
                            if (videoId !in fileBasedIds) {
                                songRepository.updateDownloadState(videoId, DownloadState.STATE_NOT_DOWNLOADED)
                            }
                        }
                        DownloadState.STATE_PREPARING -> {
                            downloadingVideoIds.update {
                                it.apply {
                                    remove(videoId)
                                }
                            }
                            songRepository.updateDownloadState(videoId, DownloadState.STATE_PREPARING)
                        }
                    }
                }
            }
        }

        // Pair Audio and Video
        val result = mutableMapOf<String, Pair<DownloadHandler.Download?, DownloadHandler.Download?>>()
        val cursor = downloadManager.downloadIndex.getDownloads()
        val pendingExports = mutableListOf<Pair<String, Boolean>>() // songId to isVideoPair
        while (cursor.moveToNext()) {
            val id = cursor.download.request.id
            val isVideo = id.contains(MERGING_DATA_TYPE.VIDEO)
            val songId =
                if (id.contains(MERGING_DATA_TYPE.VIDEO)) {
                    id.removePrefix(MERGING_DATA_TYPE.VIDEO)
                } else {
                    id
                }
            if (isFileBasedRequest(cursor.download.request.data)) {
                fileBasedIds.add(songId)
                // 启动对账:COMPLETED 但文件还没落地(转存途中 app 被杀/上次失败)→重试转存。
                // 必须查 Room 路径:转存成功的条目缓存已清(exporter removeResource),不查的话
                // 每轮启动都白试一遍 cache-miss→清条目→REMOVING,把 map 抖成过渡态(实测
                // landed=true 的行反复被打 combine=0 的元凶)。
                // 视频条目(COMPLETED)按**视频路径**单独判:音频已落地而 mp4 没写回(merge 中
                // 被杀)时,旧逻辑"任一路径在"会跳过——视频永不重转,UI 却显示已完成(CR P1-1)。
                // exportVideo 幂等:音频缓存已清时自动用已落盘文件当 ffmpeg 输入。
                if (cursor.download.state == Download.STATE_COMPLETED) {
                    val stored =
                        runCatching {
                            runBlocking { songRepository.getSongById(songId).firstOrNull() }
                        }.getOrNull()
                    val audioLanded = stored?.downloadedFilePath != null
                    val videoLanded = stored?.downloadedVideoFilePath != null
                    if (isVideo) {
                        if (!videoLanded) pendingExports += songId to true
                    } else {
                        if (!audioLanded && !videoLanded) pendingExports += songId to false
                    }
                }
            }
            result[songId] =
                if (isVideo) {
                    result[songId]?.copy(second = toHandlerDownload(cursor.download))
                        ?: Pair(null, toHandlerDownload(cursor.download))
                } else {
                    result[songId]?.copy(first = toHandlerDownload(cursor.download))
                        ?: Pair(toHandlerDownload(cursor.download), null)
                }
        }
        _downloads.value = result
        // 启动对账:Room 有路径的行=文件已落地——填充 landed 集,并把文件式条目被过渡态
        // 写坏的 state(手动暂停/上代进程竞态残留的 0/1)纠正回 3
        coroutineScope.launch {
            runCatching {
                songRepository.getDownloadActivitySongs().firstOrNull()?.forEach { song ->
                    // 有路径=文件式已落地(不看 fileBased:条目可能已被 cache-miss 对账清掉,
                    // 历史竞态写坏的 state 也要在此一并纠正——删除路径先清路径再落 0,不会
                    // 被这里的"路径在"误纠)
                    if (song.downloadedFilePath != null || song.downloadedVideoFilePath != null) {
                        landedFileIds.add(song.videoId)
                        if (song.downloadState != DownloadState.STATE_DOWNLOADED) {
                            songRepository.updateDownloadState(song.videoId, DownloadState.STATE_DOWNLOADED)
                        }
                    }
                }
            }.onFailure { Logger.w(TAG, "landed reconcile failed: ${it.message}") }
            if (landedFileIds.isNotEmpty()) landedInitialized.set(true)
        }
        if (pendingExports.isNotEmpty()) {
            coroutineScope.launch {
                // 同一首歌音视频都在列时按视频 merge 一次;纯音频按音频转存。派发与
                // onDownloadChanged 同一套 index 规则(见那里的注释):视频条目没到
                // COMPLETED 就不产独立 mp3,等它;无视频条目才纯音频转存
                val bySong = pendingExports.groupBy({ it.first }, { it.second })
                bySong.keys.forEach { songId ->
                    runCatching {
                        val audioEntry = runCatching { downloadManager.downloadIndex.getDownload(songId) }.getOrNull()
                        val videoEntry = runCatching { downloadManager.downloadIndex.getDownload(MERGING_DATA_TYPE.VIDEO + songId) }.getOrNull()
                        when {
                            videoEntry?.state == Download.STATE_COMPLETED &&
                                (audioEntry == null || audioEntry.state == Download.STATE_COMPLETED) ->
                                exporter.exportVideo(songId)
                            isVideoSongEntity(songId) -> {
                                // 视频歌(MV)不产独立 mp3(2026-10-03 用户定):音频条目只是
                                // merge 素材。视频没到 COMPLETED 就等;视频终态失败/条目已移除
                                // 时撤掉音频缓存条目,防"转存中"卡行
                                if ((videoEntry == null || videoEntry.state == Download.STATE_FAILED) &&
                                    audioEntry?.state == Download.STATE_COMPLETED
                                ) {
                                    DownloadService.sendRemoveDownload(context, MusicDownloadService::class.java, songId, false)
                                }
                            }
                            videoEntry == null && audioEntry?.state == Download.STATE_COMPLETED ->
                                exporter.exportAudio(songId)
                            else -> Logger.w(TAG, "pending export waits: $songId audio=${audioEntry?.state} video=${videoEntry?.state}")
                        }
                    }
                }
            }
        }
        // 文件式下载的网络与并发设置(每次启动重放一次;设置页改动的实时重放在 collect 里)
        applyNetworkRequirements()
        applyParallelDownloads()
        // 冷启动队列自愈:DownloadManager 构造默认 downloadsPaused,只有 DownloadService
        // onCreate 才 resume——app 重启后没人拉 service 的话,QUEUED 任务会死等(实测:
        // 重启后 12 条 QUEUED 零条在跑)。普通 start() 起的 service 调 startForeground
        // 会被 FGS 规则拒(无前台链路时 DENIED),必须 startForegroundService——仅在
        // index 里确有在途条目时才用,无任务空启动不弹前台通知。
        val hasInFlightQueue =
            runCatching {
                downloadManager.downloadIndex.getDownloads(
                    Download.STATE_QUEUED,
                    Download.STATE_DOWNLOADING,
                ).use { it.count > 0 }
            }.getOrDefault(false)
        runCatching {
            if (hasInFlightQueue) {
                DownloadService.startForeground(context, MusicDownloadService::class.java)
            } else {
                DownloadService.start(context, MusicDownloadService::class.java)
            }
        }.onFailure { Logger.w(TAG, "queue bootstrap service start failed: ${it.message}") }
        coroutineScope.launch {
            dataStoreManager.downloadWifiOnly.collect { applyNetworkRequirements() }
        }
        coroutineScope.launch {
            dataStoreManager.simultaneousDownloads.collect { applyParallelDownloads() }
        }
        downloadManager.addListener(
            object : DownloadManager.Listener {
                override fun onDownloadChanged(
                    downloadManager: DownloadManager,
                    download: Download,
                    finalException: Exception?,
                ) {
                    download.request.id.let { id ->
                        var isVideo = false
                        val songId =
                            if (id.contains(MERGING_DATA_TYPE.VIDEO)) {
                                isVideo = true
                                id.removePrefix(MERGING_DATA_TYPE.VIDEO)
                            } else {
                                id
                            }
                        _downloads.update { map ->
                            map.toMutableMap().apply {
                                val current = map.getOrDefault(songId, null)
                                if (isVideo) {
                                    set(
                                        songId,
                                        current?.copy(second = toHandlerDownload(download))
                                            ?: Pair(null, toHandlerDownload(download)),
                                    )
                                } else {
                                    set(
                                        songId,
                                        current?.copy(first = toHandlerDownload(download))
                                            ?: Pair(toHandlerDownload(download), null),
                                    )
                                }
                            }
                        }
                        // The song's stored state is written by the collector alone. A write of
                        // its own here, on a coroutine of its own, could land after a removal had
                        // already reset the song, and nothing would correct it once the song left
                        // the map.
                        when (download.state) {
                            Download.STATE_COMPLETED -> {
                                playerCache.removeResource(id)
                                // 文件式任务:COMPLETED → 转存真实文件(旧一代任务不进这里)
                                if (isFileBasedRequest(download.request.data)) {
                                    coroutineScope.launch {
                                        runCatching {
                                            // 转存派发读持久 DownloadIndex(权威),不读 _downloads 内存
                                            // map——两条发狠场景(2026-10-01 真机反馈"下载视频下出
                                            // mp3"):①音频秒完成(缓存已在/断点续满)会赶在视频条目
                                            // 事件入图前触发 exportAudio,独立产出 mp3;②视频先完成
                                            // 时旧逻辑互相等待,双双 COMPLETED 却无人 merge(卡转存中)。
                                            // 规则:无视频条目=纯音频转存;视频条目也完成=merge mp4
                                            // (音频条目缺席也 merge——exportVideo 有已落地文件兜底);
                                            // 否则等另一条完成时再派发。
                                            val audioEntry = runCatching { downloadManager.downloadIndex.getDownload(songId) }.getOrNull()
                                            val videoEntry = runCatching { downloadManager.downloadIndex.getDownload(MERGING_DATA_TYPE.VIDEO + songId) }.getOrNull()
                                            val isVideoSong = isVideoSongEntity(songId)
                                            Logger.w(
                                                TAG,
                                                "export dispatch: $songId completedId=$id audio=${audioEntry?.state} video=${videoEntry?.state} videoSong=$isVideoSong",
                                            )
                                            when {
                                                videoEntry?.state == Download.STATE_COMPLETED &&
                                                    (audioEntry == null || audioEntry.state == Download.STATE_COMPLETED) ->
                                                    exporter.exportVideo(songId)
                                                isVideoSong -> {
                                                    // 视频歌(MV)不产独立 mp3(2026-10-03 用户定):
                                                    // 音频条目只是 merge 素材,视频没到 COMPLETED 就等;
                                                    // 视频终态失败/条目已移除时撤音频缓存条目防卡行
                                                    if ((videoEntry == null || videoEntry.state == Download.STATE_FAILED) &&
                                                        audioEntry?.state == Download.STATE_COMPLETED
                                                    ) {
                                                        DownloadService.sendRemoveDownload(
                                                            context,
                                                            MusicDownloadService::class.java,
                                                            songId,
                                                            false,
                                                        )
                                                    }
                                                }
                                                videoEntry == null -> exporter.exportAudio(songId)
                                                else -> Unit // 另一条还在途:等它 COMPLETED 时统一派发
                                            }
                                        }.onFailure {
                                            if (it is kotlinx.coroutines.CancellationException) throw it
                                            Logger.e(TAG, "export dispatch failed for $songId: ${it.message}")
                                        }
                                    }
                                }
                            }

                            else -> {
                            }
                        }
                    }
                }

                // Without this a removed track stayed in the map at REMOVING for good, and the
                // collector above rewrote its song's row on every later emission. Once both
                // tracks are gone the song leaves the map, which the collector reads as removed.
                override fun onDownloadRemoved(
                    downloadManager: DownloadManager,
                    download: Download,
                ) {
                    val id = download.request.id
                    val isVideo = id.contains(MERGING_DATA_TYPE.VIDEO)
                    val songId = if (isVideo) id.removePrefix(MERGING_DATA_TYPE.VIDEO) else id
                    // 上游: drop the entry from the pairs map so the collector's previousIds diff
                    // sees the removal.
                    _downloads.update { map ->
                        val current = map[songId] ?: return@update map
                        val remaining = if (isVideo) current.copy(second = null) else current.copy(first = null)
                        if (remaining.first == null && remaining.second == null) {
                            map - songId
                        } else {
                            map + (songId to remaining)
                        }
                    }
                    // 删除兜底对账(2026-10-01 播客删除实测):removeAudioDownload 的"先落 0
                    // 再移除"会被移除窗口内 STATE_DOWNLOADING 的重放写回 2,条目没了之后
                    // 再无人纠正 → 卡"文件已丢失"。条目移除且无任何文件落地才归 0——
                    // 转存成功后清缓存条目的路径已写好,不满足条件,不受影响
                    coroutineScope.launch {
                        runCatching {
                            val song = songRepository.getSongById(songId).firstOrNull()
                            if (song?.downloadedFilePath == null && song?.downloadedVideoFilePath == null) {
                                songRepository.updateDownloadState(songId, DownloadState.STATE_NOT_DOWNLOADED)
                            }
                        }
                    }
                }
            },
        )
        coroutineScope.launch {
            downloads
                .map { rows ->
                    rows.values.any { (audio, video) ->
                        audio?.state == Download.STATE_DOWNLOADING ||
                            audio?.state == Download.STATE_RESTARTING ||
                            video?.state == Download.STATE_DOWNLOADING ||
                            video?.state == Download.STATE_RESTARTING
                    }
                }.distinctUntilChanged()
                .collectLatest { hasActiveDownload ->
                    if (!hasActiveDownload) return@collectLatest
                    while (true) {
                        refreshActiveDownloadProgress()
                        delay(PROGRESS_REFRESH_INTERVAL_MS)
                    }
                }
        }
    }
}
/** Download states with work still to come (or a removal under way), so not yet a failure to retry. */
private val UNSETTLED_STATES =
    setOf(
        Download.STATE_QUEUED,
        Download.STATE_DOWNLOADING,
        Download.STATE_RESTARTING,
    )
