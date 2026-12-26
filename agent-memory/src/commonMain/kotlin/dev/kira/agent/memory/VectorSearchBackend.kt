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
        var maxAbs = 0f
        for (v in vector) {
            val a = abs(v)
            if (a > maxAbs) maxAbs = a
        }
        if (maxAbs == 0f) {
            return QuantizedVector(scale = 1.0, bytes = ByteArray(vector.size))
        }
        val scale = maxAbs / 127.0
        val inv = (127.0 / maxAbs).toFloat()
        val out = ByteArray(vector.size) { i ->
            (vector[i] * inv).roundToInt().coerceIn(-127, 127).toByte()
        }
        return QuantizedVector(scale = scale, bytes = out)
    }

    fun dequantize(q: QuantizedVector): FloatArray =
        FloatArray(q.bytes.size) { i -> (q.bytes[i].toInt() * q.scale).toFloat() }

    /** Exact cosine similarity between a float query vector and a quantized int8 vector (scale cancels out). */
    fun cosine(query: FloatArray, queryNorm: Float, targetBytes: ByteArray, targetIntNorm: Float): Float {
        if (queryNorm == 0f || targetIntNorm == 0f || query.size != targetBytes.size) return 0f
        var dot = 0f
        for (i in query.indices) {
            dot += query[i] * targetBytes[i].toInt()
        }
        return dot / (queryNorm * targetIntNorm)
    }

    fun normFloat(v: FloatArray): Float {
        var sum = 0.0
        for (x in v) sum += x * x
        return sqrt(sum).toFloat()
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
