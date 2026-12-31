# Chat4J Documentation Index

Use this page as the canonical entry point for implementation and operational details.

## Core runtime

- [provider-capability-architecture.md](provider-capability-architecture.md)
  - Provider subsystem architecture, module/capability design, and extension guidance.

- [native-web-search-and-citations.md](native-web-search-and-citations.md)
  - Current native-only Web Search behavior, provider support, and citation/source semantics.

- [provider-api-audit-2026-11-27.md](provider-api-audit-2026-11-27.md)
  - Latest per-provider API/catalog findings, compatibility fixes, cache behavior, and verification limits.

- [provider-api-audit-2026-11.md](provider-api-audit-2026-11.md)
  - November 2 compatibility findings and controlled-HTTP verification.

- [provider-auth-runtime.md](provider-auth-runtime.md)
  - Copilot and Codex authentication, runtime routing, token storage, and provider-specific troubleshooting.

- [agent-mode.md](agent-mode.md)
  - Installed agents, workspace selection, permissions, activity history and session recovery.
- [mcp.md](mcp.md)
  - Legacy Chat4J MCP configuration and lifecycle. Installed agents manage their own MCP servers.

- [chat-rendering.md](chat-rendering.md)
  - Swing HTML Renderer, System WebView, JCEF, fallback behavior, math/diagram/chem rendering, packaging, and validation.

- [text-to-speech.md](text-to-speech.md)
  - Read aloud architecture, provider settings, credentials, playback, UI behavior, and testing expectations.

- [speech-to-text.md](speech-to-text.md)
  - Speech to Text settings, Groq, ElevenLabs, Deepgram, and AssemblyAI cloud transcription, Whisper.cpp and Vosk local model management/transcription, recording UX, privacy, and cancellation.

- [configurable-web-view-engine.md](configurable-web-view-engine.md)
  - Short architecture note for the configurable WebView boundary.

## Operations and packaging

- [release-artifact-verification.md](release-artifact-verification.md)
  - SHA-256 checksum validation and first-launch guidance for unsigned release artifacts.

- [dependency-and-security-audits.md](dependency-and-security-audits.md)
  - Coverage, SBOM, dependency vulnerability, and update checks.

- [runtime-operations.md](runtime-operations.md)
  - Startup flow, configurable chat storage, macOS jpackage shell-environment loading, logging, and diagnostics.

- [calver.md](calver.md)
  - CalVer versioning, pre-commit bump flow, and packaging version alignment.

- [ui-platform-notes.md](ui-platform-notes.md)
  - macOS HiDPI font rules and app icon regeneration notes.

## Notices

- [../THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md)
  - Bundled web assets, GraalJS Community, Whisper.cpp JNI, and Vosk runtime license notes.
