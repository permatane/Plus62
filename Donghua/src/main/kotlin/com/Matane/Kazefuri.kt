package com.Matane

import org.jsoup.nodes.Element
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*

class Kazefuri : Anichin() {
    override var mainUrl              = "https://sv4.kazefuri.cloud"
    override var name                 = "Donghua Kazefuri"
    override val hasMainPage          = true
    override var lang                 = "id"
    override val hasDownloadSupport   = true
    override val supportedTypes       = setOf(TvType.Movie,TvType.Anime)

    override val mainPage = mainPageOf(
        "anime/?status=ongoing&order=update" to "Update Terbaru",
        "anime/?status=ongoing&order&order=popular" to "Paling Populer",
        "anime/?" to "Donghua",
        "anime/?status=&type=movie&page=" to "Movies",
    )
}
