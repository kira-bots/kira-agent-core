# Kira Agent Core (`kira-bots/kira-agent-core`)

Reusable Kotlin Multiplatform AI agent runtime providing tool execution registries, semantic & structured memory pipelines, branching conversation state machines, and taint-aware multi-step orchestration for **Kira Bot**.

---

## 1. Role in the 9-Repository Ecosystem

| Module (Maven Coordinate) | Targets | Responsibility |
| :--- | :--- | :--- |
| `dev.kira.agent:agent-tools` | Android, Desktop JVM, iOS | `KiraTool`, `ToolRegistry`, `EffectClass` (`READ_ONLY`, `LOCAL_WRITE`, `EXTERNAL_WRITE`), `ToolScope`, `ToolOutcome` (`Result`, `ProposedEffect`, `Error`) |
| `dev.kira.agent:agent-memory` | Android, Desktop JVM, iOS | Long-term memory store SPI, hybrid keyword/embedding retrieval, post-turn extraction pipeline, space-isolated privacy boundaries |
| `dev.kira.agent:agent-conversations` | Android, Desktop JVM, iOS | Branching conversation engine, streaming persistence, edit/regenerate versioning, offline queue flushing, step-limit continuation |
| `dev.kira.agent:agent-orchestrator` | Android, Desktop JVM, iOS | Multi-step agent loop, intent router & planner, taint tracking across tool outputs, HITL `EffectBroker` approval gates, custom assistants & routines |

Sibling repos: `kirabot`, `kira-daemon`, `kira-cdp`, `kira-browser-kit`, `kira-llm-kit`, `kira-security-kit`, `kira-mcp-kit`, `kira-ui-kit`.

---

## 2. Core Architecture & Invariants

1. **Taint Tracking & HITL Consequential Effect Gate:**
   - Any data retrieved from untrusted external sources (web reads, browser snapshots, MCP tools, fetched documents) taints the current turn context.
   - Consequential tools (`EXTERNAL_WRITE`, daemon mutations, webhooks) return `ToolOutcome.ProposedEffect` instead of executing silently, pausing cleanly until the user approves once or creates a standing rule.
2. **Space Isolation & Incognito Safety:**
   - Isolated spaces never bleed memories or context into other spaces; ephemeral/incognito chats bypass memory retrieval, extraction, and backup export completely.
3. **Storage & Provider Decoupling:**
   - Depends on `kira-llm-kit` interfaces (`InferencePort`) and clean storage SPIs rather than concrete SQLDelight tables, enabling fast pure-JVM unit tests and reuse outside `kirabot`.
4. **Prompt Cache Stability:**
   - Passes deterministic `promptCacheKey` (`chatId`, `kira-planner-...`, `kira-extract-...`, `kira-routine-...`) on every `InferenceRequest` so upstream adapters (`kira-llm-kit`) achieve high prefix cache hit rates.

---

## 3. Zero-macOS Linux CI & Publishing

- Built, tested, and iOS-klib cross-compiled exclusively on **`ubuntu-24.04`** (`.github/workflows/ci.yml`).
- Tagging `vX.Y.Z` publishes all 4 artifacts to GitHub Packages (`https://maven.pkg.github.com/kira-bots/kira-agent-core`).
- Consumed by `kirabot` via `kira-agent-core = "0.1.0"` in `gradle/libs.versions.toml`.
