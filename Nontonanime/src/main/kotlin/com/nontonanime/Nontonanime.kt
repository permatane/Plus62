package com.Nontonanime

import com.fasterxml.jackson.annotation.JsonProperty
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addAniListId
import com.lagradost.cloudstream3.LoadResponse.Companion.addMalId
import com.lagradost.cloudstream3.LoadResponse.Companion.addTrailer
import com.lagradost.cloudstream3.LoadResponse.Companion.addScore
import com.lagradost.cloudstream3.utils.AppUtils
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.loadExtractor
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URI

class Nontonanime : MainAPI() {
    override var mainUrl = "https://s13.nontonanimeid.boats"
    override var name = "NontonAnime"
    override val hasMainPage = true
    override var lang = "id"
    override val hasDownloadSupport = true

    override val supportedTypes = setOf(
        TvType.Anime,
        TvType.AnimeMovie,
        TvType.OVA
    )
      
    companion object {
        fun getType(t: String): TvType {
            return when {
                t.contains("TV", true) -> TvType.Anime
                t.contains("Movie", true) -> TvType.AnimeMovie
                else -> TvType.OVA
            }
        }

        fun getStatus(t: String): ShowStatus {
            return when (t) {
                "Finished Airing" -> ShowStatus.Completed
                "Currently Airing" -> ShowStatus.Ongoing
                else -> ShowStatus.Completed
            }
        }
    }

    override val mainPage = mainPageOf(
        "" to "Latest Update",
        "ongoing-list/?sort=date&mode=sort" to " Ongoing List",
        "popular-series/" to "Popular Series",
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val document = app.get("$mainUrl/${request.data}").document
        val home = document.select(".animeseries").mapNotNull {
            it.toSearchResult()
        }
        return newHomePageResponse(request.name, home, hasNext = false)
    }

    private fun Element.toSearchResult(): AnimeSearchResponse {
        val href = fixUrl(this.selectFirst("a")!!.attr("href"))
        val title = this.selectFirst(".title")?.text() ?: ""
        val posterUrl = fixUrlNull(this.selectFirst("img")?.getImageAttr())

        return newAnimeSearchResponse(title, href, TvType.Anime) {
            this.posterUrl = posterUrl
            addDubStatus(dubExist = false, subExist = true)
        }
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val link = "$mainUrl/?s=$query"
        val document = app.get(link).document

        return document.select(".result > ul > li").mapNotNull {
            val title = it.selectFirst("h2")!!.text().trim()
            val poster = it.selectFirst("img")?.getImageAttr()
            val tvType = getType(
                it.selectFirst(".boxinfores > span.typeseries")!!.text()
            )
            val href = fixUrl(it.selectFirst("a")!!.attr("href"))

            newAnimeSearchResponse(title, href, tvType) {
                this.posterUrl = poster
                addDubStatus(dubExist = false, subExist = true)
            }
        }
    }

    override suspend fun load(url: String): LoadResponse? {
        val fixUrl = if (url.contains("/anime/")) {
            url
        } else {
            app.get(url).document.selectFirst("div.nvs.nvsc a")?.attr("href")
        }

        val req = app.get(fixUrl ?: return null)
        mainUrl = getBaseUrl(req.url)
        val document = req.document

        val animeCard = document.selectFirst("div.anime-card") ?: return null

        val title = animeCard.selectFirst(".anime-card__sidebar img")?.attr("alt")?.trim()
            ?.removePrefix("Nonton ")?.removeSuffix(" Sub Indo") ?: return null

        val poster = animeCard.selectFirst(".anime-card__sidebar img")?.getImageAttr()

        val tags = animeCard.select(".anime-card__genres a.genre-tag").map { it.text() }

        val aired = animeCard.selectFirst("li:contains(Aired:)")?.text()?.substringAfter("Aired:")?.trim() ?: ""
        val year = Regex("(\\d{4})").find(aired)?.groupValues?.get(1)?.toIntOrNull()

        val statusText = animeCard.selectFirst(".info-item.status-airing")?.text()?.trim() ?: ""
        val status = getStatus(statusText)

        val typeText = animeCard.selectFirst(".anime-card__score .type")?.text()?.trim() ?: ""
        val type = getType(typeText)

        val rating = animeCard.selectFirst(".anime-card__score .value")?.text()?.trim()

        val description = animeCard.selectFirst(".synopsis-prose p")?.text()?.trim() ?: "No Plot Found"

        val trailer = animeCard.selectFirst("a.trailerbutton")?.attr("href")

        // Episode list: scrape full dari .episode-list-items (statis di HTML)
        val episodes = document.select(".episode-list-items > a.episode-item").mapNotNull { element ->
            val epTitle = element.selectFirst(".ep-title")?.text()?.trim() ?: ""
            val epNum = Regex("Episode\\s?(\\d+)").find(epTitle)?.groupValues?.get(1)?.toIntOrNull()
            val link = fixUrl(element.attr("href"))
            if (link.isNotBlank()) {
                newEpisode(link) {
                    this.episode = epNum
                    this.name = epTitle
                }
            } else null
        }.sortedBy { it.episode }

        val recommendations = document.select(".result > li").mapNotNull {
            val epHref = it.selectFirst("a")!!.attr("href")
            val epTitle = it.selectFirst("h3")!!.text()
            val epPoster = it.selectFirst(".top > img")?.getImageAttr()
            newAnimeSearchResponse(epTitle, epHref, TvType.Anime) {
                this.posterUrl = epPoster
                addDubStatus(dubExist = false, subExist = true)
            }
        }

        val tracker = APIHolder.getTracker(listOf(title), TrackerType.getTypes(type), year, true)

        return newAnimeLoadResponse(title, url, type) {
            engName = title
            posterUrl = tracker?.image ?: poster
            backgroundPosterUrl = tracker?.cover
            this.year = year
            addEpisodes(DubStatus.Subbed, episodes)
            showStatus = status
            addScore(rating)
            plot = description
            addTrailer(trailer)
            this.tags = tags
            this.recommendations = recommendations
            addMalId(tracker?.malId)
            addAniListId(tracker?.aniId?.toIntOrNull())
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {

        val document = app.get(data, headers = mapOf(
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
            "Referer" to mainUrl + "/",
            "Accept-Language" to "id-ID,id;q=0.9"
        )).document

        // Nonce extraction - multiple fallback
        var nonce = ""
        val scriptExtra = document.selectFirst("script#ajax_video-js-extra")
        if (scriptExtra != null) {
            nonce = scriptExtra.html().substringAfter("nonce\":\"").substringBefore("\"").takeIf { it.isNotBlank() }
                ?: scriptExtra.html().substringAfter("'nonce\":\"").substringBefore("\"")
            
            if (nonce.isBlank() && scriptExtra.hasAttr("src") && scriptExtra.attr("src").contains("base64,")) {
                val base64Part = scriptExtra.attr("src").substringAfter("base64,")
                try {
                    val decoded = base64Decode(base64Part)
                    nonce = AppUtils.parseJson<Map<String, String>>(decoded.substringAfter("="))["nonce"] ?: ""
                } catch (_: Exception) {}
            }
        }

        if (nonce.isBlank()) {
            val anyScript = document.select("script:contains(player_ajax), script:contains(ajax_video-js-extra)").html()
            nonce = Regex("""nonce["']?\s*:\s*["']([^"']+)["']""").find(anyScript)?.groupValues?.get(1) ?: ""
        }

        if (nonce.isBlank()) return false  // Gagal ambil nonce → stop

        // Selector server diperluas untuk situs WP anime Indo terbaru
        val serverElements = document.select(
            ".container1 > ul > li:not(.boxtab), " +
            ".servers ul li, .server-list li, .list-server li, " +
            ".player-servers li, .tab-content ul li, " +
            ".anime-card__main ul li, " +
            "[data-post][data-nume][data-type]"
        )

        serverElements.amap { server ->
            try {
                val dataPost = server.attr("data-post").takeIf { it.isNotBlank() } ?: return@amap
                val dataNume = server.attr("data-nume")
                val dataType = server.attr("data-type")

                val response = app.post(
                    url = "$mainUrl/wp-admin/admin-ajax.php",
                    data = mapOf(
                        "action" to "player_ajax",
                        "post" to dataPost,
                        "nume" to dataNume,
                        "type" to dataType,
                        "nonce" to nonce
                    ),
                    referer = data,
                    headers = mapOf("X-Requested-With" to "XMLHttpRequest")
                ).document

                val iframeSrc = response.selectFirst("iframe")?.attr("src") ?: ""
                if (iframeSrc.isNotBlank()) {
                    loadExtractor(iframeSrc, "$mainUrl/", subtitleCallback, callback)
                }
            } catch (e: Exception) {
                // Silent fail per server
            }
        }

        return true
    }

    private fun getBaseUrl(url: String): String {
        return URI(url).let { "${it.scheme}://${it.host}" }
    }

    private fun Element.getImageAttr(): String {
        return when {
            this.hasAttr("data-src") -> this.attr("abs:data-src")
            this.hasAttr("data-lazy-src") -> this.attr("abs:data-lazy-src")
            this.hasAttr("srcset") -> this.attr("abs:srcset").substringBefore(" ")
            else -> this.attr("abs:src")
        }
    }

    private data class EpResponse(
        @JsonProperty("posts") val posts: String?,
        @JsonProperty("max_page") val max_page: Int?,
        @JsonProperty("found_posts") val found_posts: Int?,
        @JsonProperty("content") val content: String
    )
}
