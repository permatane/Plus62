package com.Matane

import org.jsoup.nodes.Element
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import com.lagradost.cloudstream3.network.WebViewResolver

class Yunshanid : Anichin() {

    // ==========================================
    // PROVIDER CONFIG
    // ==========================================
    override var mainUrl = "https://yunshanid.site"
    override var name = "Donghua YunshanID"
    override var lang = "id"
    override val hasMainPage = true
    override val hasDownloadSupport = true
    override val hasChromecastSupport = true
    override val providerType = ProviderType.DirectProvider

    // 🔥 WAJIB: YunshanID = Next.js 100% Client-Side Rendered
    // Tanpa WebView, JS tidak jalan → tidak ada data di HTML statis
    override val usesWebView = true
    override val vpnStatus = VPNStatus.None

    override val supportedTypes = setOf(
        TvType.Anime,
        TvType.TvSeries,
        TvType.Movie,
    )

    // ==========================================
    // MAIN PAGE SECTIONS
    // ==========================================
    override val mainPage = mainPageOf(
        "$mainUrl/" to "Update Terbaru",
        "$mainUrl/" to "Paling Populer",
        "$mainUrl/jadwal" to "Jadwal Rilis",
        "$mainUrl/" to "Donghua Ongoing",
    )

    // ==========================================
    // GET MAIN PAGE
    // ==========================================
    override suspend fun getMainPage(
        page: Int,
        request: MainPageRequest
    ): HomePageResponse {
        val url = if (page > 1) "${request.data}?page=$page" else request.data
        val document = app.get(url).document

        // Section "UPDATE TERBARU" — card dengan poster + judul + episode
        val items = document.select("a[href]").filter { el ->
            val href = el.attr("href")
            // Card link ke /synopsis/ID atau langsung ke /episode/ID/EP
            (href.contains("/synopsis/") || href.contains("/episode/"))
                    && el.selectFirst("img") != null
                    && el.text().isNotBlank()
        }.mapNotNull { it.toSearchResponse() }
            .distinctBy { it.url }
            .take(30)

        return newHomePageResponse(request.name, items)
    }

    // ==========================================
    // SEARCH
    // ==========================================
    override suspend fun search(query: String, page: Int): SearchResponseList {
        val encoded = query.replace(" ", "+")
        val document = app.get("$mainUrl/?search=$encoded").document

        return document.select("a[href]").filter { el ->
            val href = el.attr("href")
            (href.contains("/synopsis/") || href.contains("/episode/"))
                    && el.selectFirst("img") != null
                    && el.text().lowercase().contains(query.lowercase())
        }.mapNotNull { it.toSearchResponse() }
            .distinctBy { it.url }
            .toNewSearchResponseList(true)
    }

    // ==========================================
    // Converter: Element -> SearchResponse
    // ==========================================
    private fun Element.toSearchResponse(): SearchResponse? {
        val href = attr("href")
        if (href.isBlank()) return null

        // Normalisasi: jika link ke episode, ambil anime ID-nya
        val animeUrl = when {
            href.contains("/synopsis/") -> fixUrl(href)
            href.contains("/episode/") -> {
                // /episode/116/1 → /synopsis/116
                val parts = href.trim('/').split("/")
                if (parts.size >= 2) fixUrl("/synopsis/${parts[1]}") else fixUrl(href)
            }
            else -> fixUrl(href)
        }

        val imgEl = selectFirst("img")
        val posterUrl = imgEl?.let {
            it.attr("src").ifEmpty { it.attr("data-src") }
                .ifEmpty { it.attr("data-lazy-src") }
                .takeIf { s -> s.isNotBlank() && !s.startsWith("data:image") }
        }?.let { fixUrlNull(it) }

        // Judul: dari img alt, atau text dalam link
        val title = imgEl?.attr("alt")?.trim()
            ?.takeIf { it.isNotEmpty() && it.length < 150 }
            ?: text().trim()
                .replace(Regex("""\bEP?\s*\d+.*""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\(\d{4}\)"""), "")
                .trim()
                .takeIf { it.isNotEmpty() && it.length < 150 }
            ?: return null

        // Episode number dari badge
        val epNum = Regex("""EP?\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(text())?.groupValues?.get(1)?.toIntOrNull()

        // Type: jika ada badge Movie atau dari URL
        val isMovie = text().contains("Movie", true) || href.contains("movie", true)
        val type = if (isMovie) TvType.Movie else TvType.Anime

        return if (isMovie) {
            newMovieSearchResponse(title, animeUrl, type) {
                this.posterUrl = posterUrl
            }
        } else {
            newAnimeSearchResponse(title, animeUrl, type) {
                this.posterUrl = posterUrl
            }
        }
    }

    // ==========================================
    // LOAD — halaman /synopsis/{ID}
    // ==========================================
    override suspend fun load(url: String): LoadResponse {
        val document = app.get(url).document

        // Extract ID dari URL: /synopsis/116 → 116
        val animeId = Regex("""/synopsis/(\d+)""").find(url)?.groupValues?.get(1) ?: "0"

        // Judul
        val title = document.selectFirst("h1, h2, [class*=title], [class*=Title]")
            ?.text()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: document.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?: throw ErrorLoadingException("Title not found")

        // Poster
        val poster = document.selectFirst("img[alt*=$title], div[class*=poster] img, div[class*=thumb] img, [class*=Poster] img")
            ?.let {
                it.attr("src").ifEmpty { it.attr("data-src") }
                    .takeIf { s -> s.isNotBlank() && !s.startsWith("data:image") }
            }?.let { fixUrlNull(it) }
            ?: document.selectFirst("meta[property=og:image]")?.attr("content")?.trim()

        // Sinopsis
        val description = document.selectFirst("[class*=sinopsis], [class*=Sinopsis], [class*=desc], [class*=Description], p")
            ?.text()?.trim()
            ?: document.selectFirst("meta[property=og:description]")?.attr("content")?.trim()

        // Tipe: Movie / Series
        val typeBadge = document.selectFirst("[class*=type], span:contains(SERIES), span:contains(MOVIE)")?.text() ?: ""
        val isMovie = typeBadge.contains("MOVIE", true) ||
                document.selectFirst("a[href*=movie]") != null
        val tvType = if (isMovie) TvType.Movie else TvType.TvSeries

        // ==========================================
        // DAFTAR EPISODE — tombol angka 1,2,3,4,5,6...
        // Setiap tombol link ke /episode/{animeId}/{ep}
        // ==========================================
        val episodeButtons = document.select("a[href*=/episode/]").filter { el ->
            val href = el.attr("href")
            href.contains("/episode/$animeId/") || Regex("""/episode/\d+/\d+""").containsMatchIn(href)
        }

        if (tvType == TvType.TvSeries && episodeButtons.isNotEmpty()) {
            val episodes = episodeButtons.mapNotNull { btn ->
                val href = fixUrl(btn.attr("href"))
                val epText = btn.text().trim()
                val epNum = Regex("""(\d+)""").find(epText)?.groupValues?.get(1)?.toIntOrNull()
                    ?: return@mapNotNull null

                newEpisode(href) {
                    this.episode = epNum
                    this.name = "Episode $epNum"
                    this.posterUrl = poster
                }
            }.sortedBy { it.episode }

            return newTvSeriesLoadResponse(title, url, TvType.Anime, episodes) {
                this.posterUrl = poster
                this.plot = description
            }
        }

        // ---- MOVIE ----
        // Jika Movie, link player = episode 1 atau halaman /episode/{id}/1
        val moviePlayerUrl = if (episodeButtons.isNotEmpty()) {
            fixUrl(episodeButtons.first().attr("href"))
        } else {
            fixUrl("/episode/$animeId/1")
        }

        return newMovieLoadResponse(title, url, TvType.Movie, moviePlayerUrl) {
            this.posterUrl = poster
            this.plot = description
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        var success = false
        val document = app.get(data).document
        val seen = mutableSetOf<String>()

        fun normalize(raw: String): String? {
            val value = raw.trim()
            if (value.isBlank() || value.startsWith("blob:", true) ||
                value.startsWith("data:", true) || value.startsWith("about:", true)) return null
            return runCatching {
                java.net.URI(data).resolve(value).toString()
            }.getOrNull()?.takeIf {
                it.startsWith("https://", true) || it.startsWith("http://", true)
            }
        }

        suspend fun emitDirect(raw: String, mime: String = "") {
            val url = normalize(raw) ?: return
            if (!seen.add(url)) return
            val path = runCatching { java.net.URI(url).path.orEmpty() }.getOrDefault("")
            val quality = Regex("""/(\d{3,4})p(?:/|$)""")
                .find(path)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: Qualities.Unknown.value
            val type = if (path.endsWith(".m3u8", true) || mime.contains("mpegurl", true))
                ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO
            callback(newExtractorLink(name, name, url, type) {
                this.referer = data
                this.quality = quality
            })
            success = true
        }

        suspend fun extract(raw: String) {
            val url = normalize(raw) ?: return
            if (!seen.add(url)) return
            loadExtractor(url, data, subtitleCallback) { link ->
                callback(link)
                success = true
            }
        }

        document.select("video[src], video source[src]").forEach { element ->
            emitDirect(element.attr("src"), element.attr("type"))
        }

        document.select("iframe[src], iframe[data-src]").forEach { iframe ->
            val src = iframe.attr("src").ifBlank { iframe.attr("data-src") }
            runCatching { extract(src) }
        }

        document.select("select option[value]").forEach { option ->
            val value = option.attr("value").trim()
            if (value.startsWith("http://", true) || value.startsWith("https://", true) ||
                value.startsWith("//")) {
                runCatching { extract(value) }
            }
        }

        val embedPattern = Regex("""['"](https?://[^'"]*(?:gdrive|blogger|ok\.ru|dailymotion|okru|player|vkvideo\.ru)[^'"]*)['"]""")
        document.select("script").forEach { script ->
            embedPattern.findAll(script.data()).forEach { match ->
                runCatching { extract(match.groupValues[1]) }
            }
        }

        if (!success) {
            android.util.Log.d("Yunshanid", "No static media; trying WebView")
            try {
                val resolver = WebViewResolver(
                    interceptUrl = Regex("""https://ys-stream\.b-cdn\.net/api/public/videos/[^/?#]+/renditions/[^/?#]+/stream(?:\?[^#]*)?"""),
                    userAgent = null,
                    useOkhttp = false,
                    timeout = 30_000L
                )
                val (request, _) = resolver.resolveUsingWebView(
                    url = data,
                    referer = "$mainUrl/",
                    headers = emptyMap(),
                    method = "GET"
                ) { false }
                val stream = request?.url?.toString()
                if (!stream.isNullOrBlank()) {
                    emitDirect(stream)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("Yunshanid", "WebView media resolution failed", e)
            }
        }

        if (!success) android.util.Log.w("Yunshanid", "No playable links after HTML and WebView")
        return success
    }
}
