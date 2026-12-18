package com.maxrave.data.repository

import com.maxrave.domain.data.model.update.UpdateData
import com.maxrave.domain.repository.UpdateRepository
import com.maxrave.domain.utils.Resource
import com.maxrave.data.extension.errorText
import com.maxrave.kotlinytmusicscraper.YouTube
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

internal class UpdateRepositoryImpl(
    private val youTube: YouTube,
) : UpdateRepository {
    override fun checkForGithubReleaseUpdate(): Flow<Resource<UpdateData>> =
        flow {
            youTube
                .checkForGithubReleaseUpdate()
                .onSuccess { response ->
                    emit(
                        Resource.Success(
                            UpdateData(
                                tagName = response.tagName ?: "",
                                releaseTime = response.publishedAt ?: "",
                                body = response.body ?: "",
                            ),
                        ),
                    )
                }.onFailure {
                    emit(Resource.Error<UpdateData>(it.errorText ?: "Unknown error"))
                }
        }.flowOn(Dispatchers.IO)

    /**
     * HTML 重定向兜底:GET github.com/.../releases/latest(302→/releases/tag/<tag>),
     * 从最终 URL 提取 tag。不消耗 api.github.com 匿名限额,API 被限流时的后备路径。
     * 网络异常(超时等)由 scraper 层的 Result 捕获,这里收敛成 Error——绝不能裸抛。
     */
    override fun checkForGithubReleaseUpdateViaRedirect(): Flow<Resource<UpdateData>> =
        flow {
            youTube
                .checkForGithubReleaseUpdateViaRedirect()
                .onSuccess { tag ->
                    if (tag != null) {
                        emit(Resource.Success(UpdateData(tagName = tag, releaseTime = null, body = "")))
                    } else {
                        emit(Resource.Error<UpdateData>("redirect fallback: no tag in final URL"))
                    }
                }.onFailure {
                    emit(Resource.Error<UpdateData>(it.localizedMessage ?: "Unknown error"))
                }
        }.flowOn(Dispatchers.IO)

    override fun checkForFdroidUpdate(): Flow<Resource<UpdateData>> =
        flow {
            youTube
                .checkForFdroidUpdate()
                .onSuccess { response ->
                    val latestVersion = response.packages.maxBy { it.versionCode }
                    emit(
                        Resource.Success(
                            UpdateData(
                                tagName = latestVersion.versionName,
                                releaseTime = null,
                                body =
                                    $$"""
                                    ### Update via F-Droid, changelogs: 
                                    - https://github.com/maxrave-dev/SimpMusic/blob/dev/fastlane/metadata/android/en-US/changelogs/$${latestVersion.versionCode}.txt
                                    """.trimIndent(),
                            ),
                        ),
                    )
                }.onFailure {
                    emit(Resource.Error<UpdateData>(it.errorText ?: "Unknown error"))
                }
        }.flowOn(Dispatchers.IO)

    override fun getFdroidSigningKeys(): Flow<Resource<List<String>>> =
        flow {
            youTube
                .getFdroidSigningKeys()
                .onSuccess { emit(Resource.Success(it)) }
                .onFailure { emit(Resource.Error<List<String>>(it.errorText ?: "Unknown error")) }
        }.flowOn(Dispatchers.IO)
}