package dev.kira.agent.orchestrator

import dev.kira.security.net.Origin
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Optional user-configured BYOK web search backend (Brave Search, Tavily, Exa, or self-hosted SearXNG). */
data class WebSearchByokConfig(
    /** `"brave"`, `"tavily"`, `"exa"`, or `"searxng"`. */
    val provider: String,
    val apiKey: String = "",
    /** Self-hosted SearXNG origin/base URL (e.g. `http://192.168.1.10:8080` or `https://searx.tailnet.ts.net`). */
    val baseUrl: String? = null,
    /** When true with SearXNG, skips all public search engine fan-out (DDG, Bing, Google News, Wikipedia). */
    val exclusiveMode: Boolean = false,
)

/** One structured open-web search result returned by web search or provider-native grounding. */
data class WebSearchResultItem(
    val title: String,
    val url: String,
    val snippet: String,
    val source: String,
    val domain: String = extractWebDomain(url),
    val publishedAt: String? = null,
)

fun extractWebDomain(url: String): String =
    Origin.parse(url)?.host?.removePrefix("www.") ?: url.substringAfter("://", "").substringBefore('/').removePrefix("www.")

/**
 * Pure-Kotlin open-web SERP and RSS/JSON parsers (DuckDuckGo Lite/HTML/Instant, Bing Web RSS,
 * Google News RSS, Wikipedia Search API) plus URL/XML helpers.
 */
object SerpParsers {
    private val json = Json { ignoreUnknownKeys = true }
    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val DDG_LITE_LINK_A = Regex(
        """<a[^>]*class=['"][^'"]*result-link[^'"]*['"][^>]*href=['"]([^'"]+)['"][^>]*>([\s\S]*?)</a>""",
        setOf(RegexOption.IGNORE_CASE),
    )
    private val DDG_LITE_LINK_B = Regex(
        """<a[^>]*href=['"]([^'"]+)['"][^>]*class=['"][^'"]*result-link[^'"]*['"][^>]*>([\s\S]*?)</a>""",
        setOf(RegexOption.IGNORE_CASE),
    )
    private val DDG_LITE_SNIPPET = Regex(
        """<td[^>]*class=['"][^'"]*result-snippet[^'"]*['"][^>]*>([\s\S]*?)</td>""",
        setOf(RegexOption.IGNORE_CASE),
    )
    private val DDG_HTML_LINK_A = Regex(
        """<a[^>]*class=['"][^'"]*result__a[^'"]*['"][^>]*href=['"]([^'"]+)['"][^>]*>([\s\S]*?)</a>""",
        setOf(RegexOption.IGNORE_CASE),
    )
    private val DDG_HTML_LINK_B = Regex(
        """<a[^>]*href=['"]([^'"]+)['"][^>]*class=['"][^'"]*result__a[^'"]*['"][^>]*>([\s\S]*?)</a>""",
        setOf(RegexOption.IGNORE_CASE),
    )
    private val DDG_HTML_SNIPPET = Regex(
        """<a[^>]*class=['"][^'"]*result__snippet[^'"]*['"][^>]*>([\s\S]*?)</a>""",
        setOf(RegexOption.IGNORE_CASE),
    )
    private val GOOGLE_NEWS_SOURCE_URL = Regex(
        """<source[^>]*url=['"]([^'"]+)['"]""",
        setOf(RegexOption.IGNORE_CASE),
    )

    fun parseDuckDuckGoLiteHtml(html: String, maxItems: Int): List<WebSearchResultItem> {
        val links = DDG_LITE_LINK_A.findAll(html).toList().ifEmpty { DDG_LITE_LINK_B.findAll(html).toList() }
        if (links.isEmpty()) return emptyList()
        val snippets = DDG_LITE_SNIPPET.findAll(html).map { m ->
            m.groupValues[1].replace(HTML_TAG_REGEX, " ").let(::decodeXmlEntities).replace(MULTI_SPACE_REGEX, " ").trim()
        }.toList()
        val out = mutableListOf<WebSearchResultItem>()
        for ((idx, m) in links.withIndex()) {
            if (out.size >= maxItems) break
            val rawHref = decodeXmlEntities(m.groupValues[1]).trim()
            val url = unwrapDdgRedirect(rawHref)
            if (!url.startsWith("http://") && !url.startsWith("https://")) continue
            if (url.contains("duckduckgo.com/y.js")) continue
            val title = m.groupValues[2].replace(HTML_TAG_REGEX, "").let(::decodeXmlEntities).replace(MULTI_SPACE_REGEX, " ").trim()
            if (title.isEmpty()) continue
            val snippet = snippets.getOrNull(idx).orEmpty().ifBlank { title }.take(340)
            out += WebSearchResultItem(
                title = title,
                url = url,
                snippet = snippet,
                source = "Web",
            )
        }
        return out
    }

    fun parseDuckDuckGoHtml(html: String, maxItems: Int): List<WebSearchResultItem> {
        val links = DDG_HTML_LINK_A.findAll(html).toList().ifEmpty { DDG_HTML_LINK_B.findAll(html).toList() }
        if (links.isEmpty()) return emptyList()
        val snippets = DDG_HTML_SNIPPET.findAll(html).map { m ->
            m.groupValues[1].replace(HTML_TAG_REGEX, " ").let(::decodeXmlEntities).replace(MULTI_SPACE_REGEX, " ").trim()
        }.toList()
        val out = mutableListOf<WebSearchResultItem>()
        for ((idx, m) in links.withIndex()) {
            if (out.size >= maxItems) break
            val rawHref = decodeXmlEntities(m.groupValues[1]).trim()
            val url = unwrapDdgRedirect(rawHref)
            if (!url.startsWith("http://") && !url.startsWith("https://")) continue
            val title = m.groupValues[2].replace(HTML_TAG_REGEX, "").let(::decodeXmlEntities).replace(MULTI_SPACE_REGEX, " ").trim()
            if (title.isEmpty()) continue
            val snippet = snippets.getOrNull(idx).orEmpty().ifBlank { title }.take(340)
            out += WebSearchResultItem(
                title = title,
                url = url,
                snippet = snippet,
                source = "Web",
            )
        }
        return out
    }

    fun unwrapDdgRedirect(rawHref: String): String {
        val href = when {
            rawHref.startsWith("//") -> "https:$rawHref"
            else -> rawHref
        }
        if (href.contains("duckduckgo.com/y.js") || href.contains("ad_domain=")) return ""
        val marker = "uddg="
        val idx = href.indexOf(marker)
        if (idx < 0) return href
        val encoded = href.substring(idx + marker.length).substringBefore('&')
        return percentDecodeUtf8(encoded).takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: href
    }

    fun parseBingWebRss(xml: String, maxItems: Int): List<WebSearchResultItem> {
        val out = mutableListOf<WebSearchResultItem>()
        val itemRegex = Regex("<item>([\\s\\S]*?)</item>", setOf(RegexOption.IGNORE_CASE))
        for (match in itemRegex.findAll(xml)) {
            if (out.size >= maxItems) break
            val block = match.groupValues[1]
            val title = extractXmlTag(block, "title").let(::decodeXmlEntities).trim()
            val link = extractXmlTag(block, "link").let(::decodeXmlEntities).trim()
            val desc = extractXmlTag(block, "description").replace(HTML_TAG_REGEX, "").let(::decodeXmlEntities).trim()
            val pubDate = extractXmlTag(block, "pubDate").trim().takeIf { it.isNotEmpty() }
            if (title.isNotEmpty() && (link.startsWith("http://") || link.startsWith("https://"))) {
                out += WebSearchResultItem(
                    title = title,
                    url = link,
                    snippet = desc.ifBlank { title }.take(340),
                    source = "Bing Web",
                    publishedAt = pubDate,
                )
            }
        }
        return out
    }

    fun parseDuckDuckGo(raw: String): List<WebSearchResultItem> {
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return emptyList()
        val out = mutableListOf<WebSearchResultItem>()
        val answer = obj["Answer"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (answer.isNotEmpty()) {
            out += WebSearchResultItem(
                title = obj["Heading"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "Instant Answer",
                url = obj["AbstractURL"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                snippet = answer,
                source = "DuckDuckGo",
            )
        }
        val abstractText = obj["AbstractText"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val abstractUrl = obj["AbstractURL"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (abstractText.isNotEmpty()) {
            out += WebSearchResultItem(
                title = obj["Heading"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "Summary",
                url = abstractUrl,
                snippet = abstractText.take(360),
                source = obj["AbstractSource"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: "DuckDuckGo",
            )
        }
        obj["RelatedTopics"]?.jsonArray.orEmpty().take(3).forEach { el ->
            val topic = el as? JsonObject ?: return@forEach
            val text = topic["Text"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val url = topic["FirstURL"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (text.isNotEmpty() && url.isNotEmpty()) {
                out += WebSearchResultItem(
                    title = text.substringBefore(" - ").take(90),
                    url = url,
                    snippet = text.take(260),
                    source = "DuckDuckGo",
                )
            }
        }
        return out
    }

    fun parseGoogleNewsRss(xml: String, maxItems: Int): List<WebSearchResultItem> {
        val out = mutableListOf<WebSearchResultItem>()
        val itemRegex = Regex("<item>([\\s\\S]*?)</item>", setOf(RegexOption.IGNORE_CASE))
        for (match in itemRegex.findAll(xml)) {
            if (out.size >= maxItems) break
            val block = match.groupValues[1]
            val title = extractXmlTag(block, "title").let(::decodeXmlEntities).trim()
            val link = extractXmlTag(block, "link").let(::decodeXmlEntities).trim()
            val pubDate = extractXmlTag(block, "pubDate").trim().takeIf { it.isNotEmpty() }
            val source = extractXmlTag(block, "source").let(::decodeXmlEntities).trim().ifEmpty { "Google News" }
            val sourceUrl = GOOGLE_NEWS_SOURCE_URL.find(block)?.groupValues?.get(1)?.let(::decodeXmlEntities)?.trim().orEmpty()
            val publisherDomain = sourceUrl.takeIf { it.isNotBlank() }?.let(::extractWebDomain)?.takeIf { it.isNotBlank() }
                ?: extractWebDomain(link)
            if (title.isNotEmpty() && link.isNotEmpty()) {
                out += WebSearchResultItem(
                    title = title,
                    url = link,
                    snippet = title,
                    source = source,
                    domain = publisherDomain,
                    publishedAt = pubDate,
                )
            }
        }
        return out
    }

    fun parseWikipedia(raw: String, lang: String): List<WebSearchResultItem> {
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return emptyList()
        val hits = (obj["query"] as? JsonObject)?.get("search")?.jsonArray.orEmpty()
        return hits.mapNotNull { el ->
            val item = el as? JsonObject ?: return@mapNotNull null
            val title = item["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val pageId = item["pageid"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val rawSnippet = item["snippet"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val snippet = rawSnippet.replace(HTML_TAG_REGEX, "").let(::decodeXmlEntities).trim()
            if (title.isEmpty() || pageId.isEmpty()) return@mapNotNull null
            WebSearchResultItem(
                title = title,
                url = "https://$lang.wikipedia.org/?curid=$pageId",
                snippet = snippet.take(300),
                source = "Wikipedia ($lang)",
            )
        }
    }

    fun canonicalDedupKey(item: WebSearchResultItem): String =
        item.url.trim().trimEnd('/').lowercase().ifBlank { item.title.trim().lowercase() }

    fun stripHtmlTags(text: String): String = text.replace(HTML_TAG_REGEX, "")

    fun extractXmlTag(xml: String, tag: String): String {
        val regex = Regex("<$tag(?:\\s[^>]*)?>([\\s\\S]*?)</$tag>", setOf(RegexOption.IGNORE_CASE))
        val inner = regex.find(xml)?.groupValues?.get(1).orEmpty()
        return inner.removePrefix("<![CDATA[").removeSuffix("]]>")
    }

    fun decodeXmlEntities(text: String): String = text
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&#x27;", "'")
        .replace("&apos;", "'")
        .replace("&nbsp;", " ")

    fun percentDecodeUtf8(input: String): String {
        val bytes = ArrayList<Byte>(input.length)
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '%' && i + 2 < input.length) {
                val hi = hexNibble(input[i + 1])
                val lo = hexNibble(input[i + 2])
                if (hi >= 0 && lo >= 0) {
                    bytes.add(((hi shl 4) or lo).toByte())
                    i += 3
                    continue
                }
            }
            if (ch == '+') {
                bytes.add(' '.code.toByte())
                i++
            } else {
                ch.toString().encodeToByteArray().forEach { bytes.add(it) }
                i++
            }
        }
        return bytes.toByteArray().decodeToString()
    }

    private fun hexNibble(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }

    fun encodeQueryParam(value: String): String = buildString {
        for (b in value.encodeToByteArray()) {
            val c = b.toInt() and 0xFF
            when {
                (c in 'a'.code..'z'.code) || (c in 'A'.code..'Z'.code) || (c in '0'.code..'9'.code) ||
                    c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code -> append(c.toChar())
                c == ' '.code -> append('+')
                else -> {
                    append('%')
                    append("0123456789ABCDEF"[c shr 4])
                    append("0123456789ABCDEF"[c and 0x0F])
                }
            }
        }
    }
}
