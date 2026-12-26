package dev.kira.agent.conversations

import kotlin.test.Test
import kotlin.test.assertEquals

class AgentConversationsTest {
    @Test
    fun activeBranchEngineResolvesEditedBranchAndSanitizesTitles() {
        val nodes = listOf(
            BranchMessageNode("u1", null, null, 1L, true),
            BranchMessageNode("a1", "u1", null, 2L, false),
            BranchMessageNode("a2", "u1", "a1", 3L, false),
        )
        assertEquals(listOf("u1", "a2"), ActiveBranchEngine.visibleIds(nodes, null))
        assertEquals(listOf("u1", "a1"), ActiveBranchEngine.visibleIds(nodes, "a1"))
        assertEquals("Clean Title", TitleSanitizer.clean("Title: \"Clean Title\"\nSecond line"))
    }
}
