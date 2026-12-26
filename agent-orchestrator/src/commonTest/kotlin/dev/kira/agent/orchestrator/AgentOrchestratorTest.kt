package dev.kira.agent.orchestrator

import kotlin.test.Test
import kotlin.test.assertEquals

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
}
