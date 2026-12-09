package com.Matane

import org.jsoup.nodes.Element
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.*

class Anixverse : Anichin() {
    override var mainUrl              = "https://kopidong.com"
    override var name                 = "Donghua Anixverse"
    override val hasMainPage          = true
    override var lang                 = "id"
    override val hasDownloadSupport   = true
    override val supportedTypes       = setOf(TvType.Movie,TvType.Anime)


    override val mainPage = mainPageOf(
        "anime/?status=&type=&order=update" to "Update Terbaru",
        "anime/?status=&type=&order=popular" to "Paling Populer",
        "anime/?" to "Donghua",
        "/anime/?status=&type=movie&sub=&order=" to "Movies",
        "/anime/?status=completed&type=&sub=&order=" to "Complete",
        "/anime/?status=upcoming&sub=" to "Upcoming",

    )
}
