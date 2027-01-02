package dev.kira.agent.orchestrator

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AgentOrchestratorTest {
    @Test
    fun serpParsersDecodeDdgRedirectAndRss() {
        val unwrapped = SerpParsers.unwrapDdgRedirect("//duckduckgo.com/l/?uddg=https%3A%2F%2Fkotlinlang.org%2Fdocs&rut=abc")
        assertEquals("https://kotlinlang.org/docs", unwrapped)
        val items = SerpParsers.parseBingWebRss(
            "<rss><channel><item><title>Kotlin &amp; KMP</title><link>https://kotlinlang.org</link><description>Docs</description></item></channel></rss>",
            maxItems = 5,
        )
        assertEquals(1, items.size)
        assertEquals("Kotlin & KMP", items.first().title)
        assertEquals("kotlinlang.org", items.first().domain)
    }

    @Test
    fun decodeXmlEntitiesAvoidsDoubleDecodingAndSupportsNumericEntities() {
        assertEquals("&lt;script&gt;", SerpParsers.decodeXmlEntities("&amp;lt;script&amp;gt;"))
        assertEquals("&amp;", SerpParsers.decodeXmlEntities("&amp;amp;"))
        assertEquals("Kotlin’s ‘docs’ 😀", SerpParsers.decodeXmlEntities("Kotlin&#8217;s &#x2018;docs&#x2019; &#x1F600;"))
    }

    @Test
    fun googleNewsRssRejectsNonHttpSchemesAndValidatesSourceUrl() {
        val xml = """
            <rss><channel>
              <item>
                <title>XSS Attempt</title>
                <link>javascript:alert(1)</link>
              </item>
              <item>
                <title>Data URI Attempt</title>
                <link>data:text/html,&lt;script&gt;x&lt;/script&gt;</link>
              </item>
              <item>
                <title>Valid &amp;lt;News&amp;gt;</title>
                <link>https://news.google.com/articles/123?a=1&amp;b=2</link>
                <source url="https://publisher.example.com">Example News</source>
              </item>
            </channel></rss>
        """.trimIndent()
        val items = SerpParsers.parseGoogleNewsRss(xml, maxItems = 10)
        assertEquals(1, items.size)
        assertEquals("Valid &lt;News&gt;", items.first().title)
        assertEquals("https://news.google.com/articles/123?a=1&b=2", items.first().url)
        assertEquals("publisher.example.com", items.first().domain)
    }

    @Test
    fun ddgLiteAlignsSnippetsPerResultAcrossAdsAndMissingSnippets() {
        val html = """
            <table>
              <tr><td><a href="//duckduckgo.com/l/?uddg=https%3A%2F%2Ffirst.example.com" class="result-link">First Result</a></td></tr>
              <tr><td><a href="//duckduckgo.com/y.js?ad_domain=ads.example.com" class="result-link">Ad Result</a></td></tr>
              <tr><td class="result-snippet">Ad snippet that must not leak.</td></tr>
              <tr><td><a href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fsecond.example.com" class="result-link">Second Result</a></td></tr>
              <tr><td class="result-snippet">Second organic snippet.</td></tr>
            </table>
        """.trimIndent()
        val items = SerpParsers.parseDuckDuckGoLiteHtml(html, maxItems = 5)
        assertEquals(2, items.size)
        assertEquals("First Result", items[0].snippet)
        assertEquals("Second organic snippet.", items[1].snippet)
    }

    @Test
    fun percentDecodePreservesSurrogatePairsAndWikipediaValidatesLang() {
        assertEquals("hello 😀 world", SerpParsers.percentDecodeUtf8("hello+😀+world"))
        val wikiJson = """{"query":{"search":[{"title":"Kotlin","pageid":123,"snippet":"Lang"}]}}"""
        assertTrue(SerpParsers.parseWikipedia(wikiJson, "en.evil.com/#").isEmpty())
        val valid = SerpParsers.parseWikipedia(wikiJson, "en")
        assertEquals(1, valid.size)
        assertEquals("https://en.wikipedia.org/?curid=123", valid.first().url)
    }
}
