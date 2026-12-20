package com.maxrave.domain.manager

import com.maxrave.common.ITAG
import com.maxrave.common.QUALITY
import kotlinx.coroutines.flow.first

/**
 * [DataStoreManager.audioDownloadQuality] 折成的 YT 音频 itag:≤HIGHER=129k Opus,EXHIGH 起=256k Premium
 * (YT 无无损,高档同值)。网易侧不走这里(档位 key 直传 NeteaseQuality,自带降级链)。
 *
 * 取流与 Android 下载 resolver 的"已存链接是否就是下载音质"判定必须用同一把尺子:各写一份时,
 * resolver 一旦读别的 key,播放过的歌就会拿存储链接绕开用户选的下载档位。
 */
suspend fun DataStoreManager.audioDownloadItag(): Int =
    when (audioDownloadQuality.first()) {
        DataStoreManager.AUDIO_DOWNLOAD_QUALITY_STANDARD, DataStoreManager.AUDIO_DOWNLOAD_QUALITY_HIGHER -> ITAG.AUDIO_OPUS_MEDIUM
        else -> QUALITY.itagOf(QUALITY.items[2].toString())
    }
