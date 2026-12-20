package com.maxrave.domain.manager

/**
 * Keys of the batch 4 settings, kept as plain DataStore strings through
 * [DataStoreManager.getString]/[DataStoreManager.putString]. They live in the settings file, so they
 * ride in backups; none is carried by Library sync.
 */
object NetworkPrefs {
    /** `DohProvider.id`; empty or missing = Secure DNS off. */
    const val DOH_PROVIDER = "doh_provider"

    /** The URL typed for the Custom choice; kept when another choice is picked. */
    const val DOH_CUSTOM_URL = "doh_custom_url"

    /** [DataStoreManager.TRUE] while "Downloaded music only" is on. */
    const val OFFLINE_ONLY = "offline_only"

    /** A `QUALITY` label for metered networks; empty or missing = same as Wi-Fi. */
    const val MOBILE_QUALITY = "quality_mobile"

    /** A `VIDEO_QUALITY` label for metered networks; empty or missing = same as Wi-Fi. */
    const val MOBILE_VIDEO_QUALITY = "video_quality_mobile"

    /** [DataStoreManager.TRUE] to load artwork at the size it is shown while on a metered network. */
    const val SMALLER_ARTWORK_MOBILE = "smaller_artwork_mobile"

    // fork:网易云在线音质的移动网络档(`NeteaseQuality.name`),空或缺失 = 与 Wi-Fi 相同
    // (媒体音质页「网易云音乐 · 移动网络」;Wi-Fi 档仍是 DataStoreManager.neteaseQuality)
    const val NETEASE_MOBILE_QUALITY = "netease_quality_mobile"
}
