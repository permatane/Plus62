package com.Matane

import android.util.Log
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*
import com.lagradost.cloudstream3.utils.AppUtils.tryParseJson
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI
import java.net.URLEncoder

class Donghub : Anichin() {
    companion object {
        var context: android.content.Context? = null
    }

    override var mainUrl = "https://donghive.vip"
    override var name = "Donghua Donghub"
    override val hasMainPage = true
    override var lang = "id"
    override val hasDownloadSupport = true
    override val supportedTypes = setOf(TvType.Movie, TvType.Anime, TvType.AnimeMovie, TvType.TvSeries)

    private val defaultHeaders get() = mapOf(
        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
        "Referer" to "$mainUrl/"
    )

    override val mainPage = mainPageOf(
        "$mainUrl/" to "Popular Today",
        "$mainUrl/" to "Latest Release"
    )

    private fun canonicalUrl(raw: String, base: String = "$mainUrl/"): String? {
        if (raw.isBlank()) return null
        return runCatching {
            val uri = URI(base).resolve(raw.trim())
            if (uri.scheme !in listOf("https", "http") || uri.host.isNullOrBlank()) return null
            val absolute = uri.toString()
            if (uri.host.equals("donghub.vip", true) || uri.host.equals("www.donghub.vip", true)) {
                mainUrl + uri.rawPath.orEmpty() + (uri.rawQuery?.let { "?$it" } ?: "")
            } else absolute
        }.getOrNull()
    }

    // Image URLs are not navigation URLs: preserve the actual image host and query.
    private fun imageUrl(raw: String, base: String): String? {
        val value = raw.trim().replace("&amp;", "&").replace(" ", "%20")
        if (value.isBlank() || value.startsWith("data:", true) || value.startsWith("blob:", true) ||
            value.startsWith("javascript:", true) ||
            listOf("placeholder", "blank.gif", "no-image", "loading.gif", "transparent.gif")
                .any { value.contains(it, true) }) return null
        return runCatching {
            val origin = URI(base).takeIf { it.isAbsolute && !it.host.isNullOrBlank() }
                ?: URI("$mainUrl/")
            val uri = origin.resolve(value)
            uri.takeIf { it.scheme in listOf("https", "http") && !it.host.isNullOrBlank() }?.toString()
        }.getOrNull()
    }

    private fun posterFrom(image: Element?, base: String): String? {
        if (image == null) return null
        val keys = listOf("data-src", "data-litespeed-src", "data-lazy-src", "data-original",
            "data-original-src", "data-cfsrc", "data-srcset", "data-litespeed-srcset", "srcset", "src")
        for (key in keys) {
            val value = image.attr(key).trim()
            if (value.isBlank() || value.startsWith("data:", true)) continue
            val candidates = if (key.endsWith("srcset")) value.split(",").map {
                it.trim().substringBefore(" ")
            }.reversed() else listOf(value)
            for (raw in candidates) imageUrl(raw, base)?.let { return it }
        }
        return null
    }

    private fun findPoster(root: Element, selector: String, base: String): String? {
        for (image in root.select(selector)) posterFrom(image, base)?.let { return it }
        for (node in root.select("noscript")) {
            val fragment = org.jsoup.Jsoup.parse(node.html(), base)
            for (image in fragment.select("img, picture source")) posterFrom(image, base)?.let { return it }
        }
        return null
    }

    // One diagnostic request per provider instance, not one request per card.
    private val posterProbeDone = java.util.concurrent.atomic.AtomicBoolean(false)
    private suspend fun probePoster(url: String?) {
        if (url.isNullOrBlank() || !posterProbeDone.compareAndSet(false, true)) return
        try {
            val result = app.head(url, headers = defaultHeaders, timeout = 8L)
            Log.d("DonghubPoster", "image host=" + URI(url).host +
                " contentType=" + result.headers["Content-Type"] +
                " length=" + result.headers["Content-Length"])
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("DonghubPoster", "image probe failed: " + e.javaClass.simpleName)
        }
    }

    private fun parseItems(doc: Document, selector: String): List<SearchResponse> {
        val base = doc.location().ifBlank { "$mainUrl/" }
        return doc.select(selector).mapNotNull { item ->
            val a = item.selectFirst(".bsx > a") ?: return@mapNotNull null
            val href = canonicalUrl(a.attr("href"), base) ?: return@mapNotNull null
            val poster = findPoster(item, ".limit img, .limit picture source, .bsx img, img", base)
            val type = item.selectFirst(".eggtype")?.text()?.trim()
                ?: item.selectFirst(".typez")?.text()?.trim()
            val tvType = if (type.equals("Movie", true)) TvType.AnimeMovie else TvType.Anime
            val title = item.selectFirst(".eggtitle")?.text()?.trim()?.ifBlank { null }
                ?: item.selectFirst(".tt")?.ownText()?.trim()?.ifBlank { null }
                ?: item.selectFirst(".tt h2")?.text()?.trim()?.ifBlank { null }
                ?: return@mapNotNull null
            val epText = item.selectFirst(".eggepisode")?.text()
                ?: item.selectFirst(".bt .epx")?.text()
            val epNum = Regex("""(\d+)""").find(epText.orEmpty())?.value?.toIntOrNull()
            newAnimeSearchResponse(title, href, tvType) {
                posterUrl = poster
                posterHeaders = defaultHeaders
                addSub(epNum)
            }
        }.distinctBy { it.url }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val popular = request.name == "Popular Today"
        val url = if (popular || page <= 1) mainUrl else "$mainUrl/page/$page/"
        val doc = app.get(url, headers = defaultHeaders).document
        val selector = if (popular) ".listupd.popularslider article.bs" else ".listupd.normal article.bs"
        val items = parseItems(doc, selector).ifEmpty { parseItems(doc, ".listupd article.bs") }
        Log.d("DonghubPoster", "home page=$page cards=" + items.size + " posters=" + items.count { !it.posterUrl.isNullOrBlank() })
        probePoster(items.firstOrNull { !it.posterUrl.isNullOrBlank() }?.posterUrl)
        return newHomePageResponse(request.name, items, hasNext = !popular && items.isNotEmpty())
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val doc = app.get("$mainUrl/?s=$encoded", headers = defaultHeaders).document
        return parseItems(doc, "div.listupd article.bs")
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = if (page <= 1) "$mainUrl/?s=$encoded" else "$mainUrl/page/$page/?s=$encoded"
        val doc = app.get(url, headers = defaultHeaders).document
        return parseItems(doc, "div.listupd article.bs").toNewSearchResponseList()
    }

    private suspend fun resolveSeriesUrl(url: String): String {
        if (!url.contains("-episode-", true)) return url
        try {
            val doc = app.get(url, headers = defaultHeaders).document
            val breadcrumb = doc.select(".ts-breadcrumb a[itemprop=item], .breadcrumb a")
                .mapNotNull { canonicalUrl(it.attr("href"), url) }
                .firstOrNull {
                    URI(it).host.equals(URI(mainUrl).host, true) &&
                        URI(it).path.orEmpty().trim('/').isNotEmpty() &&
                        it.trimEnd('/') != url.trimEnd('/') &&
                        !it.contains("-episode-", true) &&
                        !it.contains("/category/", true) && !it.contains("/genre", true)
                }
            if (breadcrumb != null) return breadcrumb
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) { }
        val slug = URI(url).path.orEmpty().trimEnd('/').substringAfterLast('/')
        val series = Regex("-episode-\\d+.*$", RegexOption.IGNORE_CASE).replace(slug, "")
        return if (series.isNotBlank() && series != slug) "$mainUrl/$series/" else url
    }

    override suspend fun load(url: String): LoadResponse {
        val original = canonicalUrl(url) ?: throw ErrorLoadingException("Invalid Donghub URL")
        var animeUrl = resolveSeriesUrl(original)
        var doc = app.get(animeUrl, headers = defaultHeaders).document
        if (animeUrl != original && doc.selectFirst("h1.entry-title, .infolimit h2") == null) {
            animeUrl = original
            doc = app.get(original, headers = defaultHeaders).document
        }
        val base = doc.location().ifBlank { animeUrl }
        val title = doc.selectFirst("h1.entry-title")?.text()?.trim()?.ifBlank { null }
            ?: doc.selectFirst(".infolimit h2")?.text()?.trim()?.ifBlank { null }
            ?: throw ErrorLoadingException("Title not found")
        val poster = findPoster(doc, ".single-info .thumb img, .thumb img, .thumb picture source", base)
            ?: imageUrl(doc.selectFirst("meta[property=og:image]")?.attr("content").orEmpty(), base)
        probePoster(poster)
        val synopsis = doc.select(".desc p, .entry-content p").text().trim().ifBlank { null }
        val tags = doc.select(".genxed a").mapNotNull { it.text().trim().ifBlank { null } }
        val episodes = mutableListOf<Episode>()
        val seen = mutableSetOf<String>()
        val epRegex = Regex("""(?:Episode|Ep|E)\s*(\d+)""", RegexOption.IGNORE_CASE)

        fun episodeNumber(text: String) = epRegex.find(text)?.groupValues?.get(1)?.toIntOrNull()

        // Retain HTML episode discovery; use the reference's WordPress API when the list is absent.
        for (a in doc.select(".eplister ul li a, .episodelist ul li a")) {
            val link = canonicalUrl(a.attr("href"), base) ?: continue
            if (!seen.add(link)) continue
            val epTitle = a.selectFirst(".epl-title")?.text()?.trim() ?: a.text().trim()
            val num = a.selectFirst(".epl-num")?.text()?.toIntOrNull() ?: episodeNumber(epTitle)
            episodes.add(newEpisode(link) {
                name = epTitle
                episode = num
                posterUrl = poster
            })
        }

        if (episodes.isEmpty()) {
            try {
                val slug = URI(animeUrl).path.orEmpty().trimEnd('/').substringAfterLast('/')
                val encoded = URLEncoder.encode(slug, "UTF-8")
                val catRaw = app.get("$mainUrl/wp-json/wp/v2/categories?slug=$encoded&per_page=1&_fields=id", headers = defaultHeaders).text
                val category = tryParseJson<List<Map<String, Any?>>>(catRaw)?.firstOrNull()?.get("id")?.toString()?.toIntOrNull()
                if (category != null) {
                    for (apiPage in 1..50) {
                        val raw = app.get(
                            "$mainUrl/wp-json/wp/v2/posts?categories=$category&per_page=100&page=$apiPage&_fields=id,title,link",
                            headers = defaultHeaders
                        ).text
                        val posts = tryParseJson<List<Map<String, Any?>>>(raw) ?: break
                        if (posts.isEmpty()) break
                        val before = seen.size
                        for (post in posts) {
                            val link = canonicalUrl(post["link"]?.toString().orEmpty(), base) ?: continue
                            val epTitle = (post["title"] as? Map<*, *>)?.get("rendered")?.toString()?.ifBlank { null } ?: continue
                            if (!seen.add(link)) continue
                            episodes.add(newEpisode(link) {
                                name = epTitle
                                episode = episodeNumber(epTitle)
                                posterUrl = poster
                            })
                        }
                        if (posts.size < 100 || seen.size == before) break
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("DonghubPoster", "Episode API fallback failed: " + e.javaClass.simpleName)
            }
        }

        if (episodes.isEmpty() && original.contains("-episode-", true)) {
            episodes.add(newEpisode(original) {
                name = title
                episode = episodeNumber(title) ?: 1
                posterUrl = poster
            })
        }
        Log.d("DonghubPoster", "detail poster=" + (poster != null) + " episodes=" + episodes.size)
        if (episodes.isNotEmpty()) {
            return newAnimeLoadResponse(title, animeUrl, TvType.Anime) {
                engName = title
                posterUrl = poster
                posterHeaders = defaultHeaders
                addEpisodes(DubStatus.Subbed, episodes.sortedBy { it.episode })
                plot = synopsis
                this.tags = tags
            }
        }

        return newMovieLoadResponse(title, animeUrl, TvType.AnimeMovie, animeUrl) {
            posterUrl = poster
            posterHeaders = defaultHeaders
            plot = synopsis
            this.tags = tags
        }
    }

    // Playback remains inherited from Anichin's shared resolver.
    override suspend fun loadLinks(
        data: String, isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit
    ): Boolean = super.loadLinks(canonicalUrl(data) ?: data, isCasting, subtitleCallback, callback)
}
