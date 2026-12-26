package dev.kira.agent.memory

/** Database-agnostic memory item record. */
data class MemoryRecord(
    val id: String,
    val spaceId: String?,
    val scope: String,
    val type: String,
    val status: String,
    val text: String,
    val confidence: Double = 1.0,
    val pinned: Boolean = false,
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
)

/** Ranked memory retrieval hit produced by hybrid BM25 + vector search. */
data class RetrievedMemoryRecord(
    val item: MemoryRecord,
    val score: Double,
    val lexicalRank: Int? = null,
    val semanticRank: Int? = null,
)

/** Storage SPI decoupling long-term memory retrieval/extraction from any concrete DB engine. */
interface MemoryStore {
    suspend fun get(id: String): MemoryRecord?
    suspend fun listActive(spaceId: String?, limit: Int = 200): List<MemoryRecord>
    suspend fun searchLexical(query: String, spaceId: String?, limit: Int = 30): List<MemoryRecord>
    suspend fun upsert(record: MemoryRecord)
    suspend fun delete(id: String)
}

/** Reciprocal Rank Fusion (RRF) combiner for hybrid lexical + semantic memory retrieval. */
object HybridRankFusion {
    fun fuse(
        lexicalIds: List<String>,
        semanticHits: List<VectorHit>,
        k: Double = 60.0,
    ): List<Pair<String, Double>> {
        val scores = linkedMapOf<String, Double>()
        lexicalIds.forEachIndexed { idx, id ->
            scores[id] = (scores[id] ?: 0.0) + 1.0 / (k + idx + 1)
        }
        semanticHits.forEachIndexed { idx, hit ->
            scores[hit.ownerId] = (scores[hit.ownerId] ?: 0.0) + 1.0 / (k + idx + 1)
        }
        return scores.entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }
}
