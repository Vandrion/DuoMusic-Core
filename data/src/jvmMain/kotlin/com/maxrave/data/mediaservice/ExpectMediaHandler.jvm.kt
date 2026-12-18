package com.maxrave.data.mediaservice

import com.maxrave.domain.repository.AnalyticsRepository
import com.maxrave.domain.repository.EqualizerRepository
import com.maxrave.domain.repository.PlaybackPositionRepository

actual fun createMediaServiceHandler(
    dataStoreManager: com.maxrave.domain.manager.DataStoreManager,
    songRepository: com.maxrave.domain.repository.SongRepository,
    streamRepository: com.maxrave.domain.repository.StreamRepository,
    localPlaylistRepository: com.maxrave.domain.repository.LocalPlaylistRepository,
    analyticsRepository: AnalyticsRepository,
    playbackPositionRepository: PlaybackPositionRepository,
    equalizerRepository: EqualizerRepository,
    coroutineScope: kotlinx.coroutines.CoroutineScope,
): com.maxrave.domain.mediaservice.handler.MediaPlayerHandler =
    JvmMediaPlayerHandlerImpl(
        dataStoreManager = dataStoreManager,
        songRepository = songRepository,
        streamRepository = streamRepository,
        localPlaylistRepository = localPlaylistRepository,
        analyticsRepository = analyticsRepository,
        playbackPositionRepository = playbackPositionRepository,
        equalizerRepository = equalizerRepository,
        coroutineScope = coroutineScope,
    )