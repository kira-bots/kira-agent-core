package dev.kira.agent.memory

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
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

    @Test
    fun int8QuantizerGuardsAgainstNonFiniteInputs() {
        val mixed = floatArrayOf(1f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -1f)
        val qMixed = Int8Quantizer.quantize(mixed)
        assertContentEquals(byteArrayOf(127, 0, 0, 0, -127), qMixed.bytes)

        val allBad = floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY)
        val qBad = Int8Quantizer.quantize(allBad)
        assertContentEquals(byteArrayOf(0, 0), qBad.bytes)
        assertEquals(1.0, qBad.scale)

        assertEquals(0f, Int8Quantizer.normFloat(floatArrayOf(1f, Float.NaN)))
        assertEquals(0f, Int8Quantizer.normFloat(floatArrayOf(1f, Float.POSITIVE_INFINITY)))
        assertEquals(0f, Int8Quantizer.cosine(floatArrayOf(1f, Float.NaN), 1f, byteArrayOf(127, 0), 127f))
        assertEquals(0f, Int8Quantizer.cosine(floatArrayOf(1f, 2f), Float.NaN, byteArrayOf(64, 127), 142f))
        assertEquals(0f, Int8Quantizer.cosine(floatArrayOf(1f, 2f), Float.POSITIVE_INFINITY, byteArrayOf(64, 127), 142f))
    }

    @Test
    fun int8QuantizerPreventsNormFloatAndCosineOverflow() {
        val large = floatArrayOf(3e20f, 4e20f)
        val norm = Int8Quantizer.normFloat(large)
        assertTrue(norm.isFinite(), "Expected finite norm, got $norm")
        assertTrue(abs(norm - 5e20f) / 5e20f < 1e-5f, "Expected ~5e20f, got $norm")

        val q = Int8Quantizer.quantize(large)
        val cos = Int8Quantizer.cosine(large, norm, q.bytes, Int8Quantizer.normInt8(q.bytes))
        assertTrue(cos.isFinite() && cos > 0.99f, "Expected finite cosine > 0.99, got $cos")
    }
}
