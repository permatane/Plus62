package com.rebahin

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.network.CloudflareKiller
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import java.net.URLEncoder
import com.lagradost.cloudstream3.utils.newExtractorLink

class Rebahin : MainAPI() {
    override var mainUrl = "https://rebahinxxi3.mom"
    override var name = "Rebahin"
    override val hasMainPage = true
    override var lang = "id"
    override val hasDownloadSupport = true
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)

    private val cfKiller = CloudflareKiller()

    private val siteHeaders get() = mapOf("Referer" to "$mainUrl/")

    override val mainPage = mainPageOf(
        "$mainUrl/movies/" to "Movies",
        "$mainUrl/genre/westseries/" to "West Series",
        "$mainUrl/genre/action/" to "Action",
        "$mainUrl/genre/adventure/" to "Adventure",
        "$mainUrl/genre/comedy/" to "Comedy",
        "$mainUrl/genre/crime/" to "Crime",
        "$mainUrl/genre/drama/" to "Drama",
        "$mainUrl/1000-film-terbaik-sepanjang-masa/" to "1000 Film Terbaik Sepanjang Masa"
    )

    private fun absolute(raw: String, base: String): String? {
        if (raw.isBlank() || raw.startsWith("data:", true) || raw.startsWith("blob:", true)) return null
        return runCatching {
            java.net.URI(base).resolve(raw.trim()).takeIf {
                it.scheme in listOf("http", "https") && !it.host.isNullOrBlank()
            }?.toString()
        }.getOrNull()
    }

    private fun imageFrom(element: org.jsoup.nodes.Element?, base: String): String? {
        if (element == null) return null
        for (key in listOf("data-original", "data-src", "src", "data-lazy-src")) {
            absolute(element.attr(key), base)?.let { return it }
        }
        return null
    }

    private fun parseCards(doc: org.jsoup.nodes.Document): List<SearchResponse> {
        val base = doc.location().ifBlank { "$mainUrl/" }
        return doc.select("div.ml-item").mapNotNull { item ->
            val anchor = item.selectFirst("a.ml-mask[href]") ?: return@mapNotNull null
            val href = absolute(anchor.attr("href"), base) ?: return@mapNotNull null
            val image = anchor.selectFirst("img.mli-thumb, img.thumb, img")
            val title = anchor.selectFirst(".mli-info h2")?.text()?.trim()?.ifBlank { null }
                ?: anchor.attr("title").trim().ifBlank { null }
                ?: image?.attr("alt")?.trim()?.ifBlank { null }
                ?: return@mapNotNull null
            val poster = imageFrom(image, base)
            val rating = item.selectFirst(".mli-rating")?.text()?.trim()?.toDoubleOrNull()
            val isSeries = java.net.URI(href).path.orEmpty().contains("/series/") ||
                item.selectFirst(".mli-eps") != null
            if (isSeries) {
                newTvSeriesSearchResponse(title, href, TvType.TvSeries) {
                    posterUrl = poster
                    posterHeaders = siteHeaders
                    score = Score.from10(rating)
                }
            } else {
                newMovieSearchResponse(title, href, TvType.Movie) {
                    posterUrl = poster
                    posterHeaders = siteHeaders
                    score = Score.from10(rating)
                    item.selectFirst(".mli-quality")?.text()?.trim()?.let { addQuality(it) }
                }
            }
        }.distinctBy { it.url }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val category = request.data.trimEnd('/')
        val url = if (page <= 1) "$category/" else "$category/page/$page/"
        val doc = app.get(url, headers = siteHeaders, interceptor = cfKiller).document
        val cards = parseCards(doc)
        android.util.Log.d("RebahinCatalog", "page=$page cards=" + cards.size +
            " posters=" + cards.count { !it.posterUrl.isNullOrBlank() })
        if (cards.isEmpty() && page == 1 && doc.selectFirst("#challenge-form, #cf-challenge-running") != null) {
            throw ErrorLoadingException("Cloudflare challenge not completed")
        }
        val next = doc.selectFirst("a.next[href], a.nextpostslink[href], a[rel=next]") != null
        return newHomePageResponse(request.name, cards, hasNext = next && cards.isNotEmpty())
    }

    private fun findMatchingBraceAny(s: String, start: Int, close: Char): Int {
        val open = if (close == '}') '{' else '['
        var depth = 1
        var i = start + 1
        while (depth > 0 && i < s.length) {
            if (s[i] == '"') {
                i++
                while (i < s.length && s[i] != '"') {
                    if (s[i] == '\\') i++
                    i++
                }
            } else if (s[i] == open) depth++
            else if (s[i] == close) depth--
            i++
        }
        return if (depth == 0) i - 1 else -1
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        return parseCards(app.get("$mainUrl/?s=$encoded", headers = siteHeaders, interceptor = cfKiller).document)
    }

    override suspend fun load(url: String): LoadResponse {
        val resp = app.get(url, headers = siteHeaders, interceptor = cfKiller)
        val doc = resp.document
        val raw = resp.text ?: ""
        val html = raw.replace("\\\"", "\"")

        val title = doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?: doc.selectFirst("h1")?.text()?.trim()
            ?: throw ErrorLoadingException("Title not found")

        val poster = absolute(doc.selectFirst("meta[property=og:image]")?.attr("content").orEmpty(), url)
            ?: imageFrom(doc.selectFirst(".mvic-thumb img, .mvi-thumb img, .movie-poster img, img[itemprop=image]"), url)
        val description = doc.selectFirst("meta[property=og:description]")?.attr("content")?.ifBlank { null }
        val year = Regex("(\\b20\\d{2}\\b)").find(html)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val tags = Regex("\"genres\":\\[([^\\]]+)\\]").find(html)?.let { m ->
            Regex("\"name\":\"([^\"]+)\"").findAll(m.value).map { it.groupValues[1] }.toList()
        } ?: doc.select("a[href*=genre], a[href*=category]").map { it.text() }.filter { it.isNotBlank() }

        val voteAvg = Regex("\"voteAverage\":([0-9.]+)").find(html)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        val score = Score.from10(voteAvg)

        val isSeries = url.contains("/tv/") || url.contains("/series/")
        return if (isSeries) {
            val episodeUrls = mutableListOf<Episode>()
            val episodesMatch = Regex("\"episodes\":\\[([^\\]]+)\\]").find(html)
            if (episodesMatch != null) {
                val epsJson = episodesMatch.groupValues[1]
                Regex("\"episodeNumber\":(\\d+),\"seasonNumber\":(\\d+)").findAll(epsJson).forEach { ep ->
                    val epNum = ep.groupValues[1].toIntOrNull()
                    val seasonNum = ep.groupValues[2].toIntOrNull()
                    if (epNum != null) {
                        val epUrl = if (seasonNum != null) "$url/season-$seasonNum/episode-$epNum"
                        else "$url/season-1/episode-$epNum"
                        episodeUrls.add(newEpisode(epUrl) {
                            this.name = "Eps $epNum"
                            this.episode = epNum
                            this.season = seasonNum ?: 1
                        })
                    }
                }
            }
            if (episodeUrls.isEmpty()) {
                doc.select("a[href*=/episode-]").forEach { a ->
                    val href = a.attr("href").ifBlank { return@forEach }
                    val epNum = Regex("episode-(\\d+)$").find(href)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    if (epNum != null) {
                        episodeUrls.add(newEpisode(fixUrl(href)) {
                            this.name = "Eps $epNum"
                            this.episode = epNum
                        })
                    }
                }
            }
            newTvSeriesLoadResponse(title, url, TvType.TvSeries, episodeUrls) {
                posterUrl = poster; posterHeaders = siteHeaders; plot = description; this.tags = tags; this.year = year; this.score = score
            }
        } else {
            newMovieLoadResponse(title, url, TvType.Movie, url) {
                posterUrl = poster; posterHeaders = siteHeaders; plot = description; this.tags = tags; this.year = year; this.score = score
            }
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val resp = app.get(data, headers = siteHeaders, interceptor = cfKiller)
        val raw = resp.text ?: return false
        val html = raw.replace("\\\"", "\"")

        val seen = mutableSetOf<String>()
        var pos = 0
        while (true) {
            val srcIdx = html.indexOf("\"sources\":[", pos)
            val playIdx = html.indexOf("\"playerSources\":[", pos)
            val idx = when {
                srcIdx >= 0 && playIdx >= 0 -> minOf(srcIdx, playIdx)
                srcIdx >= 0 -> srcIdx
                playIdx >= 0 -> playIdx
                else -> break
            }
            pos = idx + 1
            val arrayStart = html.indexOf('[', idx) + 1
            if (arrayStart <= 0) continue
            val arrayEnd = findMatchingBraceAny(html, arrayStart - 1, ']')
            if (arrayEnd < 0) continue
            val arrayContent = html.substring(arrayStart, arrayEnd)
            var objPos = 0
            while (true) {
                val objStart = arrayContent.indexOf('{', objPos)
                if (objStart < 0) break
                val objEnd = findMatchingBraceAny(arrayContent, objStart, '}')
                if (objEnd < 0) break
                val obj = arrayContent.substring(objStart, objEnd + 1)
                val videoUrl = Regex("\"playbackUrl\":\"([^\"]+)\"").find(obj)?.groupValues?.getOrNull(1)
                val quality = Regex("\"quality\":\"([^\"]+)\"").find(obj)?.groupValues?.getOrNull(1) ?: "FHD"
                if (videoUrl != null && (videoUrl.startsWith("https://") || videoUrl.startsWith("http://")) && seen.add(videoUrl)) {
                    callback(newExtractorLink("Rebahin", "Rebahin - $quality", videoUrl) {
                        this.quality = parseQuality(quality)
                        this.referer = "$mainUrl/"
                        this.type = if (videoUrl.substringBefore("?").endsWith(".m3u8", true)) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO
                    })
                }
                objPos = objEnd + 1
            }
        }
        return seen.isNotEmpty()
    }

    private fun parseQuality(q: String): Int = when {
        q.contains("4K", true) || q.contains("2160", true) -> 2160
        q.contains("1080", true) || q.contains("FHD", true) -> Qualities.P1080.value
        q.contains("720", true) || q.equals("HD", true) -> Qualities.P720.value
        q.contains("480", true) -> Qualities.P480.value
        q.contains("360", true) -> Qualities.P360.value
        else -> Qualities.Unknown.value
    }
}
