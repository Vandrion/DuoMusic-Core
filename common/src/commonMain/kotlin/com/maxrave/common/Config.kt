@file:Suppress("ktlint:standard:class-naming")

package com.maxrave.common

import com.maxrave.logger.Logger
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month

object Config {
    /**
     * Anything else is our APK renamed and re-signed by someone. The legacy com.maxrave.simpmusic
     * and com.github.hedroid.duomusic names are pre-rebrand identities (old installs), the
     * com.github.Vandrion.duomusic names are the current fork identity (2026-11-14 GitHub account
     * migration), and the last one is the vivo build (vivoAndroidApp): vivo's
     * Origin Island only follows packages on vivo's own list.
     */
    val OFFICIAL_PACKAGE_NAMES =
        setOf(
            "com.maxrave.simpmusic",
            "com.maxrave.simpmusic.dev",
            "com.github.hedroid.duomusic",
            "com.github.hedroid.duomusic.dev",
            "com.github.Vandrion.duomusic",
            "com.github.Vandrion.duomusic.dev",
            "com.spotify.music",
        )

    const val SPOTIFY_LOG_IN_URL: String = "https://accounts.spotify.com/en/login"
    const val SPOTIFY_ACCOUNT_URL = "https://accounts.spotify.com/en/status"
    const val YOUTUBE_MUSIC_MAIN_URL = "https://music.youtube.com/"
    const val LOG_IN_URL =
        "https://accounts.google.com/ServiceLogin?ltmpl=music&service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Ddesktop%26hl%3Den%26next%3Dhttps%253A%252F%252Fmusic.youtube.com%252F%26feature%3D__FEATURE__&hl=en"

    const val SONG_CLICK = "SONG_CLICK"
    const val VIDEO_CLICK = "VIDEO_CLICK"
    const val PLAYLIST_CLICK = "PLAYLIST_CLICK"
    const val ALBUM_CLICK = "ALBUM_CLICK"
    const val RADIO_CLICK = "RADIO_CLICK"
    const val MINIPLAYER_CLICK = "MINIPLAYER_CLICK"
    const val SHARE = "SHARE"
    const val RECOVER_TRACK_QUEUE = "RECOVER_TRACK_QUEUE"

    const val PLAYER_CACHE = "playerCache"
    const val DOWNLOAD_CACHE = "downloadCache"
    const val CANVAS_CACHE = "canvasCache"
    const val SERVICE_SCOPE = "serviceScope"
    const val MAIN_PLAYER = "mainPlayer"
    const val SECONDARY_PLAYER = "secondaryPlayer"

    val REMOVED_SONG_DATE_TIME: LocalDateTime = LocalDateTime(LocalDate(2003, Month.AUGUST, 26), LocalTime(3, 0))
}

/*** Update supported location from sigma67/ytmusicapi
 *
 */
object SUPPORTED_LOCATION {
    val items: Array<CharSequence> =
        arrayOf(
            "AE",
            "AR",
            "AT",
            "AU",
            "AZ",
            "BA",
            "BD",
            "BE",
            "BG",
            "BH",
            "BO",
            "BR",
            "BY",
            "CA",
            "CH",
            "CL",
            "CO",
            "CR",
            "CY",
            "CZ",
            "DE",
            "DK",
            "DO",
            "DZ",
            "EC",
            "EE",
            "EG",
            "ES",
            "FI",
            "FR",
            "GB",
            "GE",
            "GH",
            "GR",
            "GT",
            "HK",
            "HN",
            "HR",
            "HU",
            "ID",
            "IE",
            "IL",
            "IN",
            "IQ",
            "IS",
            "IT",
            "JM",
            "JO",
            "JP",
            "KE",
            "KH",
            "KR",
            "KW",
            "KZ",
            "LA",
            "LB",
            "LI",
            "LK",
            "LT",
            "LU",
            "LV",
            "LY",
            "MA",
            "ME",
            "MK",
            "MT",
            "MX",
            "MY",
            "NG",
            "NI",
            "NL",
            "NO",
            "NP",
            "NZ",
            "OM",
            "PA",
            "PE",
            "PG",
            "PH",
            "PK",
            "PL",
            "PR",
            "PT",
            "PY",
            "QA",
            "RO",
            "RS",
            "RU",
            "SA",
            "SE",
            "SG",
            "SI",
            "SK",
            "SN",
            "SV",
            "TH",
            "TN",
            "TR",
            "TW",
            "TZ",
            "UA",
            "UG",
            "US",
            "UY",
            "VE",
            "VN",
            "YE",
            "ZA",
            "ZW",
        )
}

object SUPPORTED_LANGUAGE {
    // Trimmed to the locales that still ship UI translations (values/ + values-ja/ko/zh-rCN/zh-rTW).
    // The lyric-translation and YouTube-subtitle settings are NOT tied to this list — they take
    // any BCP-47 code and default to the COMMON_TRANSLATION_LANGUAGES shortlist in composeApp.
    val items: Array<CharSequence> =
        arrayOf(
            "English",
            "简体中文",
            "繁體中文",
            "日本語",
            "한국어",
        )
    val codes: Array<String> =
        arrayOf(
            "en-US",
            "zh-CN",
            "zh-Hant-TW",
            "ja-JP",
            "ko-KR",
        )

    fun getLanguageFromCode(code: String?): String {
        val index =
            codes.indexOf(
                if (code == "he-IL") {
                    "iw-IL"
                } else {
                    code
                },
            )
        Logger.d("Config", "getLanguageFromCode: $code")
        Logger.w("Config", "getLanguageFromCode: ${items.getOrNull(index)}")
        if (index == -1) {
            return "English"
        }
        return (items.getOrNull(index) ?: "English").toString()
    }

    fun getCodeFromLanguage(language: String?): String {
        val index = items.indexOf(language ?: "English")
        Logger.d("Config", "getCodeFromLanguage: $index")
        if (index == -1) {
            return "en-US"
        }
        Logger.w("Config", "getCodeFromLanguage: ${codes.getOrNull(index)}")
        return (codes.getOrNull(index) ?: "en-US")
    }

    /**
     * The display name closest to a BCP-47 tag (usually the runtime locale). Needed while
     * the stored app language is empty ("follow system"): getLanguageFromCode would fall
     * back to English, so the settings dialog would preselect English on a Chinese system.
     * Matching walks from exact (zh-Hant-TW) through language+region (zh-TW) and script
     * prefix (zh-Hant) down to bare language (zh -> zh-CN). Hebrew arrives as "he".
     */
    fun getLanguageFromLanguageTag(tag: String): String {
        val normalized =
            tag.replace('_', '-')
                .lowercase()
                .let { if (it.startsWith("he-")) "iw-" + it.substring(3) else it }
        val parts = normalized.split('-')
        val code =
            codes.firstOrNull { it.equals(normalized, ignoreCase = true) }
                ?: if (parts.size >= 2) {
                    codes.firstOrNull { c -> c.startsWith(parts[0] + "-", ignoreCase = true) && c.endsWith("-" + parts.last(), ignoreCase = true) }
                } else {
                    null
                }
                ?: if (parts.size >= 3) {
                    codes.firstOrNull { c -> c.startsWith(parts[0] + "-" + parts[1], ignoreCase = true) }
                } else {
                    null
                }
                ?: codes.firstOrNull { it.startsWith(parts[0] + "-", ignoreCase = true) }
        return code?.let { getLanguageFromCode(it) } ?: "English"
    }
}

/**
 * The YouTube stream format ids (`itag`) SimpMusic asks for, in one place.
 *
 * YouTube publishes dozens; these are the handful the player, the downloader and the extractor
 * health-check all have to agree on. Every itag reference belongs here — a bare number inside a
 * `find { it.itag == ... }` reads as an arbitrary constant, and the next person cannot tell that it
 * is the same stream the quality setting three modules away is supposed to produce.
 */
object ITAG {
    /** Opus, adaptive audio — what the "Low" audio-quality setting selects. */
    const val AUDIO_OPUS_LOW: Int = 250

    /** Opus, adaptive audio — what the "Medium" audio-quality setting selects. */
    const val AUDIO_OPUS_MEDIUM: Int = 251

    /** Opus 256 kbps, adaptive audio — the "High" setting. YouTube serves it to Premium accounts only. */
    const val AUDIO_OPUS_HIGH: Int = 774

    /**
     * AAC 256 kbps, adaptive audio — the AAC twin of [AUDIO_OPUS_HIGH]. An account entitled to
     * high-quality audio is given one family or the other, so this is the fallback when 774 is absent.
     */
    const val AUDIO_AAC_HIGH: Int = 141

    /** H.264 360p, adaptive video — what the "360p" video-quality setting selects. */
    const val VIDEO_360P: Int = 134

    /** H.264 480p, adaptive video — the file-download video tier selects this. */
    const val VIDEO_480P: Int = 135

    /** H.264 720p, adaptive video — what the "720p" video-quality setting selects. */
    const val VIDEO_720P: Int = 136

    /** H.264 1080p, adaptive video — what the "1080p" video-quality setting selects. */
    const val VIDEO_1080P: Int = 137

    /** H.264 360p and AAC muxed into ONE progressive stream, for the single-URL (muxed) path. */
    const val MUXED_360P: Int = 18

    /** Every adaptive audio itag the app knows how to play. */
    val AUDIO: Set<Int> = setOf(AUDIO_OPUS_LOW, AUDIO_OPUS_MEDIUM, AUDIO_OPUS_HIGH, AUDIO_AAC_HIGH)

    /** Every adaptive video itag the app knows how to play. */
    val VIDEO: Set<Int> = setOf(VIDEO_1080P, VIDEO_720P, VIDEO_480P, VIDEO_360P)

    /**
     * The other 256 kbps rendition of the same audio, or null for an itag that has no twin.
     *
     * YouTube hands a high-quality account ONE of the two families, so the one the user picked can
     * simply be absent from a response that still carries its counterpart. Asking for the twin is
     * therefore a better fallback than dropping to "any audio stream", which would silently serve
     * a 70 kbps one instead.
     */
    fun highQualityTwinOf(itag: Int?): Int? =
        when (itag) {
            AUDIO_OPUS_HIGH -> AUDIO_AAC_HIGH
            AUDIO_AAC_HIGH -> AUDIO_OPUS_HIGH
            else -> null
        }

    /** HE-AAC ~48 kbps, adaptive audio: the AAC step for "Low" where only AAC can be decoded (iOS). */
    const val AUDIO_AAC_LOW: Int = 139

    /** AAC-LC ~128 kbps, adaptive audio: the AAC step for "Medium" where only AAC can be decoded (iOS). */
    const val AUDIO_AAC_MEDIUM: Int = 140

    /**
     * The AAC rendition of the step an audio itag stands for, for a player that decodes AAC only
     * (AVFoundation). Not part of [AUDIO]: Android and Desktop never ask for these.
     */
    fun aacStepOf(itag: Int): Int =
        when (itag) {
            AUDIO_OPUS_LOW, AUDIO_AAC_LOW -> AUDIO_AAC_LOW
            AUDIO_OPUS_MEDIUM, AUDIO_AAC_MEDIUM -> AUDIO_AAC_MEDIUM
            else -> AUDIO_AAC_HIGH
        }

    /** The nominal rate of an AAC step from [aacStepOf], in kbps. */
    fun aacKbpsOf(itag: Int): Int =
        when (aacStepOf(itag)) {
            AUDIO_AAC_LOW -> 48
            AUDIO_AAC_MEDIUM -> 128
            else -> 256
        }
}

object QUALITY {
    val items: Array<CharSequence> =
        arrayOf(
            "Low - 66kps",
            "Medium - 129kps",
            "High Opus - 256kps (YT Premium)",
            "High AAC - 256kps (YT Premium)",
        )

    /** Parallel to [items]: an index into one is an index into the other, so the order is load-bearing. */
    val itags: Array<Int> =
        arrayOf(
            ITAG.AUDIO_OPUS_LOW,
            ITAG.AUDIO_OPUS_MEDIUM,
            ITAG.AUDIO_OPUS_HIGH,
            ITAG.AUDIO_AAC_HIGH,
        )

    /**
     * Labels written by older builds, mapped to the item that replaced them.
     *
     * The setting is persisted as the label STRING, not as an index, so renaming an entry orphans
     * every device that already stored the old text. Without this map such a device falls through
     * to [items]`[0]` — silently dropping a Premium account from 256 kbps to 66 kbps.
     */
    private val LEGACY_ITEMS: Map<String, String> =
        mapOf(
            // Split into the Opus and AAC families; the plain "High" was always the Opus one.
            "High - 256kps (YT Premium)" to items[2].toString(),
        )

    /**
     * The stored label as a currently-valid one: itself when still valid, its replacement when it
     * is a known older label, and [items]`[0]` for anything unrecognised.
     *
     * Migration is lazy on purpose — nothing rewrites the stored value, so a read never races a
     * write. The stored text is replaced the next time the user picks an entry themselves.
     */
    fun normalize(saved: String?): String {
        val label = saved ?: return items[0].toString()
        if (items.any { it.toString() == label }) return label
        return LEGACY_ITEMS[label] ?: items[0].toString()
    }

    /** The itag a stored label selects. Goes through [normalize], so older labels still resolve. */
    fun itagOf(saved: String?): Int = itags[items.indexOfFirst { it.toString() == normalize(saved) }]
}

object VIDEO_QUALITY {
    val items: Array<CharSequence> = arrayOf("1080p", "720p", "480p", "360p")

    /** Parallel to [items]: an index into one is an index into the other, so the order is load-bearing. */
    val itags: Array<Int> = arrayOf(ITAG.VIDEO_1080P, ITAG.VIDEO_720P, ITAG.VIDEO_480P, ITAG.VIDEO_360P)
}

object LIMIT_CACHE_SIZE {
    val items: Array<CharSequence> = arrayOf("100MB", "250MB", "500MB", "1GB", "2GB", "5GB", "8GB", "16GB", "32GB", "∞")
    val data: Array<Int> = arrayOf(100, 250, 500, 1000, 2000, 5000, 8000, 16000, 32000, -1)

    fun getDataFromItem(item: CharSequence?): Int {
        val index = items.indexOf(item)
        return data.getOrNull(index) ?: -1
    }

    fun getItemFromData(input: Int?): CharSequence {
        val index = data.indexOf(input)
        return items.getOrNull(index) ?: "∞"
    }
}

// A SponsorBlock segment shorter than this is not skipped. Two reasons, and the second is the
// load-bearing one: the interruption of a seek costs more than the segment itself, and a segment
// shorter than the player's own seek error skips FOREVER - the seek lands short, back inside the
// segment, which immediately re-triggers it. Observed on a real 0.37s segment.
const val SPONSOR_BLOCK_MIN_SEGMENT_SECONDS = 1.0

// Land past the end of a segment rather than exactly on it, for the same reason: a keyframe seek
// may land short, and `current in firstPart..secondPart` is a closed range, so landing exactly on
// the end still counts as being inside it.
const val SPONSOR_BLOCK_SKIP_MARGIN_MS = 500L

sealed class SponsorBlockType(
    val value: String,
) {
    data object SPONSOR : SponsorBlockType("sponsor")

    data object SELF_PROMOTION : SponsorBlockType("selfpromo")

    data object INTERACTION : SponsorBlockType("interaction")

    data object INTRO : SponsorBlockType("intro")

    data object OUTRO : SponsorBlockType("outro")

    data object PREVIEW : SponsorBlockType("preview")

    data object MUSIC_OFF_TOPIC : SponsorBlockType("music_offtopic")

    data object POI_HIGHLIGHT : SponsorBlockType("poi_highlight")

    data object FILLER : SponsorBlockType("filler")

    companion object {
        fun fromValue(value: String): SponsorBlockType? =
            when (value) {
                SPONSOR.value -> SPONSOR
                SELF_PROMOTION.value -> SELF_PROMOTION
                INTERACTION.value -> INTERACTION
                INTRO.value -> INTRO
                OUTRO.value -> OUTRO
                PREVIEW.value -> PREVIEW
                MUSIC_OFF_TOPIC.value -> MUSIC_OFF_TOPIC
                POI_HIGHLIGHT.value -> POI_HIGHLIGHT
                FILLER.value -> FILLER
                else -> null
            }

        fun toList(): List<SponsorBlockType> =
            listOf(
                SPONSOR,
                SELF_PROMOTION,
                INTERACTION,
                INTRO,
                OUTRO,
                PREVIEW,
                MUSIC_OFF_TOPIC,
                POI_HIGHLIGHT,
                FILLER,
            )
    }
}
// object SPONSOR_BLOCK {
//    val list: Array<CharSequence> =
//        arrayOf("sponsor", "selfpromo", "interaction", "intro", "outro", "preview", "music_offtopic", "poi_highlight", "filler")
//    val listName: Array<Int> =
//        arrayOf(
//            R.string.sponsor,
//            R.string.self_promotion,
//            R.string.interaction,
//            R.string.intro,
//            R.string.outro,
//            R.string.preview,
//            R.string.music_off_topic,
//            R.string.poi_highlight,
//            R.string.filler,
//        )
//
//    fun fromDbToName(
//        context: Context,
//        list: List<CharSequence>,
//    ): List<String> {
//        val result = mutableListOf<String>()
//        for (item in list) {
//            val index = list.indexOf(item)
//            result.add(context.getString(listName[index]))
//        }
//        return result
//    }
//
//    fun fromNameToDb(
//        context: Context,
//        input: List<String>,
//    ): List<CharSequence> {
//        val allString = fromDbToName(context, list.toList())
//        val listIndex =
//            allString.map {
//                allString.indexOf(it)
//            }
//        val result =
//            listIndex.mapNotNull {
//                list.getOrNull(it)
//            }
//        return result
//    }
// }

object CHART_SUPPORTED_COUNTRY {
    val items =
        arrayOf(
            "US",
            "ZZ",
            "AR",
            "AU",
            "AT",
            "BE",
            "BO",
            "BR",
            "CA",
            "CL",
            "CO",
            "CR",
            "CZ",
            "DK",
            "DO",
            "EC",
            "EG",
            "SV",
            "EE",
            "FI",
            "FR",
            "DE",
            "GT",
            "HN",
            "HK",
            "HU",
            "IS",
            "IN",
            "ID",
            "IE",
            "IL",
            "IT",
            "JP",
            "KE",
            "LU",
            "MY",
            "MX",
            "NL",
            "NZ",
            "NI",
            "NG",
            "NO",
            "PA",
            "PY",
            "PE",
            "PH",
            "PL",
            "PT",
            "RO",
            "RU",
            "SA",
            "RS",
            "SG",
            "ZA",
            "KR",
            "ES",
            "SE",
            "CH",
            "TW",
            "TZ",
            "TH",
            "TR",
            "UG",
            "UA",
            "AE",
            "GB",
            "UY",
            "VN",
            "ZW",
        )
    val itemsData =
        arrayOf(
            "United States",
            "Global",
            "Argentina",
            "Australia",
            "Austria",
            "Belgium",
            "Bolivia",
            "Brazil",
            "Canada",
            "Chile",
            "Colombia",
            "Costa Rica",
            "Czech Republic",
            "Denmark",
            "Dominican Republic",
            "Ecuador",
            "Egypt",
            "El Salvador",
            "Estonia",
            "Finland",
            "France",
            "Germany",
            "Guatemala",
            "Honduras",
            "Hong Kong",
            "Hungary",
            "Iceland",
            "India",
            "Indonesia",
            "Ireland",
            "Israel",
            "Italy",
            "Japan",
            "Kenya",
            "Luxembourg",
            "Malaysia",
            "Mexico",
            "Netherlands",
            "New Zealand",
            "Nicaragua",
            "Nigeria",
            "Norway",
            "Panama",
            "Paraguay",
            "Peru",
            "Philippines",
            "Poland",
            "Portugal",
            "Romania",
            "Russia",
            "Saudi Arabia",
            "Serbia",
            "Singapore",
            "South Africa",
            "South Korea",
            "Spain",
            "Sweden",
            "Switzerland",
            "Taiwan",
            "Tanzania",
            "Thailand",
            "Turkey",
            "Uganda",
            "Ukraine",
            "United Arab Emirates",
            "United Kingdom",
            "Uruguay",
            "Vietnam",
            "Zimbabwe",
        )
}

object MEDIA_CUSTOM_COMMAND {
    const val LIKE = "like"
    const val REPEAT = "repeat"
    const val RADIO = "radio"
    const val SHUFFLE = "shuffle"

    // Android Auto (Car App Library): asks the session for its platform token
    const val GET_PLATFORM_TOKEN = "get_platform_token"
    const val KEY_PLATFORM_TOKEN = "platform_token"
}

object MEDIA_NOTIFICATION {
    const val NOTIFICATION_ID = 200
    const val NOTIFICATION_CHANNEL_NAME = "DuoMusic Playback Notification"
    const val NOTIFICATION_CHANNEL_ID = "DuoMusic Playback Notification ID"
}

const val SETTINGS_FILENAME = "settings"

const val DOWNLOAD_EXOPLAYER_FOLDER = "download"

const val DB_NAME = "Music Database"

const val EXOPLAYER_DB_NAME = "exoplayer_internal.db"

const val FIRST_TIME_MIGRATION = "first_time_migration"
const val SELECTED_LANGUAGE = "selected_language"

const val STATUS_DONE = "status_done"

const val RESTORE_SUCCESSFUL = "restore_successful"

const val LOCAL_PLAYLIST_ID_SAVED_QUEUE = "LOCAL_PLAYLIST_ID_SAVED_QUEUE"
const val LOCAL_PLAYLIST_ID_DOWNLOADED = "LOCAL_PLAYLIST_ID_DOWNLOADED"
const val LOCAL_PLAYLIST_ID_LIKED = "LOCAL_PLAYLIST_ID_LIKED"
const val LOCAL_PLAYLIST_ID = "LOCAL_PLAYLIST_ID"
const val ASC = "ASC"
const val DESC = "DESC"
const val CUSTOM_ORDER = "CUSTOM_ORDER"
const val TITLE = "TITLE"

/** 网易私人FM 队列哨兵 ID：loadMore 见此 ID 即拉下一批 personalRadio 追加（批批连播） */
const val NETEASE_FM_PLAYLIST_ID = "NETEASE_FM"

/**
 * 网易红心电台队列名：与私人FM同挂 [NETEASE_FM_PLAYLIST_ID] 哨兵，靠本名字区分
 * （起播写入 playlistName，随队列身份三键持久化；无尽锁定 toast 的文案分流也靠它）。
 */
const val NETEASE_HEART_RADIO_QUEUE_NAME = "红心电台"

/**
 * 网易单曲电台 队列哨兵前缀：`NETEASE_RADIO_<songId>`。loadMore 见此前缀即按 continuation
 * 里的 item offset 拉下一批 simiSong 相似歌续批。YT 电台沿用 RDAMVM 前缀，两者判等互不误伤。
 */
const val NETEASE_RADIO_PLAYLIST_ID_PREFIX = "NETEASE_RADIO_"

/** 网易艺人电台：队列 ID 同时携带目标艺人和推荐种子歌曲 ID。 */
const val NETEASE_ARTIST_RADIO_PLAYLIST_ID_PREFIX = "NETEASE_ARTIST_RADIO_"

/** 网易单曲电台每批拉取条数(simiSong limit)；返回不足此数即服务端见底，电台收尾 */
const val NETEASE_RADIO_BATCH_SIZE = 30

/** 无尽队列**追加**时每批请求上限：用户口径"一次下拉只追加几首"，别一次灌几十首；
 *  电台显式起播(菜单"收听电台")仍用 [NETEASE_RADIO_BATCH_SIZE]。见底判定跟着本值走。 */
const val NETEASE_RADIO_APPEND_BATCH = 10

/** 单曲电台队列 ID 按源取形：网易纯数字 ID 挂网易哨兵前缀，其余一律 RDAMVM（YT 形状）。 */
fun songRadioPlaylistId(videoId: String): String =
    if (videoId.toLongOrNull() != null) "$NETEASE_RADIO_PLAYLIST_ID_PREFIX$videoId" else "RDAMVM$videoId"

/**
 * 网易歌单详情滚动分页:continuation 令牌 = 前缀 + 下一页 offset（如 NETEASE_PL_PAGE_500）。
 * 走共享 PlaylistViewModel 的 continuation 契约（getPlaylistData 返回令牌、
 * getContinueTrack 增量拉取）；null 即分页结束。YT 分支永远不会收到该前缀。
 */
const val NETEASE_PLAYLIST_PAGE_PREFIX = "NETEASE_PL_PAGE_"

/**
 * 网易云盘伪歌单哨兵:云盘详情页完全复用红心歌单页(PlaylistScreen),数据源换成
 * /v1/cloud/get 分页。非纯数字,不会被误路由进网易数字歌单管线;YT 侧同理不认识它。
 */
const val NETEASE_CLOUD_DISK_PLAYLIST_ID = "NETEASE_CLOUD_DISK"

/** 云盘详情页滚动分页令牌前缀(+下一页 offset),与网易歌单令牌同走 continuation 契约 */
const val NETEASE_CLOUD_DISK_PAGE_PREFIX = "NETEASE_CLOUD_PAGE_"

/** 云盘分页每页条数(/v1/cloud/get limit;云盘量级远小于歌单,200 足够) */
const val NETEASE_CLOUD_DISK_PAGE_SIZE = 200

/**
 * 网易播客队列总前缀（`NETEASE_PODCAST_RADIO_<radioId>` / `LATEST` / `TOPLIST`）：
 * loadMore 见此前缀**绝不走无尽电台**（尾曲 mainSong 当种子拉 simiSong 会把外来歌混进
 * 剧集队列，2026-09-29 实证），RADIO 子前缀续本台节目下一页，其余播完即止。
 */
const val NETEASE_PODCAST_QUEUE_PREFIX = "NETEASE_PODCAST_"

/** 网易播客电台队列前缀：loadMore 续本台节目下一页（byradio offset 分页，播完即止）。 */
const val NETEASE_PODCAST_RADIO_QUEUE_PREFIX = "NETEASE_PODCAST_RADIO_"

/**
 * 网易 MV 队列/媒体 id 哨兵前缀：`NETEASE_MV_<mvid>`。MV id 与歌曲 id 同为纯数字，
 * 不加前缀会撞"纯数字=网易歌"的取流路由（送进音频 songUrl 端点）；带前缀后
 * getStream 按前缀分流到 mv/detail 的 brs 分辨率直链（单文件 mp4 自带音轨）。
 * loadMore 见此队列前缀即止（MV 是独立实体不是歌，不走无尽电台）。
 */
const val NETEASE_MV_MEDIA_ID_PREFIX = "NETEASE_MV_"

/**
 * 网易电台搜索结果行的 resultType 标记（cloudsearch type=1009 → PlaylistsResult）：
 * 搜索页点击按它分流到 [电台详情页]，区别于 YT 播客行的 "Podcast"→PodcastDestination。
 * 网易歌单行的 resultType 是普通歌单标记（非 "Podcast"、非本值）→PlaylistDestination。
 */
const val NETEASE_RADIO_SEARCH_RESULT_TYPE = "NeteaseRadio"

/** 网易歌单每页曲目数（playlistDetail 拿 trackIds 后 songDetail 分片的批大小） */
const val NETEASE_PLAYLIST_PAGE_SIZE = 500

object MERGING_DATA_TYPE {
    const val SONG = "Song"
    const val VIDEO = "Video"
}

enum class LibraryChipType {
    YOUR_LIBRARY,
    WRAPPED,
    CHART,
    YOUTUBE_MUSIC_PLAYLIST,
    NETEASE_PLAYLIST,
    NETEASE_PODCAST,
    YOUTUBE_MIX_FOR_YOU,
    LOCAL_PLAYLIST,
    FAVORITE_PLAYLIST,
    DOWNLOADED_PLAYLIST,
    FAVORITE_PODCAST,
    ;

    fun toStringValue(): String =
        when (this) {
            YOUR_LIBRARY -> "your_library"
            YOUTUBE_MUSIC_PLAYLIST -> "youtube_music_playlist"
            NETEASE_PLAYLIST -> "netease_playlist"
            NETEASE_PODCAST -> "netease_podcast"
            YOUTUBE_MIX_FOR_YOU -> "youtube_mix_for_you"
            LOCAL_PLAYLIST -> "local_playlist"
            FAVORITE_PLAYLIST -> "favorite_playlist"
            DOWNLOADED_PLAYLIST -> "downloaded_playlist"
            FAVORITE_PODCAST -> "favorite_podcast"
            CHART -> "chart"
            WRAPPED -> "wrapped"
        }

    companion object {
        fun fromStringValue(value: String): LibraryChipType? =
            when (value) {
                "your_library" -> YOUR_LIBRARY
                "youtube_music_playlist" -> YOUTUBE_MUSIC_PLAYLIST
                "netease_playlist" -> NETEASE_PLAYLIST
                "netease_podcast" -> NETEASE_PODCAST
                "youtube_mix_for_you" -> YOUTUBE_MIX_FOR_YOU
                "local_playlist" -> LOCAL_PLAYLIST
                "favorite_playlist" -> FAVORITE_PLAYLIST
                "downloaded_playlist" -> DOWNLOADED_PLAYLIST
                "favorite_podcast" -> FAVORITE_PODCAST
                "chart" -> CHART
                "wrapped" -> WRAPPED
                else -> null
            }
    }
}
