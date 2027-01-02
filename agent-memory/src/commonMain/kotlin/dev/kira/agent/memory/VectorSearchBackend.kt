package dev.kira.agent.memory

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class QuantizedVector(
    val scale: Double,
    val bytes: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is QuantizedVector) return false
        return scale == other.scale && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int = 31 * scale.hashCode() + bytes.contentHashCode()
}

/**
 * Per-vector symmetric int8 quantization (`-127..127`) for compact storage and fast brute-force cosine scans
 * (50k x 512-dim ≈ 25 MB, target ≤ 40 ms).
 */
object Int8Quantizer {
    fun quantize(vector: FloatArray): QuantizedVector {
        var maxAbs = 0.0
        for (v in vector) {
            if (!v.isFinite()) continue
            val a = abs(v.toDouble())
            if (a > maxAbs) maxAbs = a
        }
        if (maxAbs == 0.0 || !maxAbs.isFinite()) {
            return QuantizedVector(scale = 1.0, bytes = ByteArray(vector.size))
        }
        val scale = maxAbs / 127.0
        val inv = 127.0 / maxAbs
        val out = ByteArray(vector.size) { i ->
            val v = vector[i]
            if (!v.isFinite()) {
                0
            } else {
                val scaled = v.toDouble() * inv
                if (!scaled.isFinite()) 0 else scaled.roundToInt().coerceIn(-127, 127).toByte()
            }
        }
        return QuantizedVector(scale = scale, bytes = out)
    }

    fun dequantize(q: QuantizedVector): FloatArray {
        val safeScale = if (q.scale.isFinite()) q.scale else 0.0
        return FloatArray(q.bytes.size) { i ->
            val v = (q.bytes[i].toInt() * safeScale).toFloat()
            if (v.isFinite()) v else 0f
        }
    }

    /** Exact cosine similarity between a float query vector and a quantized int8 vector (scale cancels out). */
    fun cosine(query: FloatArray, queryNorm: Float, targetBytes: ByteArray, targetIntNorm: Float): Float {
        if (!queryNorm.isFinite() || !targetIntNorm.isFinite() ||
            queryNorm <= 0f || targetIntNorm <= 0f ||
            query.size != targetBytes.size
        ) {
            return 0f
        }
        var dot = 0.0
        for (i in query.indices) {
            val q = query[i]
            if (!q.isFinite()) return 0f
            dot += q.toDouble() * targetBytes[i].toDouble()
        }
        val denom = queryNorm.toDouble() * targetIntNorm.toDouble()
        if (!denom.isFinite() || denom <= 0.0) return 0f
        val result = (dot / denom).toFloat()
        return if (result.isFinite()) result else 0f
    }

    fun normFloat(v: FloatArray): Float {
        var sum = 0.0
        for (x in v) {
            if (!x.isFinite()) return 0f
            val d = x.toDouble()
            sum += d * d
        }
        val norm = sqrt(sum).toFloat()
        return if (norm.isFinite()) norm else 0f
    }

    fun normInt8(v: ByteArray): Float {
        var sum = 0L
        for (b in v) {
            val i = b.toLong()
            sum += i * i
        }
        return sqrt(sum.toDouble()).toFloat()
    }
}

data class VectorHit(
    val ownerId: String,
    val score: Float,
)

/**
 * Semantic vector search SPI. Implemented by in-memory int8 indexes or native `sqlite-vec` (`vec0`) backends
 * with automatic fallback.
 */
interface VectorSearchBackend {
    val backendName: String

    fun search(
        ownerKind: String,
        modelId: String,
        query: FloatArray,
        allowedIds: Set<String>? = null,
        limit: Int = 30,
    ): List<VectorHit>
}
