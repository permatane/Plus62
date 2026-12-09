package com.Matane

import org.jsoup.nodes.Element
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*

class Donghub : Anichin() {
    companion object {
        var context: android.content.Context? = null
    }
    override var mainUrl = "https://donghub.vip"
    override var name = "Donghua Donghub"
    override val hasMainPage = true
    override var lang = "id"
    override val hasDownloadSupport = true
    override val supportedTypes = setOf(TvType.Movie, TvType.Anime)

    override val catalogCardSelector = "article.bs, div.listupd > article, .listupd .styleegg, .listupd .bsx"
    override val preferDetailThumbnail = true
    override val usePagePosterReferer = true
    override val useSeriesPosterForEpisode = true

    override val mainPage = mainPageOf(
        "anime/?order=update" to "Rilisan Terbaru",
        "anime/?status=ongoing&order&order=popular" to "Paling Populer",
        "anime/?status=ongoing&order=update" to "Series Ongoing",
        "anime/?status=completed&order=update" to "Series Completed",
        "anime/?type=movie&order=update" to "Movie",
        "anime/?" to "Semua Donghua"
    )
}
