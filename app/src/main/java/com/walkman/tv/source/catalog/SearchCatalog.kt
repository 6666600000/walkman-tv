package com.walkman.tv.source.catalog

import com.walkman.tv.data.model.Quality
import com.walkman.tv.data.model.SourceID
import com.walkman.tv.data.model.Track
import com.walkman.tv.source.MusicSearcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject

interface SongCatalog {
    val source: SourceID
    suspend fun search(keyword: String, page: Int): List<Track>
}

/**
 * Aggregated multi-platform search via each platform's own public API
 * Implements [MusicSearcher] for other-source.
 */
class Catalogs(private val http: CatalogHttp) : MusicSearcher {

    // 只保留酷狗 + QQ音乐两家（酷我/网易云/咪咕已删除）。
    private val services: Map<SourceID, SongCatalog> = listOf(
        KugouSearch(http), QQSearch(http),
    ).associateBy { it.source }

    fun serviceFor(source: SourceID): SongCatalog? = services[source]

    override suspend fun search(source: SourceID, keyword: String, page: Int): List<Track> =
        runCatching { services[source]?.search(keyword, page) ?: emptyList() }.getOrDefault(emptyList())

    /** Search both platforms and interleave results (kg, tx round-robin). */
    suspend fun searchAll(keyword: String, page: Int = 1): List<Track> {
        val groups: Map<SourceID, List<Track>> = coroutineScope {
            services.values.map { svc ->
                async { svc.source to runCatching { svc.search(keyword, page) }.getOrDefault(emptyList()) }
            }.awaitAll().toMap()
        }
        return interleave(groups)
    }

    private fun interleave(groups: Map<SourceID, List<Track>>): List<Track> {
        val order = listOf(SourceID.KG, SourceID.TX)
        val iters = order.associateWith { (groups[it] ?: emptyList()).iterator() }
        val out = mutableListOf<Track>()
        var going = true
        while (going) {
            going = false
            for (s in order) {
                val it = iters[s] ?: continue
                if (it.hasNext()) { out.add(it.next()); going = true }
            }
        }
        return out
    }
}

// MARK: - Kugou (songsearch.kugou.com) -------------------------------------------------------

private class KugouSearch(private val http: CatalogHttp) : SongCatalog {
    override val source = SourceID.KG

    override suspend fun search(keyword: String, page: Int): List<Track> {
        val url = "https://songsearch.kugou.com/song_search_v2?keyword=${urlEncode(keyword)}&page=$page" +
            "&pagesize=30&userid=0&clientver=&platform=WebFilter&filter=2&iscorrection=1&privilege_filter=0&area_code=1"
        val json = JSONObject(http.getText(url))
        val items = json.optJSONObject("data")?.optJSONArray("lists") ?: return emptyList()
        val seen = HashSet<String>()
        val out = mutableListOf<Track>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val hash = item.optString("FileHash")
            if (hash.isNotEmpty() && seen.add(hash)) build(item)?.let(out::add)
            item.optJSONArray("Grp")?.let { grp ->
                for (j in 0 until grp.length()) {
                    val sub = grp.optJSONObject(j) ?: continue
                    val h = sub.optString("FileHash")
                    if (h.isNotEmpty() && seen.add(h)) build(sub)?.let(out::add)
                }
            }
        }
        return out
    }

    private fun build(d: JSONObject): Track? {
        val hash = d.optString("FileHash").ifEmpty { return null }
        val qs = mutableListOf<Quality>()
        if (d.optLong("FileSize") != 0L) qs.add(Quality.K128)
        if (d.optLong("HQFileSize") != 0L) qs.add(Quality.K320)
        if (d.optLong("SQFileSize") != 0L) qs.add(Quality.FLAC)
        if (d.optLong("ResFileSize") != 0L) qs.add(Quality.FLAC24)
        if (qs.isEmpty()) qs.add(Quality.K128)
        val songmid = when (val a = d.opt("Audioid")) {
            is Number -> a.toLong().toString()
            is String -> a
            else -> hash
        }
        val albumId = d.opt("AlbumID")?.toString()?.ifEmpty { null }
        val extras = mutableMapOf("hash" to hash)
        albumId?.let { extras["albumId"] = it }
        // Kugou MV: MvHash is a non-empty string when an MV exists.
        d.optString("MvHash").ifEmpty { null }?.let { extras["mvId"] = it }
        val pic = d.optString("Image").ifEmpty { null }?.replace("{size}", "240")
        return Track(
            id = Track.makeID(SourceID.KG, songmid),
            name = decode(d.optString("SongName", "未知")),
            singer = decode(d.optString("SingerName")).ifEmpty { "未知歌手" },
            albumName = decode(d.optString("AlbumName")).ifEmpty { null },
            albumId = albumId,
            source = SourceID.KG,
            songmid = songmid,
            duration = d.optInt("Duration").takeIf { it > 0 },
            picURL = pic,
            qualities = qs,
            extras = extras,
        )
    }

    private fun decode(s: String) = s.replace("<em>", "").replace("</em>", "")
}

// MARK: - QQ Music (u.y.qq.com musicu.fcg) ----------------------------------------------------

private class QQSearch(private val http: CatalogHttp) : SongCatalog {
    override val source = SourceID.TX

    override suspend fun search(keyword: String, page: Int): List<Track> {
        val param = JSONObject()
            .put("query", keyword).put("num_per_page", 30).put("page_num", page)
            .put("search_type", 0).put("grp", 0).put("nqc_flag", 0)
        val req = JSONObject().put(
            "req",
            JSONObject()
                .put("module", "music.search.SearchCgiService")
                .put("method", "DoSearchForQQMusicLite")
                .put("param", param),
        )
        val headers = mapOf("Referer" to "https://y.qq.com/")
        val text = http.postJson("https://u.y.qq.com/cgi-bin/musicu.fcg", req.toString(), headers)
        val songs = JSONObject(text).optJSONObject("req")?.optJSONObject("data")
            ?.optJSONObject("body")?.optJSONArray("item_song") ?: return emptyList()
        return (0 until songs.length()).mapNotNull { build(songs.optJSONObject(it)) }
    }

    private fun build(d: JSONObject?): Track? {
        d ?: return null
        val mid = d.optString("mid").ifEmpty { return null }
        val singers = d.optJSONArray("singer")
        val singer = (0 until (singers?.length() ?: 0))
            .mapNotNull { singers?.optJSONObject(it)?.optString("name") }
            .filter { it.isNotEmpty() }.joinToString(" / ")
        val album = d.optJSONObject("album")
        val albumMid = album?.optString("mid")?.ifEmpty { null }
        val file = d.optJSONObject("file") ?: JSONObject()
        val qs = mutableListOf<Quality>()
        if (file.optLong("size_128mp3") > 0) qs.add(Quality.K128)
        if (file.optLong("size_320mp3") > 0) qs.add(Quality.K320)
        if (file.optLong("size_flac") > 0) qs.add(Quality.FLAC)
        if (file.optLong("size_hires") > 0) qs.add(Quality.FLAC24)
        if (qs.isEmpty()) qs.add(Quality.K128)
        val extras = mutableMapOf<String, String>()
        albumMid?.let { extras["albumMid"] = it }
        file.optString("media_mid").ifEmpty { null }?.let { extras["strMediaMid"] = it }
        d.opt("id")?.toString()?.let { extras["songId"] = it }
        // QQ MV: optional `mv.vid` carries the MV id when present.
        d.optJSONObject("mv")?.optString("vid")?.ifEmpty { null }?.let { extras["mvId"] = it }
        return Track(
            id = Track.makeID(SourceID.TX, mid),
            name = d.optString("name", "未知"),
            singer = singer.ifEmpty { "未知" },
            albumName = album?.optString("name")?.ifEmpty { null },
            albumId = album?.opt("id")?.toString(),
            source = SourceID.TX,
            songmid = mid,
            duration = d.optInt("interval").takeIf { it > 0 },
            picURL = albumMid?.let { "https://y.gtimg.cn/music/photo_new/T002R300x300M000$it.jpg" },
            qualities = qs,
            extras = extras,
        )
    }
}

@Suppress("unused") // intentionally not registered in Catalogs.services — see the note there
