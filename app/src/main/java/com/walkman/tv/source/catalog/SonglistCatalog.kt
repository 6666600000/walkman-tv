package com.walkman.tv.source.catalog

import com.walkman.tv.data.model.Quality
import com.walkman.tv.data.model.SonglistDetail
import com.walkman.tv.data.model.SonglistInfo
import com.walkman.tv.data.model.SonglistOrder
import com.walkman.tv.data.model.SonglistTag
import com.walkman.tv.data.model.SonglistTagGroup
import com.walkman.tv.data.model.SourceID
import com.walkman.tv.data.model.Track
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject

interface SonglistService {
    val source: SourceID
    val orders: List<SonglistOrder>
    suspend fun fetchTags(): List<SonglistTagGroup> = emptyList()
    suspend fun fetchRecommended(order: SonglistOrder, tag: SonglistTag, page: Int): List<SonglistInfo>
    suspend fun fetchDetail(list: SonglistInfo): SonglistDetail
    suspend fun search(keyword: String, page: Int): List<SonglistInfo> = emptyList()
}

/** Songlist (歌单) plaza via each platform's API, ported from iOS `Songlists`. */
class Songlists(private val http: CatalogHttp) {
    private val services = listOf(
        KugouSonglist(http), QQSonglist(http),
    )
    fun serviceFor(source: SourceID): SonglistService? = services.firstOrNull { it.source == source }
    fun servicesAll(): List<SonglistService> = services

    /** Search every platform's playlists in parallel; results are concatenated platform-by-platform. */
    suspend fun searchAll(keyword: String, page: Int = 1): List<SonglistInfo> = coroutineScope {
        services.map { svc ->
            async { runCatching { svc.search(keyword, page) }.getOrDefault(emptyList()) }
        }.awaitAll().flatten()
    }
}

private const val UA = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X)"

/** Kugou 概念版 signature signkey (from infSign.min.js). */
private const val KG_CONCEPT_SIGNKEY = "NVPh5oo715z5DIWAeQlhMDsWXXQV4hwt"

// MARK: - QQ

private class QQSonglist(private val http: CatalogHttp) : SonglistService {
    override val source = SourceID.TX
    override val orders = listOf(SonglistOrder("5", "最热"), SonglistOrder("2", "最新"))

    override suspend fun fetchRecommended(order: SonglistOrder, tag: SonglistTag, page: Int): List<SonglistInfo> {
        val size = 36
        val inner: JSONObject = if (tag.id.isEmpty()) {
            JSONObject()
                .put("comm", JSONObject().put("cv", 1602).put("ct", 20))
                .put(
                    "playlist",
                    JSONObject()
                        .put("method", "get_playlist_by_tag")
                        .put("param", JSONObject().put("id", 10000000).put("sin", size * (page - 1)).put("size", size).put("order", order.id.toIntOrNull() ?: 5).put("cur_page", page))
                        .put("module", "playlist.PlayListPlazaServer"),
                )
        } else {
            val cid = tag.id.toIntOrNull() ?: 0
            JSONObject()
                .put("comm", JSONObject().put("cv", 1602).put("ct", 20))
                .put(
                    "playlist",
                    JSONObject()
                        .put("method", "get_category_content")
                        .put("param", JSONObject().put("titleid", cid).put("caller", "0").put("category_id", cid).put("size", size).put("page", page - 1).put("use_page", 1))
                        .put("module", "playlist.PlayListCategoryServer"),
                )
        }
        val url = "https://u.y.qq.com/cgi-bin/musicu.fcg?format=json&inCharset=utf-8&outCharset=utf-8&notice=0&platform=wk_v15.json&needNewCode=0&data=${urlEncode(inner.toString())}"
        val pdata = runCatching {
            JSONObject(http.getText(url, mapOf("User-Agent" to UA))).optJSONObject("playlist")?.optJSONObject("data")
        }.getOrNull() ?: return emptyList()
        return if (tag.id.isEmpty()) {
            val arr = pdata.optJSONArray("v_playlist") ?: return emptyList()
            (0 until arr.length()).mapNotNull { buildInfo(arr.optJSONObject(it)) }
        } else {
            val items = pdata.optJSONObject("content")?.optJSONArray("v_item") ?: return emptyList()
            (0 until items.length()).mapNotNull { buildInfo(items.optJSONObject(it)?.optJSONObject("basic")) }
        }
    }

    private fun buildInfo(d: JSONObject?): SonglistInfo? {
        d ?: return null
        val id = d.opt("tid")?.toString() ?: return null
        val creator = d.optJSONObject("creator_info") ?: d.optJSONObject("creator")
        val cover = d.optJSONObject("cover")
        val pic = d.optString("cover_url_medium").ifEmpty { d.optString("cover_url_big") }
            .ifEmpty { cover?.optString("medium_url") ?: "" }
            .ifEmpty { cover?.optString("default_url") ?: "" }
        val plays = d.optLong("access_num").takeIf { it > 0 } ?: d.optLong("play_cnt")
        return SonglistInfo(
            id = id, source = SourceID.TX,
            name = d.optString("title", "未知歌单").decodeHtmlEntities(),
            author = (creator?.optString("nick") ?: "").decodeHtmlEntities(),
            picURL = pic.ifEmpty { null },
            trackCount = d.optJSONArray("song_ids")?.length(),
            playCount = formatPlayCount(plays),
        )
    }

    override suspend fun fetchTags(): List<SonglistTagGroup> {
        val url = "https://u.y.qq.com/cgi-bin/musicu.fcg?loginUin=0&hostUin=0&format=json&inCharset=utf-8&outCharset=utf-8&notice=0&platform=wk_v15.json&needNewCode=0&data=%7B%22tags%22%3A%7B%22method%22%3A%22get_all_categories%22%2C%22param%22%3A%7B%22qq%22%3A%22%22%7D%2C%22module%22%3A%22playlist.PlaylistAllCategoriesServer%22%7D%7D"
        val groups = runCatching {
            JSONObject(http.getText(url, mapOf("User-Agent" to UA))).optJSONObject("tags")?.optJSONObject("data")?.optJSONArray("v_group")
        }.getOrNull() ?: return emptyList()
        val out = mutableListOf<SonglistTagGroup>()
        for (i in 0 until groups.length()) {
            val g = groups.optJSONObject(i) ?: continue
            val name = g.optString("group_name")
            if (name.isEmpty()) continue
            val items = g.optJSONArray("v_item") ?: continue
            val tags = (0 until items.length()).mapNotNull { j ->
                val item = items.optJSONObject(j) ?: return@mapNotNull null
                val id = item.opt("id")?.toString() ?: return@mapNotNull null
                SonglistTag(id, item.optString("name"))
            }
            if (tags.isNotEmpty()) out.add(SonglistTagGroup(name, tags))
        }
        return out
    }

    override suspend fun fetchDetail(list: SonglistInfo): SonglistDetail {
        val url = "https://c.y.qq.com/qzone/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg?type=1&json=1&utf8=1&onlysong=0&new_format=1&disstid=${list.id}&format=json&inCharset=utf8&outCharset=utf-8&notice=0&platform=yqq.json&needNewCode=0"
        val headers = mapOf("Origin" to "https://y.qq.com", "Referer" to "https://y.qq.com/n/yqq/playsquare/${list.id}.html", "User-Agent" to UA)
        val cd = runCatching {
            JSONObject(http.getText(url, headers)).optJSONArray("cdlist")?.optJSONObject(0)
        }.getOrNull() ?: return SonglistDetail(list, emptyList())
        val songlist = cd.optJSONArray("songlist") ?: return SonglistDetail(list, emptyList())
        val tracks = (0 until songlist.length()).mapNotNull { buildQqTrack(songlist.optJSONObject(it)) }
        val updated = list.copy(
            name = cd.optString("dissname").ifEmpty { list.name },
            author = cd.optString("nickname").ifEmpty { list.author },
            picURL = cd.optString("logo").ifEmpty { null } ?: list.picURL,
            trackCount = tracks.size,
        )
        return SonglistDetail(updated, tracks)
    }
}

// MARK: - Kugou

private class KugouSonglist(private val http: CatalogHttp) : SonglistService {
    override val source = SourceID.KG
    override val orders = listOf(
        SonglistOrder("5", "推荐"), SonglistOrder("6", "最热"), SonglistOrder("7", "最新"),
        SonglistOrder("3", "热藏"), SonglistOrder("8", "飙升"),
    )
    private val kgUA = "Mozilla/5.0 (iPhone; CPU iPhone OS 9_1 like Mac OS X) AppleWebKit/601.1.46 (KHTML, like Gecko) Version/9.0 Mobile/13B143 Safari/601.1"

    override suspend fun fetchRecommended(order: SonglistOrder, tag: SonglistTag, page: Int): List<SonglistInfo> {
        val url = "http://www2.kugou.kugou.com/yueku/v9/special/getSpecial?is_ajax=1&cdn=cdn&t=${order.id}&c=${tag.id}&p=$page"
        val arr = runCatching { JSONObject(http.getText(url, mapOf("User-Agent" to kgUA))).optJSONArray("special_db") }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val d = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = d.opt("specialid")?.toString() ?: return@mapNotNull null
            val plays = d.optString("total_play_count").ifEmpty { formatPlayCount(d.optLong("play_count")) }
            val img = d.optString("img").ifEmpty { d.optString("imgurl") }
            SonglistInfo(
                id = id, source = SourceID.KG,
                name = d.optString("specialname", "未知歌单").decodeHtmlEntities(),
                author = d.optString("nickname").decodeHtmlEntities(),
                picURL = img.ifEmpty { null }?.replace("{size}", "240"),
                trackCount = d.optInt("songcount").takeIf { it > 0 },
                playCount = plays,
            )
        }
    }

    override suspend fun fetchTags(): List<SonglistTagGroup> {
        val url = "http://www2.kugou.kugou.com/yueku/v9/special/getSpecial?is_smarty=1&"
        val json = runCatching { JSONObject(http.getText(url, mapOf("User-Agent" to kgUA))) }.getOrNull() ?: return emptyList()
        if (json.optInt("status") != 1) return emptyList()
        val tagids = json.optJSONObject("data")?.optJSONObject("tagids") ?: return emptyList()
        val out = mutableListOf<SonglistTagGroup>()
        tagids.keys().forEach { name ->
            val items = tagids.optJSONObject(name)?.optJSONArray("data") ?: return@forEach
            val tags = (0 until items.length()).mapNotNull { j ->
                val item = items.optJSONObject(j) ?: return@mapNotNull null
                val id = item.opt("id")?.toString() ?: return@mapNotNull null
                SonglistTag(id, item.optString("name"))
            }
            if (tags.isNotEmpty()) out.add(SonglistTagGroup(name, tags))
        }
        return out
    }

    override suspend fun search(keyword: String, page: Int): List<SonglistInfo> {
        val url = "http://msearchretry.kugou.com/api/v3/search/special?keyword=${urlEncode(keyword)}&page=$page&pagesize=30&showtype=10&filter=0&version=7910&sver=2"
        val info = runCatching { JSONObject(http.getText(url, mapOf("User-Agent" to kgUA))).optJSONObject("data")?.optJSONArray("info") }.getOrNull() ?: return emptyList()
        return (0 until info.length()).mapNotNull { i ->
            val item = info.optJSONObject(i) ?: return@mapNotNull null
            val id = item.opt("specialid")?.toString() ?: return@mapNotNull null
            val img = item.optString("imgurl").ifEmpty { item.optString("img") }
            SonglistInfo(
                id = id, source = SourceID.KG,
                name = item.optString("specialname", "未知歌单").decodeHtmlEntities(),
                author = item.optString("nickname").decodeHtmlEntities(),
                picURL = img.ifEmpty { null }?.replace("{size}", "240"),
                trackCount = item.optInt("songcount").takeIf { it > 0 },
                playCount = formatPlayCount(item.optLong("playcount")),
            )
        }
    }

    override suspend fun fetchDetail(list: SonglistInfo): SonglistDetail {
        // 概念版短链（t1.kugou.com/xxx）：先联网跟随跳转，从最终 URL 抽出 collection_ id。
        val effectiveId = if (list.id.startsWith("http", ignoreCase = true)) {
            resolveConceptShortLink(list.id) ?: return SonglistDetail(list, emptyList())
        } else {
            list.id
        }
        // 概念版歌单（酷狗概念版 App 分享）的 id 形如 collection_3_2122406585_2_0，走独立的
        // 签名分页接口；普通歌单仍走老的 single html 抓 hash。
        if (effectiveId.startsWith("collection_")) {
            val hashes = fetchConceptHashes(effectiveId)
            if (hashes.isEmpty()) return SonglistDetail(list, emptyList())
            val tracks = resolveHashes(hashes)
            return SonglistDetail(list.copy(trackCount = tracks.size), tracks)
        }
        val htmlUrl = "http://www2.kugou.kugou.com/yueku/v9/special/single/${list.id}-5-9999.html"
        val html = runCatching { http.getText(htmlUrl, mapOf("User-Agent" to kgUA)) }.getOrNull()
            ?: return SonglistDetail(list, emptyList())
        val hashes = extractHashes(html)
        if (hashes.isEmpty()) return SonglistDetail(list, emptyList())
        val tracks = resolveHashes(hashes)
        return SonglistDetail(list.copy(trackCount = tracks.size), tracks)
    }

    /**
     * Fetch all song hashes of a 概念版 collection via the signed `get_other_list_file` endpoint.
     * Paginates until `count` is covered. Signature = md5(signkey + sortedKV.join + signkey) with
     * the fixed 概念版 params (srcappid=2919 / clientver=20000). The `module` param is required —
     * without it the server returns 参数错误.
     */
    private suspend fun fetchConceptHashes(collectionId: String): List<String> {
        val out = mutableListOf<String>()
        var page = 1
        val pageSize = 300
        while (page <= 20) { // hard cap 6000 songs; also broken out by count below
            val n = System.currentTimeMillis().toString()
            val params = sortedMapOf(
                "srcappid" to "2919", "clientver" to "20000",
                "clienttime" to n, "mid" to n, "uuid" to n, "dfid" to "-",
                "global_collection_id" to collectionId, "type" to "0",
                "page" to page.toString(), "pagesize" to pageSize.toString(),
                "area_code" to "1", "module" to "CloudList",
            )
            val toSign = KG_CONCEPT_SIGNKEY + params.entries.joinToString("") { "${it.key}=${it.value}" } + KG_CONCEPT_SIGNKEY
            val signature = com.walkman.tv.source.js.CryptoBridge.str2md5Raw(toSign)
            val qs = params.entries.joinToString("&") { "${it.key}=${urlEncode(it.value)}" } + "&signature=$signature"
            val json = runCatching {
                JSONObject(http.getText("https://pubsongscdn.kugou.com/v2/get_other_list_file/getFileInfo?$qs", mapOf("User-Agent" to "Android712")))
            }.getOrNull() ?: break
            if (json.optInt("error_code") != 0) break
            val data = json.optJSONObject("data") ?: break
            val info = data.optJSONArray("info") ?: break
            for (i in 0 until info.length()) {
                info.optJSONObject(i)?.optString("hash")?.ifEmpty { null }?.uppercase()?.let(out::add)
            }
            val count = data.optInt("count").takeIf { it > 0 } ?: break
            if (out.size >= count || info.length() == 0) break
            page++
        }
        return out
    }

    /** Follow a t1.kugou.com short link and pull the concept collection id out of the final URL. */
    private suspend fun resolveConceptShortLink(shortUrl: String): String? {
        val finalUrl = http.resolveFinalUrl(shortUrl, mapOf("User-Agent" to UA)) ?: return null
        return Regex("global_(?:specialid|collection_id)=(collection_[0-9_]+)", RegexOption.IGNORE_CASE)
            .find(finalUrl)?.groupValues?.getOrNull(1)
    }

    private fun extractHashes(html: String): List<String> {
        val marker = "global.data = "
        val start = html.indexOf(marker)
        if (start < 0) return emptyList()
        val after = html.substring(start + marker.length)
        val end = after.indexOf("];")
        if (end < 0) return emptyList()
        val arrLiteral = after.substring(0, end + 1)
        val arr = runCatching { org.json.JSONArray(arrLiteral) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("hash")?.ifEmpty { null }?.uppercase() }
    }

    private suspend fun resolveHashes(hashes: List<String>): List<Track> {
        val chunks = hashes.chunked(100)
        val indexed = coroutineScope {
            chunks.mapIndexed { i, chunk -> async { i to runCatching { resolveChunk(chunk) }.getOrDefault(emptyList()) } }.awaitAll()
        }
        return indexed.sortedBy { it.first }.flatMap { it.second }
    }

    private suspend fun resolveChunk(hashes: List<String>): List<Track> {
        if (hashes.isEmpty()) return emptyList()
        val body = JSONObject()
            .put("area_code", "1").put("show_privilege", 1).put("show_album_info", "1").put("is_publish", "")
            .put("appid", 1005).put("clientver", 11451).put("mid", "1").put("dfid", "-")
            .put("clienttime", 1586163263991L).put("key", "OIlwieks28dk2k092lksi2UIkp")
            .put("fields", "album_info,author_name,audio_info,ori_audio_name,base,songname")
            .put("data", org.json.JSONArray().apply { hashes.forEach { put(JSONObject().put("hash", it)) } })
        val headers = mapOf(
            "KG-THash" to "13a3164", "KG-RC" to "1", "KG-Fake" to "0", "KG-RF" to "00869891",
            "User-Agent" to "Android712-AndroidPhone-11451-376-0-FeeCacheUpdate-wifi", "x-router" to "kmr.service.kugou.com",
        )
        val outer = runCatching {
            JSONObject(http.postJson("http://gateway.kugou.com/v2/album_audio/audio", body.toString(), headers)).optJSONArray("data")
        }.getOrNull() ?: return emptyList()
        val out = mutableListOf<Track>()
        for (i in 0 until outer.length()) {
            val row = outer.opt(i)
            val d = when (row) {
                is org.json.JSONArray -> row.optJSONObject(0)
                is JSONObject -> row
                else -> null
            }
            build(d)?.let(out::add)
        }
        return out
    }

    private fun build(d: JSONObject?): Track? {
        d ?: return null
        val audio = d.optJSONObject("audio_info") ?: JSONObject()
        val hash = audio.optString("hash").ifEmpty { return null }
        val audioId = audio.opt("audio_id")?.toString()?.ifEmpty { hash } ?: hash
        val albumInfo = d.optJSONObject("album_info")
        val albumId = albumInfo?.opt("album_id")?.toString()?.ifEmpty { null }
        val durMs = audio.optString("timelength").toIntOrNull() ?: audio.optInt("timelength")
        fun nonZero(key: String): Boolean {
            val v = audio.opt(key)
            return when (v) { is String -> v != "0" && v.isNotEmpty(); is Number -> v.toLong() != 0L; else -> false }
        }
        val qs = mutableListOf<Quality>()
        if (nonZero("filesize")) qs.add(Quality.K128)
        if (nonZero("filesize_320")) qs.add(Quality.K320)
        if (nonZero("filesize_flac")) qs.add(Quality.FLAC)
        if (nonZero("filesize_high")) qs.add(Quality.FLAC24)
        if (qs.isEmpty()) qs.add(Quality.K128)
        val extras = mutableMapOf("hash" to hash)
        albumId?.let { extras["albumId"] = it }
        // Kugou MV on the album_audio API: mv-related fields live inside audio_info.
        // Field name varies between API versions — best-effort across both common spellings.
        val mvKg = audio.optString("mvhash").ifEmpty { audio.optString("mv_hash") }
        if (mvKg.isNotEmpty()) extras["mvId"] = mvKg
        val pic = albumInfo?.optString("sizable_cover")?.ifEmpty { null }?.replace("{size}", "240")
        return Track(
            id = Track.makeID(SourceID.KG, audioId),
            name = decode(d.optString("songname").ifEmpty { d.optString("ori_audio_name", "未知") }),
            singer = decode(d.optString("author_name")).ifEmpty { "未知歌手" },
            albumName = albumInfo?.optString("album_name")?.let { decode(it) }?.ifEmpty { null },
            albumId = albumId,
            source = SourceID.KG,
            songmid = audioId,
            duration = if (durMs > 0) durMs / 1000 else null,
            picURL = pic,
            qualities = qs,
            extras = extras,
        )
    }

    private fun decode(s: String) = s.replace("&nbsp;", " ").replace("&amp;", "&")
}
