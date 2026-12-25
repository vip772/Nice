package com.nice.mm.runtime.host.home

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

internal typealias QQMusicRequest = (String, String?, Map<String, String>) -> String?

internal class QQMusicClient(private val requester: QQMusicRequest) {
    fun search(keyword: String): QQMusicSearchResult {
        val detail = searchDetail(keyword) ?: return QQMusicSearchResult.NotFound
        val albumMid = detail.optJSONObject("album")?.optString("pmid").orEmpty()
        val mediaMid = detail.optJSONObject("file")?.optString("media_mid").orEmpty()
        val mid = detail.optString("mid")
        if (mid.isBlank()) return QQMusicSearchResult.NotFound
        val title = detail.optString("name").ifBlank { keyword }
        val singer = detail.optJSONArray("singer")
            ?.optJSONObject(0)
            ?.optString("name")
            .orEmpty()
        val songId = detail.optLong("id", 0L)
        val lyric = requestLyric(mid)
        val playUrl = requestPlayUrl(songId, mediaMid, mid) ?: return QQMusicSearchResult.Unavailable
        return QQMusicSearchResult.Success(
            QQMusicTrack(
                title = title,
                singer = singer,
                mid = mid,
                playUrl = playUrl,
                lyric = lyric,
                coverUrl = albumMid.takeIf { it.isNotBlank() }
                    ?.let { "https://y.gtimg.cn/music/photo_new/T002R500x500M000$it.jpg" }
                    .orEmpty(),
                landingUrl = "https://y.qq.com/n/ryqq/songDetail/$mid"
            )
        )
    }

    /** A missing response is distinct from a valid search with no hits. */
    fun searchMany(keyword: String, limit: Int): List<QQMusicSong>? {
        val primary = desktopSongs(keyword, limit)
        val songs = if (primary == null || primary.length() == 0) smartSongs(keyword) ?: primary ?: return null
            else primary
        val result = ArrayList<QQMusicSong>(minOf(songs.length(), limit))
        for (index in 0 until songs.length()) {
            val song = songs.optJSONObject(index) ?: continue
            val mid = song.optString("mid")
            val title = song.optString("name").trim()
            if (mid.isBlank() || mid.length > 255 || title.isBlank() || result.any { it.mid == mid }) continue
            val singers = song.optJSONArray("singer")
            val artist = if (singers == null) song.optString("singer") else buildString {
                for (i in 0 until singers.length()) {
                    val name = singers.optJSONObject(i)?.optString("name") ?: continue
                    if (name.isBlank()) continue
                    if (isNotEmpty()) append(" / ")
                    append(name)
                    if (length >= 255) break
                }
            }
            val file = song.optJSONObject("file")
            val media = file?.optString("media_mid").orEmpty()
            result += QQMusicSong(title.take(255), artist.take(255), mid, song.optLong("id"), media.takeIf { it.length <= 255 }.orEmpty(),
                file?.optLong("size_320mp3", -1L) ?: -1L)
            if (result.size == limit) break
        }
        return result
    }

    fun resolve(song: QQMusicSong): String? {
        val detail = if (song.songId <= 0L || song.mediaMid.isBlank()) searchDetailByMid(song.mid) else null
        val id = song.songId.takeIf { it > 0L } ?: detail?.optLong("id") ?: 0L
        val media = song.mediaMid.ifBlank { detail?.optJSONObject("file")?.optString("media_mid").orEmpty() }
        return requestPlayUrl(id, media, song.mid)
    }

    private fun searchDetail(keyword: String): JSONObject? {
        desktopSongs(keyword, 10)?.optJSONObject(0)?.let { return it }
        val mid = smartSongs(keyword)?.optJSONObject(0)?.optString("mid") ?: return null
        return searchDetailByMid(mid)
    }

    private fun desktopSongs(keyword: String, count: Int): JSONArray? {
        return runCatching {
            val request = JSONObject().apply {
                put("comm", JSONObject().put("ct", "19").put("cv", "1882"))
                put("req", JSONObject().apply {
                    put("method", "DoSearchForQQMusicDesktop")
                    put("module", "music.search.SearchCgiService")
                    put("param", JSONObject().apply {
                        put("num_per_page", count)
                        put("page_num", 1)
                        put("query", keyword)
                        put("search_type", 0)
                    })
                })
            }
            val encoded = URLEncoder.encode(request.toString(), Charsets.UTF_8.name())
            val root = get("$MUSICU_URL?data=$encoded", qqHeaders())?.let(::JSONObject) ?: return null
            val search = root.optJSONObject("req") ?: root.optJSONObject("searchMusic")
            search?.optJSONObject("data")?.optJSONObject("body")?.optJSONObject("song")?.optJSONArray("list")
        }.getOrNull()
    }

    private fun searchDetailByMid(mid: String): JSONObject? {
        if (mid.isBlank()) return null
        return runCatching {
            val request = JSONObject().apply {
                put("comm", JSONObject().put("ct", "19").put("cv", "1882"))
                put("req", JSONObject().apply {
                    put("module", "music.pf_song_detail_svr")
                    put("method", "get_song_detail")
                    put("param", JSONObject().put("song_mid", mid))
                })
            }
            val encoded = URLEncoder.encode(request.toString(), Charsets.UTF_8.name())
            get("$MUSICU_URL?data=$encoded", qqHeaders())
                ?.let(::JSONObject)
                ?.optJSONObject("req")
                ?.optJSONObject("data")
                ?.optJSONObject("track_info")
        }.getOrNull()
    }

    private fun smartSongs(keyword: String): JSONArray? {
        return runCatching {
            val encoded = URLEncoder.encode(keyword, Charsets.UTF_8.name())
            val response = get(
                "https://c.y.qq.com/splcloud/fcgi-bin/smartbox_new.fcg?format=json&inCharset=utf8&outCharset=utf-8&key=$encoded",
                qqHeaders(),
            ) ?: return null
            JSONObject(response).optJSONObject("data")?.optJSONObject("song")?.optJSONArray("itemlist")
        }.getOrNull()
    }

    private fun requestLyric(mid: String): String {
        return runCatching {
            get(
                "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?format=json&nobase64=1&songmid=$mid",
                mapOf("User-Agent" to "Mozilla/5.0", "Referer" to "https://y.qq.com/")
            )?.let(::JSONObject)?.optString("lyric").orEmpty()
        }.getOrDefault("")
    }

    private fun requestPlayUrl(songId: Long, mediaMid: String, songMid: String): String? {
        if (songId > 0L) {
            val obtainRequest = JSONObject().apply {
                put("comm", liteComm())
                put("request", JSONObject().apply {
                    put("module", "music.qqmusiclite.MtLimitFreeSvr")
                    put("method", "Obtain")
                    put("param", JSONObject().put("songid", JSONArray().put(songId)).put("need_ppurl", true))
                })
            }
            val ppurl = runCatching {
                post(MUSICU_URL, obtainRequest.toString())
                    ?.let(::JSONObject)
                    ?.optJSONObject("request")
                    ?.optJSONObject("data")
                    ?.optJSONArray("tracks")
                    ?.optJSONObject(0)
                    ?.optJSONObject("control")
                    ?.optString("ppurl")
                    .orEmpty()
            }.getOrDefault("")
            if (ppurl.isNotBlank()) {
                val tempRequest = JSONObject().put("request", JSONObject().apply {
                    put("module", "music.vkey.GetVkey")
                    put("method", "CgiGetTempVkey")
                    put("param", JSONObject().apply {
                        put("guid", "Yun")
                        put("songlist", JSONArray().put(JSONObject().apply {
                            put("mediamid", "Yun")
                            put("tempVkey", ppurl)
                            put("songMID", songMid)
                        }))
                    })
                })
                val url = runCatching {
                    post(MUSICU_URL, tempRequest.toString())
                        ?.let(::JSONObject)
                        ?.optJSONObject("request")
                        ?.optJSONObject("data")
                        ?.optJSONObject("data")
                        ?.optJSONObject("Yun")
                        ?.optString("purl")
                        .orEmpty()
                }.getOrDefault("")
                if (url.isNotBlank()) return url
            }
        }
        if (mediaMid.isBlank()) return null
        return mp3Url(songMid, "M500$mediaMid.mp3")
    }
    /** Optional quality request for a panel download only. The service decides availability. */
    fun resolveHigh(song: QQMusicSong, limit: Long): String? {
        val file = if (song.mediaMid.isBlank()) searchDetailByMid(song.mid)?.optJSONObject("file") else null
        val media = song.mediaMid.ifBlank { file?.optString("media_mid").orEmpty() }
        val size = file?.optLong("size_320mp3", -1L) ?: song.highBytes
        if (media.isBlank() || media.length > 255 || size == 0L || size > limit) return null
        return mp3Url(song.mid, "M800$media.mp3")
    }
    private fun mp3Url(songMid: String, filename: String): String? {
        val request = JSONObject().apply {
            put("comm", liteComm())
            put("request", JSONObject().apply {
                put("module", "music.vkey.GetVkey")
                put("method", "UrlGetVkey")
                put("param", JSONObject().apply {
                    put("guid", "Yun")
                    put("songmid", JSONArray().put(songMid))
                    put("filename", JSONArray().put(filename))
                })
            })
        }
        val flowUrl = runCatching {
            post(MUSICU_URL, request.toString())
                ?.let(::JSONObject)
                ?.optJSONObject("request")
                ?.optJSONObject("data")
                ?.optJSONArray("midurlinfo")
                ?.optJSONObject(0)
                ?.optString("flowurl")
                .orEmpty()
        }.getOrDefault("")
        return flowUrl.takeIf { it.isNotBlank() }?.let { "https://sjy.stream.qqmusic.qq.com/$it" }
    }

    private fun liteComm(): JSONObject = JSONObject().apply {
        put("ct", "11")
        put("cv", "22060004")
        put("tmeAppID", "ztelite")
        put("OpenUDID", "nouid")
        put("uid", "3449496653")
    }

    private fun qqHeaders(): Map<String, String> = mapOf(
        "User-Agent" to "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Mobile Safari/537.36",
        "Referer" to "https://y.qq.com/",
        "Origin" to "https://y.qq.com",
        "Accept" to "application/json, text/plain, */*"
    )

    private fun get(url: String, headers: Map<String, String>): String? = requester(url, null, headers)
    private fun post(url: String, body: String): String? = requester(url, body, emptyMap())
    companion object { private const val MUSICU_URL = "https://u.y.qq.com/cgi-bin/musicu.fcg" }
}
internal data class QQMusicTrack(
    val title: String,
    val singer: String,
    val mid: String,
    val playUrl: String,
    val lyric: String,
    val coverUrl: String,
    val landingUrl: String,
)

internal data class QQMusicSong(
    val title: String,
    val singer: String,
    val mid: String,
    val songId: Long,
    val mediaMid: String,
    val highBytes: Long = -1L,
)

internal sealed interface QQMusicSearchResult {
    data class Success(val track: QQMusicTrack) : QQMusicSearchResult
    data object NotFound : QQMusicSearchResult
    data object Unavailable : QQMusicSearchResult
}
