package com.Matane

import android.util.Log
import com.lagradost.cloudstream3.ErrorLoadingException

import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.USER_AGENT
import com.lagradost.cloudstream3.app
import com.lagradost.cloudstream3.utils.ExtractorApi
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.M3u8Helper
import com.lagradost.cloudstream3.utils.M3u8Helper.Companion.generateM3u8
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.INFER_TYPE
import com.lagradost.cloudstream3.utils.getQualityFromName
import com.lagradost.cloudstream3.utils.newExtractorLink
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import com.lagradost.cloudstream3.base64Decode
import com.lagradost.cloudstream3.extractors.StreamWishExtractor
import com.lagradost.cloudstream3.extractors.VidHidePro
import com.lagradost.cloudstream3.extractors.VidStack
import com.lagradost.cloudstream3.extractors.VidhideExtractor
import com.lagradost.cloudstream3.extractors.Gdriveplayer
import com.lagradost.cloudstream3.extractors.Filesim
import com.lagradost.cloudstream3.extractors.LuluStream
import com.lagradost.cloudstream3.extractors.StreamSB
import com.lagradost.cloudstream3.newSubtitleFile
import com.lagradost.cloudstream3.utils.*
import com.fasterxml.jackson.annotation.JsonProperty
import org.jsoup.Jsoup

open class Vtbe : ExtractorApi() {
    override var name = "Vtbe"
    override var mainUrl = "https://vtbe.to"
    override val requiresReferer = true

    override suspend fun getUrl(url: String, referer: String?): List<ExtractorLink>? {
        val response = app.get(url,referer=mainUrl).documentLarge
        val extractedpack =response.selectFirst("script:containsData(function(p,a,c,k,e,d))")?.data().toString()
        JsUnpacker(extractedpack).unpack()?.let { unPacked ->
            Regex("sources:\\[\\{file:\"(.*?)\"").find(unPacked)?.groupValues?.get(1)?.let { link ->
                return listOf(
                    newExtractorLink(
                        this.name,
                        this.name,
                        url = link,
                        ExtractorLinkType.M3U8
                    ) {
                        this.referer = referer ?: ""
                        this.quality = Qualities.Unknown.value
                    }

                )
            }
        }
        return null
    }
}

class ArchiveOrgExtractor : ExtractorApi() {
    override val name = "ArchiveOrg"
    override val mainUrl = "https://archive.org"
    override val requiresReferer = false

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {

            callback.invoke(
                newExtractorLink(
                    source = name,
                    name = name,
                    url = url,
                    type = INFER_TYPE,
                    {
                        this.referer = referer ?: mainUrl
                        quality = Qualities.Unknown.value
                    }
                )
            )
        }
}
open class StreamRuby : ExtractorApi() {
    override val name = "StreamRuby"
    override val mainUrl = "https://rubyvidhub.com"
    override val requiresReferer = true

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
//        Log.d("streamrubby", "url = $url")
        val id = "embed-([a-zA-Z0-9]+)\\.html".toRegex().find(url)?.groupValues?.get(1) ?: return
//        Log.d("streamrubby", "id = $id")
        val response = app.post(
            "$mainUrl/dl", data = mapOf(
                "op" to "embed",
                "file_code" to id,
                "auto" to "1",
                "referer" to "",
            ), referer = referer
        )
        val script = if (!getPacked(response.text).isNullOrEmpty()) {
            getAndUnpack(response.text)
        } else {
            response.document.selectFirst("script:containsData(sources:)")?.data()
        }
        val m3u8 = Regex("file:\\s*\"(.*?m3u8.*?)\"").find(script ?: return)?.groupValues?.getOrNull(1)
//        Log.d("streamrubby", "m3u8 = $m3u8")
        callback.invoke(newExtractorLink(
            source = this.name,
            name = this.name,
            url  = m3u8.toString(),
            type = ExtractorLinkType.M3U8,
            {
                quality = Qualities.Unknown.value
                this.referer = mainUrl
            }
        ))
    }
}

class svanila : StreamRuby() {
    override var name = "svanila"
    override var mainUrl = "https://streamruby.net"
}

class svilla : StreamRuby() {
    override var name = "svilla"
    override var mainUrl = "https://streamruby.com"
}

class waaw : StreamSB() {
    override var mainUrl = "https://waaw.to"
}

class Lulustream1 : LuluStream() {
    override val name = "Lulustream"
    override val mainUrl = "https://lulustream.com"
}

class Lulustream2 : LuluStream() {
    override val name = "Lulustream"
    override val mainUrl = "https://kinoger.pw"
}

class FileMoonSx : Filesim() {
    override val mainUrl = "https://filemoon.sx"
    override val name = "FileMoonSx"
}

class Vidtren: Gdriveplayer() {
    override var name = "Anichin Stream"
    override val mainUrl: String = "https://anichin.stream"
}

class P2pstream : VidStack() {
    override var mainUrl = "https://animekhor.p2pstream.vip"
}

class Filelions : VidhideExtractor() {
    override var name = "Filelions"
    override var mainUrl = "https://filelions.live"
}

class embedwish : StreamWishExtractor() {
    override var mainUrl = "https://embedwish.com"
}

class Swhoi : StreamWishExtractor() {
    override var mainUrl = "https://swhoi.com"
    override val requiresReferer = true
}

class wishfast : StreamWishExtractor() {
    override var mainUrl = "https://wishfast.top"
    override var name = "StreamWish"
}
    
class VidHidePro5: VidHidePro() {
    override val mainUrl = "https://vidhidevip.com"
    override val requiresReferer = true
}
class Vidguardto1 : Vidguardto() {
    override val mainUrl = "https://bembed.net"
}

class Vidguardto2 : Vidguardto() {
    override val mainUrl = "https://listeamed.net"
}

class Vidguardto3 : Vidguardto() {
    override val mainUrl = "https://vgfplay.com"
}

open class Vidguardto : ExtractorApi() {
    override val name = "Vidguard"
    override val mainUrl = "https://vidguard.to"
    override val requiresReferer = false
}

open class StreamRuby : ExtractorApi() {
    override val name = "StreamRuby"
    override val mainUrl = "https://rubyvidhub.com"
    override val requiresReferer = true

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
//        Log.d("streamrubby", "url = $url")
        val id = "embed-([a-zA-Z0-9]+)\\.html".toRegex().find(url)?.groupValues?.get(1) ?: return
//        Log.d("streamrubby", "id = $id")
        val response = app.post(
            "$mainUrl/dl", data = mapOf(
                "op" to "embed",
                "file_code" to id,
                "auto" to "1",
                "referer" to "",
            ), referer = referer
        )
        val script = if (!getPacked(response.text).isNullOrEmpty()) {
            getAndUnpack(response.text)
        } else {
            response.document.selectFirst("script:containsData(sources:)")?.data()
        }
        val m3u8 = Regex("file:\\s*\"(.*?m3u8.*?)\"").find(script ?: return)?.groupValues?.getOrNull(1)
//        Log.d("streamrubby", "m3u8 = $m3u8")
        callback.invoke(newExtractorLink(
            source = this.name,
            name = this.name,
            url  = m3u8.toString(),
            type = ExtractorLinkType.M3U8,
            {
                quality = Qualities.Unknown.value
                this.referer = mainUrl
            }
        ))
    }
}

class svanila : StreamRuby() {
    override var name = "svanila"
    override var mainUrl = "https://streamruby.net"
}

class svilla : StreamRuby() {
    override var name = "svilla"
    override var mainUrl = "https://streamruby.com"
}
    
class Rumble : ExtractorApi() {
    override var name = "Rumble"
    override var mainUrl = "https://rumble.com"
    override val requiresReferer = false

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        val response = app.get(url, referer = referer ?: "$mainUrl/")
        val scriptData = response.document.selectFirst("script:containsData(mp4)")?.data()
            ?.substringAfter("{\"mp4")?.substringBefore("\"evt\":{")
        if (scriptData == null) return

        val regex = """"url":"(.*?)"|h":(.*?)\}""".toRegex()
        val matches = regex.findAll(scriptData)

        val processedUrls = mutableSetOf<String>()

        for (match in matches) {
            val rawUrl = match.groupValues[1]
            if (rawUrl.isBlank()) continue

            val cleanedUrl = rawUrl.replace("\\/", "/")
            if (!cleanedUrl.contains("rumble.com")) continue
            if (!cleanedUrl.endsWith(".m3u8")) continue
            if (!processedUrls.add(cleanedUrl)) continue

            val m3u8Response = app.get(cleanedUrl)
            val variantCount = "#EXT-X-STREAM-INF".toRegex().findAll(m3u8Response.text).count()

            if (variantCount > 1) {
                callback.invoke(
                    newExtractorLink(
                        this@Rumble.name,   // source
                        "Rumble",       // name
                        cleanedUrl,         // url
                        ExtractorLinkType.M3U8 // type
                        // initializer tidak perlu diisi
                    )
                )
                break
            }
        }
    }
}
// ==========================================
// 🔥 HYDRAX EXTRACTOR — untuk DonghuaId
// Domain: abyssplayer.com, hydrax.net, hydrax.to, multiembed.mov
// ==========================================
open class Hydrax : ExtractorApi() {
    override val name = "Hydrax"
    override val mainUrl = "https://abyssplayer.com"
    override val requiresReferer = true

    private val CHROME_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        runCatching {
            val resp = app.get(
                url,
                headers = mapOf(
                    "User-Agent" to CHROME_UA,
                    "Referer" to (referer ?: "https://donghuaid.live/")
                )
            )
            val body = resp.text

            // Pola 1: m3u8 / mp4 langsung
            listOf(
                Regex("""['"](https?://[^'"]+\.m3u8[^'"]*)['"]"""),
                Regex("""['"](https?://[^'"]+\.mp4[^'"]*)['"]"""),
                Regex("""file\s*:\s*['"]([^'"]+\.(?:m3u8|mp4)[^'"]*)['"]"""),
                Regex("""src\s*:\s*['"]([^'"]+\.(?:m3u8|mp4)[^'"]*)['"]"""),
                Regex("""sources\s*:\s*\[\s*\{\s*file\s*:\s*['"]([^'"]+)['"]"""),
                Regex("""playlist\s*:\s*['"]([^'"]+\.m3u8[^'"]*)['"]"""),
            ).forEach { pat ->
                pat.findAll(body).forEach { m ->
                    emit(m.groupValues[1], url, subtitleCallback, callback)
                }
            }

            // Pola 2: base64 via atob()
            Regex("""atob\(['"]([A-Za-z0-9+/=]{20,})['"]\)""").findAll(body).forEach { m ->
                runCatching {
                    val decoded = base64Decode(m.groupValues[1])
                    Regex("""https?://[^\s"'<>]+\.(?:m3u8|mp4)[^\s"'<>]*""").find(decoded)
                        ?.groupValues?.get(0)?.let { link ->
                            emit(link, url, subtitleCallback, callback)
                        }
                }
            }

            // Pola 3: window.hydrax = {...} JSON
            Regex("""window\.hydrax\s*=\s*(\{[\s\S]*?\});""").find(body)?.groupValues?.get(1)?.let { jsonStr ->
                Regex("""['"]?['"]?(https?://[^'"]+\.m3u8[^'"]*)""").findAll(jsonStr).forEach { m ->
                    emit(m.groupValues[1], url, subtitleCallback, callback)
                }
            }

            // Pola 4: setup player dengan sources array
            Regex("""player\.setup\(\s*(\{[\s\S]*?\})""").find(body)?.groupValues?.get(1)?.let { setup ->
                Regex("""['"](https?://[^'"]+\.m3u8[^'"]*)['"]""").findAll(setup).forEach { m ->
                    emit(m.groupValues[1], url, subtitleCallback, callback)
                }
            }

            // Subtitle Hydrax (.vtt / .srt)
            Regex("""['"](https?://[^'"]+\.(?:vtt|srt)[^'"]*)['"]""").findAll(body).forEach {
                subtitleCallback(SubtitleFile(lang = "Indonesia", url = it.groupValues[1]))
            }
        }
    }

    private suspend fun emit(
        raw: String,
        pageUrl: String,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        var video = raw
        if (!video.startsWith("http")) {
            val base = pageUrl.substring(0, pageUrl.indexOf("/", 8))
            video = if (video.startsWith("/")) base + video else "$base/$video"
        }
        val q = when {
            "1080" in video -> Qualities.P1080.value
            "720" in video -> Qualities.P720.value
            "480" in video -> Qualities.P480.value
            "360" in video -> Qualities.P360.value
            else -> Qualities.Unknown.value
        }
        callback(
            newExtractorLink(
                source = this.name,
                name = this.name,
                url = video,
                type = INFER_TYPE
            ) {
                this.referer = pageUrl
                this.quality = q
            }
        )
    }
}

// Mirror Hydrax di berbagai domain DonghuaId
class HydraxAbyss : Hydrax() {
    override val mainUrl = "https://abyssplayer.com"
}

class HydraxNet : Hydrax() {
    override val mainUrl = "https://hydrax.net"
}

class HydraxTo : Hydrax() {
    override val mainUrl = "https://hydrax.to"
}

class OkRuSSL : Odnoklassniki() {
    override var name = "OK.ru"
    override var mainUrl = "https://ok.ru"
}

class OkRuHTTP : Odnoklassniki() {
    override var name = "OK.ru"
    override var mainUrl = "http://ok.ru"
}

open class Odnoklassniki : ExtractorApi() {
    override val name = "OK.ru"
    override val mainUrl = "https://odnoklassniki.ru"
    override val requiresReferer = false

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        val embedUrl = normalizeEmbedUrl(url)
        val embedReferer = referer ?: "https://anichin.moe/"
        val embedHeaders = mapOf(
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Connection" to "keep-alive",
            "User-Agent" to USER_AGENT,
            "Referer" to embedReferer,
        )
        val mediaHeaders = mapOf(
            "Accept" to "*/*",
            "Connection" to "keep-alive",
            "Origin" to "https://ok.ru",
            "User-Agent" to USER_AGENT,
            "Referer" to embedUrl,
        )

        val videoReq = app.get(
            embedUrl,
            referer = embedReferer,
            headers = embedHeaders,
        ).text.cleanOkRuPayload()

        val hlsManifest = extractOkRuField(videoReq, "hlsManifestUrl")
        if (!hlsManifest.isNullOrBlank()) {
            val hlsLinks = runCatching {
                M3u8Helper.generateM3u8(
                    source = this.name,
                    streamUrl = hlsManifest,
                    referer = embedUrl,
                    headers = mediaHeaders,
                )
            }.getOrElse { error ->
                Log.w("AnichinOkRu", "Failed to resolve OK.ru HLS manifest", error)
                emptyList()
            }

            if (hlsLinks.isNotEmpty()) {
                hlsLinks.forEach(callback)
                return
            }
        }

        val metadataWebm = extractOkRuField(videoReq, "metadataWebmUrl")
        if (!metadataWebm.isNullOrBlank()) {
            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name = this.name,
                    url = metadataWebm,
                    type = INFER_TYPE,
                ) {
                    this.referer = embedUrl
                    this.quality = Qualities.Unknown.value
                    this.headers = mediaHeaders
                }
            )
            return
        }

        val videosStr = Regex(""""videos"\s*:\s*(\[[^\]]*])""")
            .find(videoReq)
            ?.groupValues
            ?.getOrNull(1)
            ?: throw ErrorLoadingException("Video not found")

        val videos = parseOkRuVideos(videosStr).takeIf { it.isNotEmpty() }
            ?: throw ErrorLoadingException("Video not found")

        videos.forEach { video ->
            val videoUrl = if (video.url.startsWith("//")) "https:${video.url}" else video.url
            val quality = video.name.uppercase()
                .replace("MOBILE", "144p")
                .replace("LOWEST", "240p")
                .replace("LOW", "360p")
                .replace("SD", "480p")
                .replace("HD", "720p")
                .replace("FULL", "1080p")
                .replace("QUAD", "1440p")
                .replace("ULTRA", "4k")

            callback.invoke(
                newExtractorLink(
                    source = this.name,
                    name = this.name,
                    url = videoUrl,
                    type = INFER_TYPE,
                ) {
                    this.referer = embedUrl
                    this.quality = getQualityFromName(quality)
                    this.headers = mediaHeaders
                }
            )
        }
    }

    private fun normalizeEmbedUrl(url: String): String {
        return url
            .replace("https://odnoklassniki.ru", "https://ok.ru")
            .replace("http://odnoklassniki.ru", "https://ok.ru")
            .replace("http://ok.ru", "https://ok.ru")
            .replace("/video/", "/videoembed/")
    }

    private fun extractOkRuField(raw: String, field: String): String? {
        return Regex(""""$field"\s*:\s*"([^"]+)"""")
            .find(raw)
            ?.groupValues
            ?.getOrNull(1)
            ?.cleanOkRuPayload()
            ?.takeIf { it.startsWith("http", true) }
    }

    private fun parseOkRuVideos(value: String): List<OkRuVideo> {
        return runCatching {
            val array = JSONArray(value)
            val results = mutableListOf<OkRuVideo>()

            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val name = item.optString("name").trim()
                val url = item.optString("url").trim()

                if (name.isNotBlank() && url.isNotBlank()) {
                    results.add(OkRuVideo(name = name, url = url))
                }
            }

            results
        }.getOrElse { error ->
            Log.w("AnichinOkRu", "Failed to parse OK.ru videos", error)
            emptyList()
        }
    }

    private fun String.cleanOkRuPayload(): String {
        return this
            .replace("\\&quot;", "\"")
            .replace("&quot;", "\"")
            .replace("\\u0026", "&")
            .replace("\\u003d", "=")
            .replace("\\u003D", "=")
            .replace("\\u002F", "/")
            .replace("\\/", "/")
            .replace("\\&", "&")
            .replace("\\=", "=")
            .replace("\\\\", "\\")
            .replace(Regex("\\\\u([0-9A-Fa-f]{4})")) { matchResult ->
                Integer.parseInt(matchResult.groupValues[1], 16).toChar().toString()
            }
    }

    private data class OkRuVideo(
        val name: String,
        val url: String,
    )
}



fun Http(url: String): String {
    return if (url.startsWith("//")) {
        "https:$url"
    } else {
        url
    }
}

class Geodailymotion : Dailymotion() {
    override val name = "GeoDailymotion"
    override val mainUrl = "https://geo.dailymotion.com"
}

open class Dailymotion : ExtractorApi() {
    override val mainUrl = "https://www.dailymotion.com"
    override val name = "Dailymotion"
    override val requiresReferer = false
    private val baseUrl = "https://www.dailymotion.com"
    private val geoBaseUrl = "https://geo.dailymotion.com"

    private val videoIdRegex = "^[kx][a-zA-Z0-9]+$".toRegex()

    override suspend fun getUrl(
        url: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        val embedUrl = getEmbedUrl(url) ?: return

        if (embedUrl.contains("geo.dailymotion.com", true)) {
            val loaded = resolveGeoPlayer(embedUrl, referer, subtitleCallback, callback)
            if (loaded) return
        }

        val id = getVideoId(embedUrl) ?: return
        resolveMetadataVideo(id, embedUrl, subtitleCallback, callback)
    }

    private suspend fun resolveGeoPlayer(
        embedUrl: String,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean {
        val accessId = getGeoAccessId(embedUrl) ?: return false
        val embedder = URLEncoder.encode(referer ?: "https://anichin.moe/", "UTF-8")
        val metadataUrl = "$geoBaseUrl/video/$accessId.json?legacy=true&embedder=$embedder"
        val response = runCatching {
            app.get(
                metadataUrl,
                referer = embedUrl,
                headers = mapOf(
                    "User-Agent" to USER_AGENT,
                    "Referer" to embedUrl,
                    "Accept" to "application/json,text/plain,*/*",
                )
            ).text
        }.getOrNull() ?: return false

        val json = runCatching { JSONObject(response) }.getOrNull() ?: return false
        emitSubtitles(json, subtitleCallback)

        val urls = extractQualityUrls(json)
        if (urls.isNotEmpty()) {
            urls.forEach { videoUrl ->
                getStream(videoUrl, "GeoDailymotion", embedUrl, callback)
            }
            return true
        }

        val canonicalId = json.optString("id").trim().takeIf { it.matches(videoIdRegex) } ?: return false
        return resolveMetadataVideo(canonicalId, embedUrl, subtitleCallback, callback)
    }

    private suspend fun resolveMetadataVideo(
        id: String,
        referer: String,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean {
        val metaDataUrl = "$baseUrl/player/metadata/video/$id"
        val response = runCatching {
            app.get(
                metaDataUrl,
                referer = referer,
                headers = mapOf(
                    "User-Agent" to USER_AGENT,
                    "Referer" to referer,
                    "Accept" to "application/json,text/plain,*/*",
                )
            ).text
        }.getOrNull() ?: return false

        val json = runCatching { JSONObject(response) }.getOrNull()
        val urls = if (json != null) {
            emitSubtitles(json, subtitleCallback)
            extractQualityUrls(json)
        } else {
            Regex(""""url"\s*:\s*"([^"]+)"""")
                .findAll(response)
                .map { it.groupValues[1].replace("\\/", "/") }
                .filter { it.contains(".m3u8", true) }
                .distinct()
                .toList()
        }

        urls.forEach { videoUrl ->
            getStream(videoUrl, this.name, referer, callback)
        }

        return urls.isNotEmpty()
    }

    private fun extractQualityUrls(json: JSONObject): List<String> {
        val urls = linkedSetOf<String>()
        val qualities = json.optJSONObject("qualities")

        qualities?.keys()?.forEach { quality ->
            val entries = qualities.optJSONArray(quality) ?: return@forEach
            for (index in 0 until entries.length()) {
                val item = entries.optJSONObject(index) ?: continue
                val type = item.optString("type").lowercase()
                val url = item.optString("url").trim()
                    .replace("\\/", "/")
                    .takeIf { it.isNotBlank() }
                    ?: continue

                if (type.contains("mpegurl") || type.contains("x-mpegurl") || url.contains(".m3u8", true)) {
                    urls.add(url)
                }
            }
        }

        return urls.toList()
    }

    private fun emitSubtitles(json: JSONObject, subtitleCallback: (SubtitleFile) -> Unit) {
        val subtitles = json.optJSONObject("subtitles")
        subtitles?.keys()?.forEach { lang ->
            val value = subtitles.opt(lang)
            val entries = when (value) {
                is JSONArray -> value
                is JSONObject -> value.optJSONArray("data") ?: JSONArray().put(value)
                else -> JSONArray()
            }

            for (index in 0 until entries.length()) {
                val item = entries.optJSONObject(index) ?: continue
                val label = item.optString("label", lang).ifBlank { lang }
                val urls = item.optJSONArray("urls")
                if (urls != null) {
                    for (urlIndex in 0 until urls.length()) {
                        val subUrl = urls.optString(urlIndex).trim()
                        if (subUrl.isNotBlank()) subtitleCallback(SubtitleFile(url = subUrl, lang = label))
                    }
                } else {
                    val subUrl = item.optString("url").trim()
                    if (subUrl.isNotBlank()) subtitleCallback(SubtitleFile(url = subUrl, lang = label))
                }
            }
        }
    }

    private fun getEmbedUrl(url: String): String? {
        if (url.contains("geo.dailymotion.com", true)) return url
        if (url.contains("/embed/") || url.contains("/video/")) return url
        if (url.contains("dai.ly", true)) return url
        return null
    }

    private fun getGeoAccessId(url: String): String? {
        val decoded = runCatching { URLDecoder.decode(url, "UTF-8") }.getOrDefault(url)
        return listOf(
            Regex("""(?i)[?&]video=([A-Za-z0-9]+)"""),
            Regex("""(?i)/video/([A-Za-z0-9]+)\.json"""),
            Regex("""(?i)/video/([A-Za-z0-9]+)"""),
        ).firstNotNullOfOrNull { regex -> regex.find(decoded)?.groupValues?.getOrNull(1) }
            ?.takeIf { it.matches(videoIdRegex) }
    }

    private fun getVideoId(url: String): String? {
        val decoded = runCatching { URLDecoder.decode(url, "UTF-8") }.getOrDefault(url)
        val id = when {
            decoded.contains("dai.ly", true) -> URI(decoded).path.trim('/').substringBefore("/")
            decoded.contains("geo.dailymotion.com", true) -> getGeoAccessId(decoded).orEmpty()
            else -> URI(decoded).path.substringAfterLast("/")
        }

        return if (id.matches(videoIdRegex)) id else null
    }

    private suspend fun getStream(
        streamLink: String,
        name: String,
        referer: String,
        callback: (ExtractorLink) -> Unit
    ) {
        return generateM3u8(
            source = name,
            streamUrl = streamLink,
            referer = referer,
            headers = mapOf(
                "User-Agent" to USER_AGENT,
                "Referer" to referer,
            )
        ).forEach(callback)
    }
}

class Morencius : StreamWishExtractor() {
    override var name = "VidHide"
    override var mainUrl = "https://morencius.com"
}

class Rpmvid : VidStack() {
    override var name = "RPM Share"
    override var mainUrl = "https://anichin.rpmvid.com"
    override var requiresReferer = true
}

class Turbovidhls : ExtractorApi() {
    override var name = "TurboVid"
    override var mainUrl = "https://turbovidhls.com"
    override val requiresReferer = true

    override suspend fun getUrl(url: String, referer: String?): List<ExtractorLink>? {
        val headers = mapOf("Referer" to "$mainUrl/", "Origin" to mainUrl)

        val script = app.get(url, referer = referer ?: "$mainUrl/").document
            .selectXpath("//script[contains(text(),'var urlPlay')]")
            .html()
        if (script.isBlank()) return null

        var master = script.substringAfter("var urlPlay = '").substringBefore("'").trim()
        if (master.isBlank()) return null
        if (master.startsWith("//")) master = "https:$master"
        else if (master.startsWith("/")) master = mainUrl + master

        return listOf(
            newExtractorLink(name, name, master, ExtractorLinkType.M3U8) {
                this.referer = "$mainUrl/"
                this.headers = headers
                this.quality = Qualities.Unknown.value
            }
        )
    }
}
