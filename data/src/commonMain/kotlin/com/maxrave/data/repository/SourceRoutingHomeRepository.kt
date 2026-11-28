/*
 * 音源路由仓库:同一 HomeRepository 契约下按 selectedSource 选 YT/网易实现。
 * ViewModel/Screen 只注入 HomeRepository,对音源无感知 —— 换源 = 换实现实例(策略模式)。
 * YT 侧 emitAll 透传(保留缓存先行+网络刷新的多发射语义);网易侧单发取 first。
 */
package com.maxrave.data.repository

import com.maxrave.domain.data.model.home.BrowsePage
import com.maxrave.domain.data.model.home.HomeItem
import com.maxrave.domain.data.model.home.chart.Chart
import com.maxrave.domain.data.model.mood.Mood
import com.maxrave.domain.data.model.mood.genre.GenreObject
import com.maxrave.domain.data.model.mood.moodmoments.MoodsMomentObject
import com.maxrave.domain.data.model.radiobuilder.RadioBuilder
import com.maxrave.domain.data.model.radiobuilder.RadioSeed
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.source.MusicSource
import com.maxrave.domain.repository.HomeRepository
import com.maxrave.domain.utils.Resource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

internal class SourceRoutingHomeRepository(
    private val youtube: HomeRepositoryImpl,
    private val netease: NeteaseRepositoryImpl,
    private val dataStoreManager: DataStoreManager,
) : HomeRepository {
    private suspend fun isNetease(): Boolean = dataStoreManager.selectedSource.first() == MusicSource.NETEASE.name

    override fun getBrowsePage(
        browseId: String,
        params: String?,
        songString: String,
    ): Flow<Resource<BrowsePage>> = youtube.getBrowsePage(browseId, params, songString)

    override fun getHomeData(
        params: String?,
        viewString: String,
        songString: String,
    ): Flow<Resource<Triple<String?, List<HomeItem>, String?>>> =
        flow {
            if (isNetease()) {
                emit(netease.getHomeData(params, viewString, songString).first())
            } else {
                emitAll(youtube.getHomeData(params, viewString, songString))
            }
        }

    override fun getHomeDataContinue(
        continueParam: String,
        viewString: String,
        songString: String,
    ): Flow<Resource<Pair<String?, List<HomeItem>>>> =
        flow {
            if (isNetease()) {
                emit(netease.getHomeDataContinue(continueParam, viewString, songString).first())
            } else {
                emitAll(youtube.getHomeDataContinue(continueParam, viewString, songString))
            }
        }

    override fun getNewRelease(
        newReleaseString: String,
        musicVideoString: String,
    ): Flow<Resource<List<HomeItem>>> =
        flow {
            if (isNetease()) {
                emit(netease.getNewRelease(newReleaseString, musicVideoString).first())
            } else {
                emitAll(youtube.getNewRelease(newReleaseString, musicVideoString))
            }
        }

    override fun getChartData(countryCode: String): Flow<Resource<Chart>> =
        flow {
            if (isNetease()) {
                emit(netease.getChartData(countryCode).first())
            } else {
                emitAll(youtube.getChartData(countryCode))
            }
        }

    override fun getMoodAndMomentsData(): Flow<Resource<Mood>> =
        flow {
            if (isNetease()) {
                emit(netease.getMoodAndMomentsData().first())
            } else {
                // YT 实现是"缓存先行+网络覆盖"两次发射,必须整体透传
                emitAll(youtube.getMoodAndMomentsData())
            }
        }

    override fun getMoodCategoryArtwork(params: String): Flow<String?> =
        flow {
            if (isNetease()) {
                emit(netease.getMoodCategoryArtwork(params).first())
            } else {
                emitAll(youtube.getMoodCategoryArtwork(params))
            }
        }

    override fun getGenreData(params: String): Flow<Resource<GenreObject>> =
        flow {
            if (isNetease()) {
                emit(netease.getGenreData(params).first())
            } else {
                emitAll(youtube.getGenreData(params))
            }
        }

    override fun getMoodData(params: String): Flow<Resource<MoodsMomentObject>> =
        flow {
            if (isNetease()) {
                emit(netease.getMoodData(params).first())
            } else {
                emitAll(youtube.getMoodData(params))
            }
        }


    // 电台生成器(#2664)是 YT Music 专属:网易侧契约失败落地,与 UI 源门控配套
    override fun getRadioBuilder(): Flow<Resource<RadioBuilder>> =
        flow {
            if (isNetease()) {
                emit(netease.getRadioBuilder().first())
            } else {
                emitAll(youtube.getRadioBuilder())
            }
        }

    override fun radioId(
        seedTokens: List<String>,
        selectedChipIds: List<String>,
    ): String? = youtube.radioId(seedTokens, selectedChipIds)

    override suspend fun radioGenres(videoIds: List<String>): List<RadioSeed> = youtube.radioGenres(videoIds)

}
