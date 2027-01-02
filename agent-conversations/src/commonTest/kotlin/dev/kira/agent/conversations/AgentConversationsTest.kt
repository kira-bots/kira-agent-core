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

    @Test
    fun activeBranchEngineResolvesUnversionedForkWithoutLeakingDeadBranch() {
        val nodes = listOf(
            BranchMessageNode("u1", null, null, 1L, true),
            BranchMessageNode("a1", "u1", null, 2L, false),
            BranchMessageNode("u_old", "a1", null, 3L, true),
            BranchMessageNode("a2", "u1", null, 4L, false),
            BranchMessageNode("u_new", "a2", null, 5L, true),
        )
        assertEquals(listOf("u1", "a2", "u_new"), ActiveBranchEngine.visibleIds(nodes, null))
        assertEquals(listOf("u1", "a1", "u_old"), ActiveBranchEngine.visibleIds(nodes, "a1"))
    }

    @Test
    fun activeBranchEngineHonorsOlderBranchSelectionUnlessAnotherBranchIsLiveStreaming() {
        val baseNodes = listOf(
            BranchMessageNode("u1", null, null, 1L, isLiveTurnOrUser = true),
            BranchMessageNode("a1", "u1", null, 2L, isLiveTurnOrUser = false),
            BranchMessageNode("a2", "u1", "a1", 3L, isLiveTurnOrUser = false),
            // Historical user message on branch 2: isLiveTurnOrUser=true, isLiveStreamingTurn=false.
            BranchMessageNode("u2", "a2", null, 4L, isLiveTurnOrUser = true, isLiveStreamingTurn = false),
        )
        assertEquals(listOf("u1", "a1"), ActiveBranchEngine.visibleIds(baseNodes, "a1"))

        val withActiveLiveTurn = baseNodes + BranchMessageNode(
            id = "a3",
            parentId = "u2",
            versionOf = null,
            createdAt = 5L,
            isLiveTurnOrUser = true,
            isLiveStreamingTurn = true,
        )
        assertEquals(listOf("u1", "a2", "u2", "a3"), ActiveBranchEngine.visibleIds(withActiveLiveTurn, "a1"))
    }

    @Test
    fun resolveIdsExcludesDeadBranchDescendantsAndDuplicatesFromEarlierPrefix() {
        val nodes = listOf(
            BranchMessageNode("m1", null, null, 1L, true),
            BranchMessageNode("a1", "m1", null, 2L, false),
            BranchMessageNode("u_dead", "a1", null, 3L, true),
            BranchMessageNode("m1_v2", null, "m1", 4L, true),
            BranchMessageNode("a1_v2", "m1_v2", null, 5L, false),
            BranchMessageNode("m2", null, null, 6L, true),
            BranchMessageNode("a2", "m2", null, 7L, false),
        )
        assertEquals(listOf("m1_v2", "a1_v2", "m2", "a2"), ActiveBranchEngine.resolveIds(nodes, "a2"))

        // Out-of-order nodes must not duplicate chain entries or leak superseded siblings.
        val outOfOrder = listOf(
            BranchMessageNode("a_dead", "u1", null, 2L, false),
            BranchMessageNode("u1", null, null, 1L, true),
            BranchMessageNode("a_live", "u1", "a_dead", 3L, false),
        )
        assertEquals(listOf("u1", "a_live"), ActiveBranchEngine.resolveIds(outOfOrder, "a_live"))

        assertEquals("", TitleSanitizer.clean("Hello", maxChars = 0))
        assertEquals("…", TitleSanitizer.clean("Hello", maxChars = 1))
    }
}
