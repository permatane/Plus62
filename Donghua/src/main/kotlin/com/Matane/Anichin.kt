package com.Matane

import org.jsoup.nodes.Element
import android.util.Log
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import com.lagradost.cloudstream3.utils.AppUtils.tryParseJson
import org.jsoup.Jsoup

open class Anichin : MainAPI() {
    override var mainUrl = "https://anichin.moe"
    override var name = "Donghua Anichin"
    override val hasMainPage = true
    override var lang = "id"
    override val hasDownloadSupport = true
    override val supportedTypes = setOf(TvType.Movie, TvType.Anime)

    private val imageRequestHeaders: Map<String, String>
        get() = mapOf(
            "Referer" to "$mainUrl/",
            "Accept-Language" to "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7"
        )

    override val mainPage = mainPageOf(
        "anime/?order=update" to "Rilisan Terbaru",
        "anime/?status=&type=&order=popular" to "Paling Populer",
        "anime/?status=ongoing&order=update" to "Series Ongoing",
        "anime/?status=completed&order=update" to "Series Completed",
        "anime/?status=hiatus&order=update" to "Series Drop/Hiatus",
        "anime/?type=movie&order=update" to "Movie"
    )

    // Provider-specific poster options; leave other providers' catalog behavior intact.
    protected open val catalogCardSelector = "article.bs, div.listupd > article"
    protected open val preferDetailThumbnail = false
    protected open val usePagePosterReferer = false
    protected open val useSeriesPosterForEpisode = false

    private fun posterHeadersFor(element: Element): Map<String, String> {
        if (!usePagePosterReferer) return imageRequestHeaders
        val page = element.ownerDocument()?.location().orEmpty().ifBlank { element.baseUri() }
        val origin = runCatching {
            val uri = java.net.URI(page)
            if (uri.scheme in listOf("http", "https") && !uri.host.isNullOrBlank())
                java.net.URI(uri.scheme, uri.rawAuthority, "/", null, null).toString()
            else null
        }.getOrNull()
        return imageRequestHeaders + ("Referer" to (origin ?: "$mainUrl/"))
    }

    // Avoid placeholders and prefer the actual image inside the poster card.
    // WordPress lazy-load plugins can store images in data-src or srcset.
    private fun Element.posterUrl(): String? {
        val imageNodes = if (tagName().equals("img", ignoreCase = true)) {
            listOf(this)
        } else {
            select("img, picture source").toList()
        }
        val keys = listOf(
            "data-src", "data-lazy-src", "data-original", "data-original-src",
            "data-litespeed-src", "data-cfsrc", "data-thumb", "data-lazy", "data-echo",
            "data-image", "data-img", "data-url",
            "data-litespeed-srcset", "data-srcset", "data-lazy-srcset", "srcset", "src"
        )

        fun normalize(raw: String): String? {
            val value = raw.trim().trim('\'', '"')
                .replace("&amp;", "&")
            if (value.isBlank() ||
                value.startsWith("data:", ignoreCase = true) ||
                value.startsWith("blob:", ignoreCase = true) ||
                value.startsWith("javascript:", ignoreCase = true) ||
                listOf("placeholder", "no-image", "noimage", "loading", "blank.gif")
                    .any { value.contains(it, ignoreCase = true) }
            ) return null

            // Jsoup resolves against the document's real base URI, including CDN paths.
            val absolute = when {
                value.startsWith("//") -> "https:$value"
                value.startsWith("http://", true) || value.startsWith("https://", true) -> value
                else -> {
                    val base = ownerDocument()?.baseUri().orEmpty().ifBlank { "$mainUrl/" }
                    try {
                        java.net.URI(base).resolve(value).toString()
                    } catch (_: Exception) {
                        return null
                    }
                }
            }
            return absolute.takeIf {
                it.startsWith("https://", true) || it.startsWith("http://", true)
            }
        }

        fun srcsetCandidates(value: String): List<String> =
            if (value.trim().startsWith("data:", true)) emptyList() else
                value.split(",").map { it.trim().substringBefore(" ").trim() }.filter { it.isNotBlank() }

        // Prefer an actual image, not an unrelated CSS background in the card.
        for (node in imageNodes) {
            for (key in keys) {
                val raw = node.attr(key).trim()
                if (raw.isBlank()) continue
                val candidates = if (key.contains("srcset")) srcsetCandidates(raw) else listOf(raw)
                for (candidate in candidates) normalize(candidate)?.let { return it }
            }
        }

        if (usePagePosterReferer) {
            for (node in select("noscript")) {
                val fallback = Jsoup.parse(node.html(), baseUri())
                for (image in fallback.select("img, picture source")) {
                    for (key in keys) {
                        val raw = image.attr(key)
                        val candidates = if (key.contains("srcset")) srcsetCandidates(raw) else listOf(raw)
                        for (candidate in candidates) normalize(candidate)?.let { return it }
                    }
                }
            }
        }

        val backgroundPattern = Regex("""url\(\s*['"]?([^)'"]+)""", RegexOption.IGNORE_CASE)
        for (node in listOf(this) + select("[style]")) {
            val background = backgroundPattern.find(node.attr("style"))?.groupValues?.getOrNull(1)
            background?.let { normalize(it)?.let { url -> return url } }
        }
        return null
    }

    private fun Element.metaPosterUrl(): String? {
        val meta = selectFirst(
            "meta[property=og:image:secure_url], meta[property=og:image], meta[name=twitter:image]"
        ) ?: return null
        val candidate = meta.attr("content").trim()
        if (candidate.isBlank() || candidate.startsWith("data:", ignoreCase = true)) return null
        return try {
            val uri = java.net.URI(candidate)
            if (uri.isAbsolute) candidate else java.net.URI("$mainUrl/").resolve(uri).toString()
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val document = app.get("$mainUrl/${request.data}&page=$page", headers = imageRequestHeaders).document
        val home = document.select(catalogCardSelector).mapNotNull { it.toSearchResult() }.distinctBy { it.url }
        Log.d("DonghuaPoster", "$name home page=$page results=${home.size} withPoster=${home.count { !it.posterUrl.isNullOrBlank() }}")

        return newHomePageResponse(
            list = HomePageList(
                name = request.name,
                list = home,
                isHorizontalImages = false
            ),
            hasNext = true
        )
    }

    private fun Element.toSearchResult(): SearchResponse? {
        val anchor = selectFirst("a[href]") ?: return null
        val href = fixUrlNull(anchor.attr("href")) ?: return null
        val title = selectFirst("div.tt")?.ownText()?.trim().orEmpty()
            .ifBlank { selectFirst(".tt h2, .tt h3, .eggtitle")?.text()?.trim().orEmpty() }
            .ifBlank { anchor.attr("title").trim() }
            .ifBlank { anchor.text().trim() }
        if (title.isBlank()) return null
        val poster = selectFirst(".bsx, .eggthumb, .limit")?.posterUrl() ?: posterUrl()
        Log.d("DonghuaPoster", "$name search: $title | poster=${poster?.substringBefore('?') ?: "NULL"}")
        val type = if (selectFirst("div.typez")?.text().orEmpty()
                .contains("Movie", ignoreCase = true)) TvType.Movie else TvType.Anime

        return newAnimeSearchResponse(title, href, type) {
            posterUrl = poster
            posterHeaders = posterHeadersFor(this@toSearchResult)
        }
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val document = app.get("$mainUrl/page/$page/?s=$query", headers = imageRequestHeaders).documentLarge
        return document.select(catalogCardSelector)
            .mapNotNull { it.toSearchResult() }
            .distinctBy { it.url }
            .toNewSearchResponseList()
    }

    override suspend fun load(url: String): LoadResponse {
        val document = app.get(url, headers = imageRequestHeaders).documentLarge
        val title = document.selectFirst("h1.entry-title")?.text()?.trim().orEmpty()
        val href = document.selectFirst("div.eplister > ul > li a")?.attr("href").orEmpty()
        val thumbnail = document.selectFirst(".thumb, .thumbook, .poster")?.posterUrl()
        val poster = if (preferDetailThumbnail) thumbnail ?: document.metaPosterUrl()
            else document.metaPosterUrl() ?: thumbnail
        Log.d("DonghuaPoster", "$name detail: $title | poster=${poster?.substringBefore('?') ?: "NULL"}")
        val description = document.selectFirst("div.entry-content")?.text()?.trim()
        val type = document.selectFirst(".spe")?.text().orEmpty()
        val tvtag = if (type.contains("Movie", ignoreCase = true)) TvType.Movie else TvType.TvSeries

        return if (tvtag == TvType.TvSeries) {
            val episodes = document.select("div.eplister > ul > li").mapNotNull { info ->
                val episodeUrl = info.selectFirst("a")?.attr("href").orEmpty()
                if (episodeUrl.isBlank()) return@mapNotNull null

                val episodePoster = info.posterUrl() ?: if (useSeriesPosterForEpisode) poster else null
                val epnum = info.selectFirst("div.epl-num")?.text()?.toIntOrNull()

                newEpisode(episodeUrl) {
                    episode = epnum
                    name = epnum?.let { "Episode $it" } ?: "Episode"
                    posterUrl = episodePoster
                }
            }

            newTvSeriesLoadResponse(title, url, TvType.Anime, episodes.reversed()) {
                posterUrl = poster
                posterHeaders = posterHeadersFor(document)
                plot = description
            }
        } else {
            newMovieLoadResponse(title, url, TvType.Movie, href) {
                posterUrl = poster
                posterHeaders = posterHeadersFor(document)
                plot = description
            }
        }
    }


    private fun mediaUrl(raw: String, base: String): String? {
        val clean = raw.trim().replace("&amp;", "&")
        if (clean.isBlank() || clean.startsWith("blob:", true) || clean.startsWith("data:", true)) return null
        return runCatching { java.net.URI(base).resolve(clean) }.getOrNull()
            ?.takeIf { it.scheme?.lowercase() in listOf("http", "https") && !it.host.isNullOrBlank() }
            ?.toString()
    }

    private suspend fun emitMedia(
        raw: String, base: String, label: String, quality: Int,
        callback: (ExtractorLink) -> Unit
    ) {
        val url = mediaUrl(raw, base) ?: return
        val path = java.net.URI(url).path.orEmpty()
        if (path.endsWith(".m3u8", true)) {
            val links = M3u8Helper.generateM3u8(label, url, base)
            if (links.isNotEmpty()) {
                links.forEach(callback)
                return
            }
        }
        callback(newExtractorLink(label, label, url,
            if (path.endsWith(".m3u8", true)) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO) {
            this.referer = base
            this.quality = quality
        })
    }

    // Host-specific alternatives from the supplied Anichin reference.
    private suspend fun extractReference(
        url: String, callback: (ExtractorLink) -> Unit
    ) {
        val host = java.net.URI(url).host.orEmpty().lowercase()
        val unknown = Qualities.Unknown.value
        fun domain(value: String) = host == value || host.endsWith(".$value")
        when {
            domain("rumble.com") -> {
                val id = Regex("""(?:embed/|v=)([a-zA-Z0-9]+)""").find(url)?.groupValues?.get(1) ?: return
                val result = tryParseJson<Map<String, Any?>>(app.get(
                    "https://rumble.com/embedJS/u3/?request=video&v=$id"
                ).text) ?: return
                val variants = result["ua"] as? Map<*, *> ?: return
                for ((key, value) in variants) {
                    val first = (value as? List<*>)?.firstOrNull() ?: continue
                    val stream = when (first) {
                        is String -> first
                        is Map<*, *> -> (first["url"] ?: first["u"])?.toString()
                        else -> null
                    } ?: continue
                    emitMedia(stream, url, "Rumble", key.toString().toIntOrNull() ?: unknown, callback)
                }
            }
            domain("ok.ru") -> {
                val doc = app.get(url, referer = "$mainUrl/").document
                val opts = doc.selectFirst("[data-options]")?.attr("data-options") ?: return
                val root = tryParseJson<Map<String, Any?>>(opts) ?: return
                val flash = root["flashvars"] as? Map<*, *> ?: return
                val raw = flash["metadata"]
                val metadata = (raw as? Map<*, *>) ?: (raw as? String)?.let {
                    tryParseJson<Map<String, Any?>>(it)
                } ?: return
                for (video in metadata["videos"] as? List<*> ?: emptyList<Any>()) {
                    val item = video as? Map<*, *> ?: continue
                    val stream = item["url"] as? String ?: continue
                    val quality = when (item["name"]?.toString()?.lowercase()) {
                        "full" -> 1080
                        "hd" -> 720
                        "sd" -> 480
                        "low" -> 360
                        "lowest", "mobile" -> 240
                        else -> unknown
                    }
                    emitMedia(stream, url, "OK.ru", quality, callback)
                }
            }
            domain("dailymotion.com") -> {
                val id = Regex("""(?:video=|/video/)([a-zA-Z0-9]+)""").find(url)?.groupValues?.get(1) ?: return
                val meta = tryParseJson<Map<String, Any?>>(app.get(
                    "https://www.dailymotion.com/player/metadata/video/$id"
                ).text) ?: return
                val qualities = meta["qualities"] as? Map<*, *> ?: return
                val stream = ((qualities["auto"] as? List<*>)?.firstOrNull() as? Map<*, *>)
                    ?.get("url") as? String ?: return
                emitMedia(stream, "https://www.dailymotion.com/", "Dailymotion", unknown, callback)
            }
            domain("odysee.com") && url.contains("/embed/") -> {
                val path = java.net.URLDecoder.decode(url.substringAfter("/embed/").substringBefore("?"), "UTF-8")
                val uri = "lbry://" + path.replace(":", "#")
                val query = url.substringAfter("?", "")
                fun param(key: String) = Regex("""(?:^|&)$key=([^&]+)""").find(query)?.groupValues?.get(1)
                val params = mutableMapOf<String, Any>("uri" to uri, "save_file" to false)
                param("signature")?.let { params["signature"] = it }
                param("signature_ts")?.let { params["signature_ts"] = it }
                val result = tryParseJson<Map<String, Any?>>(app.post(
                    "https://api.na-backend.odysee.com/api/v1/proxy?m=get",
                    json = mapOf("jsonrpc" to "2.0", "method" to "get", "params" to params)
                ).text) ?: return
                val stream = (result["result"] as? Map<*, *>)?.get("streaming_url") as? String ?: return
                emitMedia(stream, "https://odysee.com/", "Odysee", unknown, callback)
            }
            domain("d.tube") -> {
                val id = Regex("""[?&]v=([^&]+)""").find(url)?.groupValues?.get(1) ?: return
                if (!id.matches(Regex("""[a-zA-Z0-9_-]+"""))) return
                for (server in listOf("https://nas1.d.tube", "https://nas2.d.tube")) {
                    val links = M3u8Helper.generateM3u8("D-Tube", "$server/videos/$id/master.m3u8", "https://play.d.tube/")
                    if (links.isNotEmpty()) {
                        links.forEach(callback)
                        return
                    }
                }
            }
        }
    }

    private suspend fun extractPageMedia(url: String, referer: String, callback: (ExtractorLink) -> Unit) {
        val response = app.get(url, referer = referer)
        val label = java.net.URI(url).host.orEmpty().ifBlank { "Server" }
        val candidates = linkedSetOf<String>()
        response.document.select("video[src], video source[src]").forEach {
            mediaUrl(it.attr("src"), url)?.let { stream -> candidates.add(stream) }
        }
        val html = response.text
        val unpacked = if (html.contains("eval(function(p,a,c,k,e,d)")) getAndUnpack(html).orEmpty() else ""
        val pattern = Regex("""https?://[^\s"'<>\\]+\.m3u8[^\s"'<>\\]*""", RegexOption.IGNORE_CASE)
        pattern.findAll(unpacked + "\n" + html).forEach { match ->
            mediaUrl(match.value, url)?.let { candidates.add(it) }
        }
        for (stream in candidates) emitMedia(stream, url, label, Qualities.Unknown.value, callback)
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val page = fixUrl(data)
        val document = app.get(page).documentLarge
        val candidates = linkedSetOf<String>()
        val direct = linkedMapOf<String, String>()
        fun add(raw: String) {
            mediaUrl(raw, page)?.let { candidates.add(it) }
        }
        fun addDirect(raw: String, mime: String) {
            mediaUrl(raw, page)?.let { direct[it] = mime }
        }
        fun collect(fragment: Element) {
            fragment.select("iframe[src], iframe[data-src]").forEach {
                add(it.attr("data-src").ifBlank { it.attr("src") })
            }
            fragment.select("video[src], video source[src]").forEach {
                addDirect(it.attr("src"), it.attr("type"))
            }
        }
        document.select("#embed_holder, .player-embed, #pembed, #player, #playerembed").forEach { collect(it) }
        document.select("video[src], video source[src]").forEach {
            addDirect(it.attr("src"), it.attr("type"))
        }
        document.select("select.mirror option, .mobius option, div.server-item a[data-hash]").forEach { option ->
            val value = option.attr("data-hash").ifBlank { option.attr("value") }.trim()
            if (value.startsWith("http://", true) || value.startsWith("https://", true) || value.startsWith("//")) {
                add(value)
            } else if (value.length >= 10) {
                val decoded = runCatching { base64Decode(value) }.getOrNull().orEmpty().trim()
                if (decoded.startsWith("http://", true) || decoded.startsWith("https://", true) || decoded.startsWith("//")) {
                    add(decoded)
                } else {
                    collect(Jsoup.parse(decoded, page))
                }
            }
        }
        return resolvePlayback(page, candidates, subtitleCallback, callback, direct)
    }

    protected suspend fun resolvePlayback(
        page: String,
        candidates: Collection<String>,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
        direct: Map<String, String> = emptyMap()
    ): Boolean {
        val seenEmbeds = mutableSetOf<String>()
        val seenMedia = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
        val emit: (ExtractorLink) -> Unit = { link ->
            if (seenMedia.add(link.url)) callback(link)
        }

        suspend fun attempt(block: suspend () -> Unit) {
            try {
                block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("DonghuaExtractor", "Playback attempt failed: " + e.javaClass.simpleName)
            }
        }

        suspend fun resolve(raw: String, referer: String, depth: Int = 0) {
            val url = mediaUrl(raw, referer) ?: return
            if (!seenEmbeds.add(url)) return
            val uri = java.net.URI(url)
            val host = uri.host.orEmpty()
            val path = uri.path.orEmpty()
            if (path.endsWith(".m3u8", true) || path.endsWith(".mp4", true)) {
                attempt { emitMedia(url, referer, host, Qualities.Unknown.value, emit) }
                return
            }
            if (depth < 2 && host.equals(java.net.URI(mainUrl).host, true)) {
                attempt {
                    app.get(url, referer = referer).document.select("iframe[src]").forEach {
                        resolve(it.attr("src"), url, depth + 1)
                    }
                }
            }
            val before = seenMedia.size
            // Keep shared Cloudstream extractors available, even for hosts with custom alternatives.
            attempt { extractReference(url, emit) }
            if (seenMedia.size == before) attempt {
                loadExtractor(url, referer, subtitleCallback, emit)
            }
            if (seenMedia.size == before) attempt { extractPageMedia(url, referer, emit) }
            Log.d("DonghuaExtractor", "host=$host links=" + (seenMedia.size - before))
        }

        for ((raw, mime) in direct) {
            val url = mediaUrl(raw, page) ?: continue
            val uri = java.net.URI(url)
            val label = uri.host.orEmpty().ifBlank { name }
            val quality = Regex("""/(\d{3,4})p(?:/|$)""").find(uri.path.orEmpty())
                ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Qualities.Unknown.value
            attempt {
                if (mime.contains("mpegurl", true) && !uri.path.orEmpty().endsWith(".m3u8", true)) {
                    emit(newExtractorLink(label, label, url, ExtractorLinkType.M3U8) {
                        this.referer = page
                        this.quality = quality
                    })
                } else {
                    emitMedia(url, page, label, quality, emit)
                }
            }
            if (seenMedia.contains(url)) seenEmbeds.add(url)
        }
        for (url in candidates) resolve(url, page)
        Log.d("DonghuaExtractor", "provider=$name mirrors=" + candidates.size + " links=" + seenMedia.size)
        return seenMedia.isNotEmpty()
    }
}
