package dev.kira.agent.tools

import dev.kira.security.common.SecurityLock
import dev.kira.security.crypto.CanonicalJson
import dev.kira.security.crypto.Sha256
import kotlinx.serialization.json.JsonObject

/** Computes deterministic RFC 8785 canonical JSON and lowercase SHA-256 hashes for effect approvals. */
object CeoCanonicalizer {
    fun canonicalJson(payload: JsonObject): String = CanonicalJson.canonicalize(payload)
    fun hash(canonicalJson: String): String = Sha256.hex(canonicalJson)
    fun hash(payload: JsonObject): String = hash(canonicalJson(payload))
}

/** Database-agnostic persisted effect record for effect-broker implementations. */
data class EffectRecord(
    val id: String,
    val spaceId: String,
    val runId: String,
    val kind: String,
    val tool: String,
    val target: String,
    val ceoJson: String,
    val ceoHash: String,
    val state: String,
    val createdAtMillis: Long,
    val expiresAtMillis: Long,
    val note: String? = null,
)

/** Database-agnostic standing approval rule for low-risk repeatable effects. */
data class StandingRuleRecord(
    val id: String,
    val spaceId: String,
    val tool: String,
    val target: String,
    val expiresAtMillis: Long? = null,
)

/** Storage SPI decoupling effect governance from any concrete database engine. */
interface EffectStore {
    suspend fun get(effectId: String): EffectRecord?
    suspend fun inState(state: String): List<EffectRecord>
    suspend fun propose(record: EffectRecord): EffectRecord
    suspend fun transition(effectId: String, fromState: String, toState: String, note: String? = null): Boolean
    suspend fun standingRules(spaceId: String, tool: String, nowMillis: Long): List<StandingRuleRecord>
    suspend fun addStandingRule(spaceId: String, tool: String, target: String, expiresAtMillis: Long?): StandingRuleRecord
}

/** Side-effect classification of an agent tool. */
enum class AgentEffectClass {
    PURE_READ,
    LOCAL_WRITE,
    EXTERNAL_READ,
    EXTERNAL_WRITE,
}

/** Coarse capability scope for tool filtering and UI grouping. */
enum class AgentToolScope {
    MATH,
    TIME,
    WEB,
    MEMORY,
    NOTES,
    REMINDERS,
    CALENDAR,
    BROWSER,
    DAEMON,
    MCP,
    THREADS,
    SYSTEM,
}

/** Execution context supplied to standalone [AgentTool] implementations. */
data class AgentToolContext(
    val spaceId: String,
    val chatId: String,
    val runId: String,
    val isTainted: Boolean = false,
)

/** Result of invoking a standalone [AgentTool]. */
sealed interface AgentToolOutcome {
    data class Result(
        val data: JsonObject,
        val displayText: String,
        val tainted: Boolean = false,
        val taintLabel: String? = null,
    ) : AgentToolOutcome

    data class ProposedEffect(
        val kind: String,
        val tool: String,
        val target: String,
        val payload: JsonObject,
        val displaySummary: String,
    ) : AgentToolOutcome

    data class Error(
        val code: String,
        val message: String,
        val retryable: Boolean = false,
    ) : AgentToolOutcome
}

/** Reusable, database-agnostic agent tool contract. */
interface AgentTool {
    val name: String
    val description: String
    val effectClass: AgentEffectClass
    val scope: AgentToolScope
    val inputSchema: JsonObject
    suspend fun invoke(ctx: AgentToolContext, args: JsonObject): AgentToolOutcome
}

/** Thread-safe in-memory registry of [AgentTool]s. */
class AgentToolRegistry {
    private val lock = SecurityLock()
    private val tools = linkedMapOf<String, AgentTool>()

    fun register(tool: AgentTool) = lock.withLock {
        tools[tool.name] = tool
    }

    fun unregister(name: String) = lock.withLock {
        tools.remove(name)
    }

    fun get(name: String): AgentTool? = lock.withLock { tools[name] }

    fun list(): List<AgentTool> = lock.withLock { tools.values.toList() }
}
