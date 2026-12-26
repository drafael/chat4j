# Chat4J

[![CI](https://github.com/drafael/chat4j/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/drafael/chat4j/actions/workflows/ci.yml)
[![Security Audit](https://github.com/drafael/chat4j/actions/workflows/security.yml/badge.svg?branch=main)](https://github.com/drafael/chat4j/actions/workflows/security.yml)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)
![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk)
![Platforms](https://img.shields.io/badge/platform-macOS%20%7C%20Windows%20%7C%20Linux-lightgrey)

Chat4J is a Java 21 desktop client for cloud, OAuth, and local AI providers. It supports streaming responses, local conversation storage, Agent Mode, speech input, and read aloud. The Swing UI uses [FlatLaf](https://github.com/JFormDesigner/FlatLaf) with bundled [IntelliJ themes](https://github.com/JFormDesigner/FlatLaf/tree/main/flatlaf-intellij-themes). Transcripts render through native System WebViews via [SwingWebView](https://github.com/webliteca/swingwebview), Chromium via [jcefmaven](https://github.com/jcefmaven/jcefmaven) / [JCEF](https://github.com/chromiumembedded/java-cef), or Swing.

<p align="center">
  <img src="docs/assets/chat4j-themes-preview.png" alt="Chat4J desktop UI with light, dark, and teal themes" width="900">
</p>

## Install or run

Download the `.dmg`, `.msi`, `.deb`, or shaded JAR from [GitHub Releases](https://github.com/drafael/chat4j/releases). For the JAR distribution, also download both `openhtmltopdf-*.jar` assets and keep them beside `chat4j-<version>.jar`; run it with `java --enable-preview -jar chat4j-<version>.jar`. Release artifacts are currently unsigned, so macOS or Windows may show a first-launch warning. See [release artifact verification](docs/release-artifact-verification.md) before bypassing it.

Run from source with Java 21 and Maven:

```bash
mvn clean compile
mvn exec:java
```

### First run on macOS

If Gatekeeper blocks Chat4J, Control-click `Chat4J.app` in Finder, choose **Open**, then confirm **Open**. If it remains blocked, use **System Settings → Privacy & Security → Open Anyway**.

Terminal alternative:

```bash
xattr -dr com.apple.quarantine /Applications/Chat4J.app
open /Applications/Chat4J.app
```

### First run on Windows

If SmartScreen blocks Chat4J, click **More info → Run anyway**. If the installer is marked as blocked, right-click it, choose **Properties**, check **Unblock** on the **General** tab, then click **Apply**.

## Providers

- **API key:** Anthropic, Gemini, OpenAI, Perplexity, OpenRouter, Together, Groq, DeepSeek, Mistral, xAI, ElevenLabs, ListenHub, Speechify, Deepgram, and AssemblyAI
- **OAuth:** OpenAI Codex and GitHub Copilot
- **Local:** Ollama, LM Studio, Whisper.cpp, and Vosk

Add API keys in **Settings** or through provider environment variables such as `OPENAI_API_KEY`. Settings tokens take precedence and are stored in Chat4J's encrypted local vault, not an OS keychain.

## Development

```bash
mvn test
mvn clean package
```

- [Documentation index](docs/README.md)
- [Release artifact and SHA-256 verification](docs/release-artifact-verification.md)
- [Dependency and security audits](docs/dependency-and-security-audits.md)

### Native WebView smoke tests

CI and release package builds require System WebView and JCEF to pass on Linux, macOS, and Windows. On macOS, a release build warns instead of failing if JCEF passes the transcript checks but times out on exit and the runner cleans up its processes. Other failures still block the release. To rerun the strict checks, run the **Native WebView Smoke** workflow. Release tags must include the smoke tests and their GitHub Action.

The smoke test saves the requested engine in a temporary profile and fails if Chat4J selects a fallback. On Linux it explicitly selects System WebView for that run; it does not change the default engine.

To run locally, use JDK 21 with `jpackage`, Python 3, and a graphical session. On Windows, use `python` if that is your Python 3 command, and install the WebView2 Runtime for System WebView. JCEF downloads its native bundle on first use. On Linux, install `binutils` for `jpackage` and GTK and WebKitGTK for System WebView. Use `xvfb-run -a` before each Python command if no graphical session is available.

```bash
mvn -B -ntp -DskipTests clean verify
python3 scripts/run-native-webview-smoke.py system
python3 scripts/run-native-webview-smoke.py jcef
```

The launcher checks a synthetic transcript in a disposable app image. It does not test the OS installer or use your saved chats.

The JCEF test waits for each browser to close before reopening the transcript or exiting. On Linux and Windows, it also waits for `CefApp` to terminate. On macOS, it checks process exit and helper cleanup instead: JCEF Maven 152.0.6 predates the [native AppKit shutdown fix](https://github.com/chromiumembedded/java-cef/commit/5ce2d29bb3f74c9f0f0f81fad336b2a0b88213a4).

## License

[Apache License 2.0](LICENSE)
