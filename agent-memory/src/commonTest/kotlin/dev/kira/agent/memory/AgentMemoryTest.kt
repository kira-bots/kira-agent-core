package dev.kira.agent.memory

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AgentMemoryTest {
    @Test
    fun int8QuantizerPreservesCosineSimilarityAndFusesRanks() {
        val a = floatArrayOf(1f, 2f, 3f, 4f)
        val q = Int8Quantizer.quantize(a)
        val cos = Int8Quantizer.cosine(a, Int8Quantizer.normFloat(a), q.bytes, Int8Quantizer.normInt8(q.bytes))
        assertTrue(cos > 0.99f, "Expected cosine > 0.99, got $cos")

        val fused = HybridRankFusion.fuse(
            lexicalIds = listOf("m1", "m2"),
            semanticHits = listOf(VectorHit("m2", 0.9f), VectorHit("m3", 0.8f)),
        )
        assertEquals("m2", fused.first().first)
    }
}
