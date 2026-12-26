package dev.kira.agent.conversations

/** Coarse complexity bucket assigned by turn routing / classification. */
enum class AgentTurnComplexity {
    SIMPLE,
    STANDARD,
    COMPLEX,
}

/** Retrieval gate decision indicating whether long-term memory search is warranted. */
data class AgentRetrievalDecision(
    val shouldRetrieve: Boolean,
    val reason: String,
)

/** Minimal node descriptor required to resolve the active branch of a branching conversation tree. */
data class BranchMessageNode<ID>(
    val id: ID,
    val parentId: ID?,
    val versionOf: ID?,
    val createdAt: Long,
    val isLiveTurnOrUser: Boolean,
)

/**
 * Database-agnostic active-branch DAG resolver for conversation trees with message edits and regenerations.
 * Walks explicit `parentId` links from leaf to root so superseded versions never leak into model history.
 */
object ActiveBranchEngine {
    fun <ID> visibleIds(nodes: List<BranchMessageNode<ID>>, selected: ID?): List<ID> {
        if (nodes.isEmpty()) return emptyList()
        if (nodes.none { it.versionOf != null }) return nodes.map { it.id }
        val byId = nodes.associateBy { it.id }
        val effectiveSelected = selected?.takeIf { it in byId }
        if (effectiveSelected == null) {
            return resolveIds(nodes, nodes.last().id)
        }
        val children = nodes.groupBy { it.parentId }
        val descendants = mutableSetOf<ID>()
        val pending = ArrayDeque<ID>()
        pending.addLast(effectiveSelected)
        while (pending.isNotEmpty()) {
            val id = pending.removeLast()
            if (descendants.add(id)) {
                children[id].orEmpty().forEach { pending.addLast(it.id) }
            }
        }
        val newest = nodes.last()
        val selectedNode = byId[effectiveSelected]!!
        if (newest.id !in descendants &&
            newest.createdAt >= selectedNode.createdAt &&
            newest.isLiveTurnOrUser
        ) {
            return resolveIds(nodes, newest.id)
        }
        val leaf = nodes.lastOrNull { it.id in descendants } ?: newest
        return resolveIds(nodes, leaf.id)
    }

    fun <ID> versions(nodes: List<BranchMessageNode<ID>>): Map<ID, List<ID>> {
        val byId = nodes.associateBy { it.id }
        val groups = nodes.groupBy { versionRoot(it, byId) }
        return buildMap {
            for (group in groups.values) {
                if (group.size < 2) continue
                val ids = group.map { it.id }
                ids.forEach { put(it, ids) }
            }
        }
    }

    fun <ID> resolveIds(allNodes: List<BranchMessageNode<ID>>, leafId: ID): List<ID> {
        if (allNodes.isEmpty()) return emptyList()
        val byId = allNodes.associateBy { it.id }
        val leaf = byId[leafId] ?: return allNodes.map { it.id }

        val chain = ArrayDeque<BranchMessageNode<ID>>()
        val visited = mutableSetOf<ID>()
        var cursor: BranchMessageNode<ID>? = leaf
        while (cursor != null && visited.add(cursor.id)) {
            chain.addFirst(cursor)
            cursor = cursor.parentId?.let(byId::get)
        }

        val originalRoot = versionRoot(chain.first(), byId)
        val earlier = allNodes.takeWhile { it.id != originalRoot }
        return deduplicateSiblings(earlier).map { it.id } + chain.map { it.id }
    }

    private fun <ID> versionRoot(node: BranchMessageNode<ID>, byId: Map<ID, BranchMessageNode<ID>>): ID {
        var cursor = node
        val visited = mutableSetOf<ID>()
        while (visited.add(cursor.id)) {
            cursor = cursor.versionOf?.let(byId::get) ?: return cursor.id
        }
        return node.id
    }

    private fun <ID> deduplicateSiblings(nodes: List<BranchMessageNode<ID>>): List<BranchMessageNode<ID>> {
        if (nodes.size < 2) return nodes
        val byId = nodes.associateBy { it.id }
        val latestForRoot = linkedMapOf<ID, ID>()
        for (n in nodes) {
            latestForRoot[versionRoot(n, byId)] = n.id
        }
        return nodes.filter { latestForRoot[versionRoot(it, byId)] == it.id }
    }
}

/** Database-agnostic chat & message record contracts for standalone conversation engines. */
data class ChatRecord(
    val id: String,
    val spaceId: String,
    val title: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
)

data class MessageRecord(
    val id: String,
    val chatId: String,
    val parentId: String?,
    val versionOf: String?,
    val role: String,
    val content: String,
    val createdAtMillis: Long,
)

interface ConversationStore {
    suspend fun getChat(chatId: String): ChatRecord?
    suspend fun listMessages(chatId: String): List<MessageRecord>
    suspend fun appendMessage(message: MessageRecord)
    suspend fun updateTitle(chatId: String, title: String)
}

/** Normalizes LLM-generated conversation titles (strips quotes, prefixes, newlines, and excess length). */
object TitleSanitizer {
    fun clean(raw: String, maxChars: Int = 64): String {
        val singleLine = raw.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()
        val unquoted = singleLine
            .removePrefix("Title:")
            .removePrefix("title:")
            .trim()
            .trim('"', '\'', '`', '*', '#')
            .trim()
        return if (unquoted.length <= maxChars) unquoted else unquoted.take(maxChars - 1).trimEnd() + "…"
    }
}
