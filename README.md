# kira-agent-core

Standalone, database-agnostic Kotlin Multiplatform AI agent core extracted from `kira-bots/kirabot` (`Android`, `Desktop JVM`, `iOS`).

## Modules (`dev.kira.agent`)

- `agent-tools`: `SafeCalculator`, `HtmlReadability`, `DaemonExecutionConfig`, `UntrustedDataWrapper`, RFC 8785 `CeoCanonicalizer`, `EffectStore` SPI, and `AgentTool` / `AgentToolRegistry` contracts.
- `agent-memory`: `Int8Quantizer`, `VectorHit`, `VectorSearchBackend` SPI, `HybridRankFusion` (RRF), and database-agnostic `MemoryStore` SPI.
- `agent-conversations`: `ActiveBranchEngine` (edit/regeneration tree DAG resolver), `TitleSanitizer`, `ConversationStore` SPI, and turn-routing/retrieval decision contracts.
- `agent-orchestrator`: Open-web `SerpParsers` (DuckDuckGo Lite/HTML/Instant, Bing RSS, Google News RSS, Wikipedia) and composable orchestration primitives consuming `kira-llm-kit`, `kira-browser-kit`, `kira-mcp-kit`, and `kira-security-kit`.
