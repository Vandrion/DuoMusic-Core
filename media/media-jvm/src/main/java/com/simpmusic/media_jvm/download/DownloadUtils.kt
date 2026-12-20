package com.simpmusic.media_jvm.download

import com.maxrave.common.ITAG
import com.maxrave.common.NETEASE_MV_MEDIA_ID_PREFIX
import com.maxrave.domain.data.entities.DownloadState
import com.maxrave.domain.data.entities.PendingDownloadEntity
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.mediaservice.handler.DownloadHandler
import com.maxrave.domain.notification.DesktopNotificationManager
import com.maxrave.domain.repository.SongRepository
import com.maxrave.domain.repository.StreamRepository
import com.maxrave.domain.utils.isLive
import com.maxrave.ktorext.network.applyAppNetwork
import com.maxrave.logger.Logger
import com.simpmusic.media_jvm.DesktopStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

private const val TAG = "DownloadUtils"

// Not localised: this module sits below the UI layer and has no access to compose resources. If the
// notification text needs translating, the label has to be passed down from the caller instead.
private const val DOWNLOAD_STARTED_TITLE = "Downloading"
private const val DOWNLOAD_FINISHED_TITLE = "Download complete"
private const val DOWNLOAD_FAILED_TITLE = "Download failed"
private const val ACTIVE_DOWNLOAD_NOTIFICATION_ID = "downloads.active"
private const val DOWNLOAD_RESULT_NOTIFICATION_ID = "downloads.result"

private const val DOWNLOAD_BUFFER_SIZE = 256 * 1024
private const val PART_SUFFIX = ".part"
/** 磁盘余量下限,与 Android 文件式下载同值 */
private const val MIN_FREE_BYTES = 500L * 1024 * 1024
/** 实时进度回传下载页的节流间隔 */
private const val PROGRESS_INTERVAL_NS = 200_000_000L
/** 判容器扩展名时先看的文件头字节数 */
private const val HEAD_BYTES = 16
private val ITAG_IN_URL = Regex("[?&]itag=(\\d+)")

/** 一次下载任务的结局,决定批量通知怎么记账 */
private enum class Outcome {
    DONE,
    STOPPED,
    FAILED,
}

internal class DownloadUtils(
    private val dataStoreManager: DataStoreManager,
    private val streamRepository: StreamRepository,
    private val songRepository: SongRepository,
    private val desktopNotificationManager: DesktopNotificationManager,
) : DownloadHandler {
    private val coroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /** 取流用的网络配置(代理等)与播放同源 */
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .applyAppNetwork()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private val _downloads = MutableStateFlow<Map<String, Pair<DownloadHandler.Download?, DownloadHandler.Download?>>>(emptyMap())

    // Audio / Video
    override val downloads: StateFlow<Map<String, Pair<DownloadHandler.Download?, DownloadHandler.Download?>>>
        get() = _downloads

    /** 下载页的实时条目:在途挂 STATE_DOWNLOADING(带字节/百分比),终态即摘除,让页面回落到文件/Room 事实 */
    private fun publishLive(
        videoId: String,
        download: DownloadHandler.Download?,
    ) {
        _downloads.update { current ->
            if (download == null) current - videoId else current + (videoId to (download to null))
        }
    }

    private fun publishProgress(
        videoId: String,
        downloaded: Long,
        total: Long,
    ) {
        publishLive(
            videoId,
            DownloadHandler.Download(
                state = DownloadHandler.State.STATE_DOWNLOADING,
                bytesDownloaded = downloaded,
                contentLength = total,
                percentDownloaded = if (total > 0) (downloaded * 100 / total).toInt().coerceIn(0, 100) else -1,
            ),
        )
    }

    /**
     * Per-track download state, keyed by videoId.
     *
     * This is a SECOND state, separate from `SongEntity.downloadState`, and the only one the
     * playlist-level UI reads: `LocalPlaylistViewModel.downloadFullPlaylistState` derives a
     * playlist's state purely from this map. It used to be initialised here and never written
     * again on Desktop, and because an empty map makes both `all { == DOWNLOADED }` and
     * `any { == DOWNLOADING }` false, every playlist resolved to STATE_NOT_DOWNLOADED — the
     * download button stayed on its idle icon for the whole transfer, with no error anywhere,
     * while the songs really did download through the per-song state.
     */
    private val _downloadTask = MutableStateFlow<Map<String, Int>>(emptyMap())
    override val downloadTask: StateFlow<Map<String, Int>> get() = _downloadTask

    /** Publishes [state] for [videoId], or drops the entry when [state] is null. */
    private fun publishDownloadTask(
        videoId: String,
        state: Int?,
    ) {
        _downloadTask.update { current ->
            if (state == null) current - videoId else current + (videoId to state)
        }
    }

    val downloadingVideoIds = MutableStateFlow<MutableSet<String>>(mutableSetOf())

    /** The download running for each song, so Pause all can stop it. */
    private val running = ConcurrentHashMap<String, Job>()

    /** 在途的半成品文件:取消/失败由任务自己清;启动清扫据此放过刚开始的任务 */
    private val partFiles = ConcurrentHashMap<String, File>()

    override suspend fun downloadTrack(
        videoId: String,
        title: String,
        thumbnail: String,
    ): Boolean {
        // 网易 MV 走 SharedViewModel.downloadMvFile(单文件 mp4 直存),不进音频管线
        if (videoId.startsWith(NETEASE_MV_MEDIA_ID_PREFIX)) return false
        val song = songRepository.getSongById(videoId).lastOrNull()
        // Every download path ends here, so this is where a broadcast already known to be live is
        // turned away. One not known yet is refused when its stream resolves.
        if (song?.isLive == true) {
            Logger.i(TAG, "$videoId is a live stream, not downloading")
            songRepository.updateDownloadState(videoId, DownloadState.STATE_NOT_DOWNLOADED)
            publishDownloadTask(videoId, null)
            return false
        }
        if (!hasEnoughDisk()) {
            Logger.w(TAG, "downloadTrack rejected: low disk for $videoId")
            return false
        }
        if (song != null) {
            // While Pause all holds, a new download waits with the rest until Resume.
            if (songRepository.getPendingDownloads(PendingDownloadEntity.PAUSED).isNotEmpty()) {
                songRepository.setPendingDownload(videoId, PendingDownloadEntity.PAUSED, title, thumbnail)
                songRepository.updateDownloadState(videoId, DownloadState.STATE_NOT_DOWNLOADED)
                publishDownloadTask(videoId, null)
                return false
            }
            // Its own job, so Pause all can stop this download without cancelling the caller, which
            // still waits for it: a caller queuing a playlist one song at a time keeps doing so. Started
            // only once registered, and everything it changes happens inside it, so a Pause all that
            // cancels it before it starts leaves nothing behind.
            val job =
                coroutineScope.launch(start = CoroutineStart.LAZY) {
                    downloadJob(song, title, thumbnail)
                }
            // One download per song: a second request for it (a playlist update and a tap) waits for the
            // first instead of writing the same file beside it, where Pause all could not reach it.
            val existing = running.putIfAbsent(videoId, job)
            if (existing != null) {
                job.cancel()
                existing.join()
                return true
            }
            // Off the list when the job itself ends, not when this caller stops waiting: a caller cancelled
            // meanwhile (its screen closed) leaves the download running, and Pause all must still see it.
            job.invokeOnCompletion { running.remove(videoId, job) }
            job.start()
            job.join()
        }
        return song != null
    }

    /** 一次音频下载的全过程(状态流转+批量通知记账);除取消外不向外抛异常 */
    private suspend fun downloadJob(
        song: SongEntity,
        title: String,
        thumbnail: String,
    ) {
        val videoId = song.videoId
        // Asked for again: no longer waiting for Retry.
        songRepository.clearPendingDownload(videoId)
        songRepository.updateDownloadState(
            videoId,
            DownloadState.STATE_DOWNLOADING,
        )
        publishDownloadTask(videoId, DownloadState.STATE_DOWNLOADING)
        publishLive(videoId, DownloadHandler.Download(state = DownloadHandler.State.STATE_DOWNLOADING))
        onDownloadStarted(videoId, title)
        var landed: File? = null
        var outcome = Outcome.FAILED
        try {
            val file = downloadAudioFile(song)
            landed = file
            songRepository.updateDownloadedFilePath(videoId, file.absolutePath)
            songRepository.updateDownloadState(
                videoId,
                DownloadState.STATE_DOWNLOADED,
            )
            publishDownloadTask(videoId, DownloadState.STATE_DOWNLOADED)
            outcome = Outcome.DONE
        } catch (e: CancellationException) {
            outcome = Outcome.STOPPED
            withContext(NonCancellable) {
                if (songRepository.getSongById(videoId).firstOrNull()?.downloadState == DownloadState.STATE_DOWNLOADED) {
                    // 取消到达前已经写完成:这次下载是完整的,不撤
                    outcome = Outcome.DONE
                } else {
                    // 已落盘但没写回(或只写了一半):行不是完成态,成品连同路径列一起撤掉,不留孤儿文件
                    landed?.delete()
                    songRepository.updateDownloadedFilePath(videoId, null)
                    songRepository.updateDownloadState(videoId, DownloadState.STATE_NOT_DOWNLOADED)
                    publishDownloadTask(videoId, null)
                }
            }
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "download failed for $videoId: ${e.message}")
            landed?.delete()
            songRepository.updateDownloadedFilePath(videoId, null)
            songRepository.updateDownloadState(
                videoId,
                DownloadState.STATE_NOT_DOWNLOADED,
            )
            publishDownloadTask(videoId, DownloadState.STATE_NOT_DOWNLOADED)
            songRepository.setPendingDownload(videoId, PendingDownloadEntity.FAILED, title, thumbnail)
        } finally {
            publishLive(videoId, null)
            when (outcome) {
                Outcome.DONE -> onDownloadFinished(videoId, title, succeeded = true)
                Outcome.STOPPED -> onDownloadStopped(videoId)
                Outcome.FAILED -> onDownloadFinished(videoId, title, succeeded = false)
            }
        }
    }

    /**
     * 文件式下载(对齐 Android):取流走同一条 `getStream(isDownloading = true)`——网易歌按
     * 「音频·下载」档位直传(非 VIP 由降级链兜底),YT 歌按档位折 itag。桌面没有 ffmpeg,
     * 不转码不打 tag:网易保持 mp3/flac 原样,YT 保持 itag 自带容器(Opus=webm,AAC=m4a)。
     *
     * 文件落 <downloads>/[主艺人/[专辑/]]<文件名>.<扩展名>(目录开关与文件名格式两个设置与
     * Android 同口径);先写 .part,写满再改名——中途取消/断电只留下会被清掉的半成品。
     */
    private suspend fun downloadAudioFile(song: SongEntity): File {
        val videoId = song.videoId
        val url =
            streamRepository
                .getStream(dataStoreManager, videoId, isDownloading = true, isVideo = false)
                .lastOrNull()
                ?: throw IOException("no stream for $videoId")
        val call = httpClient.newCall(Request.Builder().url(url).build())
        try {
            awaitResponse(call).use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $videoId")
                val body = response.body
                val input = BufferedInputStream(body.byteStream(), DOWNLOAD_BUFFER_SIZE)
                // 文件头先看一眼(定容器扩展名),再倒回去整流照抄
                input.mark(HEAD_BYTES)
                val head = ByteArray(HEAD_BYTES)
                val headLength = input.read(head)
                input.reset()
                val extension = audioExtension(itagOf(url), body.contentType()?.toString(), head, headLength)
                val target = audioTarget(song, extension)
                target.parentFile?.mkdirs()
                val part = File(target.path + PART_SUFFIX)
                partFiles[videoId] = part
                try {
                    part.outputStream().buffered().use { sink ->
                        val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
                        var downloaded = 0L
                        val total = body.contentLength()
                        var lastPublished = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            sink.write(buffer, 0, read)
                            downloaded += read
                            val now = System.nanoTime()
                            if (now - lastPublished >= PROGRESS_INTERVAL_NS) {
                                lastPublished = now
                                publishProgress(videoId, downloaded, total)
                            }
                        }
                    }
                    // 覆盖重下时同名旧文件还在:POSIX 下 rename 原子覆盖;不覆盖的平台先删再改名
                    if (!part.renameTo(target)) {
                        target.delete()
                        check(part.renameTo(target)) { "cannot move ${part.name} to ${target.name}" }
                    }
                    Logger.i(TAG, "downloaded $videoId -> ${target.name}")
                    return target
                } finally {
                    partFiles.remove(videoId)
                    if (part.exists()) part.delete()
                }
            }
        } catch (e: IOException) {
            // 取消引发的 IO 异常不是下载失败:协程已取消就把取消原样抛回
            coroutineContext.ensureActive()
            throw e
        }
    }

    /** enqueue + 取消联动:协程被取消即刻 call.cancel(),阻塞读随之抛 IOException(线程不遗留) */
    private suspend fun awaitResponse(call: Call): Response =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onResponse(
                        call: Call,
                        response: Response,
                    ) {
                        continuation.resumeWith(Result.success(response))
                    }

                    override fun onFailure(
                        call: Call,
                        e: IOException,
                    ) {
                        if (continuation.isActive) continuation.resumeWith(Result.failure(e))
                    }
                },
            )
        }

    private fun hasEnoughDisk(): Boolean =
        runCatching {
            File(getDownloadPath()).let { it.mkdirs(); it.usableSpace > MIN_FREE_BYTES }
        }.getOrDefault(true)

    private fun itagOf(url: String): Int? = ITAG_IN_URL.find(url)?.groupValues?.get(1)?.toIntOrNull()

    /** 容器扩展名:YT 看 itag;其余看文件头(fLaC)与 Content-Type,再按 MP3 帧同步兜底 */
    private fun audioExtension(
        itag: Int?,
        contentType: String?,
        head: ByteArray,
        headLength: Int,
    ): String {
        when (itag) {
            ITAG.AUDIO_OPUS_LOW, ITAG.AUDIO_OPUS_MEDIUM, ITAG.AUDIO_OPUS_HIGH -> return "webm"
            ITAG.AUDIO_AAC_LOW, ITAG.AUDIO_AAC_MEDIUM, ITAG.AUDIO_AAC_HIGH -> return "m4a"
        }
        if (headLength >= 4 && head[0] == 'f'.code.toByte() && head[1] == 'L'.code.toByte() &&
            head[2] == 'a'.code.toByte() && head[3] == 'C'.code.toByte()
        ) {
            return "flac"
        }
        val type = contentType?.substringBefore(';')?.trim()?.lowercase()
        return when {
            type?.contains("flac") == true -> "flac"
            type?.contains("mpeg") == true -> "mp3"
            type?.contains("webm") == true -> "webm"
            type?.contains("mp4") == true -> "m4a"
            type?.contains("ogg") == true -> "ogg"
            headLength >= 3 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte() -> "mp3"
            headLength >= 2 && head[0] == 0xFF.toByte() && (head[1].toInt() and 0xE0) == 0xE0 -> "mp3"
            else -> "mp3"
        }
    }

    /** 主艺人(艺人列表第一个);非法字符清理与空名兜底同 sanitizeFileName 口径 */
    private fun mainArtist(song: SongEntity): String? =
        song.artistName?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { sanitizeFileName(it, song.videoId) }

    /** 目录开关开=<downloads>/主艺人/[专辑](缺专辑/缺艺人回落上层),与 Android 的 Music/DuoMusic 同规则 */
    private suspend fun audioDir(song: SongEntity): File {
        val root = File(getDownloadPath())
        if (dataStoreManager.downloadArtistAlbumFolder.first() != DataStoreManager.TRUE) return root
        val artist = mainArtist(song) ?: return root
        val album = song.albumName?.takeIf { it.isNotBlank() }?.let { sanitizeFileName(it, song.videoId) }
        return if (album != null) File(root, "$artist/$album") else File(root, artist)
    }

    /** 文件名主干:三选格式(主艺人/标题,连接符 - 无空格) */
    private suspend fun audioFileStem(song: SongEntity): String {
        val artist = mainArtist(song)
        val title = sanitizeFileName(song.title, song.videoId)
        return when (dataStoreManager.downloadFileNameFormat.first()) {
            DataStoreManager.DOWNLOAD_FILE_NAME_TITLE_ONLY -> title
            DataStoreManager.DOWNLOAD_FILE_NAME_ARTIST_TITLE -> if (artist != null) "$artist-$title" else title
            else -> if (artist != null) "$title-$artist" else title
        }
    }

    /** 最终文件:同名冲突(路径已被别的歌登记,或磁盘上已有不属于本歌的同名文件)追加 videoId */
    private suspend fun audioTarget(
        song: SongEntity,
        extension: String,
    ): File {
        val wanted = File(audioDir(song), "${audioFileStem(song)}.$extension")
        val occupiedBy =
            runCatching { songRepository.getSongIdByDownloadedPath(wanted.absolutePath) }.getOrNull()
        val taken = (occupiedBy != null && occupiedBy != song.videoId) || (occupiedBy == null && wanted.exists())
        return if (taken) File(wanted.parentFile, "${audioFileStem(song)}-${song.videoId}.$extension") else wanted
    }

    /** 与 Android 转存端同口径:非法字符清理、控制字符滤除、尾部点号修剪、空名兜底、100 字符截断 */
    private fun sanitizeFileName(
        raw: String,
        fallback: String,
    ): String =
        raw
            .replace(Regex("[/|\\\\?*<\":>\\x00-\\x1f]"), "")
            .trimEnd('.')
            .take(100)
            .ifBlank { "download_$fallback" }

    /** 删完文件后收掉空掉的 主艺人/专辑 目录(根目录保留),与 Android 删除级联同规则 */
    private fun deleteEmptyDirsUp(file: File) {
        val root = File(getDownloadPath())
        var dir = file.parentFile
        while (dir != null && dir.toPath().startsWith(root.toPath()) && dir != root) {
            if (dir.list()?.isNotEmpty() == true || !dir.delete()) break
            dir = dir.parentFile
        }
    }

    /** Pause all presses so far: a Resume or Retry still going through its rows when one comes in pauses the rest. */
    @Volatile
    private var pauseCount = 0

    override suspend fun pauseAll() {
        pauseCount++
        running.keys.toList().forEach { pauseRunning(it) }
        // Still waiting in a Resume or Retry: paused with the rest (that loop then pauses each in turn).
        songRepository.getPendingDownloads(PendingDownloadEntity.QUEUED).forEach {
            songRepository.setPendingDownload(it.videoId, PendingDownloadEntity.PAUSED, it.title, it.thumbnail)
        }
    }

    /** 停掉一首在途下载并记为已暂停;取消前已下完的不动(Pause all 与单曲暂停共用) */
    private suspend fun pauseRunning(videoId: String) {
        val job = running[videoId] ?: return
        songRepository.setPendingDownload(videoId, PendingDownloadEntity.PAUSED)
        job.cancelAndJoin()
        // The download may have finished while the row above was written: then it stays, whole.
        if (songRepository.getSongById(videoId).first()?.downloadState == DownloadState.STATE_DOWNLOADED) {
            songRepository.clearPendingDownload(videoId)
            return
        }
        // The part written so far is dropped: Resume starts the song over.
        songRepository.updateDownloadState(videoId, DownloadState.STATE_NOT_DOWNLOADED)
        publishDownloadTask(videoId, null)
        onDownloadStopped(videoId)
    }

    override suspend fun resumeAll() = requeue(PendingDownloadEntity.PAUSED)

    override suspend fun retryFailed() = requeue(PendingDownloadEntity.FAILED)

    /**
     * Resume and Retry, one song at a time as a playlist is downloaded. The rows become QUEUED and
     * each leaves as its song starts (downloadTrack clears it), so quitting midway leaves the rest on
     * the list: the next start pauses them again.
     */
    private suspend fun requeue(reason: Int) {
        val pausesBefore = pauseCount
        // All of it in the downloads' own scope: a screen closed while the rows are written (its scope
        // cancelled) must not leave rows marked QUEUED that nothing hands over any more.
        coroutineScope.launch {
            val rows = songRepository.getPendingDownloads(reason)
            rows.forEach { songRepository.setPendingDownload(it.videoId, PendingDownloadEntity.QUEUED, it.title, it.thumbnail) }
            rows.forEach { row ->
                // Pause all came in while this ran (maybe before every row above was written): what it
                // has not started waits with the rest.
                if (pauseCount != pausesBefore) {
                    if (songRepository.getPendingDownloads(PendingDownloadEntity.QUEUED).any { it.videoId == row.videoId }) {
                        songRepository.setPendingDownload(row.videoId, PendingDownloadEntity.PAUSED, row.title, row.thumbnail)
                    }
                    return@forEach
                }
                // Only while still waiting: a song removed meanwhile (its row gone) or paused again by
                // Pause all (its row back to PAUSED) is not started from this old list.
                if (songRepository.getPendingDownloads(PendingDownloadEntity.QUEUED).none { it.videoId == row.videoId }) {
                    return@forEach
                }
                requeueRow(row)
            }
        }
    }

    /** 一首排队行起下载;被拒(歌没了/直播/磁盘不足)没真正起跑的,行清掉 */
    private suspend fun requeueRow(row: PendingDownloadEntity) {
        downloadTrack(row.videoId, row.title, row.thumbnail.orEmpty())
        if (songRepository.getPendingDownloads(PendingDownloadEntity.QUEUED).any { it.videoId == row.videoId }) {
            songRepository.clearPendingDownload(row.videoId)
        }
    }

    // ===== fork 下载管理页的入口(与 Android 同语义):批量三项委托到上面的 Pause all / Resume / Retry =====

    override fun pauseAllActiveDownloads() {
        coroutineScope.launch { pauseAll() }
    }

    override fun resumeAllPausedDownloads() {
        coroutineScope.launch { resumeAll() }
    }

    override suspend fun retryAllFailedDownloads(): Int {
        val failed = songRepository.getPendingDownloads(PendingDownloadEntity.FAILED).size
        retryFailed()
        return failed
    }

    override fun pauseDownload(videoId: String) {
        coroutineScope.launch { pauseRunning(videoId) }
    }

    override fun resumeDownload(videoId: String) {
        coroutineScope.launch {
            songRepository.getPendingDownloads(PendingDownloadEntity.PAUSED).firstOrNull { it.videoId == videoId }?.let {
                songRepository.setPendingDownload(videoId, PendingDownloadEntity.QUEUED, it.title, it.thumbnail)
                requeueRow(it)
            }
        }
    }

    override suspend fun retryDownload(videoId: String) {
        songRepository.getPendingDownloads(PendingDownloadEntity.FAILED).firstOrNull { it.videoId == videoId }?.let {
            songRepository.setPendingDownload(videoId, PendingDownloadEntity.QUEUED, it.title, it.thumbnail)
            requeueRow(it)
        }
    }

    private val batchLock = Any()
    private val activeDownloads = mutableSetOf<String>()
    private var batchCompleted = 0
    private var batchFailed = 0
    private var batchTotal = 0
    private var lastSongTitle = ""

    private fun onDownloadStarted(
        videoId: String,
        songTitle: String,
    ) = synchronized(batchLock) {
        val wasIdle = activeDownloads.isEmpty()
        activeDownloads += videoId
        Logger.d(TAG, "Download started: $videoId (active=${activeDownloads.size}, batchOpening=$wasIdle)")
        if (wasIdle) {
            batchCompleted = 0
            batchFailed = 0
            batchTotal = 0
            lastSongTitle = songTitle
            // Only one track is known at this point, so name it. If more join the batch, the
            // closing notification switches to a count.
            desktopNotificationManager.post(
                id = ACTIVE_DOWNLOAD_NOTIFICATION_ID,
                title = DOWNLOAD_STARTED_TITLE,
                message = songTitle,
            )
        }
        batchTotal++
    }

    /** A download stopped by Pause all: off the batch, counted neither as done nor as failed. 幂等:任务自己的收尾与 Pause all 都会调 */
    private fun onDownloadStopped(videoId: String) =
        synchronized(batchLock) {
            if (activeDownloads.remove(videoId)) batchTotal--
            if (activeDownloads.isEmpty()) desktopNotificationManager.dismiss(ACTIVE_DOWNLOAD_NOTIFICATION_ID)
        }

    private fun onDownloadFinished(
        videoId: String,
        songTitle: String,
        succeeded: Boolean,
    ) = synchronized(batchLock) {
        activeDownloads -= videoId
        lastSongTitle = songTitle
        if (succeeded) batchCompleted++ else batchFailed++
        if (activeDownloads.isEmpty()) {
            // Clear the "started" notification so the tray shows one line about this batch, not two.
            desktopNotificationManager.dismiss(ACTIVE_DOWNLOAD_NOTIFICATION_ID)
            // A single-track batch says which track — that is what the user was waiting on. Several
            // tracks can only be summarised, since one notification cannot list them all.
            val summary =
                when {
                    batchTotal == 1 -> lastSongTitle
                    batchCompleted == 0 -> "$batchFailed failed"
                    batchFailed == 0 -> "$batchCompleted songs downloaded"
                    else -> "$batchCompleted downloaded, $batchFailed failed"
                }
            desktopNotificationManager.post(
                id = DOWNLOAD_RESULT_NOTIFICATION_ID,
                title = if (batchCompleted == 0) DOWNLOAD_FAILED_TITLE else DOWNLOAD_FINISHED_TITLE,
                message = summary,
            )
        }
    }

    init {
        coroutineScope.launch {
            songRepository.getPendingDownloads(PendingDownloadEntity.QUEUED).forEach {
                songRepository.setPendingDownload(it.videoId, PendingDownloadEntity.PAUSED, it.title, it.thumbnail)
            }
            // Downloading when the app last quit: nothing runs it any more. Its part is dropped, as Pause
            // all drops it, and it waits for Resume (the playlist update skips a song still marked downloading).
            // 网易 MV 的在途残留不归这里:它由 SharedViewModel.downloadMvFile 直写,管理页按文件事实重下。
            songRepository.getDownloadingSongs().first().orEmpty()
                .filterNot { running.containsKey(it.videoId) || it.videoId.startsWith(NETEASE_MV_MEDIA_ID_PREFIX) }
                .forEach { song ->
                    songRepository.updateDownloadState(song.videoId, DownloadState.STATE_NOT_DOWNLOADED)
                    songRepository.setPendingDownload(song.videoId, PendingDownloadEntity.PAUSED, song.title, song.thumbnails)
                }
            // 上次进程被杀留下的半成品(没有在途任务认领的 .part)
            File(getDownloadPath())
                .walkTopDown()
                .filter { it.isFile && it.name.endsWith(PART_SUFFIX) && it !in partFiles.values }
                .forEach { it.delete() }
            adoptLegacyDownloads()
        }
    }

    /**
     * 旧管线遗留的下载(<downloads>/<videoId>.webm,状态=已下载但没有路径列):认领成文件式——
     * 写上路径列后,下载页/已下载判定/本地文件播放从此都按路径走,与 Android 同一套判定。
     */
    private suspend fun adoptLegacyDownloads() {
        runCatching {
            val root = File(getDownloadPath())
            songRepository.getDownloadActivitySongs().first().forEach { song ->
                if (song.downloadedFilePath != null || song.downloadState != DownloadState.STATE_DOWNLOADED) return@forEach
                val legacy =
                    root.listFiles()?.firstOrNull {
                        it.isFile && it.name.startsWith(song.videoId + ".") && it.length() > 0
                    } ?: return@forEach
                songRepository.updateDownloadedFilePath(song.videoId, legacy.absolutePath)
                Logger.i(TAG, "adopted legacy download ${legacy.name}")
            }
        }.onFailure { Logger.w(TAG, "legacy download adoption failed: ${it.message}") }
    }

    // ===== 桌面端没有视频下载管线(无音视频合并能力):视频任务保持不可用,视频文件列只服务网易 MV 直存的 mp4 =====

    override suspend fun downloadVideo(
        videoId: String,
        title: String,
        thumbnail: String,
    ): Boolean {
        // 桌面端无视频下载管线(旧版即无),保持不可用语义
        return false
    }

    override suspend fun removeAudioDownload(videoId: String) = removeDownload(videoId)

    override suspend fun removeVideoDownload(videoId: String) {
        val song = songRepository.getSongById(videoId).firstOrNull()
        song?.downloadedVideoFilePath?.let { File(it).delete() }
        songRepository.updateDownloadedVideoFilePath(videoId, null)
        // 音频文件也不在了,行回未下载,从管理页消失
        if (song?.downloadedFilePath?.let { File(it).exists() } != true) {
            songRepository.updateDownloadState(videoId, DownloadState.STATE_NOT_DOWNLOADED)
        }
    }

    override suspend fun isAudioFileDownloaded(videoId: String): Boolean {
        // 文件式判定(与 Android 同):Room 有音频文件路径且文件真的在
        val song = songRepository.getSongById(videoId).lastOrNull() ?: return false
        return song.downloadedFilePath?.let { File(it).exists() } == true
    }

    override suspend fun isVideoFileDownloaded(videoId: String): Boolean {
        val song = songRepository.getSongById(videoId).firstOrNull() ?: return false
        return song.downloadedVideoFilePath?.let { File(it).exists() } == true
    }

    override fun isAudioQueuedOrDownloading(videoId: String): Boolean =
        running.containsKey(videoId) ||
            _downloads.value[videoId]?.first?.state?.let {
                it == DownloadHandler.State.STATE_QUEUED ||
                    it == DownloadHandler.State.STATE_DOWNLOADING ||
                    it == DownloadHandler.State.STATE_RESTARTING ||
                    it == DownloadHandler.State.STATE_STOPPED
            } == true ||
            downloadTask.value[videoId] == DownloadState.STATE_DOWNLOADING ||
            downloadTask.value[videoId] == DownloadState.STATE_PREPARING

    override fun isVideoQueuedOrDownloading(videoId: String): Boolean = false

    // ===== Desktop download notifications =====
    //
    // Grouped per batch, the same way Android collapses every queued download into the single
    // foreground-service notification rather than one per track. One notification goes out when the
    // queue goes from idle to busy, and one summary replaces it when the queue drains.
    //
    // Progress cannot be tracked the way Android does: NotificationHandle only exposes dismiss(),
    // there is no update, and desktop notifications carry no progress bar. So the opening
    // notification says work started, and the closing one says how it went.

    /** 删除一首的全部下载(音频文件+网易 MV 的 mp4):在途任务先停,再删文件、清路径列、回未下载 */
    override suspend fun removeDownload(videoId: String) {
        // 在途任务先停:否则它会在删除之后把文件与完成态写回(文件"复活")
        running[videoId]?.cancelAndJoin()
        songRepository.clearPendingDownload(videoId)
        val song = songRepository.getSongById(videoId).firstOrNull()
        song?.downloadedFilePath?.let { File(it).delete() }
        song?.downloadedVideoFilePath?.let { File(it).delete() }
        // 旧管线遗留文件(尚未被认领的 <videoId>.*)
        File(getDownloadPath())
            .listFiles()
            ?.filter { it.isFile && it.name.startsWith(videoId + ".") }
            ?.forEach { it.delete() }
        songRepository.updateDownloadedFilePath(videoId, null)
        songRepository.updateDownloadedVideoFilePath(videoId, null)
        songRepository.updateDownloadState(
            videoId,
            DownloadState.STATE_NOT_DOWNLOADED,
        )
        publishDownloadTask(videoId, null)
        publishLive(videoId, null)
        song?.downloadedFilePath?.let { deleteEmptyDirsUp(File(it)) }
    }

    override suspend fun removeAllDownloads() {
        running.values.toList().forEach { it.cancelAndJoin() }
        songRepository.clearPendingDownloads()
        _downloadTask.value = emptyMap()
        songRepository.getDownloadActivitySongs().first().forEach { song ->
            song.downloadedFilePath?.let { File(it).delete() }
            song.downloadedVideoFilePath?.let { File(it).delete() }
            songRepository.updateDownloadedFilePath(song.videoId, null)
            songRepository.updateDownloadedVideoFilePath(song.videoId, null)
            songRepository.updateDownloadState(
                song.videoId,
                DownloadState.STATE_NOT_DOWNLOADED,
            )
        }
        // 旧管线遗留文件(未登记路径的)
        File(getDownloadPath())
            .walkTopDown()
            .filter { it.isFile }
            .forEach { it.delete() }
        File(getDownloadPath())
            .walkTopDown()
            .filter { it.isDirectory && it != File(getDownloadPath()) }
            .sortedByDescending { it.path.length }
            .forEach { it.delete() }
        _downloads.value = emptyMap()
    }
}

fun getDownloadPath(): String = DesktopStorage.dir("downloads").absolutePath
