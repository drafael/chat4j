# Native Web Search and Citations

Chat4J's Web Search control applies only to the selected provider, model, and effective endpoint. It never sends a prompt to a different provider as a search fallback.

## Runtime behavior

- **Optional search** shows a directly toggleable Web Search button.
- **Required search** shows the button selected and locked because the selected transport has no non-searching mode. This includes standalone Perplexity research efforts, Groq Compound, OpenRouter `:online`/namespaced Sonar, and OpenAI `gpt-5-search-api` and search-preview models on their documented endpoints.
- **Unsupported or unresolved search** hides the button.
- Chat4J's Web Search control is available only in Chat. In [Agentic](agent-mode.md), the installed agent manages its own search tools.
- A native-search failure is reported normally. Chat4J does not retry the request without search.
- Custom endpoints do not inherit native routes from provider or model names, except standalone Perplexity research because its selected configurations include search.

Perplexity remains a standalone chat provider. It is not used to add search to another provider.

Perplexity uses the Agent API at `/v1/agent`, with research configurations `fast`, `low`, `medium`, `high`, `xhigh`, and `ultra`. These are the API's top-level `effort` values, not model IDs or `reasoning.effort` settings. Saved native Sonar selections and favorites map to equivalent configurations: `sonar` and `sonar-pro` become `fast`, `sonar-reasoning-pro` becomes `low`, and `sonar-deep-research` becomes `high`. OpenRouter Sonar IDs are unchanged.

Fast requests return a buffered answer with `store:false`. Deeper research uses background submission and polling with `store:true` for retrieval and the existing 15-minute local deadline. The storage flag controls retrieval visibility; it is not a zero-retention guarantee. Chat4J continues replaying the local conversation history rather than using remote conversation IDs. Polls are paced and honor `Retry-After` on HTTP 429 without resubmitting the job; token-paused runs remain in progress. Abandoned background runs receive a best-effort server-side cancellation request. Cancellation acknowledgements are asynchronous, and failures are logged without hiding the original failure. Responses use typed `output` items; numeric and source-typed citation markers resolve by explicit result IDs before URL deduplication. `xhigh` and `ultra` use the same background flow and deadline; they can run longer and consume more provider resources. SSE progress, direct model selection, and extra tool/file-output controls are not exposed. These provider-managed configurations do not enable Chat4J's local Agent Mode tools.

## Supported native transports

Groq retired `groq/compound` and `groq/compound-mini` on September 21, 2026, without a listed replacement. Their row below describes legacy routing, not a currently available hosted search service; refresh old catalogs rather than treating a cached Compound selection as usable.

| Provider/runtime | Search behavior | Source metadata |
| --- | --- | --- |
| Anthropic Claude | Optional native web-search tool | Claim-linked citation deltas |
| DeepSeek Flash and V4 Pro on the official endpoint | Optional Anthropic-compatible native search | Structured **Sources consulted** |
| Connector-capable Mistral models on the official endpoint | Optional Conversations `web_search` | Claim-linked `tool_reference` citations |
| OpenAI Codex CLI models | Optional CLI/app-server search with explicit `live` or `disabled` mode | Opened pages under **Sources consulted** when supplied |
| GitHub Copilot `gpt-5.4-mini` on the official endpoint with `/responses` metadata | Optional Responses `web_search` | URL citation annotations |
| OpenAI tool-capable models | Optional Responses `web_search` | Claim-linked URL citation annotations |
| OpenAI `gpt-5-search-api` | Required Chat Completions route | Provider response citations |
| OpenAI search-preview models | Required legacy Chat Completions route | Provider response citations |
| xAI Grok | Optional Responses web search | URL citation annotations |
| Google Gemini | Optional native `google_search` grounding | Grounding citations |
| Legacy Groq Compound (hosted models retired) | Historical required model-semantic search | Search-result citation metadata when supplied |
| OpenRouter `openai/*` models on the official endpoint | Optional `openrouter:web_search` Chat Completions server tool | Claim-linked URL citation annotations when supplied |
| OpenRouter `:online` / namespaced Sonar | Required model-semantic search | URL annotations when supplied |
| Perplexity Agent API research efforts | Required standalone-provider search | ID-linked citations and typed search results |

DeepSeek search-enabled requests keep the Anthropic-compatible native search route on the official endpoint. Chat4J accepts `deepseek-flash` and the documented Claude Code identifier `deepseek-flash[1m]`, alongside the previously supported `deepseek-v4-flash`, `deepseek-v4-pro`, and `deepseek-v4-pro[1m]` identifiers. The retired V4 Flash model name now routes to the current Flash model. Ordinary requests continue through Chat Completions. Chat4J does not switch search requests to Responses: DeepSeek documents Responses `web_search` as supported only by `deepseek-v4-pro` and ignored by `deepseek-flash`.

DeepSeek introduced standalone `POST /v1/tools/search` and `POST /v1/tools/fetch` endpoints on October 17, 2026. These return structured search results and page Markdown, respectively; Chat4J does not call them directly or use them as a fallback. Standalone calls remain priced at $0.75 per 1,000 successful requests that produce results. Starting at 12:00 Beijing time (UTC+8) on November 18, 2026, model-triggered server-side search and fetch calls no longer carry a separate per-call charge; their returned context is still billed as model tokens. See [DeepSeek's current pricing](https://api-docs.deepseek.com/quick_start/pricing/) and [Search & Fetch billing rules](https://api-docs.deepseek.com/guides/search/#billing).

Mistral search-enabled requests use the stateless Conversations API with `store:false` and the standard `web_search` tool. Ordinary Mistral chat continues through Chat Completions. Chat4J does not request `web_search_premium`, and custom Mistral endpoints do not inherit hosted Conversations search. Chat4J advertises Web Search for the reviewed Mistral Small, Medium, and Large families. Other families, including Codestral, Devstral, Ministral, Leanstral, and Mistral Code, remain available for ordinary chat but do not advertise Web Search; discovery of a new model does not automatically grant it Conversations search support. Conversations accepts only `user` and `assistant` inputs, so leading system messages are sent through its top-level `instructions` field; a later system message is rejected rather than reordered. Mistral does not expose the search query text, so Chat4J does not invent a **Searched** entry from the user prompt.

Mistral Small and Medium use reasoning effort `none` or `high`; Chat4J maps disabled reasoning to `none` and enabled levels to `high` on those routes. Mistral Large 4 (`mistral-large-4` and `mistral-large-4-0`) instead supports Low, Medium, and High, with High as the recommended default. Its search requests preserve the selected effort; a legacy Off value maps to `low`, the replacement for the preview's former `none` value.

Codex subprocesses always receive an explicit search mode. Enabled turns use `web_search="live"`; disabled turns use `web_search="disabled"`, overriding cached or user-level Codex defaults. App-server-to-exec fallback preserves that mode, selected reasoning effort, and the admitted Chat4J account through an isolated temporary `CODEX_HOME`. The Web Search activity records only query actions actually emitted by Codex; enabling the tool alone is not displayed as a completed search. Codex may search without exposing an opened page URL, so **Sources consulted** can remain empty after an observed search. Chat4J never promotes final Markdown links into citations.

GitHub Copilot search is restricted to the official endpoint, the live-proven `gpt-5.4-mini` model, and cached model metadata that explicitly includes `/responses`. Search turns force Responses and fail terminally rather than falling back to Chat Completions or retrying without the tool. This route is live-verified but is not a published stable Copilot Web Search API contract.

Google AI `gemini-*-latest` aliases do not advertise Web Search because those catalog aliases do not expose native Google Search grounding. Eligible versioned and preview Gemini model IDs continue to use `google_search` on the official endpoint.

Ollama and LM Studio remain unsupported. Ollama's hosted search endpoint is a separate service, while LM Studio search requires Bionic, custom functions, plugins, or MCP orchestration; those paths are outside Chat4J's native-only definition.

## Citations versus consulted sources

`CitationRef` represents provider metadata that associates evidence with an answer claim. Chat4J numbers, persists, renders, and exports those citations. When an OpenAI-compatible provider supplies valid response `start_index` and `end_index` values, Chat4J replaces the provider citation span with its standard inline `[n]` marker before persistence. Duplicate source URLs keep one number across distinct placements. Missing, conflicting, unsafe, or out-of-range spans are not guessed; their valid source metadata can still appear in the Sources list.

`WebSearchSource` represents a page the provider reports consulting without a documented claim association. DeepSeek and Codex opened-page events use this form. Chat4J renders it under **Sources consulted** and never fabricates claim-level citation markers from source order.

Native search activity, citations, consulted sources, attachments, cancellation, persistence, transcript rendering, and exports remain on the selected provider request path. Chat4J displays query text only when the provider reports the query; it never substitutes the user's prompt or mere tool enablement as a completed search.

## Provider references

- OpenAI web search: https://developers.openai.com/api/docs/guides/tools-web-search
- Anthropic web search: https://platform.claude.com/docs/en/agents-and-tools/tool-use/web-search-tool
- DeepSeek native search and Claude Code identifiers: https://api-docs.deepseek.com/quick_start/agent_integrations/claude_code
- DeepSeek Anthropic compatibility: https://api-docs.deepseek.com/guides/anthropic_api
- DeepSeek Responses compatibility: https://api-docs.deepseek.com/guides/responses_api/
- DeepSeek Search & Fetch and billing: https://api-docs.deepseek.com/guides/search/
- DeepSeek model and API changes: https://api-docs.deepseek.com/updates/
- Mistral web search: https://docs.mistral.ai/studio/agents/agent-tools/websearch
- Mistral Conversations API: https://docs.mistral.ai/api/endpoint/beta/conversations
- Mistral model-specific reasoning: https://docs.mistral.ai/studio/conversations/reasoning
- OpenAI Codex configuration: https://developers.openai.com/codex/config-reference
- OpenAI Codex app-server: https://developers.openai.com/codex/app-server
- Google grounding with Search: https://ai.google.dev/gemini-api/docs/interactions/google-search
- xAI web search: https://docs.x.ai/developers/tools/web-search
- Perplexity Agent API migration: https://docs.perplexity.ai/docs/agent-api/migrate-from-sonar/how-to.md
- Perplexity background mode: https://docs.perplexity.ai/docs/agent-api/background-mode.md
- Perplexity rate limits: https://docs.perplexity.ai/docs/admin/rate-limits-usage-tiers.md
- Groq built-in web search: https://console.groq.com/docs/tool-use/built-in-tools/web-search
- OpenRouter web search: https://openrouter.ai/docs/guides/features/server-tools/web-search
- Ollama hosted web search: https://docs.ollama.com/capabilities/web-search
- LM Studio tools and MCP: https://lmstudio.ai/docs/developer/core/mcp
