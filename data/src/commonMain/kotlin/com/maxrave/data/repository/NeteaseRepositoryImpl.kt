package com.maxrave.data.repository

import DatabaseDao
import com.maxrave.domain.data.entities.NeteaseAccountEntity
import com.maxrave.domain.utils.toTrack
import com.maxrave.domain.data.entities.NeteaseSongInfoEntity
import com.maxrave.domain.data.entities.PlaylistEntity
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.common.NETEASE_PLAYLIST_PAGE_PREFIX
import com.maxrave.common.NETEASE_PLAYLIST_PAGE_SIZE
import com.maxrave.common.NETEASE_CLOUD_DISK_PAGE_SIZE
import com.maxrave.common.NETEASE_MV_MEDIA_ID_PREFIX
import com.maxrave.common.NETEASE_RADIO_SEARCH_RESULT_TYPE
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.home.BrowsePage
import com.maxrave.domain.data.model.home.Content
import com.maxrave.domain.data.model.home.HomeItem
import com.maxrave.domain.data.model.home.chart.Artists
import com.maxrave.domain.data.model.home.chart.Chart
import com.maxrave.domain.data.model.home.chart.ChartItemPlaylist
import com.maxrave.domain.data.model.browse.album.AlbumBrowse
import com.maxrave.domain.data.model.browse.artist.Albums
import com.maxrave.domain.data.model.browse.artist.ArtistBrowse
import com.maxrave.domain.data.model.browse.artist.Related
import com.maxrave.domain.data.model.browse.artist.ResultAlbum
import com.maxrave.domain.data.model.browse.artist.ResultRelated
import com.maxrave.domain.data.model.browse.artist.ResultSong
import com.maxrave.domain.data.model.browse.artist.Songs
import com.maxrave.domain.data.model.browse.artist.ResultPlaylist
import com.maxrave.domain.data.model.browse.artist.ResultSingle
import com.maxrave.domain.data.model.browse.artist.Singles
import com.maxrave.domain.data.model.mood.Mood
import com.maxrave.domain.data.model.mood.genre.GenreObject
import com.maxrave.domain.data.model.mood.MoodItem
import com.maxrave.domain.data.model.mood.MoodSection
import com.maxrave.domain.data.model.mood.moodmoments.Content as MoodContent
import com.maxrave.domain.data.model.mood.moodmoments.Item as MoodItemShelf
import com.maxrave.domain.data.model.mood.moodmoments.MoodsMomentObject
import com.maxrave.domain.data.model.searchResult.SearchSuggestions
import com.maxrave.domain.data.model.searchResult.albums.AlbumsResult
import com.maxrave.domain.data.model.searchResult.artists.ArtistsResult
import com.maxrave.domain.data.model.searchResult.playlists.PlaylistsResult
import com.maxrave.domain.data.model.searchResult.songs.Album
import com.maxrave.domain.data.model.searchResult.songs.Artist
import com.maxrave.domain.data.model.searchResult.songs.SongsResult
import com.maxrave.domain.data.model.searchResult.songs.Thumbnail
import com.maxrave.domain.data.model.searchResult.videos.VideosResult
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.HomeRepository
import com.maxrave.domain.data.model.radiobuilder.RadioBuilder
import com.maxrave.domain.data.model.radiobuilder.RadioSeed
import com.maxrave.domain.utils.Resource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.ExperimentalTime
import kotlin.time.TimeSource
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import com.maxrave.domain.source.MusicSource
import com.maxrave.logger.Logger
import com.maxrave.domain.source.MusicSourceProvider
import com.maxrave.domain.source.ProviderLyrics
import com.maxrave.domain.source.ProviderRadioSession
import com.maxrave.netease.NeteaseClient
import com.maxrave.netease.NeteaseConstants
import com.maxrave.netease.commentDelete
import com.maxrave.netease.commentFloor
import com.maxrave.netease.commentLike
import com.maxrave.netease.commentReply
import com.maxrave.netease.commentAdd
import com.maxrave.netease.NeteaseDjLikeInfo
import com.maxrave.netease.djProgramLikeInfo
import com.maxrave.netease.setDjProgramLiked
import com.maxrave.netease.createPlaylist
import com.maxrave.netease.songCommentsV2
import com.maxrave.netease.dailyRecommendPlaylists
import com.maxrave.netease.dailyRecommendSongs
import com.maxrave.netease.heartModeList
import com.maxrave.netease.likedPlaylistId
import com.maxrave.netease.highQualityPlaylists
import com.maxrave.netease.categoryPlaylists
import com.maxrave.netease.categoryPlaylistsPaged
import com.maxrave.netease.playlistCatalog
import com.maxrave.netease.updatePlaylistName
import com.maxrave.netease.updatePlaylistDescription
import com.maxrave.netease.updatePlaylistTags
import com.maxrave.netease.hotPlaylistTags
import com.maxrave.netease.updatePlaylistTrackOrder
import com.maxrave.netease.updatePlaylistCover
import com.maxrave.netease.highQualityPlaylistsPaged
import com.maxrave.netease.highQualityTags
import com.maxrave.netease.artistMvs
import com.maxrave.netease.mvDetail
import com.maxrave.netease.mvSub
import com.maxrave.netease.mvFirst
import com.maxrave.netease.mvSublist
import com.maxrave.netease.mvToplist
import com.maxrave.netease.personalizedMv
import com.maxrave.netease.likeSong
import com.maxrave.netease.lyric
import com.maxrave.netease.model.NeteaseAccount
import com.maxrave.netease.model.NeteaseAlbum
import com.maxrave.netease.model.NeteaseArtist
import com.maxrave.netease.model.NeteaseDjProgram
import com.maxrave.netease.model.NeteaseDjRadio
import com.maxrave.netease.model.NeteaseHighQualityTag
import com.maxrave.netease.model.NeteaseHotWord
import com.maxrave.netease.model.NeteaseMv
import com.maxrave.netease.model.NeteaseMvDetail
import com.maxrave.netease.model.NeteasePlaylist
import com.maxrave.netease.model.NeteasePodcastCategory
import com.maxrave.netease.model.NeteaseQuality
import com.maxrave.netease.model.NeteaseSong
import com.maxrave.netease.personalRadio
import com.maxrave.netease.similarSongs
import com.maxrave.netease.scrobble
import com.maxrave.netease.songComments
import com.maxrave.netease.NeteaseLyricsConverter
import com.maxrave.netease.searchAlbums
import com.maxrave.netease.albumDetail
import com.maxrave.netease.artistDetail
import com.maxrave.netease.artistSongs
import com.maxrave.netease.artistAlbums
import com.maxrave.netease.artistDynamic
import com.maxrave.netease.artistFollowerCount
import com.maxrave.netease.similarArtists
import com.maxrave.netease.topArtists
import com.maxrave.netease.newAlbums
import com.maxrave.netease.newSongsExpress
import com.maxrave.netease.playRecord
import com.maxrave.netease.radioTrash
import com.maxrave.netease.subscribeArtist
import com.maxrave.netease.subscribedArtists
import com.maxrave.netease.songRedCount
import com.maxrave.netease.userStaredAlbums
import com.maxrave.netease.personalizedNewSongs
import com.maxrave.netease.cloudDiskFiles
import com.maxrave.netease.uploadToCloudDisk
import com.maxrave.netease.deleteCloudDiskSong
import com.maxrave.netease.matchCloudDiskSong
import com.maxrave.netease.playlistDetail
import com.maxrave.netease.NeteaseAntiCheatSource
import com.maxrave.netease.playlistTracksViaDetail
import com.maxrave.netease.songDetail
import com.maxrave.netease.userLikedSongIds
import com.maxrave.netease.removeFromPlaylist
import com.maxrave.netease.addToPlaylist
import com.maxrave.netease.subscribeAlbum
import com.maxrave.netease.subscribePlaylist
import com.maxrave.netease.deletePlaylist
import com.maxrave.netease.djRadioDetail
import com.maxrave.netease.djProgramDetail
import com.maxrave.netease.djRadioPrograms
import com.maxrave.netease.djRadioToplist
import com.maxrave.netease.djProgramToplist
import com.maxrave.netease.djRadiosByCategory
import com.maxrave.netease.personalizedDjRadios
import com.maxrave.netease.podcastCategories
import com.maxrave.netease.radarPlaylists
import com.maxrave.netease.recommendDjRadios
import com.maxrave.netease.recommendPodcastPrograms
import com.maxrave.netease.searchArtists
import com.maxrave.netease.searchDjRadios
import com.maxrave.netease.searchHot
import com.maxrave.netease.searchMvs
import com.maxrave.netease.searchPlaylists
import com.maxrave.netease.searchSongs
import com.maxrave.netease.searchSuggest
import com.maxrave.netease.songUrl
import com.maxrave.netease.subDjRadio
import com.maxrave.netease.toplistPlaylists
import com.maxrave.netease.userDjRadios
import com.maxrave.netease.NeteaseNotLoggedInException
import com.maxrave.netease.userPlaylists
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** 评论列表页(播放页评论弹窗):items + hasMore + 下一页 cursor(v2 服务端算好,直接透传) */
data class NeteaseCommentListPage(
    val items: List<NeteaseSongInfoEntity.HotComment>,
    val hasMore: Boolean,
    val nextCursor: String?,
    /** 服务端总数(v2 data.totalCount);节目线程与歌曲线程数不同,UI 用它刷新标题 */
    val totalCount: Int? = null,
)

/** 收藏的 MV 分页页:hasMore=还有下一页;totalCount=服务端收藏总数(头部计数用真总数) */
data class NeteaseMvSublistPage(
    val mvs: List<Track>,
    val hasMore: Boolean,
    val totalCount: Int,
)

/**
 * [NeteaseRepositoryImpl.updateNeteasePlaylistInfo] 的逐项落定:true=该项已通过
 * 写后回读对账(业务码 200 且云端详情映到新值,本地可按新值回写)。调用方把
 * "请求了但 false"的项读作该项失败;[firstFailure]=首个非取消异常(全败时用于
 * 405/网络文案分流)。
 *
 * [readbackConfirmed]=false 表示回读通道两连败:业务码只能证明写已达服务端,
 * 不能证明落地——调用方不得据此报"已保存"(2026-10-11 CR P2 二轮)。
 */
data class NeteasePlaylistInfoUpdateResult(
    val nameUpdated: Boolean = false,
    val descriptionUpdated: Boolean = false,
    val tagsUpdated: Boolean = false,
    val firstFailure: Throwable? = null,
    val readbackConfirmed: Boolean = true,
)

/**
 * 网易云音源适配层:把 NeteaseClient 的 DTO "整形成 YTM 形状"的 domain 实体,实现统一
 * 契约 [MusicSourceProvider]。Cookie 持久化在 DataStoreManager,client 通过钩子读写。
 *
 * ID 约定:SongEntity.videoId = 网易歌曲数字 ID 原文;PlaylistEntity.id = 歌单数字 ID 原文;
 * 区分来源一律查 [SongEntity.source] / [PlaylistEntity.source](方案B,不用前缀)。
 */
class NeteaseRepositoryImpl(
    private val dataStoreManager: DataStoreManager,
    private val dao: DatabaseDao,
) : MusicSourceProvider,
    HomeRepository {
    /** Browse pages are a YTM-only concept (generic browse endpoints); NetEase has no equivalent. */
    override fun getBrowsePage(
        browseId: String,
        params: String?,
        songString: String,
    ): Flow<Resource<BrowsePage>> = flow { emit(Resource.Error<BrowsePage>("Browse pages are not available on NetEase")) }

    override val source: MusicSource = MusicSource.NETEASE

    /**
     * 会话级"已知不可播"网易歌曲 id:建队列时从行的 isAvailable=false 快照播种,
     * 播放失败被探针/队列旁证实证后追加,STATE_READY 播放成功则摘除。
     * [getStreamInfo] 对这些歌只试所选档位一档——灰歌每档都"成功但无 url",
     * 逐档走完降级链是 3-5 次串行往返的纯浪费;单档仍保留"服务端实时确认"语义,
     * 版权恢复的歌这一档就能拿到 url 正常播,不会被旧快照冤枉。
     * 误命中的代价有限:可播的歌单档也能拿到 url(服务端按权益回落),失败再走
     * 错误路径的探针分流,结论不因此变错。
     */
    private val knownUnavailableMutex = Mutex()
    private val knownUnavailableState = kotlinx.coroutines.flow.MutableStateFlow<Set<Long>>(emptySet())

    /** 建队列(setQueueData)时整体重播种;会话内实证死亡的 id 由 mark* 维护 */
    suspend fun resetKnownUnavailableNeteaseIds(tracks: List<Track>) {
        knownUnavailableMutex.withLock {
            knownUnavailableState.value =
                buildSet {
                    tracks.forEach { track ->
                        val id = track.videoId.toLongOrNull()
                        if (id != null && !track.isAvailable) add(id)
                    }
                }
        }
    }

    suspend fun markNeteaseSongUnavailable(songId: Long) {
        knownUnavailableMutex.withLock { knownUnavailableState.value = knownUnavailableState.value + songId }
    }

    suspend fun markNeteaseSongPlayable(songId: Long) {
        knownUnavailableMutex.withLock { knownUnavailableState.value = knownUnavailableState.value - songId }
    }

    /** 非阻塞快照读(StateFlow.value 线程安全),供 resolver 装载线程判定确定性失败 */
    fun isKnownUnavailableNetease(songId: Long): Boolean = songId in knownUnavailableState.value

    /**
     * 排行榜去重缓存:feed 的"排行榜"行与图表区块共用同一份榜单数据
     * (原本两个槽各打一次接口)。Mutex 保证并发下的第一对请求只发一次网络;
     * 10 分钟 TTL,榜单按天更新,会话内刷新也能拿到新数据。
     */
    private val toplistMutex = Mutex()
    private var toplistCache: Pair<List<NeteasePlaylist>, kotlin.time.TimeMark>? = null

    @OptIn(ExperimentalTime::class)
    private suspend fun toplistCached(): List<NeteasePlaylist>? =
        toplistMutex.withLock {
            toplistCache?.let { (list, mark) ->
                if (mark.elapsedNow() < 10.minutes) return list
            }
            client.toplistPlaylists().getOrNull()?.also { list ->
                toplistCache = list to TimeSource.Monotonic.markNow()
            }
        }

    /**
     * 空态分类卡封面:该分类最热一张歌单的封面。三级获取:
     * 1. 进程内存缓存(含失败标记);
     * 2. DataStore 持久缓存(与 YT 共用 [DataStoreManager.moodArtworkCache],键空间不相交:
     *    YT=browse params 串,网易=分类名;7 天 TTL);
     * 3. 受频控保护的网络回填——网易 /playlist/list 有 405 频控,裸逐卡请求会把 tag 页的
     *    同接口请求打挂(实测),所以必须:串行+锁内 delay 限速、会话预算、失败熔断
     *    (任一请求异常/无数据即停,保证 tag 页永远优先活下来)。
     * 持久缓存让请求"一分类一周最多一次",跨会话累积,几天正常使用即全页有图。
     */
    private val artworkMutex = Mutex()
    private val artworkCache = mutableMapOf<String, String?>()
    private var artworkBudget = 25
    private var artworkTripped = false
    private var persistedArtwork: Map<String, NeteaseMoodArtwork>? = null

    private suspend fun categoryArtworkCached(params: String): String? =
        artworkMutex.withLock {
            artworkCache[params]?.let { return it } // 双检:排队期间可能已被填上
            persistedArtwork ?: readPersistedArtwork().also { persistedArtwork = it }
            persistedArtwork?.get(params)?.takeIf { !it.isStale() }?.let {
                artworkCache[params] = it.url
                return it.url // 持久缓存命中:零请求
            }
            if (artworkTripped || artworkBudget <= 0) return null
            artworkBudget--
            delay(400) // 锁内限速:请求天然串行,间隔拉开频控窗口
            val result = client.categoryPlaylists(cat = params, limit = 1).getOrNull()
            val cover = result?.playlists?.firstOrNull()?.coverUrl
            if (result == null || cover == null) artworkTripped = true
            artworkCache[params] = cover
            if (cover != null) {
                val map =
                    (persistedArtwork ?: emptyMap()) +
                        (params to NeteaseMoodArtwork(cover, Clock.System.now().toEpochMilliseconds()))
                persistedArtwork = map
                runCatching { dataStoreManager.setMoodArtworkCache(artworkJson.encodeToString(map)) }
            }
            cover
        }

    private suspend fun readPersistedArtwork(): Map<String, NeteaseMoodArtwork> =
        dataStoreManager.moodArtworkCache
            .first()
            ?.let { runCatching { artworkJson.decodeFromString<Map<String, NeteaseMoodArtwork>>(it) }.getOrNull() }
            .orEmpty()

    /** tag 页数据到手后回填该分类封面(首张歌单封面,零额外请求);写穿内存与持久两层 */
    private suspend fun rememberTagArtwork(
        tag: String,
        coverUrl: String?,
    ) {
        if (coverUrl == null) return
        artworkMutex.withLock {
            artworkCache[tag] = coverUrl
            val map =
                (persistedArtwork ?: emptyMap()) +
                    (tag to NeteaseMoodArtwork(coverUrl, Clock.System.now().toEpochMilliseconds()))
            persistedArtwork = map
            runCatching { dataStoreManager.setMoodArtworkCache(artworkJson.encodeToString(map)) }
        }
    }


    /** 付费节目试听事件(songId):UI 层收集发"需单独购买"toast。同节目会话内只发一次
     *  (预缓存/主路/切档会多次走取流,不去重 toast 会连弹顶掉自己) */
    private val _trialToastFlow = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 8)
    val trialToastFlow: kotlinx.coroutines.flow.SharedFlow<String> = _trialToastFlow
    private val trialToastShown = mutableSetOf<String>()

    private companion object {
        const val TAG = "NeteaseRepo"
        const val NETEASE_SEARCH_PAGE_SIZE = 30
        const val NETEASE_SEARCH_OFFSET_PREFIX = "offset:"

        /** 付费内容占位试听文件的 size 上限(实测 26576B,全库同一 md5;真实音频≥128k 下 8s 就超 128KB) */
        const val TRIAL_SNIPPET_MAX_BYTES = 100_000L
    }

    private val json = Json { ignoreUnknownKeys = true }

    val client =
        NeteaseClient(
            cookieProvider = { loadPersistedCookies() },
            cookieSaver = { cookies -> persistCookies(cookies) },
        )

    /** 平台反作弊 token 来源注入(Android 宿主启动时装 WatchmanTokenSource;jvm/ios 不装=纯 eapi) */
    fun installAntiCheatSource(source: NeteaseAntiCheatSource?) {
        client.antiCheatSource = source
    }

    override val isLoggedIn: Flow<Boolean> =
        dataStoreManager.neteaseCookie.map { it.isNotEmpty() && it != "{}" && it.contains("MUSIC_U") }

    /**
     * 账户表自愈:cookie 在 DataStore、netease_account 表却没有对应行(典型成因:开发期
     * 清数据库只清了 Room 不清 DataStore)——账户管理页会显示"无账户"但功能又是登录态。
     * 拉一次账号摘要把行补回去;cookie 失效则不补,由正式登录流程重建。
     */
    suspend fun repairAccountRowIfMissing() {
        val cookies = loadPersistedCookies()
        if (!client.hasLoginCookie(cookies)) return
        val accounts = dao.getAllNeteaseAccount()
        if (accounts.isNotEmpty()) return
        val account = client.getAccountStatus().getOrNull() ?: return
        dao.insertNeteaseAccount(
            NeteaseAccountEntity(
                userId = account.userId,
                nickname = account.nickname ?: "NetEase user",
                avatarUrl = account.avatarUrl ?: "",
                cookies = json.encodeToString(cookies),
                isUsed = true,
            ),
        )
        dataStoreManager.setNeteaseAccountName(account.nickname ?: "NetEase user")
        dataStoreManager.setNeteaseAccountThumbUrl(account.avatarUrl ?: "")
        Logger.w(TAG, "repaired missing netease_account row for ${account.userId}")
    }

    val accountName: Flow<String> = dataStoreManager.neteaseAccountName
    val accountThumbUrl: Flow<String> = dataStoreManager.neteaseAccountThumbUrl

    // ---------------------------------------------------------------- login session

    /** 任意登录方式拿到 cookie 后走这里:校验 + 落盘 + 缓存账号摘要 */
    suspend fun saveLoginCookies(cookies: Map<String, String>): Result<NeteaseAccount> {
        val withUser = cookies.filterValues { it.isNotBlank() }
        Logger.d(TAG, "saveLoginCookies: keys=${withUser.keys} hasMusicU=${client.hasLoginCookie(withUser)}")
        if (!client.hasLoginCookie(withUser)) {
            return Result.failure(IllegalArgumentException("cookie 缺少 MUSIC_U"))
        }
        client.seedCookies(withUser) // 先只进内存会话,验证通过才落盘
        Logger.d(TAG, "saveLoginCookies: seeded, verifying account…")
        return client.getAccountStatus().mapCatching { account ->
            Logger.d(TAG, "saveLoginCookies: account=$account")
            val valid =
                account ?: throw IllegalStateException("MUSIC_U 无效或已过期")
            persistCookies(withUser)
            dataStoreManager.setNeteaseAccountName(valid.nickname ?: "NetEase user")
            dataStoreManager.setNeteaseAccountThumbUrl(valid.avatarUrl ?: "")
            // 多账户:按 userId 入表并标记当前使用(GoogleAccountEntity 同构)
            dao.getAllNeteaseAccount().forEach { dao.updateNeteaseAccountUsed(false, it.userId) }
            dao.insertNeteaseAccount(
                NeteaseAccountEntity(
                    userId = valid.userId,
                    nickname = valid.nickname ?: "NetEase user",
                    avatarUrl = valid.avatarUrl ?: "",
                    cookies = json.encodeToString(withUser),
                    isUsed = true,
                ),
            )
            valid
        }.onFailure {
            // 校验失败则清掉,不留半登录态
            Logger.e(TAG, "saveLoginCookies failed", it)
            logout()
        }
    }


    private suspend fun loadPersistedCookies(): Map<String, String> =
        runCatching {
            json.decodeFromString<Map<String, String>>(dataStoreManager.neteaseCookie.first())
        }.getOrDefault(emptyMap())

    suspend fun logout() {
        client.logout()
        dataStoreManager.setNeteaseCookie("")
        dataStoreManager.setNeteaseAccountName("")
        dataStoreManager.setNeteaseAccountThumbUrl("")
        dao.deleteAllNeteaseAccount()
    }

    private suspend fun persistCookies(cookies: Map<String, String>) {
        if (cookies.isEmpty()) {
            dataStoreManager.setNeteaseCookie("")
            return
        }
        // NonCancellable:登录收尾协程若被取消,写盘也必须完成(现场日志显示挂起发生在
        // 这条链路上,取消风暴下最稳妥的是不让 DataStore 写入参与取消)
        withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
            dataStoreManager.setNeteaseCookie(json.encodeToString(cookies))
        }
    }

    // ---------------------------------------------------------------- 多账户(YTM 同构)

    fun getNeteaseAccounts(): Flow<List<NeteaseAccountEntity>> =
        flow {
            emit(dao.getAllNeteaseAccount())
        }.flowOn(Dispatchers.IO)

    /** 访客模式:清当前会话但保留账户表(区别于 logout 清光),随时可点回账户切换回来 */
    suspend fun useGuest() {
        client.logout()
        dataStoreManager.setNeteaseCookie("")
        dataStoreManager.setNeteaseAccountName("")
        dataStoreManager.setNeteaseAccountThumbUrl("")
        dao.getAllNeteaseAccount().forEach { dao.updateNeteaseAccountUsed(isUsed = false, userId = it.userId) }
    }

    /** 切换账户:换 DataStore cookie + 内存会话 + 账户名/头像 */
    suspend fun setUsedNeteaseAccount(userId: Long) {
        val accounts = dao.getAllNeteaseAccount()
        val target = accounts.firstOrNull { it.userId == userId } ?: return
        accounts.forEach { dao.updateNeteaseAccountUsed(isUsed = it.userId == userId, userId = it.userId) }
        dataStoreManager.setNeteaseCookie(target.cookies)
        dataStoreManager.setNeteaseAccountName(target.nickname)
        dataStoreManager.setNeteaseAccountThumbUrl(target.avatarUrl)
        runCatching { json.decodeFromString<Map<String, String>>(target.cookies) }
            .getOrDefault(emptyMap())
            .let { client.seedCookies(it) }
    }

    // ---------------------------------------------------------------- MusicSourceProvider

    override suspend fun searchSongs(
        query: String,
        limit: Int,
        offset: Int,
    ): Result<List<SongEntity>> =
        client.searchSongs(query, limit, offset).map { result ->
            result.items.map(NeteaseSong::toSongEntity)
        }

    override suspend fun getStreamUrl(
        songId: String,
        isDownload: Boolean,
    ): Result<String?> = getStreamInfo(songId, isDownload).map { it?.url }

    /** 取流附带格式(mimeType/level),供播放页 codec 徽章与 NewFormat 缓存使用 */
    suspend fun getStreamInfo(
        songId: String,
        isDownload: Boolean,
    ): Result<NeteaseStreamInfo?> {
        val id = songId.toLongOrNull() ?: return Result.failure(IllegalArgumentException("netease songId 非数字: $songId"))
        // 文件式下载(2026-10):下载档位与在线音质同为网易 8 档 key 直传(2026-10-01 对齐
        // 在线选项;FALLBACK 降级链兜底非 VIP);在线播放仍读 neteaseQuality 不变
        val wanted: NeteaseQuality =
            if (isDownload) {
                val levelName = dataStoreManager.audioDownloadQuality.first()
                NeteaseQuality.entries.firstOrNull { it.name == levelName } ?: NeteaseQuality.EXHIGH
            } else {
                val levelName = dataStoreManager.neteaseQuality.first()
                NeteaseQuality.entries.firstOrNull { it.name == levelName } ?: NeteaseQuality.EXHIGH
            }
        // 会话内已知不可播(队列标灰快照/探针实证)只试所选档位一档,保住"问过服务端"的
        // 实时性:版权恢复的歌这一档就返回 url 正常播,过期快照不会冤枉跳歌
        val knownUnavailable = id in knownUnavailableState.value
        // 从所选档位向下走降级链;只剩试听(freeTrialInfo)视为不可完整播放 → null,
        // 由调用方按 neteaseUnavailableAction 设置决定后续动作(跳过/暂停/回退 YT)。
        val order =
            if (knownUnavailable) {
                listOf(wanted)
            } else {
                NeteaseQuality.FALLBACK_ORDER.dropWhile { it != wanted }
            }
        // 请求失败(网络抖动/网易频控)≠灰歌:带增量退避重试(NeriPlayer 同款语义),别把可恢复
        // 的瞬时失败一次性判成"不可播放"。灰歌(响应成功但无 url/全试听)不进重试分支。
        var retriesLeft = 2
        chainLoop@ while (true) {
            for (level in order) {
                val result = client.songUrl(id, level).getOrNull()
                if (result == null) {
                    if (retriesLeft > 0) {
                        val backoffMs = 1500L * (3 - retriesLeft)
                        retriesLeft--
                        Logger.w(TAG, "songUrl request failed ($songId @${level.key}), retry in ${backoffMs}ms ($retriesLeft left)")
                        delay(backoffMs)
                        continue@chainLoop
                    }
                    return Result.success(null)
                }
                val url = result.url
                // 档位判定留痕(用户问"设置了 Hi-Res 为何下到 mp3"):命中档/类型/码率一眼可见
                Logger.w(TAG, "songUrl $songId want=${wanted.key} try=${level.key} level=${result.level} type=${result.mimeType} br=${result.bitrate} trial=${result.freeTrialInfo != null}")
                if (!url.isNullOrEmpty() && result.freeTrialInfo == null) {
                    // 付费 dj 节目/短剧的"占位试听":code 200 + 有效 url + freeTrialInfo=null,
                    // 但文件只有 26KB(320k 下≈0.7s,全库同一 md5 占位;实测 2026-09-28)——
                    // privilege 层看不出(mainSong.fee=0),唯一信号就是 size。真实音频在
                    // ≥128kbps 下不可能 <100KB(8s interlude≥128KB),阈值双向留量。
                    // 付费 dj 节目/短剧的"占位试听":code 200 + 有效 url + freeTrialInfo=null,
                    // 但文件只有 26KB(320k 下≈0.7s,全库同一 md5 占位;实测 2026-09-28)——
                    // privilege 层看不出(mainSong.fee=0),唯一信号就是 size。
                    // 2026-09-29 用户定案:付费≠无版权,**不走灰歌三档**(跳过/暂停/YT 兜底)、
                    // 不标记注册表——正常返回占位 URL 播完(≈1s)自然切下一首,同时发 trial 事件
                    // 给 UI 层 toast"需单独购买"。行置灰/锁形角标仍在(节目层 paid 判定)。
                    val snippetSize = result.sizeBytes
                    if (snippetSize != null && snippetSize < TRIAL_SNIPPET_MAX_BYTES) {
                        Logger.w(TAG, "trial snippet detected ($songId @${level.key} size=$snippetSize), serving trial + toast")
                        if (trialToastShown.add(songId)) {
                            _trialToastFlow.tryEmit(songId)
                        }
                        return Result.success(
                            NeteaseStreamInfo(
                                url = url.replaceFirst("http://", "https://"),
                                mimeType = result.mimeType,
                                level = level.key,
                                bitrate = result.bitrate,
                            ),
                        )
                    }
                    // CDN 签发的链接是 http://,Android 默认禁明文流量(ExoPlayer 报 Source error),
                    // music.126.net 的 CDN 支持 https,统一升级
                    return Result.success(
                        NeteaseStreamInfo(
                            url = url.replaceFirst("http://", "https://"),
                            mimeType = result.mimeType,
                            level = level.key,
                            bitrate = result.bitrate,
                        ),
                    )
                }
            }
            return Result.success(null)
        }
    }

    /**
     * 网易歌可播性探针(播放失败的分流判定):读 songDetail 的 privilege 版权态 + song.fee。
     * 返回 null=请求失败(网络断/频控),调用方按普通播放错误处理,别误跳歌;
     * NO_COPYRIGHT=灰歌;PAYWALLED=VIP 专属/需购专辑(非会员同样取不到完整流)。
     * PLAYABLE=服务端认为可播,取流失败大概率是瞬时的,走既有错误路径。
     */
    suspend fun probeNeteasePlayable(songId: String): NeteasePlayability? {
        val id = songId.toLongOrNull() ?: return null
        val song = client.songDetail(listOf(id)).getOrNull()?.firstOrNull() ?: return null
        return when {
            song.hasCopyright == false -> NeteasePlayability.NO_COPYRIGHT
            song.fee == 1 || song.fee == 4 -> NeteasePlayability.PAYWALLED
            else -> NeteasePlayability.PLAYABLE
        }
    }

    override suspend fun getLyrics(songId: String): Result<ProviderLyrics?> {
        val id = songId.toLongOrNull() ?: return Result.failure(IllegalArgumentException("netease songId 非数字: $songId"))
        return client.lyric(id).map {
            ProviderLyrics(
                plain = it.lrc,
                wordTimed = it.yrc,
                translated = it.translated,
                romanized = it.romanized,
            )
        }
    }

    /** 网易官方歌词包:原文(yrc 逐字→words 内嵌 <MM:SS.mm> 标记/lrc 行级)+官方中文翻译+官方罗马音。
     *  罗马音(romalrc)与翻译同为行级、与原文同源时间轴;缺失时为 null,渲染端回退本地罗马音引擎。
     *  原文/翻译任一存在即成功;全空(冷门歌无歌词)返回 failure 走 LRCLIB 兜底。 */
    suspend fun getNeteaseLyricsData(songId: String): Result<Triple<com.maxrave.domain.data.model.metadata.Lyrics, com.maxrave.domain.data.model.metadata.Lyrics?, com.maxrave.domain.data.model.metadata.Lyrics?>> =
        runCatching {
            val id = songId.toLongOrNull() ?: error("netease songId 非数字: $songId")
            val raw = client.lyric(id).getOrNull() ?: error("歌词请求失败: $songId")
            // 优先 yrc(逐字);Word 只带 charCount,逐字文字由整行 text 按 charCount 切片
            val content = raw.yrc ?: raw.lrc ?: error("网易无歌词: $songId")
            val original = NeteaseLyricsConverter.parseAuto(content)
            check(original.isNotEmpty()) { "网易无歌词: $songId" }
            val hasYrc = NeteaseLyricsConverter.isYrc(content)
            val lyrics =
                com.maxrave.domain.data.model.metadata.Lyrics(
                    lines =
                        original.map { line ->
                            com.maxrave.domain.data.model.metadata.Line(
                                endTimeMs = line.endMs.toString(),
                                startTimeMs = line.startMs.toString(),
                                // 渲染端的逐字卡拉OK吃的是 words 内嵌 <MM:SS.mm> 时间戳标记
                                // (RichSyncParser,RICH_SYNCED)——syllables 无人消费,别再喂错
                                words = if (hasYrc) toRichSyncWords(line) else line.text,
                            )
                        },
                    // UI 判断用大写字符串(RICH_SYNCED/LINE_SYNCED),小写会退回行级渲染
                    syncType = if (hasYrc) "RICH_SYNCED" else "LINE_SYNCED",
                )
            fun lineLevelLyrics(raw_: String?) =
                raw_?.let { NeteaseLyricsConverter.parseAuto(it) }?.takeIf { it.isNotEmpty() }
                    ?.let { lines ->
                        com.maxrave.domain.data.model.metadata.Lyrics(
                            lines =
                                lines.map { line ->
                                    com.maxrave.domain.data.model.metadata.Line(
                                        endTimeMs = line.endMs.toString(),
                                        startTimeMs = line.startMs.toString(),
                                        words = line.text,
                                    )
                                },
                            syncType = "LINE_SYNCED",
                        )
                    }
            val translated = lineLevelLyrics(raw.translated)
            val romanized = lineLevelLyrics(raw.romanized)
            Triple(lyrics, translated, romanized)
        }

    /** yrc 行 → 渲染端 rich-sync 格式:每个词前内嵌 <MM:SS.mm> 起始标记。
     *  词文字由整行 text 按 Word.charCount 顺序切片;String.format KMP 不存在,手动补零。 */
    private fun toRichSyncWords(line: com.maxrave.netease.model.NeteaseLyricLine): String {
        if (line.words.isEmpty()) return line.text
        val sb = StringBuilder()
        var index = 0
        line.words.forEach { word ->
            val end = (index + word.charCount).coerceAtMost(line.text.length)
            if (end > index) {
                val minutes = word.startMs / 60000
                val seconds = (word.startMs % 60000) / 1000
                val centis = (word.startMs % 1000) / 10
                sb.append('<')
                    .append(minutes.toString().padStart(2, '0')).append(':')
                    .append(seconds.toString().padStart(2, '0')).append('.')
                    .append(centis.toString().padStart(2, '0'))
                    .append('>')
                sb.append(line.text.substring(index, end))
                index = end
            }
        }
        return sb.toString()
    }

    /** 行级懒加载用的行内容缓存条目 */
    private class RowCache<T> {
        var value: T? = null
        var mark: kotlin.time.TimeMark? = null

        @OptIn(kotlin.time.ExperimentalTime::class)
        fun get(force: Boolean): T? {
            val m = mark ?: return null
            return value?.takeIf { !force && m.elapsedNow() < 10.minutes }
        }

        fun set(v: T) {
            value = v
            mark = TimeSource.Monotonic.markNow()
        }
    }

    private val dailyRowCache = RowCache<HomeItem>()
    private val radarSongsRowCache = RowCache<HomeItem>()
    private val radarListsRowCache = RowCache<HomeItem>()
    private val hqRowCache = RowCache<HomeItem>()
    private val newSongsRowCache = RowCache<HomeItem>()
    private val topArtistsCache = RowCache<ArrayList<ArtistsResult>>()
    private val subArtistsCache = RowCache<ArrayList<ArtistsResult>>()
    private val starredAlbumsCache = RowCache<ArrayList<AlbumsResult>>()

    /** 每日推荐歌单行(滤雷达歌单防重复);null=无内容或失败,行隐藏/可重试 */
    suspend fun getDailyPlaylistsRow(force: Boolean = false): HomeItem? {
        dailyRowCache.get(force)?.let { return it }
        val radarIds =
            setOf(NeteaseConstants.RADAR_PRIVATE_PLAYLIST_ID) + NeteaseConstants.RADAR_PLAYLISTS.map { it.first }
        val list =
            client.dailyRecommendPlaylists().getOrNull()
                ?.filter { it.id !in radarIds }
                .orEmpty()
        return list.toPlaylistHomeItem("每日推荐歌单").also { dailyRowCache.set(it) }
    }

    /** 私人雷达行(歌曲行):track/all 端点已死(恒 404),直走带 n 的 detail 取曲目 */
    suspend fun getRadarSongsRow(force: Boolean = false): HomeItem? {
        radarSongsRowCache.get(force)?.let { return it }
        val songs =
            client.playlistTracksViaDetail(NeteaseConstants.RADAR_PRIVATE_PLAYLIST_ID, limit = 30).getOrNull().orEmpty()
        if (songs.isEmpty()) {
            com.maxrave.logger.Logger.w("NeteaseHome", "radar songs: viaDetail empty")
            return null
        }
        return songs.toSongHomeItem("私人雷达").also { radarSongsRowCache.set(it) }
    }

    /** 雷达歌单行(5 张卡,私人雷达已作歌曲行呈现) */
    suspend fun getRadarPlaylistsRow(force: Boolean = false): HomeItem? {
        radarListsRowCache.get(force)?.let { return it }
        val list =
            client.radarPlaylists().getOrNull()
                ?.filter { it.id != NeteaseConstants.RADAR_PRIVATE_PLAYLIST_ID }
                .orEmpty()
        return list.toPlaylistHomeItem("雷达歌单").also { radarListsRowCache.set(it) }
    }

    /** 精品歌单行(与 getHqPlaylistsRow(cat) 重载,行级懒加载版) */
    suspend fun getHqPlaylistsRow(force: Boolean = false): HomeItem? {
        hqRowCache.get(force)?.let { return it }
        val list = client.highQualityPlaylists().getOrNull()?.playlists.orEmpty()
        return list.toPlaylistHomeItem("精品歌单").also { hqRowCache.set(it) }
    }

    /** 推荐新歌行 */
    suspend fun getNewSongsRow(force: Boolean = false): HomeItem? {
        newSongsRowCache.get(force)?.let { return it }
        val list = client.personalizedNewSongs(30).getOrNull().orEmpty()
        return list.toSongHomeItem("推荐新歌").also { newSongsRowCache.set(it) }
    }

    override suspend fun getHome(force: Boolean): Result<List<HomeItem>> =
        runCatching {
            // 五行并行;各自独立 10min 会话缓存(行级懒加载后此契约方法仅供路由仓库兜底)
            coroutineScope {
                listOf(
                    async { getDailyPlaylistsRow(force) },
                    async { getRadarSongsRow(force) },
                    async { getRadarPlaylistsRow(force) },
                    async { getHqPlaylistsRow(force) },
                    async { getNewSongsRow(force) },
                ).mapNotNull { it.await() }
            }
        }

    /** 网易专属:高质量分类标签(主页 chips 用) */
    suspend fun getHighQualityTags(): Result<List<NeteaseHighQualityTag>> = client.highQualityTags()

    /** 网易专属:按分类取歌单行(chip 选中态整页换行;网页版分类页同源,热度排序),
     *  翻两页 ≈100 张;行标题用标签名 */
    suspend fun getHqPlaylistsRow(cat: String?): Result<HomeItem?> =
        client
            .categoryPlaylistsPaged(cat = cat ?: "全部", pages = 2)
            .map { list -> if (list.isEmpty()) null else list.toPlaylistHomeItem(cat ?: "全部歌单") }

    /**
     * 精品歌单二级页(主页"精品歌单"行的更多入口):游标分页,before 传上页 nextBefore;
     * 返回 内容 + 下一页游标(null=没有更多)。
     */
    suspend fun getHqPlaylistPage(before: Long = 0L): Result<Pair<List<MoodContent>, Long?>> =
        client.highQualityPlaylists(limit = 50, before = before).map { page ->
            page.playlists.map { it.toMoodContentItem() } to page.nextBefore
        }

    /** 排行榜二级页(主页"排行榜"行的更多入口):完整榜单,与主页行共用 toplistCached(10min) */
    suspend fun getToplistContents(): List<MoodContent> = toplistCached().orEmpty().map { it.toMoodContentItem() }

    // ----------------------------------------------------------------------------
    // 主页复用适配:把网易数据映射进上游 HomeScreen 的 Mood/Chart 形状
    // ----------------------------------------------------------------------------

    /** 目录缓存(分类体系进程内基本不变,省去 chips/分区块重复拉取) */
    private var catalogCache: List<Pair<String, List<com.maxrave.netease.NeteaseCatalogTag>>>? = null

    private suspend fun catalogCached(): List<Pair<String, List<com.maxrave.netease.NeteaseCatalogTag>>> =
        catalogCache ?: client.playlistCatalog().getOrNull()?.also { catalogCache = it } ?: emptyList()

    /**
     * 网易专属:主页 chips = 固定 8 个高频分类快捷(方案1:快捷方式,与下方目录是
     * "精选 vs 全量"关系,目录不因 chips 占用而缺项 —— 与网页版/YT 的双入口惯例一致)
     */
    val curatedHomeTags =
        listOf("华语", "欧美", "日语", "韩语", "流行", "摇滚", "说唱", "ACG")

    suspend fun getHotChips(): List<String> = curatedHomeTags

    /**
     * 分类区块:网页版 discover/playlist 的分类目录(weapi /playlist/catalogue)默认视图 ——
     * 每组只显示热门子类(hot=true,网页默认同款),全页 ≈20 张卡;
     * 全量目录的完整入口后续以独立"全部分类"页承接。
     */
    suspend fun getMoodSections(): Result<Mood?> =
        runCatching {
            val groups = catalogCached()
            val colors = listOf(0xFFD43C33, 0xFF4C6EAF, 0xFF3AA675, 0xFFC2753B, 0xFF8A6BB8)
            Mood(
                sections =
                    groups.mapIndexed { index, (title, tags) ->
                        // hot 优先,补足到 15 个;chips 是"快捷方式"不算重复(网页版惯例)
                        val ordered = tags.sortedByDescending { it.hot }
                        MoodSection(
                            title = title,
                            items =
                                ordered.take(15).map {
                                    MoodItem(title = it.name, params = it.name, stripeColor = colors[index % colors.size])
                                },
                        )
                    }.filter { it.items.isNotEmpty() },
            )
        }

    /** 标签分类内容(tag 页/MoodScreen 通用):热门/精品两档 + 会话缓存。
     *  缓存 key=order:tag,10 分钟 TTL(歌单广场按天级变化),Mutex 单飞防同页并发重复拉取;
     *  force=true(下拉刷新)绕过。热门=/playlist/list order=hot,精品=highquality 游标分页
     *  (order=new 服务端不支持,实测返回空表,别加)。取到的首张歌单封面顺手回填分类卡持久缓存。 */
    private val tagMutex = Mutex()
    private val tagCache = mutableMapOf<String, Pair<List<NeteasePlaylist>, kotlin.time.TimeMark>>()

    @OptIn(ExperimentalTime::class)
    suspend fun getTagContent(
        tag: String,
        order: NeteaseTagOrder = NeteaseTagOrder.HOT,
        force: Boolean = false,
    ): Result<MoodsMomentObject?> =
        tagMutex.withLock {
            val key = "$order:$tag"
            if (!force) {
                tagCache[key]?.let { (list, mark) ->
                    if (mark.elapsedNow() < 10.minutes && list.isNotEmpty()) {
                        return@withLock Result.success(list.toMoodsMomentObject(tag))
                    }
                }
            }
            val fetched =
                when (order) {
                    NeteaseTagOrder.HOT -> client.categoryPlaylistsPaged(cat = tag, pages = 2, order = "hot")
                    NeteaseTagOrder.HQ -> client.highQualityPlaylistsPaged(cat = tag, pages = 2)
                }
            fetched.mapCatching { list ->
                // 分页游标异常(服务端 lasttime 回退/重复)会让两页内容重复——重复 id 进
                // LazyGrid 会 duplicate-key 崩溃,入口处按 id 去重
                val deduped = list.distinctBy { it.id }
                if (deduped.isNotEmpty()) {
                    tagCache[key] = deduped to TimeSource.Monotonic.markNow()
                    rememberTagArtwork(tag, deduped.first().coverUrl)
                }
                deduped.toMoodsMomentObject(tag)
            }
        }

    /** 标签分类内容(旧入口,热度序):委托 [getTagContent],走同一份缓存 */
    suspend fun getMoodContent(tag: String): Result<MoodsMomentObject?> = getTagContent(tag, NeteaseTagOrder.HOT)

    // ----------------------------------------------------------------------------
    // HomeRepository 契约实现:与 YT 同名同形状,SourceRoutingHomeRepository 按 selectedSource
    // 选实例 —— ViewModel/Screen 只认 HomeRepository 接口,对音源无感知。
    // ----------------------------------------------------------------------------

    override fun getHomeData(
        params: String?,
        viewString: String,
        songString: String,
    ): Flow<Resource<Triple<String?, List<HomeItem>, String?>>> =
        flow {
            val rows =
                if (params.isNullOrEmpty()) {
                    getHome().getOrNull() ?: emptyList()
                } else {
                    // chip 选中态:多行 feed 对标 YT mood 态 —— 热门/最新/精品三行并行
                    categoryFeedRows(params)
                }
            // 第三元=Home 背景图(backdrop),网易源无此概念恒 null
            emit(Resource.Success(Triple(null, rows, null))) // 一次性拉取,无 continuation
        }

    /** 标签选中态的两行 feed:热门/精品,各 50 张并行拉取(order=new 服务端不支持返回空,
     *  实测后移除——别加回来) */
    private suspend fun categoryFeedRows(tag: String): List<HomeItem> =
        coroutineScope {
            val hot =
                async {
                    client.categoryPlaylistsPaged(cat = tag, pages = 1, order = "hot").getOrNull() ?: emptyList()
                }
            val hq =
                async {
                    client.highQualityPlaylistsPaged(cat = tag, pages = 1).getOrNull() ?: emptyList()
                }
            buildList {
                hot.await().takeIf { it.isNotEmpty() }?.let { add(it.toPlaylistHomeItem("$tag · 热门")) }
                hq.await().takeIf { it.isNotEmpty() }?.let { add(it.toPlaylistHomeItem("$tag · 精品")) }
            }
        }

    override fun getHomeDataContinue(
        continueParam: String,
        viewString: String,
        songString: String,
    ): Flow<Resource<Pair<String?, List<HomeItem>>>> = flowOf(Resource.Success(null to emptyList()))

    override fun getNewRelease(
        newReleaseString: String,
        musicVideoString: String,
    ): Flow<Resource<List<HomeItem>>> = flowOf(Resource.Success(emptyList())) // feed 已含"推荐新歌"行

    // 电台生成器是 YT Music 专属(#2664):网易侧按失败落地(契约要求发射至少一次),
    // 入口由 UI 源门控(Create sheet 网易源不露 Radio 项),这里只是契约兜底
    override fun getRadioBuilder(): Flow<Resource<RadioBuilder>> =
        flowOf(Resource.Error<RadioBuilder>("Radio builder is YouTube Music only"))

    override fun radioId(
        seedTokens: List<String>,
        selectedChipIds: List<String>,
    ): String? = null

    override suspend fun radioGenres(videoIds: List<String>): List<RadioSeed> = emptyList()

    override fun getChartData(countryCode: String): Flow<Resource<Chart>> =
        flow {
            // 契约:必须发射至少一次 —— 空数据发 Success(null),调用方置空区块;
            // 空流会让路由侧的 .first() 抛 NoSuchElementException 炸主线程
            getHomeChart().fold(
                onSuccess = { data -> emit(if (data != null) Resource.Success(data) else Resource.Error("netease: empty")) },
                onFailure = { emit(Resource.Error(it.message ?: "netease error")) },
            )
        }

    override fun getMoodAndMomentsData(): Flow<Resource<Mood>> =
        flow {
            getMoodSections().fold(
                onSuccess = { data -> emit(if (data != null) Resource.Success(data) else Resource.Error("netease: empty")) },
                onFailure = { emit(Resource.Error(it.message ?: "netease error")) },
            )
        }

    override fun getMoodCategoryArtwork(params: String): Flow<String?> =
        flow {
            emit(categoryArtworkCached(params))
        }

    override fun getGenreData(params: String): Flow<Resource<GenreObject>> =
        flowOf(Resource.Error("netease: genre browse not applicable"))

    override fun getMoodData(params: String): Flow<Resource<MoodsMomentObject>> =
        flow {
            getMoodContent(params).fold(
                onSuccess = { data -> emit(if (data != null) Resource.Success(data) else Resource.Error("netease: empty")) },
                onFailure = { emit(Resource.Error(it.message ?: "netease error")) },
            )
        }

    /**
     * 歌单详情数据(数字 id=网易歌单),映射进 YT PlaylistBrowse 形状 ——
     * PlaylistScreen/PlaylistViewModel 零改动,数据源切换对页面透明。
     * 曲目分页:trackIds 真实可用时 **trackIds → songDetail 分片**(首页 [NETEASE_PLAYLIST_PAGE_SIZE] 首,
     * 滚动经 NETEASE_PL_PAGE_{offset} 令牌续拉,任意大小歌单都吃得下;track/all 端点
     * 2026-09-15 复测已 404,不再依赖);trackIds 不可用(雷达类特殊形状)→ 带 n 的
     * detail 直取一次全量,无分页。
     */
    suspend fun getPlaylistBrowseData(playlistId: String): Result<Pair<com.maxrave.domain.data.model.browse.playlist.PlaylistBrowse, String?>> =
        runCatching {
            val id = playlistId.toLongOrNull() ?: error("netease playlistId 非数字: $playlistId")
            val (meta, trackIds) =
                client.playlistDetail(id).getOrNull() ?: error("歌单不存在: $playlistId")
            meta.subscribed?.let { playlistSubscribedCache = playlistSubscribedCache + (id to it) }
            // 顺带回填自建/红心缓存:深链/冷启直进歌单详情页时(库页未拉过),详情页顶栏
            // 收藏心的隐藏判定即刻生效,不必等 getLibraryPlaylists 播种
            meta.creatorId?.let { libraryCreatorIds = libraryCreatorIds + (meta.id to it) }
            if (meta.rawSpecialType == 5) neteaseLikedPlaylistId = meta.id
            val firstPage =
                if (trackIds.isNotEmpty()) {
                    client.songDetail(trackIds.take(NETEASE_PLAYLIST_PAGE_SIZE)).getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            // trackIds 路径失败(全空)才走带 n 的 detail 兜底(雷达类,一次给全)
            val tracks =
                firstPage.ifEmpty {
                    client.playlistTracksViaDetail(id, limit = NETEASE_PLAYLIST_PAGE_SIZE).getOrNull().orEmpty()
                }
            if (tracks.isEmpty() && trackIds.isEmpty()) error("歌单曲目为空: $playlistId")
            // 歌曲行红心:云村 likedIds(OR 合并缓存,null=未登录视作空)
            val likedIds = likedIdsOrNull().orEmpty()
            // 令牌 = 下一页 offset。trackIds.size 是权威总数(探针实测 songDetail 响应
            // 顺序与输入一致,个别失效 id 缺席不影响 offset 推进)。
            val continuation =
                if (firstPage.isNotEmpty() && trackIds.size > NETEASE_PLAYLIST_PAGE_SIZE) {
                    "$NETEASE_PLAYLIST_PAGE_PREFIX$NETEASE_PLAYLIST_PAGE_SIZE"
                } else {
                    null
                }
            val browse =
                com.maxrave.domain.data.model.browse.playlist.PlaylistBrowse(
                    // creator 是账号不是歌手(creatorId 传去歌手页必报"歌手不存在"),
                    // id 恒置空串 → PlaylistScreen 的 isNotEmpty 守卫令作者名不可点
                    author =
                        com.maxrave.domain.data.model.browse.playlist.Author(
                            id = "",
                            name = meta.creatorNickname ?: "网易云音乐",
                        ),
                    description = meta.description,
                    tags = meta.tags,
                    duration = "",
                    durationSeconds = 0,
                    id = meta.id.toString(),
                    privacy = "PUBLIC",
                    thumbnails = meta.coverUrl.toThumbnails(),
                    title = meta.name,
                    trackCount = meta.trackCount,
                    tracks = tracks.map { it.toTrackPlaylist(likedIds.contains(it.id)) },
                    // 年份取歌单创建年份(YT 歌单页同位置语义)
                    year = meta.createTimeMs?.let { (it / 31_536_000_000L + 1970).toString() } ?: "",
                )
            browse to continuation
        }

    /**
     * 网易歌单分页续拉(getContinueTrack 的 NETEASE_PL_PAGE_{offset} 令牌落地):
     * 重取 playlistDetail(n=0,只回 id 列表,轻)拿权威 trackIds,按 offset 切片 songDetail。
     * 返回 (本页歌曲, 下页 offset);切到末尾即 null。
     */
    suspend fun getPlaylistTracksPage(
        playlistId: Long,
        offset: Int,
    ): Result<Pair<List<NeteaseSong>, Int?>> =
        runCatching {
            val (_, trackIds) = client.playlistDetail(playlistId).getOrThrow()
            require(trackIds.isNotEmpty()) { "trackIds 不可用: $playlistId" }
            val slice = trackIds.drop(offset).take(NETEASE_PLAYLIST_PAGE_SIZE)
            // songDetail 响应顺序与输入一致,但失效 id 会缺席——按 slice 顺序回填防乱序
            val byId = client.songDetail(slice).getOrThrow().associateBy { it.id }
            val ordered = slice.mapNotNull { byId[it] }
            val nextOffset = if (offset + slice.size < trackIds.size) offset + slice.size else null
            ordered to nextOffset
        }

    // ===== 云盘(2026-10):详情页伪歌单数据源 + 上传 =====

    /**
     * 云盘分页(首页/续拉共用):simpleSong 即可播形状;缺席的极端形状用文件名兜底
     * (songId 仍可取流)。容量只在响应携带时透传(首页头部展示)。
     */
    suspend fun getCloudDiskPage(offset: Int): Result<NeteaseCloudDiskBrowse> =
        runCatching {
            val page =
                client.cloudDiskFiles(limit = NETEASE_CLOUD_DISK_PAGE_SIZE, offset = offset).getOrThrow()
            val songs =
                page.files.mapNotNull { f ->
                    f.song
                        ?: f.fileName?.let { name ->
                            NeteaseSong(
                                id = f.songId,
                                name = name.substringBeforeLast('.'),
                                artists = emptyList(),
                                artistIds = emptyList(),
                                albumId = null,
                                albumName = null,
                                durationMs = 0L,
                                coverUrl = null,
                                fee = 0,
                                hasCopyright = true,
                            )
                        }
                }
            // 推进判底用 offset+返回条数 vs totalCount(hasMore 双形状坑不踩,MV 分页教训)
            val nextOffset =
                if (page.files.isEmpty() || offset + page.files.size >= page.totalCount) {
                    null
                } else {
                    offset + page.files.size
                }
            NeteaseCloudDiskBrowse(
                // 导航 id 规范化(2026-10-09 探针实证):云盘 simpleSong 的 ar/al 元数据
                // 三种形状——①完整库元数据(阿爸:ar id=53568434/al id=149084331);
                // ②匹配但 id=0(大量:ar=[0:"周杰伦"] al=[0:"跨时代"],名字真实无可导航
                // id);③未匹配(熊猫人/千山万水:ar/al 整个缺席,dt=0,走文件名兜底)。
                // id 无效(≤0)一律剥成 null——UI 侧以"无有效 id"隐藏对应导航行,防点后
                // 跳空 id;行副标题只读名字,显示不受影响。私人文件判定(③)=艺人列表
                // 为空,曲库功能(分享/点赞/电台等)对其关门。
                tracks =
                    songs.map { song ->
                        // 挂载标记按原始形状计算(剥 id 之前):③未匹配(ar 整个缺席或
                        // song 缺席走文件名兜底,artists 恒空)=false,①②(有任何艺人
                        // 名)=true。剥完 id 后③的空艺人形状会被队列 catalog 重建回填
                        // "Various Artists",届时形状推断必漏——只有这个显式标记存活
                        // (见 Track.neteaseCloudDiskMounted 注释)
                        val mounted = song.artists.isNotEmpty()
                        song.toTrackPlaylist().let { t ->
                            val albumValid = (t.album?.id?.toLongOrNull() ?: 0L) > 0L
                            t.copy(
                                neteaseCloudDiskMounted = mounted,
                                artists =
                                    t.artists?.map { a ->
                                        if ((a.id?.toLongOrNull() ?: 0L) > 0L) a else a.copy(id = null)
                                    } ?: emptyList(),
                                album = if (albumValid) t.album else null,
                            )
                        }
                    },
                nextOffset = nextOffset,
                totalCount = page.totalCount,
                usedSizeBytes = page.usedSizeBytes,
                maxSizeBytes = page.maxSizeBytes,
            )
        }

    /**
     * 上传本地音频到云盘:md5 由平台层流式算好传入,openBody 每次返回新的上传流。
     * 元数据(歌名/艺人/专辑)只是匹配失败时的显示兜底——服务端转码后按音频指纹
     * 自动匹配曲库覆盖(探针实测)。
     */
    suspend fun uploadToCloudDisk(
        fileName: String,
        ext: String,
        sizeBytes: Long,
        md5: String,
        song: String,
        album: String,
        artist: String,
        contentType: String,
        openBody: com.maxrave.netease.model.CloudUploadBodyFactory,
        onUpload: (suspend (bytesSent: Long, total: Long) -> Unit)? = null,
    ): Result<Long> =
        withContext(Dispatchers.IO) {
            client.uploadToCloudDisk(fileName, ext, sizeBytes, md5, song, album, artist, contentType, openBody, onUpload)
        }

    /**
     * 云盘入口信息(limit=1 轻拉):第一首歌封面 + 曲目数。封面给入口行铺底,
     * UI 在其上叠印云朵图标(2026-10-10 用户澄清:照红心歌单做法,图标印在
     * 歌曲封面上,不是换牌面);null cover=空云盘/第一首无封面(退蓝底白云牌面)。
     */
    suspend fun getCloudDiskEntryInfo(): Pair<List<String>, Int>? =
        withContext(Dispatchers.IO) {
            client.cloudDiskFiles(limit = 3).getOrNull()
                ?.let { page ->
                    page.files.mapNotNull { it.song?.coverUrl } to page.totalCount
                }
        }

    /** 删除云盘歌曲(/cloud/del,不可逆;UI 层负责强确认) */
    suspend fun deleteCloudDiskSong(songId: Long): Result<Boolean> =
        withContext(Dispatchers.IO) { client.deleteCloudDiskSong(songId) }

    /**
     * 云盘歌曲信息纠正(/cloud/user/song/match;2026-10-11 探针实证,行为详见 client 侧
     * 注释):adjustSongId=目标曲库歌曲 id(0=解除关联)。成功后条目 id 被服务端换掉,
     * 调用方必须整页重拉;解除会触发服务端重新指纹识别。
     */
    suspend fun matchCloudDiskSong(songId: Long, adjustSongId: Long): Result<Unit> =
        withContext(Dispatchers.IO) {
            val uid =
                dao.getAllNeteaseAccount().firstOrNull { it.isUsed }?.userId
                    ?: dao.getAllNeteaseAccount().firstOrNull()?.userId
                    ?: error("netease account row missing (matchCloudDiskSong)")
            client.matchCloudDiskSong(uid, songId, adjustSongId)
        }

    /** 云盘匹配目标搜索(cloudsearch type=1;弹窗候选列表,20 条够选) */
    suspend fun searchNeteaseSongsForMatch(keywords: String): Result<List<NeteaseSong>> =
        withContext(Dispatchers.IO) {
            client.searchSongs(keywords, limit = 20).map { it.items }
        }

    /** 图表区块:网易排行榜映射进 YT Chart 形状(榜单卡点击进歌单;地区下拉对网易隐藏 → countries=null);
     *  数据走 [toplistCached],与 feed 的"排行榜"行共用一份请求 */
    suspend fun getHomeChart(): Result<Chart?> =
        runCatching {
            val list = toplistCached() ?: return@runCatching null
            if (list.isEmpty()) {
                null
            } else {
                Chart(
                    artists = Artists(arrayListOf(), Any()),
                    countries = null,
                    listChartItem =
                        listOf(
                            ChartItemPlaylist(
                                title = "排行榜",
                                playlists =
                                    list.map { pl ->
                                        ResultPlaylist(
                                            id = pl.id.toString(),
                                            author = "",
                                            thumbnails = pl.coverUrl.toThumbnails(),
                                            title = pl.name,
                                        )
                                    },
                            ),
                        ),
                )
            }
        }

    /** 最近一次 getLibraryPlaylists 的 歌单id→创建者id 映射(判定自建/收藏歌单的依据) */
    @Volatile private var libraryCreatorIds: Map<Long, Long?> = emptyMap()

    /**
     * 可编辑的自建歌单 id 集(编辑歌单信息/封面/置顶的入口判定)=userPlaylists 里
     * creatorId==uid 且 specialType==NORMAL 的子集。两个维度缺一不可:
     * - 只看列表成员会把**收藏的他人歌单**也放过(userPlaylists 含订阅歌单);
     * - 只看 creatorId 会把官方个性化歌单放过(每日推荐/雷达的 creatorId 就是用户
     *   本人,详情页浏览回填的 [libraryCreatorIds] 会被污染)。
     * 只有两处播种:getLibraryPlaylists 全量、建单成功补入;详情页回填**不**进这里。
     * 未拉过库列表恒空(fail-closed,深链冷启直进详情页时入口不显示)。
     */
    @Volatile private var ownEditablePlaylistIds: Set<Long> = emptySet()

    /** 最近一次歌单详情的 订阅态缓存(歌单id→云端是否已收藏);浏览歌单页红心回填用 */
    @Volatile private var playlistSubscribedCache: Map<Long, Boolean> = emptyMap()

    /** 红心歌单("我喜欢的音乐")id;不可删除/不可取消收藏,库页与详情页入口都排除它 */
    @Volatile private var neteaseLikedPlaylistId: Long? = null

    override suspend fun getLibraryPlaylists(): Result<List<PlaylistEntity>> {
        val account = client.getAccountStatus().getOrNull()
        if (account == null) {
            Logger.w(TAG, "getLibraryPlaylists: account status failed")
            return Result.success(emptyList())
        }
        if (account.userId == 0L) {
            Logger.w(TAG, "getLibraryPlaylists: userId=0 (profile missing?), nickname=${account.nickname}")
            return Result.success(emptyList())
        }
        return client.userPlaylists(account.userId).map { list ->
            Logger.w(TAG, "getLibraryPlaylists: uid=${account.userId} size=${list.size}")
            // 红心歌单固定首位:userPlaylists 已标 specialType=FAVORITE,稳定排序兜底服务端乱序
            libraryCreatorIds = list.associate { it.id to it.creatorId }
            ownEditablePlaylistIds =
                list
                    .filter { it.creatorId == account.userId && it.specialType == NeteasePlaylist.SpecialType.NORMAL }
                    .map { it.id }
                    .toSet()
            neteaseLikedPlaylistId =
                list.firstOrNull { it.specialType == NeteasePlaylist.SpecialType.FAVORITE }?.id
            list.sortedBy { it.specialType != NeteasePlaylist.SpecialType.FAVORITE }.map { it.toPlaylistEntity() }
        }
    }

    /**
     * 该网易歌单是否当前账号自建(creatorId==uid)。依赖 [getLibraryPlaylists] 留下的
     * 创建者缓存;未知歌单 fail-closed 返回 false(收藏入口/移除歌曲等敏感操作不露出)。
     */
    suspend fun isOwnNeteasePlaylist(playlistId: String): Boolean {
        val id = playlistId.toLongOrNull() ?: return false
        val uid = client.getAccountStatus().getOrNull()?.userId ?: return false
        if (uid == 0L) return false
        return libraryCreatorIds[id] == uid
    }

    /** 自建网易歌单 ID 集(库页长按菜单:仅收藏歌单露出"取消收藏") */
    suspend fun getOwnNeteasePlaylistIds(): Set<String> {
        val uid = client.getAccountStatus().getOrNull()?.userId ?: return emptySet()
        if (uid == 0L) return emptySet()
        return libraryCreatorIds.filterValues { it == uid }.keys.map { it.toString() }.toSet()
    }

    /**
     * 该歌单是否当前账号**可编辑的自建歌单**(creatorId==uid 且 NORMAL,在 userPlaylists
     * 里但非收藏他人/非红心/非官方个性化)。编辑歌单信息/封面/置顶的门控,严格口径见
     * [ownEditablePlaylistIds] 注释。未拉过库列表恒 false(fail-closed)。
     */
    suspend fun isOwnEditableNeteasePlaylist(playlistId: String): Boolean {
        val id = playlistId.toLongOrNull() ?: return false
        return ownEditablePlaylistIds.contains(id)
    }

    /** Current account's editable cloud playlists, for the shared add-to-playlist sheet. */
    suspend fun getOwnNeteasePlaylists(): List<PlaylistsResult> = getOwnNeteasePlaylistsResult().getOrDefault(emptyList())

    /**
     * 同上但保留失败语义(Result):"添加到歌单"弹窗首拉经常撞上冷网络/代理抖动失败,
     * 旧签名把失败折叠成空列表,上层无从重试(用户 2026-09-30 反馈)。失败分两类:
     * - [NeteaseNotLoggedInException]=已登出/账号失效(无 profile 或 userId=0)——
     *   不可重试,调用方应清空缓存列表(留着旧账号的歌单只会加错地方);
     * - 网络/风控/业务 code!=200/响应形状异常=可重试失败,退避后重试。
     * "成功且空"在正常账号下不存在(至少有红心歌单,但这里只取自建 NORMAL 会被
     * 过滤,空=真的没有自建歌单,属合法成功)。
     */
    suspend fun getOwnNeteasePlaylistsResult(): Result<List<PlaylistsResult>> =
        runCatching {
            val account =
                client.getAccountStatus().getOrThrow()
                    ?: throw NeteaseNotLoggedInException("account profile missing (logged out?)")
            if (account.userId == 0L) throw NeteaseNotLoggedInException("account userId=0")
            client.userPlaylists(account.userId).getOrThrow()
                .filter {
                    it.creatorId == account.userId && it.specialType == NeteasePlaylist.SpecialType.NORMAL
                }
                .map { it.toPlaylistsResult() }
        }

    suspend fun addTracksToNeteasePlaylist(
        playlistId: String,
        songIds: List<String>,
    ): Result<Boolean> =
        runCatching {
            val pid = playlistId.toLongOrNull() ?: error("Invalid NetEase playlist id")
            val ids = songIds.mapNotNull(String::toLongOrNull)
            client.addToPlaylist(pid, ids).getOrThrow()
        }

    /** 创建自己的网易歌单(隐私),返回新歌单 id——本地歌单同步上云的建单步骤。 */
    suspend fun createNeteasePlaylist(name: String): Result<String> =
        client.createPlaylist(name).map { id ->
            // 建单即补可编辑集(creator=本人/NORMAL 板上钉钉):新歌单的编辑/封面/置顶
            // 入口不等下次全量拉库就生效(2026-10-11 CR:此前只回填创建者缓存不补此集)
            ownEditablePlaylistIds = ownEditablePlaylistIds + id
            id.toString()
        }

    /**
     * 建单成功的单体回读:/v6/playlist/detail → 与库列表(userPlaylists)完全同一
     * [toPlaylistEntity] 映射的权威行(封面/创建者昵称/曲目数),库页本地插入用它
     * 保证与下次全量拉回的行同构,样式不跳变。失败返回 null,调用方退占位行。
     * 顺带把创建者缓存补上,新歌单的"自建"判定(收藏入口/移除歌曲)即刻生效。
     */
    suspend fun getNeteasePlaylistAsLibraryRow(playlistId: String): PlaylistEntity? {
        val id = playlistId.toLongOrNull() ?: return null
        val playlist = client.playlistDetail(id).getOrNull()?.first ?: return null
        libraryCreatorIds = libraryCreatorIds + (playlist.id to playlist.creatorId)
        return playlist.toPlaylistEntity()
    }

    /** 拉自己歌单的全部 trackIds(增量同步的差集基准);null = 拉取失败。 */
    suspend fun getNeteasePlaylistTrackIds(playlistId: String): List<Long>? {
        val id = playlistId.toLongOrNull() ?: return null
        return client.playlistDetail(id).getOrNull()?.second
    }

    /**
     * 云端收藏态(歌单页红心回填):详情缓存命中直接回,miss 打一次 n=0 详情(轻)。
     * null = 未知(未登录/拉取失败/列表项无该字段),调用方保持本地不动。
     */
    suspend fun getPlaylistSubscribed(playlistId: String): Boolean? {
        val id = playlistId.toLongOrNull() ?: return null
        playlistSubscribedCache[id]?.let { return it }
        val sub = client.playlistDetail(id).getOrNull()?.first?.subscribed ?: return null
        playlistSubscribedCache = playlistSubscribedCache + (id to sub)
        return sub
    }

    /** 红心歌单 id 缓存读取(库页长按入口排除用);未拉过库则 null */
    fun getNeteaseLikedPlaylistIdCached(): String? = neteaseLikedPlaylistId?.toString()

    /** 是否红心歌单("我喜欢的音乐"):不可删除、不可取消收藏 */
    fun isNeteaseLikedPlaylist(playlistId: String): Boolean =
        neteaseLikedPlaylistId != null && playlistId.toLongOrNull() == neteaseLikedPlaylistId

    /**
     * 删除自己的网易歌单(/playlist/delete,不可逆)。红心歌单由 UI 层排除
     * (服务端也会拒绝,这里再兜一层)。
     */
    suspend fun deleteNeteasePlaylist(playlistId: String): Result<Boolean> =
        runCatching {
            val id = playlistId.toLongOrNull() ?: error("netease playlistId 非数字: $playlistId")
            require(!isNeteaseLikedPlaylist(id.toString())) { "红心歌单不可删除" }
            client.deletePlaylist(id).getOrThrow()
        }

    /**
     * 编辑自己的网易歌单信息(改名/描述/标签;三项独立端点,null=该项不改、零请求,
     * 只发变化的请求)。标签须来自官方候选集([getNeteaseHotTags]),服务端限 3 个;
     * **空列表=清空标签**,照常发请求(tags="" 形状)。
     * 🚨tags 曾"code 200 不落地"数日,2026-10-11 破案=分隔符(必须 `;` 非逗号,
     * 详见 [com.maxrave.netease.updatePlaylistTags] 注释),修复后秒落地。
     * 顺序=成功率高的先发:desc 放最后让前面的先落地。
     *
     * 逐项独立尝试互不连坐(2026-10-11 CR:此前任一失败整组报失败,已成功的改名被
     * 本地丢弃还显示旧值,重试又重发一遍)。返回逐项落定+[firstFailure](首个非取消
     * 异常,全败时调用方拿它分流 405/网络文案)。
     *
     * 业务码 200 不作数(同轮 CR P2):写后延迟拉详情逐项比对,没映到的项翻回
     * 失败——调用方拿到的 *Updated 已经是回读对账后的终值;回读两连败置
     * [NeteasePlaylistInfoUpdateResult.readbackConfirmed]=false(写已达服务端但
     * 无法证明落地,不得报"已保存")。
     */
    suspend fun updateNeteasePlaylistInfo(
        playlistId: String,
        newName: String? = null,
        newDescription: String? = null,
        newTags: List<String>? = null,
    ): Result<NeteasePlaylistInfoUpdateResult> {
        val id =
            playlistId.toLongOrNull()
                ?: return Result.failure(IllegalArgumentException("netease playlistId 非数字: $playlistId"))
        var result = NeteasePlaylistInfoUpdateResult()
        var firstFailure: Throwable? = null

        suspend fun attempt(block: suspend () -> Unit): Boolean =
            try {
                block()
                true
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (firstFailure == null) firstFailure = e
                false
            }

        newName?.let {
            if (attempt { client.updatePlaylistName(id, it).getOrThrow() }) {
                result = result.copy(nameUpdated = true)
            }
        }
        newTags?.let {
            if (attempt { client.updatePlaylistTags(id, it).getOrThrow() }) {
                result = result.copy(tagsUpdated = true)
            }
        }
        newDescription?.let {
            if (attempt { client.updatePlaylistDescription(id, it).getOrThrow() }) {
                result = result.copy(descriptionUpdated = true)
            }
        }

        // 延迟回读对账(2026-10-11 CR P2):该端点家族出过 code 200 但不落地(tags 分隔符
        // 时期的数日吞写),业务码不能作最终成功判定——写完等服务端异步落库(实测秒级,
        // MV 订阅同款 800ms 起,这里 1.2s)再拉详情逐项比对,没映到的项翻回失败
        // (调用方按失败项保留旧值+点名 toast)。
        // 回读通道失败先原地重试一次(写刚在同一网络拿到 200 回包,失败多为瞬时抖动);
        // 两连败=写其实已达服务端、只是无法证明落地——不推翻乐观结果,但置
        // readbackConfirmed=false,调用方改用"已提交未确认"文案,不得谎报"已保存"。
        // 读到旧缓存属假阴性,代价=本地暂显旧值,下次进入对账自愈。
        var readbackConfirmed = true
        if (result.nameUpdated || result.tagsUpdated || result.descriptionUpdated) {
            delay(NETEASE_PLAYLIST_EDIT_READBACK_DELAY_MS)
            var detail = client.playlistDetail(id).getOrNull()
            if (detail == null) {
                delay(NETEASE_PLAYLIST_EDIT_READBACK_RETRY_MS)
                detail = client.playlistDetail(id).getOrNull()
            }
            if (detail == null) {
                readbackConfirmed = false
            } else {
                val (meta, _) = detail
                if (result.nameUpdated && newName != null && meta.name != newName) {
                    result = result.copy(nameUpdated = false)
                }
                if (result.descriptionUpdated && newDescription != null &&
                    meta.description?.trim().orEmpty() != newDescription
                ) {
                    result = result.copy(descriptionUpdated = false)
                }
                // tags 服务端口径无序(官方候选集顺序≠回读顺序),按集合比对
                if (result.tagsUpdated && newTags != null && meta.tags.toSet() != newTags.toSet()) {
                    result = result.copy(tagsUpdated = false)
                }
            }
        }
        return Result.success(result.copy(firstFailure = firstFailure, readbackConfirmed = readbackConfirmed))
    }

    /** 官方标签候选(编辑歌单信息弹窗的数据源);null=拉取失败,调用方退化为只读展示现有标签 */
    suspend fun getNeteaseHotTags(): List<String>? =
        client.hotPlaylistTags()
            .onFailure { println("QQQ netease hottags failed: ${it::class.simpleName}: ${it.message}") }
            .getOrNull()

    /**
     * 编辑弹窗的**全量分组标签候选**(2026-10-11):优先分类目录(/playlist/catalogue,
     * 官方 app 标签选择器同源体系——语种/风格/场景/情感/主题 五组 ~70 个,目录外标签
     * 实测可写);目录失败退 hottags 单组(组名空=UI 不渲染组头);两者都败 null。
     */
    suspend fun getNeteaseTagGroups(): List<Pair<String, List<String>>>? {
        client.playlistCatalog()
            .onFailure { println("QQQ netease catalog tags failed: ${it::class.simpleName}: ${it.message}") }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.let { groups -> return groups.map { (name, tags) -> name to tags.map { it.name } } }
        val hot = getNeteaseHotTags() ?: return null
        return listOf("" to hot)
    }

    /**
     * 置顶一首歌(轻量排序):playlistDetail 拉权威全量 trackIds → 目标歌挪到队首 →
     * manipulate op=update 提交新序全量。列表分页加载中也能用(顺序以服务端为准)。
     */
    suspend fun pinNeteaseTrackToTop(
        playlistId: String,
        videoId: String,
    ): Result<Boolean> =
        runCatching {
            val id = playlistId.toLongOrNull() ?: error("netease playlistId 非数字: $playlistId")
            val songId = videoId.toLongOrNull() ?: error("netease songId 非数字: $videoId")
            val trackIds =
                client.playlistDetail(id).getOrNull()?.second
                    ?: error("拉取歌单曲目失败: $playlistId")
            require(trackIds.contains(songId)) { "歌曲不在歌单里: $videoId" }
            val ordered = listOf(songId) + trackIds.filterNot { it == songId }
            client.updatePlaylistTrackOrder(id, ordered).getOrThrow()
        }

    /** 更新自己的网易歌单封面(两步 nos 上传+cover/update;jpeg 已由 UI 裁成正方形) */
    suspend fun updateNeteasePlaylistCover(
        playlistId: String,
        jpegBytes: ByteArray,
    ): Result<Boolean> =
        runCatching {
            val id = playlistId.toLongOrNull() ?: error("netease playlistId 非数字: $playlistId")
            client.updatePlaylistCover(id, jpegBytes).getOrThrow()
        }

    /** 收藏/取消收藏网易歌单(/playlist/subscribe);取消后本地最近添加里的行由调用方处理 */
    suspend fun subscribeNeteasePlaylist(
        playlistId: String,
        subscribe: Boolean,
    ): Result<Boolean> =
        playlistId.toLongOrNull()
            ?.let { id ->
                client.subscribePlaylist(id, subscribe).onSuccess { ok ->
                    if (ok) playlistSubscribedCache = playlistSubscribedCache + (id to subscribe)
                }
            }
            ?: Result.failure(IllegalArgumentException("netease playlistId 非数字: $playlistId"))

    /** 收藏/取消收藏网易专辑(/album/sub) */
    suspend fun subscribeNeteaseAlbum(
        albumId: String,
        subscribe: Boolean,
    ): Result<Boolean> =
        albumId.toLongOrNull()
            ?.let { client.subscribeAlbum(it, subscribe) }
            ?: Result.failure(IllegalArgumentException("netease albumId 非数字: $albumId"))

    /** 从自己的网易歌单移除歌曲(manipulate op=del);仅自建歌单可用,服务端对他人歌单返回错误码 */
    suspend fun removeTracksFromNeteasePlaylist(
        playlistId: String,
        songIds: List<String>,
    ): Result<Boolean> =
        runCatching {
            val pid = playlistId.toLongOrNull() ?: error("netease playlistId 非数字: $playlistId")
            val ids = songIds.mapNotNull { it.toLongOrNull() }
            require(ids.isNotEmpty()) { "songIds 为空" }
            client.removeFromPlaylist(pid, ids).getOrThrow()
        }

    override suspend fun getPlaylistSongs(playlistId: String): Result<List<SongEntity>> {
        val id = playlistId.toLongOrNull() ?: return Result.failure(IllegalArgumentException("netease playlistId 非数字: $playlistId"))
        val detail = client.playlistDetail(id).getOrNull() ?: return Result.failure(IllegalStateException("歌单不存在: $playlistId"))
        // track/all 端点已死(恒 404),走带 n 的 detail 直取(2026-10-11 换通道)
        return client
            .playlistTracksViaDetail(id, limit = detail.first.trackCount.coerceAtLeast(1))
            .map { list -> list.map(NeteaseSong::toSongEntity) }
    }

    override suspend fun getDailyPicks(): Pair<List<SongEntity>, List<PlaylistEntity>>? {
        val songs = client.dailyRecommendSongs().getOrNull() ?: return null
        val playlists = client.dailyRecommendPlaylists().getOrNull() ?: emptyList()
        if (songs.isEmpty() && playlists.isEmpty()) return null
        return songs.map(NeteaseSong::toSongEntity) to playlists.map { it.toPlaylistEntity() }
    }

    override suspend fun getRadarPlaylists(): List<PlaylistEntity>? =
        client.radarPlaylists().getOrNull()?.map { it.toPlaylistEntity() }

    override suspend fun getPersonalRadio(seed: PlaylistEntity?): ProviderRadioSession? =
        client.personalRadio().getOrNull()?.let {
            ProviderRadioSession(songs = it.songs.map(NeteaseSong::toSongEntity))
        }

    override suspend fun getSongRadio(
        songId: String,
        limit: Int,
        offset: Int,
    ): ProviderRadioSession? {
        val id = songId.toLongOrNull() ?: return null
        val songs =
            client.similarSongs(id, limit = limit, offset = offset).getOrNull() ?: return null
        return ProviderRadioSession(songs = songs.map(NeteaseSong::toSongEntity))
    }

    override suspend fun likeSong(
        songId: String,
        like: Boolean,
    ): Result<Boolean> {
        val id = songId.toLongOrNull() ?: return Result.failure(IllegalArgumentException("netease songId 非数字: $songId"))
        return client.likeSong(id, like)
    }

    // ---------------------------------------------------------------- 云村红心(播放页云端喜欢按钮)

    /**
     * "我喜欢的音乐"曲目 id 集,会话级缓存:云村红心没有单曲状态查询接口,只能
     * 拉一次红心歌单的 trackIds(playlistDetail 不带 tracks,足够轻)。null = 未登录
     * 或首拉失败,调用方按"未登录"处理(隐藏按钮)。
     */
    private val likedIdsMutex = Mutex()
    private var likedSongIds: Pair<Set<Long>, kotlin.time.TimeMark>? = null

    /**
     * 云村红心 ID 全量,10min TTL + Mutex 单飞:会话内切歌零请求,跨会话/超时回刷,
     * 网易 App 里改的红心几分钟能回流(此前会话级缓存永不回刷)。数据源
     * /song/like/get 全量 ids(一次请求,比"红心歌单→playlistDetail"链路轻)。
     * null = 未登录/拉取失败,调用方保持本地状态。
     */
    private suspend fun likedIdsOrNull(): Set<Long>? {
        likedSongIds?.let { (ids, at) -> if (at.elapsedNow() < 10.minutes) return ids }
        return likedIdsMutex.withLock {
            likedSongIds?.let { (ids, at) -> if (at.elapsedNow() < 10.minutes) return ids }
            val account = client.getAccountStatus().getOrNull() ?: return null
            if (account.userId == 0L) return null
            val ids = client.userLikedSongIds(account.userId).getOrNull() ?: return null
            likedSongIds = ids.toSet() to TimeSource.Monotonic.markNow()
            ids.toSet()
        }
    }

    /** 云村红心状态;null = 无账号/拉取失败(按钮隐藏),非 null = 歌在不在红心歌单 */
    suspend fun isSongLiked(songId: String): Boolean? {
        val id = songId.toLongOrNull() ?: return null
        return likedIdsOrNull()?.contains(id)
    }

    /** 播放上报(切歌时听满阈值才调):喂推荐引擎/播放量,未登录由调用方拦住 */
    suspend fun scrobble(
        songId: String,
        timeMs: Long,
    ): Result<Boolean> {
        val id = songId.toLongOrNull() ?: return Result.success(false)
        return client.scrobble(id, timeMs)
    }

    /** 切换云村红心,成功后同步缓存,让下一次切歌回来的状态立刻正确 */
    suspend fun setSongLiked(
        songId: String,
        like: Boolean,
    ): Result<Boolean> {
        val result = likeSong(songId, like)
        val id = songId.toLongOrNull()
        // 业务 code!=200 会返回 success(false)(服务端拒了),isSuccess 判不出——那样会把
        // 被拒的状态写进缓存。只有业务结果为 true 才动缓存。
        if (result.getOrDefault(false) && id != null) {
            likedIdsMutex.withLock {
                // 只改集合保留时间戳:刚拉过的缓存继续按原 TTL 过期
                likedSongIds?.let { (ids, at) ->
                    likedSongIds = (if (like) ids + id else ids - id) to at
                }
            }
        }
        return result
    }

    /**
     * 评论列表 v2 分页页(播放页评论列表弹窗):sortType 2=最热/3=最新,cursor 服务端算好
     * 直接透传(最热首页 "normalHot#0"、最新首页 "0");返回 null=请求失败。
     * 楼层入口计数(replyCount)只在 v2 响应里有,v1 列表已不吐 showFloorComment。
     */
    suspend fun getSongCommentsPage(
        songId: String,
        sortType: Int,
        cursor: String,
        pageNo: Int = 1,
        pageSize: Int = 20,
        /** 评论线程 id;null=歌曲默认。播客节目传 A_DJ_1_<programId> */
        threadId: String? = null,
    ): NeteaseCommentListPage? {
        // MV 队列 id(NETEASE_MV_ 哨兵)非数字:threadId 已显式给(R_MV_5_),数字仅占位
        val id =
            songId.toLongOrNull()
                ?: if (songId.startsWith(NETEASE_MV_MEDIA_ID_PREFIX) && !threadId.isNullOrEmpty()) 0L else null
                ?: run {
                    com.maxrave.logger.Logger.w("NeteaseComments", "page: songId not numeric: '$songId'")
                    return null
                }
        val page =
            client.songCommentsV2(id, sortType = sortType, cursor = cursor, pageNo = pageNo, pageSize = pageSize, threadId = threadId).getOrNull() ?: run {
                com.maxrave.logger.Logger.w("NeteaseComments", "page fetch failed")
                return null
            }
        val items = page.comments.map { it.toHotComment() }
        com.maxrave.logger.Logger.w(
            "NeteaseComments",
            "page ok: sort=$sortType pageNo=$pageNo n=${items.size} hasMore=${page.hasMore} cursor=${page.cursor} replySum=${items.sumOf { it.replyCount }}",
        )
        return NeteaseCommentListPage(
            items = items,
            hasMore = page.hasMore,
            totalCount = page.totalCount,
            // 游标三档统一用服务端回传值(最热=normalHot#N 排名偏移;最新/推荐=末条 time;
            // 探针实证 pageNo>1 时两者都能推进,pageNo 恒 1 则原样返回第一页)
            nextCursor = if (page.hasMore) page.cursor else null,
        )
    }

    /**
     * 评论楼中楼回复分页页(播放页评论展开回复):time 游标翻页(首页 -1,后续传上一页
     * 最后一条时间戳),返回 (条目, 下一页游标);游标 null=没有更多,整体 null=请求失败。
     */
    suspend fun getSongCommentFloorPage(
        songId: String,
        parentCommentId: Long,
        limit: Int,
        time: Long,
        threadId: String? = null,
    ): Pair<List<NeteaseSongInfoEntity.HotComment>, Long?>? {
        val id = songId.toLongOrNull()
            ?: (threadId?.takeIf { it.isNotEmpty() }?.let { 0L })
            ?: return null
        val page =
            client.commentFloor(id, parentCommentId, time = time, limit = limit, threadId = threadId).getOrNull() ?: run {
                com.maxrave.logger.Logger.w("NeteaseComments", "floor fetch failed for $parentCommentId")
                return null
            }
        return page.comments.map { it.toHotComment() } to page.nextTimeMs
    }

    private fun com.maxrave.netease.model.NeteaseComment.toHotComment() =
        NeteaseSongInfoEntity.HotComment(
            nickname = nickname,
            avatarUrl = avatarUrl,
            content = content,
            likedCount = likedCount,
            location = location,
            commentId = commentId,
            userId = userId,
            timeMs = timeMs,
            timeStr = timeStr,
            replyCount = replyCount,
            liked = liked,
            beRepliedNickname = beRepliedNickname,
            beRepliedContent = beRepliedContent,
        )

    /**
     * 评论点赞/取消点赞(播放页评论弹窗)。服务端可能按账号/设备风控拒绝(250"存在
     * 安全风险"等),失败时 Result.failure 带服务端 msg,UI 乐观更新需回退。
     */
    suspend fun setCommentLiked(
        songId: String,
        commentId: Long,
        like: Boolean,
        threadId: String? = null,
    ): Result<Unit> =
        commentTarget(songId, threadId).fold(
            onSuccess = { (id, thread) -> client.commentLike(id, commentId, like, thread) },
            onFailure = { Result.failure(it) },
        )

    /**
     * 删除自己发表的评论(歌曲/MV/播客线程通吃)。服务端可能按账号/设备风控拒绝,
     * 失败时 Result.failure 带服务端 msg,UI 乐观移除需回插。
     */
    suspend fun deleteSongComment(
        songId: String,
        commentId: Long,
        threadId: String? = null,
    ): Result<Unit> =
        commentTarget(songId, threadId).fold(
            onSuccess = { (id, thread) -> client.commentDelete(id, commentId, thread) },
            onFailure = { Result.failure(it) },
        )

    /** 当前登录的网易云用户 id(评论"删除我发的"判定),未登录返回 null */
    suspend fun currentNeteaseUserId(): Long? =
        getNeteaseAccounts().first().firstOrNull { it.isUsed }?.userId

    suspend fun getDjProgramLikeInfo(programId: Long): Result<NeteaseDjLikeInfo> =
        client.djProgramLikeInfo(programId)

    suspend fun setDjProgramLiked(programId: Long, liked: Boolean): Result<Unit> =
        client.setDjProgramLiked(programId, liked)

    /**
     * 发表/回复歌曲评论(xeapi 写通道,官方 App 9.5.x 起唯一通路)。replyTo 非空=回复。
     * 服务端可能按账号/设备风控拒绝,失败透传服务端 msg。
     */
    suspend fun postSongComment(
        songId: String,
        content: String,
        replyTo: Long? = null,
        threadId: String? = null,
    ): Result<Long?> {
        val (id, thread) = commentTarget(songId, threadId).getOrElse { return Result.failure(it) }
        return (if (replyTo != null) client.commentReply(id, replyTo, content, thread) else client.commentAdd(id, content, thread))
    }

    private fun commentTarget(songId: String, threadId: String?): Result<Pair<Long, String>> =
        runCatching {
            if (songId.startsWith(NETEASE_MV_MEDIA_ID_PREFIX)) {
                val id = songId.removePrefix(NETEASE_MV_MEDIA_ID_PREFIX).toLong()
                val expected = "R_MV_5_$id"
                require(threadId == null || threadId == expected) { "MV comment thread mismatch" }
                id to expected
            } else if (threadId?.startsWith("A_DJ_1_") == true) {
                // songId 是节目音频的 mainSong.id；写入目标必须是节目线程。
                require(songId.toLongOrNull() != null) { "Podcast main song id invalid" }
                val programId = threadId.removePrefix("A_DJ_1_").toLong()
                require(programId > 0) { "Podcast program id invalid" }
                programId to threadId
            } else {
                val id = songId.toLong()
                id to "R_SO_4_$id"
            }
        }

    /**
     * 播放页网易详情卡:艺人(头像/粉丝)、专辑(发行日/简介)、互动(红心/评论)五路数据
     * 并行,各自独立降级——哪路失败哪路留空,整卡不因单路失败消失。
     */
    suspend fun getSongInfo(
        songId: String,
        artistId: String?,
        albumId: String?,
    ): NeteaseSongInfoEntity {
        val sid = songId.toLongOrNull() ?: return NeteaseSongInfoEntity()
        val aid = artistId?.toLongOrNull()
        val alid = albumId?.toLongOrNull()
        return coroutineScope {
            val artistDef = async { aid?.let { client.artistDetail(it).getOrNull() } }
            val followerDef = async { aid?.let { client.artistFollowerCount(it).getOrNull() } }
            val albumDef = async { alid?.let { client.albumDetail(it).getOrNull() } }
            val commentDef = async { client.songComments(sid, limit = 10, offset = 0).getOrNull() }
            val likeCountDef = async { client.songRedCount(sid).getOrNull() }
            val artist = artistDef.await()
            val followerCount = followerDef.await()
            val album = albumDef.await()
            val comments = commentDef.await()
            val likeCount = likeCountDef.await()
            NeteaseSongInfoEntity(
                artistId = aid?.toString(),
                artistName = artist?.name,
                // head/info/get 的 avatar 是小尺寸头像,直接铺 973px 宽的艺人卡横幅会糊+裁切
                // 感明显;toNeteaseCoverUrl 整段换 query 成 ?param=1080y1080(裸追加会被
                // 服务端自带处理链忽略,同歌单封面模糊根因)
                artistAvatar =
                    artist?.picUrl
                        ?.replaceFirst("http://", "https://")
                        ?.toNeteaseCoverUrl(1080),
                artistFans = followerCount,
                albumId = alid?.toString(),
                albumName = album?.first?.name,
                albumPublishDate =
                    album?.first?.publishTimeMs?.let { ms ->
                        Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.UTC).date.toString()
                    },
                albumDescription = album?.first?.description?.takeIf { it.isNotBlank() },
                albumTrackCount = album?.first?.trackCount?.takeIf { it > 0 },
                albumCompany = album?.first?.company,
                artistBriefDesc = artist?.briefDesc?.takeIf { it.isNotBlank() },
                likeCount = likeCount,
                commentCount = comments?.totalCount ?: 0,
                hotComments =
                    comments?.hotComments
                        .orEmpty()
                        .sortedByDescending { it.likedCount ?: 0 }
                        .take(2)
                        .map {
                            NeteaseSongInfoEntity.HotComment(
                                nickname = it.nickname,
                                avatarUrl = it.avatarUrl,
                                content = it.content,
                                likedCount = it.likedCount,
                                location = it.location,
                            )
                        },
            )
        }
    }

    // ---------------------------------------------------------------- search (M3 搜索页)

    /** 搜歌曲 → YT SongsResult 形状(搜索页行组件直接渲染;videoId=数字 ID 原文,播放走数字路由取流) */
    suspend fun searchSongsResult(query: String): Result<ArrayList<SongsResult>> =
        client.searchSongs(query).map { r -> ArrayList(r.items.map { it.toSongsResult() }) }

    /** 网易单曲直取(songDetail → Track):deeplink 分享回流(simpmusic://watch?v=<数字id>)在
     *  本地无缓存行时的取曲路径——等价 YT getFullMetadata 的角色。失败返回 null。 */
    suspend fun getNeteaseSongTrack(songId: String): Track? {
        val id = songId.toLongOrNull() ?: return null
        val song = client.songDetail(listOf(id)).getOrNull()?.firstOrNull() ?: return null
        return song.toSongsResult().toTrack()
    }

    /** 批量版权态刷新(喜欢歌曲等本地列表页的显示纠偏):songDetail 顶层 privileges 合并出
     *  的 hasCopyright(与歌单管线同一判定),id→可用态;失败/缺 privileges 的 id 不在返回里。
     *  500/批分片拉全量(CR P2:旧实现 take(500),>500 首的歌永远纠偏不到);任一批失败返回
     *  null——调用方(VM)据此不落"已刷新"标记,下次进入重试。 */
    suspend fun refreshNeteaseSongsAvailability(songIds: List<Long>): Map<Long, Boolean>? {
        val result = mutableMapOf<Long, Boolean>()
        songIds.chunked(500).forEach { batch ->
            val page =
                client.songDetail(batch).getOrNull() ?: return null
            page.forEach { s -> s.hasCopyright?.let { result[s.id] = it } }
        }
        return result
    }

    // ===== MV(2026-10-07 明文 API 探针实证;videoId=NETEASE_MV_<mvid> 哨兵,取流/队列/红心按前缀分流) =====

    /** 歌手 MV 分页(歌手页 MV 货架):Track 16:9 缩略图 → toMediaItem 判 VIDEO → 视频层复用 */
    suspend fun getArtistMvsPaged(
        artistId: Long,
        limit: Int = 30,
        offset: Int = 0,
    ): Result<Pair<List<Track>, Boolean>> =
        client.artistMvs(artistId, limit, offset).map { (mvs, hasMore) ->
            mvs.map { it.toMvTrack() } to hasMore
        }

    /** MV 详情(播放队列取流/Info 卡/评论线程;含 subed 收藏态) */
    suspend fun getMvDetail(mvid: Long): Result<NeteaseMvDetail> = client.mvDetail(mvid)

    /** MV 播放页艺人卡；详情本身只含艺人 id/名称，头像和粉丝数独立降级。 */
    suspend fun getMvArtistInfo(detail: NeteaseMvDetail): NeteaseSongInfoEntity {
        val (artistId, artistName) = detail.artists.firstOrNull()
            ?: return NeteaseSongInfoEntity()
        return coroutineScope {
            val artistDef = async { client.artistDetail(artistId).getOrNull() }
            val followersDef = async { client.artistFollowerCount(artistId).getOrNull() }
            val artist = artistDef.await()
            NeteaseSongInfoEntity(
                artistId = artistId.toString(),
                artistName = artist?.name ?: artistName,
                artistAvatar = artist?.picUrl?.replaceFirst("http://", "https://")?.toNeteaseCoverUrl(1080),
                artistFans = followersDef.await(),
                artistBriefDesc = artist?.briefDesc?.takeIf { it.isNotBlank() },
            )
        }
    }

    /** MV → 队列 Track(菜单"看 MV"/货架起播共用):null=详情拉取失败 */
    suspend fun getMvTrack(mvid: Long): Track? = getMvDetail(mvid).getOrNull()?.toMvTrack()

    /** 已取得 mv/detail 时直接复用，下载管理页重试不再重复请求详情。 */
    fun mvTrackFromDetail(detail: NeteaseMvDetail): Track = detail.toMvTrack()

    /** MV 详情不带歌曲 ID；只接受搜索结果中 mv 字段精确指回该 MV 的歌曲。 */
    suspend fun getMvLinkedSongId(detail: NeteaseMvDetail): String? {
        val artist = detail.artists.firstOrNull()?.second.orEmpty()
        val queries = listOf("${detail.name} $artist".trim(), detail.name).filter { it.isNotBlank() }.distinct()
        for (query in queries) {
            val songs = client.searchSongs(query, limit = 30).getOrNull()?.items.orEmpty()
            val linked = songs.firstOrNull { song ->
                song.mvId == detail.id && detail.artists.any { (artistId, _) -> artistId in song.artistIds }
            } ?: songs.firstOrNull { it.mvId == detail.id }
            if (linked != null) return linked.id.toString()
        }
        return null
    }

    /** 歌曲→关联 MV id(菜单"看 MV"解析):0/null=无 MV */
    suspend fun getNeteaseSongMvId(songId: String): Long? {
        val id = songId.toLongOrNull() ?: return null
        return client.songDetail(listOf(id)).getOrNull()?.firstOrNull()?.mvId
    }

    /** 个性化 MV(编辑推荐,探针实证每日仅 2-3 条;主页已换 latest 数据源,端点保留备用) */
    suspend fun getPersonalizedMvs(): Result<List<Track>> =
        client.personalizedMv().map { list -> list.map { it.toMvTrack() } }

    /** 最新 MV(mv/first,主页货架):无 offset 分页,一次 30 条封顶 */
    suspend fun getMvFirst(): Result<List<Track>> =
        client.mvFirst(limit = 30).map { list -> list.map { it.toMvTrack() } }

    /** MV 总榜(mv/toplist,主页货架):offset 分页 50 条到头,排名=列表顺序 */
    suspend fun getMvToplist(
        limit: Int = 30,
        offset: Int = 0,
    ): Result<Pair<List<Track>, Boolean>> =
        client.mvToplist(limit, offset).map { (mvs, hasMore) -> mvs.map { it.toMvTrack() } to hasMore }

    /** 收藏的 MV 分页(mv/sublist,需登录):列表页用。totalCount=服务端收藏总数,
     *  头部计数用它(已加载条数在翻页完成前小于总数,拿 size 当计数会缩水)。 */
    suspend fun getMvSublistPaged(
        limit: Int = 30,
        offset: Int = 0,
    ): Result<NeteaseMvSublistPage> =
        client.mvSublist(limit, offset).map { sub ->
            NeteaseMvSublistPage(
                mvs = sub.mvs.map { mv -> mv.toMvTrack() },
                hasMore = sub.hasMore,
                totalCount = sub.count,
            )
        }

    /** 收藏的 MV 概要(库页行):总数+首条封面;null=拉取失败/未登录空集 */
    suspend fun getMvSublistSummary(): Pair<Int, List<String>>? =
        client.mvSublist(limit = 3, offset = 0).getOrNull()
            ?.let { sub -> sub.count to sub.mvs.mapNotNull { it.coverUrl } }

    /** 收藏/取消收藏 MV(播放页红心对 MV 的语义=mv/sub;未登录服务端拒绝→false) */
    suspend fun subscribeMv(
        mvid: Long,
        subscribe: Boolean,
    ): Result<Boolean> = client.mvSub(mvid, subscribe)

    /** 搜歌曲分页页(SONGS tab 加载更多):token="offset:<n>"(null=首页);翻完发 null。
     *  more 判定=offset+本页条数<songCount(拿不到 total 时退"满页即有下一页")。 */
    suspend fun searchSongsPage(
        query: String,
        pageToken: String?,
    ): Result<Pair<ArrayList<SongsResult>, String?>> {
        val offset = pageToken?.removePrefix(NETEASE_SEARCH_OFFSET_PREFIX)?.toIntOrNull() ?: 0
        return client.searchSongs(query, limit = NETEASE_SEARCH_PAGE_SIZE, offset = offset).map { r ->
            val items = ArrayList(r.items.map { it.toSongsResult() })
            val hasMore =
                r.totalCount?.let { total -> offset + r.items.size < total }
                    ?: (r.items.size >= NETEASE_SEARCH_PAGE_SIZE)
            items to if (hasMore) "$NETEASE_SEARCH_OFFSET_PREFIX${offset + r.items.size}" else null
        }
    }

    /** 搜歌单 → PlaylistsResult;resultType 置非 "Podcast",点击稳定走 PlaylistDestination(与主页同页) */
    suspend fun searchPlaylistsResult(query: String): Result<ArrayList<PlaylistsResult>> =
        client.searchPlaylists(query).map { r -> ArrayList(r.items.map { it.toPlaylistsResult() }) }

    /** 搜歌手 → ArtistsResult(M6 艺人页未通前,UI 点击提示即将支持) */
    suspend fun searchArtistsResult(query: String): Result<ArrayList<ArtistsResult>> =
        client.searchArtists(query).map { r -> ArrayList(r.items.map { it.toArtistsResult() }) }

    /** 搜 MV → VideosResult(视频 tab):videoId=NETEASE_MV_ 哨兵,UI 点击按前缀分流到
     *  playMv 单曲队列(哨兵队列 loadMore 即止,与歌手页 MV 货架同链路)。
     *  type=1004 分页健康(mvCount+offset),但视频 tab 与 YT 同为一次拉完(30 条),不做分页。 */
    suspend fun searchMvsResult(query: String): Result<ArrayList<VideosResult>> =
        client.searchMvs(query, limit = NETEASE_SEARCH_PAGE_SIZE).map { r ->
            ArrayList(r.items.map { it.toVideosResult() })
        }

    /** 搜电台 → PlaylistsResult(播客 tab):resultType=NETEASE_RADIO_SEARCH_RESULT_TYPE,
     *  UI 点击按它进电台详情页(browseId=纯数字电台 id)。type=1009 服务端硬上限 10 条
     *  且 offset 回空(探针实证),一次拉完即全部结果。 */
    suspend fun searchRadiosResult(query: String): Result<ArrayList<PlaylistsResult>> =
        client.searchDjRadios(query).map { r -> ArrayList(r.items.map { it.toPlaylistsResult() }) }

    /** 搜索建议:歌曲+艺人实体卡(该端点无词联想,queries 恒空) */
    suspend fun searchSuggestData(query: String): Result<SearchSuggestions> =
        client.searchSuggest(query).map { s ->
            SearchSuggestions(
                queries = emptyList(),
                recommendedItems = s.songs.map { it.toSongsResult() } + s.artists.map { it.toArtistsResult() },
            )
        }

    /** 热搜词榜(搜索空态页) */
    suspend fun searchHotWords(): Result<List<NeteaseHotWord>> = client.searchHot()

    // ---------------------------------------------------------------- M5 混合页:私人FM

    /** 私人FM 首批(单批 3 首,页内横滑增量由 [fetchMoreFmContents] 承接,别回到一次多批)。
     *  不复用 toSongHomeItem:那个 artists=null,FM 卡要显示艺人行;videoId=数字 ID 原文。 */
    suspend fun getPersonalFmContents(): Result<List<Content>> =
        client.personalRadio().map { session ->
            session.songs.distinctBy { it.id }.map { it.toMixContent() }
        }

    /** FM 增量:拉一批(**一次请求**)按排除集去重后返回,可能少于 3 首甚至为空(整批
     *  撞重复不自动重试,下次滑到尾/下拉再试)——保证"一次拉取=一次请求=一批"。 */
    suspend fun fetchMoreFmContents(excludeVideoIds: Set<String>): List<Content> =
        client.personalRadio().getOrNull()
            ?.songs
            .orEmpty()
            .filter { it.id.toString() !in excludeVideoIds }
            .map { it.toMixContent() }

    /** FM 垃圾桶:服务端标记不感兴趣,返回补位歌(响应 data[0];拿不到由 [fetchMoreFmContents] 兜底) */
    suspend fun trashFmSong(songId: String): Result<Content?> =
        songId.toLongOrNull()
            ?.let { client.radioTrash(it) }
            ?.mapCatching { replacement -> replacement?.toMixContent() }
            ?: Result.failure(IllegalArgumentException("netease songId 非数字: $songId"))

    /** 红心电台:官方心动模式(/playmode/intelligence/list,PITFALLS 2026-09-25 翻案后接入)。
     *  随机一首红心歌当种子 + 红心歌单 pid,一次拉 ~150 首个性化推荐(每次调用重掷一版,
     *  与旧方案"每次随机"的心智一致);队列挂 FM 哨兵播完自动接私人FM 续批。 */
    suspend fun getHeartRadioContents(): Result<List<Content>> =
        runCatching {
            val account = client.getAccountStatus().getOrNull()?.takeIf { it.userId != 0L }
                ?: error("未登录网易云")
            val likedPlaylistId = client.likedPlaylistId(account.userId).getOrNull()
            check(likedPlaylistId != null && likedPlaylistId > 0L) { "红心歌单缺失" }
            val seed =
                client.userLikedSongIds(account.userId).getOrNull().orEmpty().randomOrNull()
                    ?: error("红心歌单为空")
            client.heartModeList(seed, likedPlaylistId).getOrThrow().map { it.toMixContent() }
        }

    /** 红心电台旧方案(红心随机 30 首本地洗牌):心动模式端点不可用时的回退备胎,暂不使用。 */
    suspend fun getHeartRadioContentsLegacyShuffle(): Result<List<Content>> =
        runCatching {
            val account = client.getAccountStatus().getOrNull()?.takeIf { it.userId != 0L }
                ?: error("未登录网易云")
            val liked = client.userLikedSongIds(account.userId).getOrNull().orEmpty()
            val picked = liked.shuffled().take(30)
            check(picked.isNotEmpty()) { "红心歌单为空" }
            client.songDetail(picked).getOrNull().orEmpty().map { it.toMixContent() }
        }

    /** 每日推荐 30 首(需登录)→ Content 列表。主页只放了每日推荐歌单,这 30 首歌是
     *  混合页的增量数据。日更新缓存:服务端每天 0 点换一批——当日命中会话缓存或
     *  DataStore 持久缓存(进程重启也免拉),跨日/force 才走网络。Mutex 单飞防并发双拉。
     *  注意端点 afresh=true 会每次重掷一版,force 调用须节制(下拉刷新不重拉本区)。 */
    suspend fun getDailyRecommendContents(force: Boolean = false): Result<List<Content>> =
        dailyMutex.withLock {
            val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toEpochDays()
            if (!force) {
                val cached = dailySessionCache ?: readPersistedDailyCache()?.also { dailySessionCache = it }
                if (cached != null && cached.epochDay == today && cached.songs.isNotEmpty()) {
                    return@withLock Result.success(cached.songs.map { it.toMixContent() })
                }
            }
            client.dailyRecommendSongs().map { songs ->
                val cache =
                    NeteaseDailyCache(
                        epochDay = today,
                        songs =
                            songs.map {
                                NeteaseDailyCacheSong(
                                    id = it.id,
                                    name = it.name,
                                    artists = it.artists,
                                    artistIds = it.artistIds,
                                    albumId = it.albumId,
                                    albumName = it.albumName,
                                    durationMs = it.durationMs,
                                    coverUrl = it.coverUrl,
                                )
                            },
                    )
                dailySessionCache = cache
                runCatching { dataStoreManager.putString(NETEASE_DAILY_CACHE_KEY, json.encodeToString(cache)) }
                cache.songs.map { it.toMixContent() }
            }
        }

    private suspend fun readPersistedDailyCache(): NeteaseDailyCache? =
        runCatching { dataStoreManager.getString(NETEASE_DAILY_CACHE_KEY).first() }.getOrNull()
            ?.let { runCatching { json.decodeFromString<NeteaseDailyCache>(it) }.getOrNull() }

    private val dailyMutex = Mutex()

    private var dailySessionCache: NeteaseDailyCache? = null

    /** 混合页卡用 Content:填 artists(带 id,贯通播放页艺人跳转);videoId=数字 ID 原文。
     *  album 也必须带上(toSongEntity 的 albumId 取 Content.album?.id):此前恒 null,
     *  每日推荐/新歌速递/最近在听/电台/心动起播的歌三点菜单没"专辑"行、播放页说明卡
     *  发行信息全空、Info 面板专辑"未知"——同 toSongEntity 注释记载的 artistId 家族坑。 */
    private fun NeteaseSong.toMixContent(): Content =
        Content(
            album = albumId?.let { Album(id = it.toString(), name = albumName ?: "") },
            artists =
                artists.mapIndexed { index, name ->
                    Artist(id = artistIds.getOrNull(index)?.toString(), name = name)
                },
            description = null,
            isExplicit = false,
            playlistId = null,
            browseId = null,
            thumbnails = coverUrl.toThumbnails(),
            title = name,
            videoId = id.toString(),
            views = null,
            durationSeconds = (durationMs / 1000).toInt(),
        )

    /** 持久缓存条目 → Content(字段同 toMixContent,日缓存命中路径专用) */
    private fun NeteaseDailyCacheSong.toMixContent(): Content =
        Content(
            album = albumId?.let { Album(id = it.toString(), name = albumName ?: "") },
            artists =
                artists.mapIndexed { index, name ->
                    Artist(id = artistIds.getOrNull(index)?.toString(), name = name)
                },
            description = null,
            isExplicit = false,
            playlistId = null,
            browseId = null,
            thumbnails = coverUrl.toThumbnails(),
            title = name,
            videoId = id.toString(),
            views = null,
            durationSeconds = (durationMs / 1000).toInt(),
        )

    // ------------------------------------------------ 混合页:新歌速递 + 最近在听

    /** 新歌速递(地区维度,与主页"推荐新歌"个性化不同源):分区会话缓存 10min(key=areaId),
     *  chips 切换不打网络;Mutex 单飞。areaId 取值见 [com.maxrave.netease.newSongsExpress]。 */
    private val expressMutex = Mutex()

    private val expressCache = mutableMapOf<Int, Pair<List<Content>, kotlin.time.TimeMark>>()

    @OptIn(kotlin.time.ExperimentalTime::class)
    suspend fun getNewSongExpress(
        areaId: Int = 7,
        force: Boolean = false,
    ): Result<List<Content>> =
        expressMutex.withLock {
            if (!force) {
                expressCache[areaId]?.let { (list, mark) ->
                    if (mark.elapsedNow() < 10.minutes && list.isNotEmpty()) {
                        return@withLock Result.success(list)
                    }
                }
            }
            client.newSongsExpress(areaId).map { songs ->
                val contents = songs.map { it.toMixContent() }
                if (contents.isNotEmpty()) expressCache[areaId] = contents to TimeSource.Monotonic.markNow()
                contents
            }
        }

    private var recentCache: Pair<List<Content>, kotlin.time.TimeMark>? = null

    /** 最近在听(网易侧听歌周榜,已按播放次数降序;不含本应用播放——无网易侧回传):
     *  会话缓存 10min;未登录/空榜返回空表。上限 [NETEASE_RECENT_MAX] 条。 */
    @OptIn(kotlin.time.ExperimentalTime::class)
    suspend fun getRecentPlayedContents(): Result<List<Content>> =
        runCatching {
            recentCache?.let { (list, mark) ->
                if (mark.elapsedNow() < 10.minutes && list.isNotEmpty()) return@runCatching list
            }
            val account = client.getAccountStatus().getOrNull()?.takeIf { it.userId != 0L }
                ?: error("未登录网易云")
            val list =
                client.playRecord(account.userId).getOrNull().orEmpty()
                    .map { (song, _) -> song.toMixContent() }
                    .take(NETEASE_RECENT_MAX)
            if (list.isNotEmpty()) recentCache = list to TimeSource.Monotonic.markNow()
            list
        }

    // ---------------------------------------------------------------- M6: 专辑/歌手页同页路由

    /** 专辑详情 → AlbumBrowse(AlbumScreen 按数字 browseId 分流到这)。 */
    suspend fun getAlbumBrowseData(albumId: String): Result<AlbumBrowse> =
        runCatching {
            val id = albumId.toLongOrNull() ?: error("netease albumId 非数字: $albumId")
            val (album, songs) = client.albumDetail(id).getOrNull() ?: error("专辑不存在: $albumId")
            AlbumBrowse(
                // artistId 缺失(合辑/官方账号专辑)时置空串,AlbumScreen 的 isNotEmpty 守卫让歌手名不可点
                artists = listOf(Artist(id = album.artistId?.toString() ?: "", name = album.artistName ?: "网易云音乐")),
                audioPlaylistId = "",
                description = album.description,
                duration = "",
                durationSeconds = songs.sumOf { (it.durationMs / 1000).toInt() },
                thumbnails = album.coverUrl.toThumbnails(),
                title = album.name,
                trackCount = songs.size,
                tracks = songs.map { it.toTrackPlaylist(likedIdsOrNull().orEmpty().contains(it.id)) },
                type = "album",
                year = album.publishTimeMs?.let { (it / 31_536_000_000L + 1970).toString() } ?: "",
            )
        }

    /** 歌手详情 → ArtistBrowse(ArtistScreen 按数字 channelId 分流到这):
     *  详情+热门歌曲50+专辑30+相似歌手并行;电台/随机播/单曲/MV 是 YT 专属,置 null 隐藏。 */
    suspend fun getArtistBrowseData(artistId: String): Result<ArtistBrowse> =
        runCatching {
            val id = artistId.toLongOrNull() ?: error("netease artistId 非数字: $artistId")
            coroutineScope {
                val detailDeferred = async { client.artistDetail(id).getOrNull() }
                val songsDeferred = async { client.artistSongs(id).getOrNull() }
                val albumsDeferred = async { client.artistAlbums(id).getOrNull() }
                val similarDeferred = async { client.similarArtists(id).getOrNull() }
                val dynamicDeferred = async { client.artistDynamic(id).getOrNull() }
                val detail = detailDeferred.await() ?: error("歌手不存在: $artistId")
                val songs = songsDeferred.await()?.items.orEmpty()
                val albums = albumsDeferred.await()?.first.orEmpty()
                val similar = similarDeferred.await().orEmpty()
                // 按 type 拆单曲/专辑两组(与 getArtistMoreAlbums 同规则,保持行内与"更多"页一致)
                val singleItems = albums.filter { it.type == "Single" }
                val albumItems = albums.filter { it.type != "Single" }
                ArtistBrowse(
                    albums =
                        if (albumItems.isEmpty()) {
                            null
                        } else {
                            Albums(
                                browseId = id,
                                params = "", // 网易一次性给全,无"更多"页
                                results =
                                    albumItems.map {
                                        ResultAlbum(
                                            browseId = it.id.toString(),
                                            isExplicit = false,
                                            thumbnails = it.coverUrl.toThumbnails(),
                                            title = it.name,
                                            year = it.publishTimeMs?.let { p -> (p / 31_536_000_000L + 1970).toString() } ?: "",
                                        )
                                    },
                            )
                        },
                    channelId = id.toString(),
                    description = detail.briefDesc,
                    name = detail.name,
                    radioId = null,
                    related =
                        if (similar.isEmpty()) {
                            null
                        } else {
                            Related(
                                browseId = id,
                                results =
                                    similar.map {
                                        ResultRelated(
                                            browseId = it.id.toString(),
                                            subscribers = "",
                                            thumbnails = it.picUrl.toThumbnails(),
                                            title = it.name,
                                        )
                                    },
                            )
                        },
                    shuffleId = null,
                    singles =
                        if (singleItems.isEmpty()) {
                            null
                        } else {
                            Singles(
                                browseId = id.toString(),
                                params = "", // 同 albums:网易一次性给全
                                results =
                                    singleItems.map {
                                        ResultSingle(
                                            browseId = it.id.toString(),
                                            thumbnails = it.coverUrl.toThumbnails(),
                                            title = it.name,
                                            year = it.publishTimeMs?.let { p -> (p / 31_536_000_000L + 1970).toString() } ?: "",
                                        )
                                    },
                            )
                        },
                    songs =
                        if (songs.isEmpty()) {
                            null
                        } else {
                            Songs(browseId = null, results = songs.map { it.toResultSong() })
                        },
                    video = null,
                    featuredOn = null,
                    videoList = null,
                    subscribed = dynamicDeferred.await()?.followed,
                    subscribers = null,
                    thumbnails = detail.picUrl.toThumbnails(),
                    views = null,
                )
            }
        }

    /** 关注/取关网易歌手(艺人页按钮;M9 的"YT↔网易关注同步"是另一回事) */
    suspend fun subscribeArtistNetease(
        artistId: String,
        subscribe: Boolean,
    ): Result<Boolean> =
        artistId.toLongOrNull()
            ?.let { client.subscribeArtist(it, subscribe) }
            ?: Result.failure(IllegalArgumentException("netease artistId 非数字: $artistId"))

    /** 相似歌曲分页页(SimilarSongsScreen):/v1/discovery/simiSong 原生 offset 分页。
     *  响应无 total,hasMore=本页满批近似(不足一整批即见底)。 */
    suspend fun getSimilarSongsPage(
        songId: String,
        offset: Int,
        limit: Int = 30,
    ): Result<Pair<List<ResultSong>, Boolean>> =
        runCatching {
            val id = songId.toLongOrNull() ?: error("netease songId 非数字: $songId")
            val page = client.similarSongs(id, limit = limit, offset = offset).getOrThrow()
            page.map { it.toResultSong() } to (page.size >= limit)
        }

    /** 网易艺人"全部歌曲"分页页(MoreSongsScreen):/v1/artist/songs 原生 order(hot/time)
     *  +limit/offset。返回 (曲目, hasMore);艺人页人气区只展示热门 50,这里给全量+按时间排序。 */
    suspend fun getArtistSongsPage(
        artistId: String,
        order: String,
        offset: Int,
        limit: Int = 50,
    ): Result<Pair<List<ResultSong>, Boolean>> =
        runCatching {
            val id = artistId.toLongOrNull() ?: error("netease artistId 非数字: $artistId")
            val page = client.artistSongs(id, order = order, limit = limit, offset = offset).getOrThrow()
            val more =
                page.totalCount?.let { total -> offset + page.items.size < total }
                    ?: (page.items.size >= limit)
            page.items.map { it.toResultSong() } to more
        }

    // ---------------------------------------------------------------- 播客 tab(dj 电台/节目,端点形状对齐 Melodia 真机抓包)

    /** 播客电台分类(公开,19 个) */
    suspend fun getPodcastCategories(): Result<List<NeteasePodcastCategory>> =
        runCatching { client.podcastCategories().getOrThrow() }

    /** 推荐/最新节目分页页:cateId=null 不限分类,响应自带 more */
    suspend fun getRecommendPodcastProgramsPage(
        cateId: Long?,
        offset: Int,
        limit: Int = 30,
    ): Result<Pair<List<NeteaseDjProgram>, Boolean>> =
        runCatching { client.recommendPodcastPrograms(cateId, limit = limit, offset = offset).getOrThrow() }

    /** 电台节目列表分页页(电台详情页,offset 分页,asc=false 默认新→旧) */
    /** byradio 连续调用会被网易限流(HTTP 200+空数据或 code=405"操作频繁"——用户快速连逛
     *  几个电台必中,同一电台"先空后有"即此)。真串行+最小间隔:请求本身也在锁内——
     *  只锁等待/时间戳的话,两个慢请求仅错开开始时间、网络在途仍重叠(CR-28)。
     *  连点自动排队不触发限流;调用方取消时 withLock 随协程取消释放,不会永久占锁 */
    private val byradioMutex = Mutex()
    private var lastByradioMark: kotlin.time.TimeSource.Monotonic.ValueTimeMark? = null

    suspend fun getDjRadioProgramsPage(
        radioId: Long,
        offset: Int,
        limit: Int = 30,
        asc: Boolean = false,
    ): Result<Pair<List<NeteaseDjProgram>, Boolean>> =
        runCatching {
            byradioMutex.withLock {
                lastByradioMark?.let { last ->
                    val elapsed = last.elapsedNow()
                    val minGap = 800.milliseconds
                    if (elapsed < minGap) delay(minGap - elapsed)
                }
                lastByradioMark = kotlin.time.TimeSource.Monotonic.markNow()
                client.djRadioPrograms(radioId, limit = limit, offset = offset, asc = asc).getOrThrow()
            }
        }

    /** 单节目详情(按 id 直取,播客续播跨页找回;节目不存在=失败走回落) */
    suspend fun getDjProgramDetail(programId: Long): Result<NeteaseDjProgram> =
        runCatching { client.djProgramDetail(programId).getOrThrow() }

    /** 猜你喜欢电台(需登录;未登录服务端返回空列表,按成功空处理让 UI 隐藏该区块)。
     *  limit:发现页货架用默认 10,二级页放大一次拉全。 */
    suspend fun getPersonalizedDjRadios(limit: Int = 10): Result<List<NeteaseDjRadio>> =
        runCatching { client.personalizedDjRadios(limit = limit).getOrThrow() }

    /** 精选电台(公开) */
    suspend fun getRecommendDjRadios(): Result<List<NeteaseDjRadio>> =
        runCatching { client.recommendDjRadios().getOrThrow() }

    /** 电台榜(type 0 新晋 / 1 热门) */
    suspend fun getDjRadioToplist(
        limit: Int = 20,
        type: Int = 1,
    ): Result<List<NeteaseDjRadio>> =
        runCatching { client.djRadioToplist(limit = limit, type = type).getOrThrow() }

    /** 热门节目榜(公开;元素是节目形状,可播判定同 toResultSong) */
    suspend fun getDjProgramToplist(): Result<List<NeteaseDjProgram>> =
        runCatching { client.djProgramToplist().getOrThrow() }

    /** 分类下电台列表(公开分页,/djradio/hot;type 分档:0=上升最快/1=最热,官方分类页双 tab) */
    suspend fun getDjRadiosByCategory(
        cateId: Long,
        offset: Int,
        limit: Int = 30,
        type: Int? = null,
    ): Result<Pair<List<NeteaseDjRadio>, Boolean>> =
        runCatching { client.djRadiosByCategory(cateId, limit = limit, offset = offset, type = type).getOrThrow() }

    /** 我的订阅电台(需登录) */
    suspend fun getMyDjRadios(): Result<List<NeteaseDjRadio>> =
        runCatching {
            val uid = client.getAccountStatus().getOrNull()?.userId
            if (uid == null || uid == 0L) error("未登录")
            client.userDjRadios(limit = 100, offset = 0).getOrThrow()
        }

    /** 电台详情(eapi /djradio/get,含 subed 已订阅态) */
    suspend fun getDjRadioDetail(radioId: Long): Result<NeteaseDjRadio> =
        runCatching { client.djRadioDetail(radioId).getOrThrow() }

    /** 订阅/退订电台。**登录态必须先验:未登录时服务端也回 code 200(假成功)**(Melodia 抓包注释+本仓
     *  cloud-write 铁律同源);客户端先 getAccountStatus 拦一道。 */
    suspend fun setDjRadioSubscribed(
        radioId: Long,
        subscribe: Boolean,
    ): Result<Boolean> =
        runCatching {
            val uid = client.getAccountStatus().getOrNull()?.userId
            if (uid == null || uid == 0L) error("未登录")
            client.subDjRadio(radioId, subscribe).getOrThrow()
        }

    // ---------------------------------------------------------------- 主页 M6 行:热门歌手 + 新碟上架

    /** 热门歌手榜 → ArtistsResult(主页行;点击进艺人页)。行缓存 10min。 */
    suspend fun getTopArtists(
        limit: Int = 30,
        force: Boolean = false,
    ): Result<ArrayList<ArtistsResult>> {
        topArtistsCache.get(force)?.let { return Result.success(it) }
        return client
            .topArtists(limit)
            .map { list -> ArrayList(list.map { it.toArtistsResult() }) }
            .onSuccess { topArtistsCache.set(it) }
    }

    /** 新碟上架 → AlbumsResult(主页行;点击进专辑页,与搜索专辑 tab 同形状)。
     *  分地区缓存 10min(area: ALL/ZH/EA/KR/JP),chips 切换不打网络。 */
    private val newAlbumsAreaCache = mutableMapOf<String, RowCache<ArrayList<AlbumsResult>>>()

    suspend fun getNewAlbums(
        area: String = "ALL",
        limit: Int = 30,
        force: Boolean = false,
    ): Result<ArrayList<AlbumsResult>> {
        val cache = newAlbumsAreaCache.getOrPut(area) { RowCache() }
        cache.get(force)?.let { return Result.success(it) }
        return client
            .newAlbums(area = area, limit = limit)
            .map { list -> ArrayList(list.map { it.toAlbumsResult() }) }
            .onSuccess { cache.set(it) }
    }

    /** 新碟上架二级页分页(2026-10-13,/album/new limit+offset):独立于主页行缓存
     *  (二级页首页也走网络,不做 10min TTL);服务端若不认 offset 会翻回重复页,
     *  VM 侧按 browseId 去重+进度判定兜底(与精品歌单页同防线)。 */
    suspend fun getNewAlbumsPage(
        area: String = "ALL",
        limit: Int = 30,
        offset: Int = 0,
    ): Result<ArrayList<AlbumsResult>> =
        client
            .newAlbums(area = area, limit = limit, offset = offset)
            .map { list -> ArrayList(list.map { it.toAlbumsResult() }) }

    /** 关注的歌手行(/artist/sublist,需登录);行缓存 10min */
    suspend fun getSubscribedArtists(force: Boolean = false): Result<ArrayList<ArtistsResult>> {
        subArtistsCache.get(force)?.let { return Result.success(it) }
        return client
            .subscribedArtists()
            .map { list -> ArrayList(list.map { it.toArtistsResult() }) }
            .onSuccess { subArtistsCache.set(it) }
    }

    /** 收藏的专辑行(/mine/rn/resource/list,需登录);行缓存 10min */
    suspend fun getStarredAlbums(force: Boolean = false): Result<ArrayList<AlbumsResult>> {
        starredAlbumsCache.get(force)?.let { return Result.success(it) }
        val account =
            client.getAccountStatus().getOrNull()?.takeIf { it.userId != 0L }
                ?: return Result.failure(IllegalStateException("未登录网易云"))
        return client
            .userStaredAlbums(account.userId)
            .map { list -> ArrayList(list.map { it.toAlbumsResult() }) }
            .onSuccess { starredAlbumsCache.set(it) }
    }

    /**
     * 艺人页"更多专辑/单曲"(AlbumRepository.getAlbumMore 的 MPAD{数字} 路由):按 more 翻页拉全——
     * NotifyWork 的快照 diff 只对全集才有意义,首页截断会让边缘专辑随服务端排序抖动进出窗口,
     * 回归就是重复通知。按 type 拆不相交的两组(单曲=Single,专辑/EP/未知归专辑组)。不相交是
     * 硬约束——NotifyWork 对 ALBUM/SINGLE 两个参数各调一次,同一张发行若同时落两组会发两条重复通知。
     * 返回 null=请求失败(调用方跳过快照写入),空列表=成功但该艺人无此类型发行。
     *
     * 调用方几乎总是 ALBUM/SINGLE 成对并发请求(NotifyWork 的 combine):若各自翻页,同一艺人
     * 的全量列表要拉两遍(CR-18,最多 2×10 页,纯浪费且双倍风控暴露)。故分页结果按艺人做
     * 单飞+短窗复用——先到者在锁内翻页,后来者等锁后直接拿同一份,再按各自 type 拆分。
     * 失败不缓存(后来者会重试);窗口 30s,跨扫描轮次(12h)必然重新拉取。
     */
    private val artistAlbumsFetchMutex = Mutex()
    private var artistAlbumsFetchCache: Pair<Long, Pair<List<NeteaseAlbum>, kotlin.time.TimeMark>>? = null

    suspend fun getArtistMoreAlbums(
        artistId: Long,
        singles: Boolean = false,
    ): ArrayList<AlbumsResult>? {
        val all = artistAlbumsFetchMutex.withLock {
            val cached = artistAlbumsFetchCache
            if (cached != null && cached.first == artistId && cached.second.second.elapsedNow() < 30.seconds) {
                cached.second.first
            } else {
                val fetched = fetchArtistAlbumsPaginated(artistId) ?: return null
                artistAlbumsFetchCache = artistId to (fetched to TimeSource.Monotonic.markNow())
                fetched
            }
        }
        return splitByType(singles, all)
    }

    private suspend fun fetchArtistAlbumsPaginated(artistId: Long): List<NeteaseAlbum>? {
        val all = ArrayList<NeteaseAlbum>()
        var offset = 0
        repeat(NETEASE_ARTIST_ALBUMS_MAX_PAGES) {
            val page = client.artistAlbums(artistId, limit = NETEASE_ARTIST_ALBUMS_PAGE, offset = offset).getOrNull() ?: return null
            val (items, more) = page
            all += items
            if (!more || items.isEmpty()) return all
            offset += items.size
            // 同艺人连续翻页留间隔防风控(与 NotifyWork NETEASE_POLL_GAP_MS 同理由)
            delay(NETEASE_ARTIST_ALBUMS_PAGE_GAP_MS)
        }
        return all
    }

    private fun splitByType(
        singles: Boolean,
        all: List<NeteaseAlbum>,
    ): ArrayList<AlbumsResult> = ArrayList(all.filter { (it.type == "Single") == singles }.map { it.toAlbumsResult() })

    /** 搜专辑 → AlbumsResult(搜索 tab;netease 数字 browseId → AlbumScreen 同页路由)。 */
    suspend fun searchAlbumsResult(query: String): Result<ArrayList<AlbumsResult>> =
        client.searchAlbums(query).map { r -> ArrayList(r.items.map { it.toAlbumsResult() }) }
}

// ----------------------------------------------------------------------------
// DTO → YTM 形状实体映射
// ----------------------------------------------------------------------------

/** 分类封面持久缓存条目(与 YT HomeRepositoryImpl.MoodArtwork 同构,共用 moodArtworkCache 存储) */
@Serializable
private data class NeteaseMoodArtwork(
    val url: String,
    val cachedAt: Long,
) {
    fun isStale(): Boolean = Clock.System.now().toEpochMilliseconds() - cachedAt > NETEASE_ARTWORK_TTL_MILLIS
}

private const val NETEASE_ARTWORK_TTL_MILLIS = 7L * 24 * 60 * 60 * 1000

/** 歌单信息编辑(改名/描述/标签)写后回读对账前的等待:服务端异步落库,实测秒级 */
private const val NETEASE_PLAYLIST_EDIT_READBACK_DELAY_MS = 1200L

/** 回读对账失败后的重试间隔(写刚拿到 200 回包,回读失败多为瞬时抖动) */
private const val NETEASE_PLAYLIST_EDIT_READBACK_RETRY_MS = 800L

/** 艺人专辑翻页(getArtistMoreAlbums):页大小/页间防风控间隔/页数上限(500 张封顶,防极端艺人打爆请求) */
private const val NETEASE_ARTIST_ALBUMS_PAGE = 50

private const val NETEASE_ARTIST_ALBUMS_PAGE_GAP_MS = 500L

private const val NETEASE_ARTIST_ALBUMS_MAX_PAGES = 10

/** 每日推荐 30 首的持久缓存形状(混合页;epochDay 用本地日,跨日即失效重拉)。
 *  artistIds/albumId/albumName 带默认值:旧缓存 JSON(v2 之前)缺字段按默认解析不崩,
 *  但 key 已换 v2 一次性作废,避免旧形状命中后当天继续缺艺人/专辑 id。 */
@Serializable
private data class NeteaseDailyCacheSong(
    val id: Long,
    val name: String,
    val artists: List<String>,
    val artistIds: List<Long> = emptyList(),
    val albumId: Long? = null,
    val albumName: String? = null,
    val durationMs: Long,
    val coverUrl: String? = null,
)

@Serializable
private data class NeteaseDailyCache(
    val epochDay: Long,
    val songs: List<NeteaseDailyCacheSong>,
)

private const val NETEASE_DAILY_CACHE_KEY = "netease_daily_songs_cache_v2"

/** 最近在听分区上限(混合页) */
private const val NETEASE_RECENT_MAX = 50

private val artworkJson = Json { ignoreUnknownKeys = true }

/** tag 页排序档位(UI chip ↔ 仓库取数参数)。注意:/playlist/list 的 order 实测只支持 hot,
 *  new 返回空表(weapi/明文皆然)——所以只有热门/精品两档,别再加 NEW。 */
enum class NeteaseTagOrder {
    HOT, // /playlist/list order=hot(网页版歌单广场热度序)
    HQ, // 精品歌单(高质量接口,游标分页)
}

/** 单张网易歌单 → moodmoments.Content(二级页网格卡;与 toMoodsMomentObject 的行映射同款字段) */
private fun NeteasePlaylist.toMoodContentItem(): MoodContent =
    MoodContent(
        playlistBrowseId = id.toString(),
        subtitle = (creatorNickname ?: description.sanitizeCardSubtitle()).orEmpty(),
        thumbnails =
            coverUrl?.let {
                listOf(Thumbnail(height = 540, url = it.toNeteaseCoverUrl() ?: it, width = 540))
            },
        title = name,
    )

/** 分类歌单列表 → YT MoodsMomentObject 形状(MoodScreen/NeteaseTagScreen 通用渲染) */
private fun List<NeteasePlaylist>.toMoodsMomentObject(tag: String): MoodsMomentObject? =
    if (isEmpty()) {
        null
    } else {
        MoodsMomentObject(
            endpoint = "",
            header = tag,
            params = tag,
            items =
                listOf(
                    MoodItemShelf(
                        header = tag,
                        contents =
                            map { pl ->
                                MoodContent(
                                    playlistBrowseId = pl.id.toString(),
                                    subtitle = (pl.creatorNickname ?: pl.description.sanitizeCardSubtitle()).orEmpty(),
                                    thumbnails =
                                        pl.coverUrl?.let {
                                            listOf(Thumbnail(height = 540, url = it.toNeteaseCoverUrl() ?: it, width = 540))
                                        },
                                    title = pl.name,
                                )
                            },
                    ),
                ),
        )
    }

private const val VIDEO_TYPE_SONG = "MUSIC_VIDEO_TYPE_ATV"

/** 网易取流结果带格式:level(档位 key)/mimeType(audio/mpeg|audio/flac),喂 codec 徽章 */
data class NeteaseStreamInfo(
    val url: String,
    val mimeType: String?,
    val level: String?,
    val bitrate: Long? = null,
)

/** 网易歌可播性(songDetail privilege 判定),喂"无版权歌曲动作"的分流 */
enum class NeteasePlayability {
    /** 有版权且无付费墙 */
    PLAYABLE,

    /** 无版权/下架(灰歌,privilege.st!=0 或 fee=-1) */
    NO_COPYRIGHT,

    /** 有版权但付费墙(VIP 专属 fee=1/专辑购买 fee=4):非会员取不到完整流 */
    PAYWALLED,
}

internal fun NeteaseSong.toSongEntity(): SongEntity =
    SongEntity(
        videoId = id.toString(),
        source = MusicSource.NETEASE.name,
        albumId = albumId?.toString(),
        albumName = albumName,
        // 艺人页 M6 已通:artistId 从此带上(toSong 已解析 ar[].id)。此前留空的年代,
        // simiSong 电台/FM/每日推荐播的歌 artistId 为空串,播放页艺人卡拿不到头像/粉丝,
        // 艺人跳转也静默无效。
        artistId = artistIds.map { it.toString() },
        artistName = artists,
        duration = durationMs.toMinutesSeconds(),
        durationSeconds = (durationMs / 1000).toInt(),
        isAvailable = hasCopyright ?: true,
        isExplicit = false,
        likeStatus = "INDIFFERENT",
        // 双档(与 YT 队列 544 同哲学):数据侧给 500 档喂通知栏/迷你条/列表行等小槽位;
        // 播放页大图走 PlayerPageArtwork.toHiResArtworkUrl 请求侧升 1080,导出封面用
        // 播放页已解码的 1080 位图——不再全量 1080(小槽位每张多下 ~200KB 纯浪费)。
        thumbnails = coverUrl.toNeteaseCoverUrl(),
        title = name,
        videoType = VIDEO_TYPE_SONG,
        category = null,
        resultType = "song",
    )

internal fun NeteasePlaylist.toPlaylistEntity(): PlaylistEntity =
    PlaylistEntity(
        id = id.toString(),
        source = MusicSource.NETEASE.name,
        // 创建者昵称:库页 tile 副标题显示"创建者"而不是占位"歌单",也方便肉眼区分自建/收藏
        author = creatorNickname,
        description = description.orEmpty(),
        duration = "",
        durationSeconds = 0,
        thumbnails = coverUrl.toNeteaseCoverUrl().orEmpty(),
        title = name,
        trackCount = trackCount,
        tracks = null,
    )

private fun List<NeteasePlaylist>.toPlaylistHomeItem(title: String): HomeItem =
    HomeItem(
        title = title,
        contents =
            map { pl ->
                Content(
                    album = null,
                    artists = null,
                    // 推荐接口的 description 常是 "0"/"1"/"2" 这类数字,清掉回退到作者
                    // (2026-10-13 用户反馈"副标题应显示作者,咋都显示歌单"——UI 对
                    // playlistId+无 description 的卡回退占位串"歌单";description 填
                    // creatorNickname 即可显示作者,雷达歌单等官方单也照实显示创建者)
                    description = pl.creatorNickname ?: pl.description.sanitizeCardSubtitle(),
                    isExplicit = false,
                    playlistId = pl.id.toString(),
                    browseId = null,
                    thumbnails = pl.coverUrl.toThumbnails(),
                    title = pl.name,
                    videoId = null,
                    views = pl.playCount?.toString(),
                )
            },
    )

private fun List<NeteaseSong>.toSongHomeItem(title: String): HomeItem =
    HomeItem(
        title = title,
        contents =
            map { song ->
                Content(
                    album = null,
                    artists =
                        song.artists.mapIndexed { index, name ->
                            Artist(id = song.artistIds.getOrNull(index)?.toString(), name = name)
                        },
                    description = null,
                    isExplicit = false,
                    playlistId = null,
                    browseId = null,
                    thumbnails = song.coverUrl.toThumbnails(),
                    title = song.name,
                    videoId = song.id.toString(),
                    views = null,
                    durationSeconds = (song.durationMs / 1000).toInt(),
                )
            },
    )

/** 歌单卡副标题净化:纯数字/空白视为无描述(网易推荐接口的 description 是 0/1/2 序号) */
private fun String?.sanitizeCardSubtitle(): String? =
    this?.trim()?.takeIf { it.isNotEmpty() && !it.all(Char::isDigit) }

/** 云盘详情页数据(首页/续拉同形):曲目+下页游标(null=到底)+容量(头部展示用)。
 *  tracks 已转 browse.album.Track(toTrackPlaylist 为模块 internal,VM/续拉两侧直接消费) */
data class NeteaseCloudDiskBrowse(
    val tracks: List<Track>,
    val nextOffset: Int?,
    val totalCount: Int,
    val usedSizeBytes: Long?,
    val maxSizeBytes: Long?,
)

/** NeteaseSong → 歌单页曲目形状(PlaylistBrowse.tracks = browse.album.Track) */
internal fun NeteaseSong.toTrackPlaylist(liked: Boolean = false): com.maxrave.domain.data.model.browse.album.Track =
    com.maxrave.domain.data.model.browse.album.Track(
        album =
            com.maxrave.domain.data.model.searchResult.songs.Album(
                id = albumId?.toString() ?: "",
                name = albumName ?: "",
            ),
        artists =
            artists.mapIndexed { index, name ->
                com.maxrave.domain.data.model.searchResult.songs.Artist(
                    id = artistIds.getOrNull(index)?.toString(),
                    name = name,
                )
            },
        duration = durationMs.toMinutesSeconds(),
        durationSeconds = (durationMs / 1000).toInt(),
        isAvailable = hasCopyright ?: true,
        isExplicit = false,
        // 歌单/专辑页歌曲行的红心:吃云村 likedIds(OR 合并缓存),此前恒 INDIFFERENT——
        // 收藏歌单里明明红心过的歌全显示空心("收藏歌单中的红心状态不对")
        likeStatus = if (liked) "LIKE" else "INDIFFERENT",
        thumbnails = coverUrl.toThumbnails(),
        title = name,
        videoId = id.toString(),
        videoType = "MUSIC_VIDEO_TYPE_ATV",
        category = null,
        feedbackTokens = null,
        resultType = "song",
    )

/** MV → 队列 Track:videoId=NETEASE_MV_<mvid> 哨兵;16:9 缩略图(width≠height)驱动
 *  toMediaItem 的 isSong 启发式判 VIDEO → 视频层/合并工厂全按视频走。封面走 16:9 原图,
 *  不吃 toNeteaseCoverUrl 的方形 param 变换(会裁坏横版构图)。 */
internal fun NeteaseMv.toMvTrack(): com.maxrave.domain.data.model.browse.album.Track =
    com.maxrave.domain.data.model.browse.album.Track(
        album = null,
        artists =
            listOfNotNull(
                artistId?.let { artistId ->
                    com.maxrave.domain.data.model.searchResult.songs.Artist(
                        id = artistId.toString(),
                        name = artistName ?: "",
                    )
                },
            ),
        duration = durationMs.toMinutesSeconds(),
        durationSeconds = (durationMs / 1000).toInt(),
        isAvailable = true,
        isExplicit = false,
        likeStatus = "INDIFFERENT",
        thumbnails =
            coverUrl?.let { url ->
                listOf(com.maxrave.domain.data.model.searchResult.songs.Thumbnail(height = 360, url = url, width = 640))
            } ?: emptyList(),
        title = name,
        videoId = "$NETEASE_MV_MEDIA_ID_PREFIX$id",
        videoType = null,
        category = null,
        feedbackTokens = null,
        resultType = "mv",
    )

internal fun NeteaseMvDetail.toMvTrack(): com.maxrave.domain.data.model.browse.album.Track =
    com.maxrave.domain.data.model.browse.album.Track(
        album = null,
        artists =
            artists.take(1).map { (id, name) ->
                com.maxrave.domain.data.model.searchResult.songs.Artist(
                    id = id.toString(),
                    name = name,
                )
            },
        duration = durationMs.toMinutesSeconds(),
        durationSeconds = (durationMs / 1000).toInt(),
        isAvailable = true,
        isExplicit = false,
        likeStatus = "INDIFFERENT",
        thumbnails =
            coverUrl?.let { url ->
                listOf(com.maxrave.domain.data.model.searchResult.songs.Thumbnail(height = 360, url = url, width = 640))
            } ?: emptyList(),
        title = name,
        videoId = "$NETEASE_MV_MEDIA_ID_PREFIX$id",
        videoType = null,
        category = null,
        feedbackTokens = null,
        resultType = "mv",
    )

/** MV 摘要 → 搜索行(VideosResult):与 toMvTrack 同款 16:9 缩略图(width≠height 驱动
 *  视频层判 VIDEO)+ NETEASE_MV_ 哨兵,UI 点击按哨兵分流到 playMv;views 沿用 playCount
 *  裸 toString(搜索行不渲染该字段,渲染时须先接 formatCompactCount)。 */
internal fun NeteaseMv.toVideosResult(): VideosResult =
    VideosResult(
        artists =
            listOfNotNull(
                artistId?.let { aid -> Artist(id = aid.toString(), name = artistName ?: "") },
            ),
        category = null,
        duration = durationMs.toMinutesSeconds(),
        durationSeconds = (durationMs / 1000).toInt(),
        resultType = "mv",
        thumbnails =
            coverUrl?.let { url ->
                listOf(Thumbnail(height = 360, url = url, width = 640))
            },
        title = name,
        videoId = "$NETEASE_MV_MEDIA_ID_PREFIX$id",
        videoType = null,
        views = playCount?.toString(),
        year = "",
    )

/** 电台 → 搜索行(PlaylistsResult):resultType=NETEASE_RADIO_SEARCH_RESULT_TYPE,
 *  点击按它进电台详情页;coverUrl 走 toNeteaseCoverUrl 整段换 query(方形 500)。 */
internal fun NeteaseDjRadio.toPlaylistsResult(): PlaylistsResult =
    PlaylistsResult(
        author = djNickname ?: "",
        browseId = id.toString(),
        category = category ?: "",
        itemCount = programCount.toString(),
        resultType = NETEASE_RADIO_SEARCH_RESULT_TYPE,
        thumbnails =
            coverUrl.toNeteaseCoverUrl(500)?.let { url ->
                listOf(Thumbnail(height = 500, url = url, width = 500))
            } ?: emptyList(),
        title = name,
    )

/** 网易封面统一到清晰度安全的尺寸。服务端 URL 常自带 imageView/watermark/thumbnail 处理链
 *  (实测 /playlist/list:链尾 thumbnail=140y140 才是最终生效变换 → 140px 小图+水印,
 *  分类页封面"很模糊"的根因),把 ?param= 追加到既有 query 后会被 CDN 忽略——
 *  必须整段替换 query。裸路径+?param=NNNyNN 是网易 CDN 官方变换格式
 *  (探针实测:140y140=34KB,500y500=390KB)。 */
internal fun String?.toNeteaseCoverUrl(size: Int = 500): String? {
    if (isNullOrEmpty()) return null
    val base = substringBefore('?')
    return "$base?param=${size}y$size"
}

private fun String?.toThumbnails(): List<Thumbnail> =
    toNeteaseCoverUrl()?.let {
        listOf(Thumbnail(height = 540, url = it, width = 540))
    } ?: emptyList()

// ----------------------------------------------------------------------------
// DTO → 搜索页 YT 结果模型映射(M3):videoId/browseId = 网易数字 ID 原文
// ----------------------------------------------------------------------------

internal fun NeteaseSong.toSongsResult(): SongsResult =
    SongsResult(
        album = Album(id = albumId?.toString() ?: "", name = albumName ?: ""),
        artists =
            artists.mapIndexed { index, name ->
                Artist(id = artistIds.getOrNull(index)?.toString(), name = name)
            },
        category = null,
        duration = durationMs.toMinutesSeconds(),
        durationSeconds = (durationMs / 1000).toInt(),
        feedbackTokens = null,
        isExplicit = false,
        resultType = "song",
        thumbnails = coverUrl.toThumbnails(),
        title = name,
        videoId = id.toString(),
        videoType = VIDEO_TYPE_SONG,
        year = Any(),
    )

internal fun NeteasePlaylist.toPlaylistsResult(): PlaylistsResult =
    PlaylistsResult(
        author = creatorNickname ?: "网易云音乐",
        browseId = id.toString(),
        category = "",
        itemCount = trackCount.toString(),
        resultType = "Playlist",
        thumbnails = coverUrl.toThumbnails(),
        title = name,
    )

internal fun NeteaseArtist.toArtistsResult(): ArtistsResult =
    ArtistsResult(
        artist = name,
        browseId = id.toString(),
        category = "",
        radioId = "",
        resultType = "artist",
        shuffleId = "",
        thumbnails = picUrl.toThumbnails(),
    )

/** 专辑 → 搜索形状 AlbumsResult(搜索专辑 tab + 主页新碟上架行共用) */
internal fun NeteaseAlbum.toAlbumsResult(): AlbumsResult =
    AlbumsResult(
        artists = listOfNotNull(artistName?.let { Artist(id = null, name = it) }),
        browseId = id.toString(),
        category = "Album",
        duration = Unit,
        isExplicit = false,
        resultType = "Album",
        thumbnails = coverUrl.toThumbnails(),
        title = name,
        type = "album",
        year = publishTimeMs?.let { (it / 31_536_000_000L + 1970).toString() } ?: "",
    )

/** 歌手热门歌曲 → 艺人页形状 ResultSong */
internal fun NeteaseSong.toResultSong(): ResultSong =
    ResultSong(
        videoId = id.toString(),
        title = name,
        artists =
            artists.mapIndexed { index, name ->
                Artist(id = artistIds.getOrNull(index)?.toString(), name = name)
            },
        durationSeconds = (durationMs / 1000).toInt(),
        album = Album(id = albumId?.toString() ?: "", name = albumName ?: ""),
        likeStatus = "INDIFFERENT",
        thumbnails = coverUrl.toThumbnails(),
        isAvailable = hasCopyright ?: true,
        isExplicit = false,
        videoType = null,
    )

/** dj 节目 → ResultSong(videoId=**mainSong.id**——节目自身 id 取流无效)。无 mainSong 的节目不可播,返回 null。
 *  public:播客页 VM 直接拿节目列表组队起播用。
 *  paid 节目 isAvailable=false:进灰歌体系(行置灰+点播走 neteaseUnavailableAction 三档,
 *  队列行标灰在 setQueueData 播种会话注册表,零试听零网络)——付费节目取流只回 26KB 级
 *  试听片段(几秒)且 privilege 层看不出,必须在节目层拦。 */
fun NeteaseDjProgram.toResultSong(): ResultSong? {
    val songId = mainSongId ?: return null
    return ResultSong(
        videoId = songId.toString(),
        title = name,
        artists = listOf(Artist(id = null, name = djNickname ?: radioName ?: "")),
        durationSeconds = (durationMs / 1000).toInt(),
        album = Album(id = radioId?.toString() ?: "", name = radioName ?: ""),
        likeStatus = "INDIFFERENT",
        thumbnails = coverUrl.toThumbnails(),
        isAvailable = !paid,
        isExplicit = false,
        videoType = null,
        neteaseProgramId = id,
    )
}

internal fun Long.toMinutesSeconds(): String {
    val totalSeconds = this / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
