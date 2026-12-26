package com.github.drafael.chat4j.provider.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.drafael.chat4j.provider.api.ProviderCapabilities;
import com.github.drafael.chat4j.provider.api.ReasoningLevel;
import com.github.drafael.chat4j.provider.api.ReasoningOptions;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static java.util.Collections.emptyList;
import static org.assertj.core.api.Assertions.assertThat;

class ProviderCapabilityResolverTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String TEST_API_KEY = "test-key";
    private static final String TOGETHER_BASE_URL = "https://api.together.ai/v1";

    @ParameterizedTest
    @CsvSource({
            "gpt-5, MINIMAL LOW MEDIUM HIGH, MEDIUM",
            "gpt-5.1, OFF LOW MEDIUM HIGH, OFF",
            "gpt-5.2, OFF LOW MEDIUM HIGH EXTRA_HIGH, OFF",
            "gpt-5.4-2026-03-05, OFF LOW MEDIUM HIGH EXTRA_HIGH, OFF",
            "gpt-5.5, OFF LOW MEDIUM HIGH EXTRA_HIGH, MEDIUM",
            "gpt-6.2-astra, LOW MEDIUM HIGH EXTRA_HIGH MAX, MEDIUM",
            "gpt-6.2-sol, LOW MEDIUM HIGH EXTRA_HIGH MAX, MEDIUM",
            "gpt-6-astra, LOW MEDIUM HIGH EXTRA_HIGH MAX, MEDIUM",
            "gpt-6.1-sol, LOW MEDIUM HIGH EXTRA_HIGH MAX, MEDIUM",
            "gpt-6.1-terra, OFF LOW MEDIUM HIGH EXTRA_HIGH MAX, MEDIUM",
            "gpt-6-sol, OFF LOW MEDIUM HIGH EXTRA_HIGH MAX, MEDIUM",
            "gpt-6-luna, OFF LOW MEDIUM HIGH EXTRA_HIGH MAX, MEDIUM"
    })
    @DisplayName("Verified OpenAI choices include Minimal and explicit none only where supported")
    void reasoningOptions_knownOpenAiModel_usesVerifiedRange(String model, String levels, ReasoningLevel recommended) {
        var subject = ProviderCapabilityResolver.reasoningOptions("OpenAI", model, null, ReasoningOptions.UNAVAILABLE);
        assertThat(subject.levels()).extracting(ReasoningLevel::name).containsExactly(levels.split(" "));
        assertThat(subject.defaultLevel()).isEqualTo(recommended);
        assertThat(ProviderCapabilityResolver.supportsReasoning("OpenAI", model)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
            "Google AI, gemini-3.8-flash, LOW MEDIUM HIGH, MEDIUM",
            "Google AI, gemini-4-argon, LOW MEDIUM HIGH, MEDIUM",
            "Google AI, gemini-4-carbon, LOW MEDIUM HIGH, MEDIUM",
            "Google AI, gemini-4-hydrogen, LOW MEDIUM HIGH EXTRA_HIGH, HIGH",
            "Google AI, models/gemini-4-neon, LOW MEDIUM HIGH EXTRA_HIGH, HIGH",
            "Google AI, gemini-helium, MINIMAL LOW MEDIUM HIGH EXTRA_HIGH, HIGH",
            "Google AI, models/gemini-helium, MINIMAL LOW MEDIUM HIGH EXTRA_HIGH, HIGH",
            "Google AI, gemini-3.1-pro-preview, LOW MEDIUM HIGH, HIGH",
            "Google AI, gemini-3.5-flash-lite, MINIMAL LOW MEDIUM HIGH, MINIMAL",
            "Google AI, gemini-3.1-flash-image, MINIMAL HIGH, MINIMAL",
            "Google AI, gemini-3.1-flash-image-preview, MINIMAL HIGH, MINIMAL",
            "Google AI, gemini-3.1-flash-lite-image, MINIMAL HIGH, MINIMAL",
            "DeepSeek, deepseek-flash, OFF LOW HIGH MAX, HIGH",
            "Mistral, mistral-small-latest, OFF HIGH, HIGH",
            "Mistral, mistral-large-4, LOW MEDIUM HIGH, HIGH",
            "Mistral, mistral-large-4-0, LOW MEDIUM HIGH, HIGH",
            "Mistral, zai-glm-5-3, LOW HIGH MAX, HIGH",
            "Mistral, zai-glm-5-3-flash, LOW HIGH MAX, HIGH",
            "Mistral, zai-glm-5, LOW HIGH MAX, HIGH",
            "Mistral, zai-glm-latest, LOW HIGH MAX, HIGH",
            "OpenRouter, openai/gpt-5, MINIMAL LOW MEDIUM HIGH, MEDIUM",
            "OpenRouter, openai/gpt-6.1-sol, LOW MEDIUM HIGH EXTRA_HIGH MAX, MEDIUM",
            "OpenRouter, openai/gpt-6.2-astra, LOW MEDIUM HIGH EXTRA_HIGH MAX, MEDIUM",
            "OpenRouter, openai/gpt-6.2-sol-pro:batch, LOW MEDIUM HIGH EXTRA_HIGH MAX, MEDIUM",
            "OpenRouter, google/gemini-4-carbon, LOW MEDIUM HIGH, MEDIUM",
            "OpenRouter, google/gemini-4-hydrogen, LOW MEDIUM HIGH EXTRA_HIGH, MEDIUM",
            "OpenRouter, google/gemini-4-neon:batch, LOW MEDIUM HIGH EXTRA_HIGH, MEDIUM",
            "OpenRouter, qwen/qwen4-max, OFF LOW HIGH EXTRA_HIGH, HIGH",
            "OpenRouter, openai/gpt-6-sol:batch, OFF LOW MEDIUM HIGH EXTRA_HIGH MAX, MEDIUM",
            "OpenRouter, google/gemini-3.1-pro-preview, LOW MEDIUM HIGH, MEDIUM",
            "OpenRouter, deepseek/deepseek-v4-pro, OFF HIGH EXTRA_HIGH, HIGH",
            "OpenRouter, deepseek/deepseek-v4.1-flash, OFF LOW HIGH MAX, HIGH",
            "OpenRouter, mistralai/mistral-small-2603, OFF HIGH, HIGH",
            "OpenRouter, x-ai/grok-4.3, OFF LOW MEDIUM HIGH, LOW",
            "Groq, openai/gpt-oss-20b, LOW MEDIUM HIGH, MEDIUM",
            "Groq, openai/gpt-oss-120b, LOW MEDIUM HIGH, MEDIUM",
            "Groq, qwen/qwen3.8-27b, OFF LOW MEDIUM HIGH, OFF",
            "xAI, grok-4.3, OFF LOW MEDIUM HIGH EXTRA_HIGH, LOW",
            "xAI, grok-4.7, LOW MEDIUM HIGH EXTRA_HIGH, HIGH"
    })
    @DisplayName("Verified provider routes retain supported selections and use their documented fallback")
    void reasoningOptions_knownProviderModel_matchesEncodableContract(
            String provider, String model, String levels, ReasoningLevel recommended
    ) {
        var subject = ProviderCapabilityResolver.reasoningOptions(provider, model, null, ReasoningOptions.UNAVAILABLE);
        assertThat(subject.levels()).extracting(ReasoningLevel::name).containsExactly(levels.split(" "));
        assertThat(subject.select(ReasoningLevel.ULTRA)).isEqualTo(recommended);
        assertThat(subject.select(ReasoningLevel.HIGH)).isEqualTo(ReasoningLevel.HIGH);
        assertThat(ProviderCapabilityResolver.supportsReasoning(provider, model)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"gpt-4o-mini", "gpt-4o-mini-2024-07-18", "gpt-4.1", "gpt-4.1-mini", "gpt-4.1-nano"})
    @DisplayName("Known non-reasoning OpenAI models have no selectable effort and receive no reasoning parameter")
    void reasoningOptions_knownNonReasoningOpenAiModel_omitsUnsupportedControls(String model) {
        var subject = ProviderCapabilityResolver.reasoningOptions("OpenAI", model, null, ReasoningOptions.UNAVAILABLE);
        assertThat(subject).isEqualTo(ReasoningOptions.UNAVAILABLE);
        assertThat(ProviderCapabilityResolver.resolveReasoningSupport("OpenAI", model, null, null)).contains(false);
        assertThat(OpenAiReasoningSupport.properties("OpenAI", model, null, null, ReasoningLevel.OFF)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"sonar-reasoning-pro", "sonar-deep-research", "low", "medium", "high", "xhigh", "ultra"})
    @DisplayName("Perplexity research configurations keep reasoning controls fixed independently of research effort")
    void reasoningOptions_nativeSonar_hasOneEnabledChoice(String model) {
        var subject = ProviderCapabilityResolver.reasoningOptions("Perplexity", model, null, ReasoningOptions.UNAVAILABLE);
        assertThat(subject.levels()).containsExactly(ReasoningLevel.MEDIUM);
        assertThat(subject.select(ReasoningLevel.OFF)).isEqualTo(ReasoningLevel.MEDIUM);
    }

    @Test
    @DisplayName("Codex options use the advertised choices without adding a synthetic Off")
    void reasoningOptions_codexCatalog_preservesChoicesAndUsesMedium() {
        var subject = ProviderCapabilityResolver.reasoningOptions(
                "OpenAI Codex", "gpt-5.6-sol", null,
                ReasoningOptions.of(List.of(ReasoningLevel.LOW, ReasoningLevel.MEDIUM, ReasoningLevel.HIGH, ReasoningLevel.ULTRA))
        );

        assertThat(subject.levels()).containsExactly(ReasoningLevel.LOW, ReasoningLevel.MEDIUM, ReasoningLevel.HIGH, ReasoningLevel.ULTRA);
        assertThat(subject.defaultLevel()).isEqualTo(ReasoningLevel.MEDIUM);
    }

    @Test
    @DisplayName("An explicitly empty Codex effort catalog does not expand into generic effort choices")
    void reasoningOptions_emptyCodexCatalog_hidesControls() {
        var subject = ProviderCapabilityResolver.reasoningOptions("OpenAI Codex", "model", null, ReasoningOptions.UNAVAILABLE);

        assertThat(subject).isEqualTo(ReasoningOptions.UNAVAILABLE);
    }

    @Test
    @DisplayName("Claude options retain native and OpenRouter differences")
    void reasoningOptions_sonnet55Route_selectsRouteSpecificOptions() {
        var nativeOptions = ProviderCapabilityResolver.reasoningOptions("Anthropic", "claude-sonnet-5-5", null, ReasoningOptions.UNAVAILABLE);
        var subject = ProviderCapabilityResolver.reasoningOptions("OpenRouter", "anthropic/claude-sonnet-5.5:batch", null, ReasoningOptions.UNAVAILABLE);

        assertThat(nativeOptions.levels()).contains(ReasoningLevel.OFF);
        assertThat(subject.levels()).doesNotContain(ReasoningLevel.OFF, ReasoningLevel.ULTRA);
        assertThat(subject.defaultLevel()).isEqualTo(ReasoningLevel.HIGH);
    }

    @Test
    @DisplayName("Together sparse efforts fall back to the lowest enabled choice and custom endpoints remain unavailable")
    void reasoningOptions_togetherSparseChoices_selectsHighWithoutEnablingCustomEndpoint() {
        var subject = ProviderCapabilityResolver.reasoningOptions(
                "Together", "deepseek-ai/DeepSeek-V4-Pro", TOGETHER_BASE_URL, ReasoningOptions.UNAVAILABLE
        );

        assertThat(subject.levels()).containsExactly(ReasoningLevel.OFF, ReasoningLevel.HIGH, ReasoningLevel.MAX);
        assertThat(subject.defaultLevel()).isEqualTo(ReasoningLevel.HIGH);
        assertThat(ProviderCapabilityResolver.reasoningOptions("Together", "deepseek-ai/DeepSeek-V4-Pro", "https://custom.invalid/v1", ReasoningOptions.UNAVAILABLE))
                .isEqualTo(ReasoningOptions.UNAVAILABLE);
    }

    @Test
    @DisplayName("OpenAI multimodal-style model names are treated as image-capable")
    void supportsImageInput_whenOpenAiModelLooksMultimodal_returnsTrue() {
        boolean supported = ProviderCapabilityResolver.supportsImageInput(
                ProviderCapabilities.chatAndModels(),
                "OpenAI",
                "gpt-4o-mini"
        );

        assertThat(supported).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"gpt-6-astra", "gpt-6-sol", "gpt-6-luna"})
    @DisplayName("GPT-6 Codex models expose image support before capability probing")
    void supportsImageInput_whenGpt6CodexModelIsSelected_returnsTrue(String modelId) {
        assertThat(ProviderCapabilityResolver.supportsImageInput(
                ProviderCapabilities.chatAndModels(), "OpenAI Codex", modelId
        )).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"gpt-5.4-mini", "claude-sonnet-4.6", "gpt-4.1"})
    @DisplayName("Copilot model names alone do not establish supported reasoning controls")
    void supportsReasoning_copilotWithoutEffortEvidence_preservesUnavailableControls(String modelId) {
        assertThat(ProviderCapabilityResolver.supportsReasoning("GitHub Copilot", modelId)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"gpt-6-astra", "gpt-6-sol", "gpt-6-luna"})
    @DisplayName("GPT-6 Codex models expose reasoning support before capability probing")
    void supportsReasoning_whenGpt6CodexModelIsSelected_returnsTrue(String modelId) {
        assertThat(ProviderCapabilityResolver.supportsReasoning(
                "OpenAI Codex", modelId
        )).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"gpt-6-astra", "gpt-6-sol", "gpt-6-luna"})
    @DisplayName("GPT-6 Codex capability hints survive unavailable metadata endpoints")
    void supportsCapabilities_whenGpt6CodexMetadataIsUnavailable_returnsHintedSupport(String modelId) throws Exception {
        HttpServer server = createUnavailableCapabilityServer();
        try {
            assertThat(ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(), "OpenAI Codex", modelId, endpoint(server)
            )).isTrue();
            assertThat(ProviderCapabilityResolver.supportsReasoning(
                    "OpenAI Codex", modelId, endpoint(server)
            )).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"gpt-6-astra", "gpt-6-sol", "gpt-6-luna"})
    @DisplayName("Explicit negative GPT-6 capability metadata overrides model-name hints")
    void supportsCapabilities_whenGpt6MetadataDisablesSupport_returnsFalse(String modelId) throws Exception {
        HttpServer server = createOpenAiModelServer(
                modelId,
                200,
                """
                        {"id": "%s", "supports_vision": false, "supports_reasoning": false}
                        """.formatted(modelId),
                "{\"data\": []}"
        );
        try {
            assertThat(ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(), "OpenAI Codex", modelId, endpoint(server)
            )).isFalse();
            assertThat(ProviderCapabilityResolver.supportsReasoning(
                    "OpenAI Codex", modelId, endpoint(server)
            )).isFalse();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Codex-style model names are treated as not image-capable")
    void supportsImageInput_whenModelContainsCodex_returnsFalse() {
        boolean supported = ProviderCapabilityResolver.supportsImageInput(
                ProviderCapabilities.chatAndModels(),
                "OpenAI Codex",
                "codex-mini-latest"
        );

        assertThat(supported).isFalse();
    }

    @Test
    @DisplayName("Provider-level hints alone do not mark a model as image-capable")
    void supportsImageInput_whenModelHasNoImageHints_returnsFalse() {
        boolean supported = ProviderCapabilityResolver.supportsImageInput(
                ProviderCapabilities.chatAndModels(),
                "OpenAI",
                "chat-model-v1"
        );

        assertThat(supported).isFalse();
    }

    @Test
    @DisplayName("Ollama vision model hints mark image capability as supported")
    void supportsImageInput_whenOllamaModelLooksMultimodal_returnsTrue() {
        boolean supported = ProviderCapabilityResolver.supportsImageInput(
                ProviderCapabilities.chatAndModels(),
                "Ollama",
                "gemma4:e4b"
        );

        assertThat(supported).isTrue();
    }

    @Test
    @DisplayName("Ollama text-only model hints keep image capability disabled")
    void supportsImageInput_whenOllamaModelHasNoVisionHints_returnsFalse() {
        boolean supported = ProviderCapabilityResolver.supportsImageInput(
                ProviderCapabilities.chatAndModels(),
                "Ollama",
                "llama3.2:3b"
        );

        assertThat(supported).isFalse();
    }

    @Test
    @DisplayName("Ollama /api/show capability metadata enables image support")
    void supportsImageInput_whenOllamaShowEndpointHasVisionCapability_returnsTrue() throws Exception {
        String responseJson = """
                {
                  "capabilities": ["completion", "vision"]
                }
                """;

        HttpServer server = createOllamaShowServer(responseJson);
        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(),
                    "Ollama",
                    "my-custom-vision-model",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Explicit Ollama vision=false metadata overrides hint-based image support")
    void supportsImageInput_whenOllamaShowEndpointDeclaresVisionFalse_returnsFalse() throws Exception {
        String responseJson = """
                {
                  "capabilities": {
                    "vision": false
                  }
                }
                """;

        HttpServer server = createOllamaShowServer(responseJson);
        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(),
                    "Ollama",
                    "gemma4:e4b",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isFalse();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Hint-based image support is used when dynamic probing is unavailable")
    void supportsImageInput_whenOllamaShowEndpointIsUnavailable_returnsTrueFromModelHints() throws Exception {
        HttpServer server = createUnavailableCapabilityServer();
        try {
            boolean supported = ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(),
                    "Ollama",
                    "gemma4:e4b",
                    endpoint(server)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("OpenAI-compatible model endpoint metadata enables image support")
    void supportsImageInput_whenModelEndpointDeclaresImageModality_returnsTrue() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "custom-mm",
                200,
                """
                        {
                          "id": "custom-mm",
                          "input_modalities": ["text", "image"]
                        }
                        """,
                "{\"data\": []}"
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(),
                    "OpenRouter",
                    "custom-mm",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Explicit supports_vision=false metadata overrides hint-based image support")
    void supportsImageInput_whenModelEndpointDeclaresVisionFalse_returnsFalse() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "gpt-4o-mini",
                200,
                """
                        {
                          "id": "gpt-4o-mini",
                          "supports_vision": false
                        }
                        """,
                "{\"data\": []}"
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(),
                    "OpenAI",
                    "gpt-4o-mini",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isFalse();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Camel-case image capability metadata is recognized")
    void supportsImageInput_whenModelEndpointDeclaresSupportsVisionCamelCase_returnsTrue() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "camel-mm",
                200,
                """
                        {
                          "id": "camel-mm",
                          "supportsVision": true
                        }
                        """,
                "{\"data\": []}"
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(),
                    "OpenRouter",
                    "camel-mm",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Models list metadata is used when the model endpoint is unavailable")
    void supportsImageInput_whenModelEndpointUnavailable_returnsTrueFromModelsListMetadata() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "list-only-mm",
                404,
                "{}",
                """
                        {
                          "data": [
                            {
                              "id": "list-only-mm",
                              "capabilities": {
                                "input_modalities": ["text", "image"]
                              }
                            }
                          ]
                        }
                        """
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(),
                    "Mistral",
                    "list-only-mm",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Reasoning hints in model names enable reasoning support")
    void supportsReasoning_whenModelNameMatchesFallbackHints_returnsTrue() {
        boolean supported = ProviderCapabilityResolver.supportsReasoning(
                "OpenAI",
                "o3-mini"
        );

        assertThat(supported).isTrue();
    }

    @Test
    @DisplayName("Claude model hints enable reasoning support")
    void supportsReasoning_whenClaudeModelNameIsUsed_returnsTrue() {
        boolean supported = ProviderCapabilityResolver.supportsReasoning(
                "Anthropic",
                "claude-sonnet-4-20250514"
        );

        assertThat(supported).isTrue();
    }

    @Test
    @DisplayName("GPT-5 model hints enable image support")
    void supportsImageInput_whenGpt5ModelNameIsUsed_returnsTrue() {
        boolean supported = ProviderCapabilityResolver.supportsImageInput(
                ProviderCapabilities.chatAndModels(),
                "OpenRouter",
                "gpt-5-mini"
        );

        assertThat(supported).isTrue();
    }

    @Test
    @DisplayName("Gemma 4 model hints enable image support")
    void supportsImageInput_whenGemma4ModelNameIsUsed_returnsTrue() {
        boolean supported = ProviderCapabilityResolver.supportsImageInput(
                ProviderCapabilities.chatAndModels(),
                "Google AI",
                "gemma-4-27b-it"
        );

        assertThat(supported).isTrue();
    }

    @Test
    @DisplayName("Gemini 3 model hints enable reasoning support")
    void supportsReasoning_whenGemini3ModelNameIsUsed_returnsTrue() {
        boolean supported = ProviderCapabilityResolver.supportsReasoning(
                "Google AI",
                "gemini-3-flash-preview"
        );

        assertThat(supported).isTrue();
    }

    @Test
    @DisplayName("DeepSeek V4 and reasoner model hints enable reasoning support")
    void supportsReasoning_whenDeepSeekReasoningModelNameIsUsed_returnsTrue() {
        assertThat(ProviderCapabilityResolver.supportsReasoning(
                "DeepSeek",
                "deepseek-v4-pro"
        )).isTrue();
        assertThat(ProviderCapabilityResolver.supportsReasoning(
                "DeepSeek",
                "deepseek-v4-flash"
        )).isTrue();
        assertThat(ProviderCapabilityResolver.supportsReasoning(
                "DeepSeek",
                "deepseek-reasoner"
        )).isTrue();
    }

    @Test
    @DisplayName("DeepSeek chat compatibility model does not expose reasoning support")
    void supportsReasoning_whenDeepSeekChatModelNameIsUsed_returnsFalse() {
        boolean supported = ProviderCapabilityResolver.supportsReasoning(
                "DeepSeek",
                "deepseek-chat"
        );

        assertThat(supported).isFalse();
    }

    @Test
    @DisplayName("Perplexity reasoning Sonar models expose reasoning capability")
    void supportsReasoning_whenPerplexityReasoningSonarModelSelected_returnsTrue() {
        assertThat(ProviderCapabilityResolver.supportsReasoning(
                "Perplexity",
                "sonar-reasoning-pro"
        )).isTrue();
        assertThat(ProviderCapabilityResolver.supportsReasoning(
                "Perplexity",
                "sonar-deep-research"
        )).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"fast", "sonar", "sonar-pro"})
    @DisplayName("Fast Perplexity research and its saved Sonar aliases keep reasoning disabled")
    void supportsReasoning_whenPerplexitySearchSonarModelSelected_returnsFalse(String model) {
        boolean supported = ProviderCapabilityResolver.supportsReasoning(
                "Perplexity",
                model
        );

        assertThat(supported).isFalse();
    }

    @Test
    @DisplayName("Non-reasoning model hints disable reasoning support")
    void supportsReasoning_whenModelNameMatchesDenyHints_returnsFalse() {
        boolean supported = ProviderCapabilityResolver.supportsReasoning(
                "OpenAI",
                "whisper-1"
        );

        assertThat(supported).isFalse();
    }

    @Test
    @DisplayName("Model endpoint metadata enables reasoning support")
    void supportsReasoning_whenModelEndpointDeclaresReasoning_returnsTrue() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "reasoner-x",
                200,
                """
                        {
                          "id": "reasoner-x",
                          "supports_reasoning": true
                        }
                        """,
                "{\"data\": []}"
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsReasoning(
                    "OpenRouter",
                    "reasoner-x",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Camel-case reasoning capability metadata is recognized")
    void supportsReasoning_whenModelEndpointDeclaresSupportsThinkingCamelCase_returnsTrue() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "camel-rsn",
                200,
                """
                        {
                          "id": "camel-rsn",
                          "supportsThinking": true
                        }
                        """,
                "{\"data\": []}"
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsReasoning(
                    "OpenRouter",
                    "camel-rsn",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Explicit reasoning=false metadata overrides hint-based reasoning support")
    void supportsReasoning_whenModelEndpointDeclaresReasoningFalse_returnsFalse() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "o3-mini",
                200,
                """
                        {
                          "id": "o3-mini",
                          "supports_reasoning": false
                        }
                        """,
                "{\"data\": []}"
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsReasoning(
                    "OpenAI",
                    "o3-mini",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isFalse();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Models list metadata enables reasoning support")
    void supportsReasoning_whenModelsListDeclaresReasoningTag_returnsTrue() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "list-reasoner",
                404,
                "{}",
                """
                        {
                          "data": [
                            {
                              "id": "list-reasoner",
                              "tags": ["reasoning"]
                            }
                          ]
                        }
                        """
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsReasoning(
                    "DeepSeek",
                    "list-reasoner",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("OpenRouter supported_parameters metadata enables reasoning support")
    void supportsReasoning_whenModelEndpointIncludesSupportedParameters_returnsTrue() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "openrouter-reasoner",
                200,
                """
                        {
                          "id": "openrouter-reasoner",
                          "supported_parameters": ["temperature", "reasoning", "reasoning_effort"]
                        }
                        """,
                "{\"data\": []}"
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsReasoning(
                    "OpenRouter",
                    "openrouter-reasoner",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("OpenRouter architecture input_modalities metadata enables image support")
    void supportsImageInput_whenModelEndpointIncludesArchitectureInputModalities_returnsTrue() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "openrouter-vision",
                200,
                """
                        {
                          "id": "openrouter-vision",
                          "architecture": {
                            "input_modalities": ["text", "image"],
                            "output_modalities": ["text"],
                            "modality": "text+image->text"
                          }
                        }
                        """,
                "{\"data\": []}"
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(),
                    "OpenRouter",
                    "openrouter-vision",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("LM Studio /api/v1/models capability metadata enables image support")
    void supportsImageInput_whenLmStudioModelsEndpointDeclaresVision_returnsTrue() throws Exception {
        HttpServer server = createLmStudioModelsServer(
                """
                        {
                          "models": [
                            {
                              "key": "google/gemma-4-26b-a4b",
                              "display_name": "Gemma 4 26B A4B",
                              "capabilities": {
                                "vision": true
                              }
                            }
                          ]
                        }
                        """
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(),
                    "LM Studio",
                    "google/gemma-4-26b-a4b",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("LM Studio /api/v1/models reasoning metadata enables reasoning support")
    void supportsReasoning_whenLmStudioModelsEndpointDeclaresReasoning_returnsTrue() throws Exception {
        HttpServer server = createLmStudioModelsServer(
                """
                        {
                          "models": [
                            {
                              "key": "openai/gpt-oss-20b",
                              "display_name": "GPT OSS 20B",
                              "capabilities": {
                                "vision": false,
                                "reasoning": {
                                  "allowed_options": ["off", "on"],
                                  "default": "on"
                                }
                              }
                            }
                          ]
                        }
                        """
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsReasoning(
                    "LM Studio",
                    "openai/gpt-oss-20b",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Google AI probing uses headers and avoids api key query parameters")
    void supportsImageInput_whenGoogleAiRequiresHeaderAuthAndNoQueryKey_returnsTrue() throws Exception {
        HttpServer server = createGoogleAiSecureModelsServer(
                "gemini-2.5-flash",
                """
                        {
                          "name": "models/gemini-2.5-flash",
                          "inputModalities": ["TEXT", "IMAGE"],
                          "supportedGenerationMethods": ["generateContent"]
                        }
                        """,
                """
                        {
                          "models": [
                            {
                              "name": "models/gemini-2.5-flash",
                              "inputModalities": ["TEXT", "IMAGE"],
                              "supportedGenerationMethods": ["generateContent"]
                            }
                          ]
                        }
                        """,
                TEST_API_KEY
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(),
                    "Google AI",
                    "gemini-2.5-flash",
                    "http://127.0.0.1:%d/v1beta/openai".formatted(port),
                    TEST_API_KEY
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Google AI native model metadata enables image support")
    void supportsImageInput_whenGoogleAiModelHasImageInputModalities_returnsTrue() throws Exception {
        HttpServer server = createGoogleAiModelsServer(
                "gemini-2.5-flash",
                """
                        {
                          "name": "models/gemini-2.5-flash",
                          "inputModalities": ["TEXT", "IMAGE"],
                          "supportedGenerationMethods": ["generateContent"]
                        }
                        """,
                """
                        {
                          "models": [
                            {
                              "name": "models/gemini-2.5-flash",
                              "inputModalities": ["TEXT", "IMAGE"],
                              "supportedGenerationMethods": ["generateContent"]
                            }
                          ]
                        }
                        """
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(),
                    "Google AI",
                    "gemini-2.5-flash",
                    "http://127.0.0.1:%d/v1beta/openai".formatted(port),
                    TEST_API_KEY
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Google AI native model metadata enables reasoning support")
    void supportsReasoning_whenGoogleAiModelHasThinkingFlag_returnsTrue() throws Exception {
        HttpServer server = createGoogleAiModelsServer(
                "gemini-2.5-pro",
                """
                        {
                          "name": "models/gemini-2.5-pro",
                          "thinking": true,
                          "supportedGenerationMethods": ["generateContent"]
                        }
                        """,
                """
                        {
                          "models": [
                            {
                              "name": "models/gemini-2.5-pro",
                              "thinking": true,
                              "supportedGenerationMethods": ["generateContent"]
                            }
                          ]
                        }
                        """
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsReasoning(
                    "Google AI",
                    "gemini-2.5-pro",
                    "http://127.0.0.1:%d/v1beta/openai".formatted(port),
                    TEST_API_KEY
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Google AI falls back to OpenAI-compatible metadata when native modality metadata is missing")
    void supportsImageInput_whenGoogleNativeMetadataLacksModalities_returnsTrueFromOpenAiMetadataFallback() throws Exception {
        HttpServer server = createGoogleAiFallbackServer(
                "custom-mm",
                """
                        {
                          "name": "models/custom-mm",
                          "supportedGenerationMethods": ["generateContent"]
                        }
                        """,
                """
                        {
                          "models": [
                            {
                              "name": "models/custom-mm",
                              "supportedGenerationMethods": ["generateContent"]
                            }
                          ]
                        }
                        """,
                """
                        {
                          "id": "custom-mm",
                          "input_modalities": ["text", "image"]
                        }
                        """,
                "{\"data\": []}",
                TEST_API_KEY
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(),
                    "Google AI",
                    "custom-mm",
                    "http://127.0.0.1:%d/v1beta/openai".formatted(port),
                    TEST_API_KEY
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Google AI falls back to OpenAI-compatible metadata when native thinking metadata is missing")
    void supportsReasoning_whenGoogleNativeMetadataLacksThinking_returnsTrueFromOpenAiMetadataFallback() throws Exception {
        HttpServer server = createGoogleAiFallbackServer(
                "custom-rsn",
                """
                        {
                          "name": "models/custom-rsn",
                          "supportedGenerationMethods": ["generateContent"]
                        }
                        """,
                """
                        {
                          "models": [
                            {
                              "name": "models/custom-rsn",
                              "supportedGenerationMethods": ["generateContent"]
                            }
                          ]
                        }
                        """,
                """
                        {
                          "id": "custom-rsn",
                          "supported_parameters": ["temperature", "reasoning_effort"]
                        }
                        """,
                "{\"data\": []}",
                TEST_API_KEY
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsReasoning(
                    "Google AI",
                    "custom-rsn",
                    "http://127.0.0.1:%d/v1beta/openai".formatted(port),
                    TEST_API_KEY
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("DeepSeek V4 compatibility model hints enable tool invocation support")
    void supportsToolInvocation_whenDeepSeekModelNameIsUsed_returnsTrue() {
        assertThat(ProviderCapabilityResolver.supportsToolInvocation(
                "DeepSeek",
                "deepseek-v4-pro"
        )).isTrue();
        assertThat(ProviderCapabilityResolver.supportsToolInvocation(
                "DeepSeek",
                "deepseek-v4-flash"
        )).isTrue();
        assertThat(ProviderCapabilityResolver.supportsToolInvocation(
                "DeepSeek",
                "deepseek-chat"
        )).isTrue();
    }

    @Test
    @DisplayName("DeepSeek remains text-only and requires an endpoint-aware native search check")
    void capabilities_whenDeepSeekModelNameIsUsed_appliesExactImageAndSearchPolicy() {
        assertThat(ProviderCapabilityResolver.supportsImageInput(
                ProviderCapabilities.chatAndModels(),
                "DeepSeek",
                "deepseek-v4-pro",
                "https://api.deepseek.com"
        )).isFalse();
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "DeepSeek",
                "deepseek-v4-pro",
                null,
                "https://api.deepseek.com/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "DeepSeek",
                "deepseek-v4-pro",
                "https://api.deepseek.com/v1",
                "https://api.deepseek.com/v1"
        )).isEqualTo(NativeWebSearchOutcome.OPTIONAL);
    }

    @ParameterizedTest
    @ValueSource(strings = {"gpt-6-astra", "gpt-6-sol", "gpt-6-luna", "gpt-6.1-sol", "gpt-6.1-terra"})
    @DisplayName("Current GPT-6 models expose documented native web search without speculative metadata probes")
    void nativeWebSearchOutcome_currentGpt6Model_returnsOptional(String model) {
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "OpenAI", model, "https://api.openai.com/v1", "https://api.openai.com/v1"
        )).isEqualTo(NativeWebSearchOutcome.OPTIONAL);
    }

    @Test
    @DisplayName("Tool-calling model hints enable tool invocation support")
    void supportsToolInvocation_whenModelNameMatchesFallbackHints_returnsTrue() {
        boolean supported = ProviderCapabilityResolver.supportsToolInvocation(
                "OpenAI",
                "gpt-5-mini"
        );

        assertThat(supported).isTrue();
    }

    @Test
    @DisplayName("Mistral devstral model hints enable tool invocation support")
    void supportsToolInvocation_whenMistralModelMatchesFallbackHints_returnsTrue() {
        boolean supported = ProviderCapabilityResolver.supportsToolInvocation(
                "Mistral",
                "devstral-latest"
        );

        assertThat(supported).isTrue();
    }

    @Test
    @DisplayName("Non-chat model hints disable tool invocation support")
    void supportsToolInvocation_whenModelNameMatchesDenyHints_returnsFalse() {
        boolean supported = ProviderCapabilityResolver.supportsToolInvocation(
                "OpenAI",
                "whisper-1"
        );

        assertThat(supported).isFalse();
    }

    @Test
    @DisplayName("Unknown providers stay disabled when no tool metadata is available")
    void supportsToolInvocation_whenProviderHasNoHintsAndNoMetadata_returnsFalse() {
        boolean supported = ProviderCapabilityResolver.supportsToolInvocation(
                "Custom Provider",
                "chat-model-v1"
        );

        assertThat(supported).isFalse();
    }

    @Test
    @DisplayName("Ollama chat models default to tool invocation support")
    void supportsToolInvocation_whenOllamaModelHasNoMetadata_returnsTrue() throws Exception {
        HttpServer server = createUnavailableCapabilityServer();
        try {
            boolean supported = ProviderCapabilityResolver.supportsToolInvocation(
                    "Ollama",
                    "llama3.2:3b",
                    endpoint(server)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Ollama non-chat deny hints still disable tool invocation support")
    void supportsToolInvocation_whenOllamaModelMatchesDenyHints_returnsFalse() throws Exception {
        HttpServer server = createUnavailableCapabilityServer();
        try {
            boolean supported = ProviderCapabilityResolver.supportsToolInvocation(
                    "Ollama",
                    "whisper:latest",
                    endpoint(server)
            );

            assertThat(supported).isFalse();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("LM Studio chat models default to tool invocation support")
    void supportsToolInvocation_whenLmStudioModelHasNoMetadata_returnsTrue() throws Exception {
        HttpServer server = createUnavailableCapabilityServer();
        try {
            boolean supported = ProviderCapabilityResolver.supportsToolInvocation(
                    "LM Studio",
                    "openai/gpt-oss-20b",
                    endpoint(server)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("LM Studio deny hints still disable tool invocation support")
    void supportsToolInvocation_whenLmStudioModelMatchesDenyHints_returnsFalse() throws Exception {
        HttpServer server = createUnavailableCapabilityServer();
        try {
            boolean supported = ProviderCapabilityResolver.supportsToolInvocation(
                    "LM Studio",
                    "whisper:latest",
                    endpoint(server)
            );

            assertThat(supported).isFalse();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Model endpoint function-calling metadata enables tool invocation support")
    void supportsToolInvocation_whenModelEndpointDeclaresFunctionCalling_returnsTrue() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "tool-model",
                200,
                """
                        {
                          "id": "tool-model",
                          "function_calling": true
                        }
                        """,
                "{\"data\": []}"
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsToolInvocation(
                    "OpenRouter",
                    "tool-model",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Explicit tools=false metadata overrides fallback tool hints")
    void supportsToolInvocation_whenModelEndpointDeclaresToolsFalse_returnsFalse() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "gpt-5-mini",
                200,
                """
                        {
                          "id": "gpt-5-mini",
                          "tools": false
                        }
                        """,
                "{\"data\": []}"
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsToolInvocation(
                    "OpenAI",
                    "gpt-5-mini",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isFalse();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Models list capability metadata is used for tool invocation support")
    void supportsToolInvocation_whenModelsListDeclaresToolUseCapability_returnsTrue() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "list-tool-model",
                404,
                "{}",
                """
                        {
                          "data": [
                            {
                              "id": "list-tool-model",
                              "capabilities": {
                                "tool_use": true
                              }
                            }
                          ]
                        }
                        """
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsToolInvocation(
                    "Anthropic",
                    "list-tool-model",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Supported parameters metadata enables tool invocation support")
    void supportsToolInvocation_whenModelEndpointIncludesToolParameters_returnsTrue() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "params-tool-model",
                200,
                """
                        {
                          "id": "params-tool-model",
                          "supported_parameters": ["temperature", "tool_choice", "parallel_tool_calls"]
                        }
                        """,
                "{\"data\": []}"
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsToolInvocation(
                    "OpenRouter",
                    "params-tool-model",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Dynamic metadata can enable tool invocation for custom providers")
    void supportsToolInvocation_whenCustomProviderHasToolMetadata_returnsTrue() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "custom-tool-model",
                200,
                """
                        {
                          "id": "custom-tool-model",
                          "capabilities": {
                            "tools": true
                          }
                        }
                        """,
                "{\"data\": []}"
        );

        try {
            int port = server.getAddress().getPort();
            boolean supported = ProviderCapabilityResolver.supportsToolInvocation(
                    "Custom Provider",
                    "custom-tool-model",
                    "http://127.0.0.1:%d/v1".formatted(port)
            );

            assertThat(supported).isTrue();
        } finally {
            server.stop(0);
        }
    }














    @Test
    @DisplayName("OpenRouter model family hints resolve image, reasoning, and tool capabilities")
    void capabilities_whenOpenRouterModelsUseProviderNamespaces_resolveExpectedSupport() {
        assertThat(ProviderCapabilityResolver.supportsImageInput(
                ProviderCapabilities.chatAndModels(),
                "OpenRouter",
                "google/gemini-2.5-flash"
        )).isTrue();
        assertThat(ProviderCapabilityResolver.supportsReasoning(
                "OpenRouter",
                "openai/gpt-5-mini"
        )).isTrue();
        assertThat(ProviderCapabilityResolver.supportsToolInvocation(
                "OpenRouter",
                "anthropic/claude-sonnet-4-20250514"
        )).isTrue();
    }






    @Test
    @DisplayName("Oversized capability responses are rejected without parsing")
    void supportsImageInput_whenCapabilityResponseExceedsLimit_returnsFallback() throws Exception {
        String modelId = "oversized-capability-model";
        String bodyText = "{\"supports_vision\":true,\"padding\":\"%s\"}".formatted("x".repeat(1_100_000));
        byte[] body = bodyText.getBytes(StandardCharsets.UTF_8);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/models/%s".formatted(modelId), exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        try {
            boolean supported = ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(),
                    "Custom Provider",
                    modelId,
                    "http://127.0.0.1:%d/v1".formatted(server.getAddress().getPort())
            );

            assertThat(supported).isFalse();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Distinct credentials with colliding String hashes keep separate capability entries")
    void supportsImageInput_whenCredentialHashesCollide_doesNotReuseCachedResult() throws Exception {
        String modelId = "credential-collision-model";
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/models/%s".formatted(modelId), exchange -> {
            boolean supportsImages = hasBearerToken(exchange, "Aa");
            byte[] body = "{\"supports_vision\":%s}".formatted(supportsImages).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();

        try {
            String baseUrl = "http://127.0.0.1:%d/v1".formatted(server.getAddress().getPort());
            boolean first = ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(),
                    "Custom Provider",
                    modelId,
                    baseUrl,
                    "Aa"
            );
            boolean second = ProviderCapabilityResolver.supportsImageInput(
                    ProviderCapabilities.chatAndModels(),
                    "Custom Provider",
                    modelId,
                    baseUrl,
                    "BB"
            );

            assertThat("Aa".hashCode()).isEqualTo("BB".hashCode());
            assertThat(first).isTrue();
            assertThat(second).isFalse();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Provider descriptor image capability flag is honored")
    void supportsImageInput_whenCapabilitiesDeclareImageSupport_returnsTrue() {
        boolean supported = ProviderCapabilityResolver.supportsImageInput(
                ProviderCapabilities.chatModelsAndImages(),
                "Custom Provider",
                "text-only-id"
        );

        assertThat(supported).isTrue();
    }

    @Test
    @DisplayName("File input support remains disabled unless explicitly declared")
    void supportsFileInput_whenCapabilitiesDoNotDeclareSupport_returnsFalse() {
        boolean supported = ProviderCapabilityResolver.supportsFileInput(ProviderCapabilities.chatAndModels());

        assertThat(supported).isFalse();
    }

    private HttpServer createUnavailableCapabilityServer() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(500, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return server;
    }

    private String endpoint(HttpServer server) {
        return "http://127.0.0.1:%d/v1".formatted(server.getAddress().getPort());
    }

    private HttpServer createOllamaShowServer(String responseJson) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/show", exchange -> {
            byte[] body = responseJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return server;
    }

    private HttpServer createOpenAiModelServer(
            String modelId,
            int modelStatusCode,
            String modelResponseJson,
            String listResponseJson
    ) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/models/%s".formatted(modelId), exchange -> {
            byte[] body = modelResponseJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(modelStatusCode, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/v1/models", exchange -> {
            byte[] body = listResponseJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return server;
    }

    private HttpServer createGoogleAiModelsServer(
            String modelId,
            String modelResponseJson,
            String listResponseJson
    ) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1beta/models/%s".formatted(modelId), exchange -> {
            byte[] body = modelResponseJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/v1beta/models", exchange -> {
            byte[] body = listResponseJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return server;
    }

    private HttpServer createGoogleAiSecureModelsServer(
            String modelId,
            String modelResponseJson,
            String listResponseJson,
            String requiredApiKey
    ) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1beta/models/%s".formatted(modelId), exchange -> {
            if (!hasGoogleHeaderAuth(exchange, requiredApiKey) || hasApiKeyQuery(exchange)) {
                exchange.sendResponseHeaders(401, -1);
                exchange.close();
                return;
            }

            byte[] body = modelResponseJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/v1beta/models", exchange -> {
            if (!hasGoogleHeaderAuth(exchange, requiredApiKey) || hasApiKeyQuery(exchange)) {
                exchange.sendResponseHeaders(401, -1);
                exchange.close();
                return;
            }

            byte[] body = listResponseJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return server;
    }

    private HttpServer createGoogleAiFallbackServer(
            String modelId,
            String nativeModelResponseJson,
            String nativeListResponseJson,
            String openAiModelResponseJson,
            String openAiListResponseJson,
            String requiredApiKey
    ) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1beta/models/%s".formatted(modelId), exchange -> {
            byte[] body = nativeModelResponseJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/v1beta/models", exchange -> {
            byte[] body = nativeListResponseJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/v1beta/openai/models/%s".formatted(modelId), exchange -> {
            if (!hasBearerToken(exchange, requiredApiKey)) {
                exchange.sendResponseHeaders(401, -1);
                exchange.close();
                return;
            }

            byte[] body = openAiModelResponseJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/v1beta/openai/models", exchange -> {
            if (!hasBearerToken(exchange, requiredApiKey)) {
                exchange.sendResponseHeaders(401, -1);
                exchange.close();
                return;
            }

            byte[] body = openAiListResponseJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return server;
    }

    private boolean hasBearerToken(HttpExchange exchange, String apiKey) {
        String authorization = exchange.getRequestHeaders().getFirst("Authorization");
        return ("Bearer %s".formatted(apiKey)).equals(authorization);
    }

    private boolean hasGoogleHeaderAuth(HttpExchange exchange, String apiKey) {
        String authorization = exchange.getRequestHeaders().getFirst("Authorization");
        String xGoogApiKey = exchange.getRequestHeaders().getFirst("x-goog-api-key");
        return ("Bearer %s".formatted(apiKey)).equals(authorization)
                && apiKey.equals(xGoogApiKey);
    }

    private boolean hasApiKeyQuery(HttpExchange exchange) {
        String query = exchange.getRequestURI().getRawQuery();
        return query != null && query.contains("key=");
    }

    @Test
    @DisplayName("Dynamic evidence promotes an unknown OpenAI model only on its documented endpoint")
    void nativeWebSearchOutcome_whenOfficialOpenAiModelMetadataDeclaresWebSearch_returnsOptional() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "future-model",
                200,
                """
                        {
                          "id": "future-model",
                          "capabilities": {
                            "web_search": true
                          }
                        }
                        """,
                "{\"data\": []}"
        );

        try {
            String endpoint = endpoint(server);
            assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                    "OpenAI",
                    "future-model",
                    endpoint,
                    endpoint
            )).isEqualTo(NativeWebSearchOutcome.PENDING);
            assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                    "OpenAI",
                    "future-model",
                    endpoint,
                    endpoint,
                    TEST_API_KEY
            )).isEqualTo(NativeWebSearchOutcome.OPTIONAL);
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Inconclusive dynamic evidence remains pending")
    void nativeWebSearchOutcome_whenOfficialOpenAiMetadataIsInconclusive_remainsPending() throws Exception {
        HttpServer server = createOpenAiModelServer(
                "future-inconclusive",
                200,
                "{\"id\": \"future-inconclusive\"}",
                "{\"data\": []}"
        );

        try {
            String endpoint = endpoint(server);
            assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                    "OpenAI",
                    "future-inconclusive",
                    endpoint,
                    endpoint,
                    TEST_API_KEY
            )).isEqualTo(NativeWebSearchOutcome.PENDING);
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Google dynamic native-search evidence uses the native model endpoint")
    void nativeWebSearchOutcome_whenGoogleNativeMetadataDeclaresWebSearch_returnsOptional() throws Exception {
        HttpServer server = createGoogleAiFallbackServer(
                "gemini-4-preview",
                """
                        {
                          "name": "models/gemini-4-preview",
                          "capabilities": {"web_search": true}
                        }
                        """,
                "{\"models\": []}",
                "{\"id\": \"gemini-4-preview\"}",
                "{\"data\": []}",
                TEST_API_KEY
        );

        try {
            String endpoint = "http://127.0.0.1:%d/v1beta/openai".formatted(server.getAddress().getPort());

            assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                    "Google AI",
                    "gemini-4-preview",
                    endpoint,
                    endpoint,
                    TEST_API_KEY
            )).isEqualTo(NativeWebSearchOutcome.OPTIONAL);
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Negative native-search signals override overlapping positive substrings")
    void resolveNativeWebSearchSupportFromNode_whenSignalExplicitlyDisablesSearch_returnsFalse() throws Exception {
        assertThat(ProviderCapabilityJsonParser.resolveNativeWebSearchSupportFromNode(JSON.readTree("""
                {"capabilities": {"web_search": "no_web_search"}}
                """))).contains(false);
        assertThat(ProviderCapabilityJsonParser.resolveNativeWebSearchSupportFromNode(JSON.readTree("""
                {"capabilities": {"features": ["chat", "web_search_disabled"]}}
                """))).contains(false);
        assertThat(ProviderCapabilityJsonParser.resolveNativeWebSearchSupportFromNode(JSON.readTree("""
                {"capabilities": {"web_search": true, "supports_web_search": false}}
                """))).contains(false);
        assertThat(ProviderCapabilityJsonParser.resolveNativeWebSearchSupportFromNode(JSON.readTree("""
                {"capabilities": {"web_search": "supported", "grounding": "disabled"}}
                """))).contains(false);
        assertThat(ProviderCapabilityJsonParser.resolveNativeWebSearchSupportFromNode(JSON.readTree("""
                {"web_search": true, "meta": {"features": ["web_search_disabled"]}}
                """))).contains(false);
        assertThat(ProviderCapabilityJsonParser.resolveNativeWebSearchSupportFromNode(JSON.readTree("""
                {"web_search": true, "supported_parameters": ["no_web_search"]}
                """))).contains(false);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("The real catalog fallback honors negative native-search evidence regardless of duplicate-record ordering")
    void nativeWebSearchOutcome_duplicateRecordsConflict_returnsUnsupported(boolean positiveFirst) throws Exception {
        HttpServer server = createOpenAiModelServer("future-model", 404, "{}", """
                {"data":[
                    {"id":"future-model","web_search":%s},
                    {"id":"future-model","web_search":%s}
                ]}
                """.formatted(positiveFirst, !positiveFirst));
        try {
            String endpoint = endpoint(server);
            assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                    "OpenAI", "future-model", endpoint, endpoint, TEST_API_KEY
            )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Unrecognized native-search containers remain inconclusive")
    void resolveNativeWebSearchSupportFromNode_whenContainerShapeIsUnknown_returnsEmpty() throws Exception {
        assertThat(ProviderCapabilityJsonParser.resolveNativeWebSearchSupportFromNode(JSON.readTree("""
                {"capabilities": {"web_search": {"unexpected": 1}}}
                """))).isEmpty();
        assertThat(ProviderCapabilityJsonParser.resolveNativeWebSearchSupportFromNode(JSON.readTree("""
                {"capabilities": {"web_search": [42]}}
                """))).isEmpty();
    }

    @Test
    @DisplayName("Google Gemini latest aliases do not expose native Web Search")
    void nativeWebSearchOutcome_whenGoogleModelUsesLatestAlias_returnsUnsupported() {
        assertThat(List.of(
                "gemini-pro-latest",
                "gemini-2.5-flash-latest",
                "gemini-2.5-pro-latest",
                "gemini-3-flash-latest",
                "models/gemini-2.5-flash-latest"
        )).allSatisfy(modelId -> assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "Google AI",
                modelId,
                "https://generativelanguage.googleapis.com/v1beta/openai",
                "https://generativelanguage.googleapis.com/v1beta/openai"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED));
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "Google AI",
                "gemini-2.5-flash",
                "https://generativelanguage.googleapis.com/v1beta/openai",
                "https://generativelanguage.googleapis.com/v1beta/openai"
        )).isEqualTo(NativeWebSearchOutcome.OPTIONAL);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "Google AI",
                "gemini-4-pro",
                "https://generativelanguage.googleapis.com/v1beta/openai",
                "https://generativelanguage.googleapis.com/v1beta/openai"
        )).isEqualTo(NativeWebSearchOutcome.PENDING);
    }

    @Test
    @DisplayName("Provider-name substrings cannot inherit native Web Search transports")
    void nativeWebSearchOutcome_whenProviderNameOnlyContainsKnownName_returnsUnsupported() {
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "Perplexity Proxy",
                "sonar-pro",
                "https://api.perplexity.ai",
                "https://api.perplexity.ai"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "Google Proxy",
                "gemini-2.5-flash",
                "https://generativelanguage.googleapis.com/v1beta/openai",
                "https://generativelanguage.googleapis.com/v1beta/openai"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
    }

    @Test
    @DisplayName("Namespaced Sonar classification is independent of the default locale")
    void nativeWebSearchOutcome_whenLocaleIsTurkish_stillRecognizesNamespacedSonar() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));

            assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                    "OpenRouter",
                    "PERPLEXITY/SONAR-PRO",
                    "https://openrouter.ai/api/v1",
                    "https://openrouter.ai/api/v1"
            )).isEqualTo(NativeWebSearchOutcome.REQUIRED);
        } finally {
            Locale.setDefault(original);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"sonar", "sonar-pro", "sonar-reasoning-pro", "sonar-deep-research", "fast", "low", "medium", "high"})
    @DisplayName("Standalone Perplexity research always enables search, including on custom endpoints")
    void nativeWebSearchOutcome_whenPerplexitySonarUsesCustomEndpoint_returnsRequired(String model) {
        NativeWebSearchOutcome outcome = ProviderCapabilityResolver.nativeWebSearchOutcome(
                "Perplexity",
                model,
                "https://proxy.example/v1",
                "https://api.perplexity.ai"
        );

        assertThat(outcome).isEqualTo(NativeWebSearchOutcome.REQUIRED);
    }

    @Test
    @DisplayName("Groq Compound requires Web Search only on its documented endpoint")
    void nativeWebSearchOutcome_whenGroqCompoundEndpointChanges_returnsUnsupported() {
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "Groq",
                "compound",
                "https://api.groq.com/openai/v1",
                "https://api.groq.com/openai/v1"
        )).isEqualTo(NativeWebSearchOutcome.REQUIRED);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "Groq",
                "compound",
                "https://proxy.example/v1",
                "https://api.groq.com/openai/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
    }

    @Test
    @DisplayName("Every Groq Compound model id requires Web Search on the documented endpoint")
    void nativeWebSearchOutcome_whenGroqCompoundIdIsAccepted_returnsRequired() {
        assertThat(List.of("compound", "compound-mini", "groq/compound", "groq/compound-mini"))
                .allSatisfy(modelId -> assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                        "Groq",
                        modelId,
                        "https://api.groq.com/openai/v1",
                        "https://api.groq.com/openai/v1"
                )).isEqualTo(NativeWebSearchOutcome.REQUIRED));
    }

    @Test
    @DisplayName("OpenRouter online and namespaced Sonar models require Web Search only on the documented endpoint")
    void nativeWebSearchOutcome_whenOpenRouterModelRequiresSearch_returnsRequiredOnlyOnDefaultEndpoint() {
        assertThat(List.of("anthropic/claude-haiku:online", "perplexity/sonar-pro"))
                .allSatisfy(modelId -> assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                        "OpenRouter",
                        modelId,
                        "https://openrouter.ai/api/v1",
                        "https://openrouter.ai/api/v1"
                )).isEqualTo(NativeWebSearchOutcome.REQUIRED));
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "OpenRouter",
                "anthropic/claude-haiku:online",
                "https://proxy.example/v1",
                "https://openrouter.ai/api/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "OpenRouter",
                "anthropic/claude-haiku:online-preview",
                "https://openrouter.ai/api/v1",
                "https://openrouter.ai/api/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
    }

    @Test
    @DisplayName("OpenRouter OpenAI models offer server Web Search only on the documented endpoint")
    void nativeWebSearchOutcome_whenOpenRouterOpenAiModelIsSelected_returnsOptionalOnlyOnDefaultEndpoint() {
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "OpenRouter",
                "openai/gpt-5-mini",
                "https://openrouter.ai/api/v1",
                "https://openrouter.ai/api/v1"
        )).isEqualTo(NativeWebSearchOutcome.OPTIONAL);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "OpenRouter",
                "openai/gpt-5-mini",
                "https://proxy.example/v1",
                "https://openrouter.ai/api/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "OpenRouter",
                "anthropic/claude-sonnet-4",
                "https://openrouter.ai/api/v1",
                "https://openrouter.ai/api/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
    }

    @Test
    @DisplayName("xAI native search uses the same exact model family as request routing")
    void nativeWebSearchOutcome_whenXaiModelOnlyContainsGrokFamily_returnsUnsupported() {
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "xAI",
                "vendor-grok-4",
                "https://api.x.ai/v1",
                "https://api.x.ai/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "xAI",
                "grok-4-fast",
                "https://api.x.ai/v1",
                "https://api.x.ai/v1"
        )).isEqualTo(NativeWebSearchOutcome.OPTIONAL);
    }

    @Test
    @DisplayName("OpenAI search-preview snapshots use exact required-search matching")
    void nativeWebSearchOutcome_whenOpenAiSearchPreviewSnapshotIsExact_returnsRequired() {
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "OpenAI",
                "gpt-4o-mini-search-preview-2026-08-13",
                "https://api.openai.com/v1",
                "https://api.openai.com/v1"
        )).isEqualTo(NativeWebSearchOutcome.REQUIRED);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "OpenAI",
                "vendor-gpt-4o-search-preview",
                "https://api.openai.com/v1",
                "https://api.openai.com/v1"
        )).isEqualTo(NativeWebSearchOutcome.PENDING);
    }

    @Test
    @DisplayName("OpenAI GPT-5 Search API requires search only on the documented endpoint")
    void nativeWebSearchOutcome_whenGpt5SearchApiIsSelected_returnsRequiredOnlyOnDefaultEndpoint() {
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "OpenAI",
                "gpt-5-search-api",
                "https://api.openai.com/v1",
                "https://api.openai.com/v1"
        )).isEqualTo(NativeWebSearchOutcome.REQUIRED);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "OpenAI",
                "gpt-5-search-api",
                "https://proxy.example/v1",
                "https://api.openai.com/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "OpenAI",
                "vendor-gpt-5-search-api",
                "https://api.openai.com/v1",
                "https://api.openai.com/v1"
        )).isEqualTo(NativeWebSearchOutcome.OPTIONAL);
    }

    @Test
    @DisplayName("Local Ollama and LM Studio runtimes do not advertise native Web Search")
    void nativeWebSearchOutcome_whenProviderRequiresExternalSearchOrchestration_returnsUnsupported() {
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "Ollama",
                "llama3.2",
                "http://localhost:11434/v1",
                "http://localhost:11434/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "LM Studio",
                "local-model",
                "http://localhost:1234/v1",
                "http://localhost:1234/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
    }

    @Test
    @DisplayName("Codex native search is optional only for the exact CLI provider endpoint")
    void nativeWebSearchOutcome_whenCodexProviderAndEndpointAreExact_returnsOptional() {
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "OpenAI Codex",
                "gpt-5.4-mini",
                "https://api.openai.com/v1",
                "https://api.openai.com/v1"
        )).isEqualTo(NativeWebSearchOutcome.OPTIONAL);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "OpenAI Codex",
                "gpt-5.4-mini",
                "https://proxy.example/v1",
                "https://api.openai.com/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "OpenAI Codex Proxy",
                "gpt-5.4-mini",
                "https://api.openai.com/v1",
                "https://api.openai.com/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
        assertThat(List.of("openai codex", " OpenAI Codex ")).allSatisfy(providerName -> assertThat(
                ProviderCapabilityResolver.nativeWebSearchOutcome(
                        providerName,
                        "gpt-5.4-mini",
                        "https://api.openai.com/v1",
                        "https://api.openai.com/v1"
                )
        ).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED));
    }

    @Test
    @DisplayName("Copilot native search requires the live-proven model and Responses endpoint metadata")
    void nativeWebSearchOutcome_whenCopilotModelHasResponsesEvidence_returnsOptional() {
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcomeFromCachedEndpoints(
                "GitHub Copilot",
                "gpt-5.4-mini",
                "https://api.githubcopilot.com",
                "https://api.githubcopilot.com",
                Optional.of(List.of("/chat/completions", "/responses"))
        )).isEqualTo(NativeWebSearchOutcome.OPTIONAL);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "GitHub Copilot",
                "gpt-5.4-mini",
                "https://api.githubcopilot.com",
                "https://api.githubcopilot.com"
        )).isEqualTo(NativeWebSearchOutcome.PENDING);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcomeFromCachedEndpoints(
                "GitHub Copilot",
                "gpt-5.4-mini",
                "https://api.githubcopilot.com",
                "https://api.githubcopilot.com",
                Optional.of(List.of("/chat/completions"))
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcomeFromCachedEndpoints(
                "GitHub Copilot",
                "gpt-5.4-mini",
                "https://api.githubcopilot.com",
                "https://api.githubcopilot.com",
                Optional.of(emptyList())
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
    }

    @Test
    @DisplayName("Copilot native search rejects unproven models and non-official endpoints")
    void nativeWebSearchOutcome_whenCopilotRouteIsNotLiveProven_returnsUnsupported() {
        assertThat(List.of("gpt-5.4", "gpt-5.4-nano", "gpt-5-mini", "claude-sonnet-4.6", "copilot-search-agent"))
                .allSatisfy(modelId -> assertThat(ProviderCapabilityResolver.nativeWebSearchOutcomeFromCachedEndpoints(
                        "GitHub Copilot",
                        modelId,
                        "https://api.githubcopilot.com",
                        "https://api.githubcopilot.com",
                        Optional.of(List.of("/responses"))
                )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED));
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcomeFromCachedEndpoints(
                "GitHub Copilot",
                "gpt-5.4-mini",
                "https://proxy.example/v1",
                "https://api.githubcopilot.com",
                Optional.of(List.of("/responses"))
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcomeFromCachedEndpoints(
                "GitHub Copilot Proxy",
                "gpt-5.4-mini",
                "https://api.githubcopilot.com",
                "https://api.githubcopilot.com",
                Optional.of(List.of("/responses"))
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"deepseek-flash", "deepseek-flash[1m]", "deepseek-v4-flash", "deepseek-v4-pro", "deepseek-v4-pro[1m]"})
    @DisplayName("DeepSeek native search requires its official endpoint for current and legacy model identifiers")
    void nativeWebSearchOutcome_whenDeepSeekEndpointIsOfficial_returnsOptional(String modelId) {
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "DeepSeek",
                modelId,
                "https://api.deepseek.com/v1",
                "https://api.deepseek.com/v1"
        )).isEqualTo(NativeWebSearchOutcome.OPTIONAL);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "DeepSeek",
                modelId,
                "https://proxy.example/v1",
                "https://api.deepseek.com/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
    }

    @Test
    @DisplayName("Mistral chat models expose Conversations search only on the official endpoint")
    void nativeWebSearchOutcome_whenMistralRuntimeIsEligible_returnsOptional() {
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "Mistral",
                "mistral-small-latest",
                "https://api.mistral.ai/v1",
                "https://api.mistral.ai/v1"
        )).isEqualTo(NativeWebSearchOutcome.OPTIONAL);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "Mistral",
                "mistral-small-latest",
                "https://proxy.example/v1",
                "https://api.mistral.ai/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "Mistral",
                "mistral-embed",
                "https://api.mistral.ai/v1",
                "https://api.mistral.ai/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "Mistral",
                "codestral-latest",
                "https://api.mistral.ai/v1",
                "https://api.mistral.ai/v1"
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
    }

    @Test
    @DisplayName("Together hosted capabilities use exact IDs before generic hints and probes")
    void capabilities_whenTogetherUsesHostedEndpoint_returnExactDecisions() {
        String baseUrl = TOGETHER_BASE_URL;
        String visionAndToolsModel = "Qwen/Qwen3.5-9B";

        assertThat(ProviderCapabilityResolver.supportsImageInput(
                ProviderCapabilities.chatAndModels(),
                "Together",
                visionAndToolsModel,
                baseUrl,
                "secret"
        )).isTrue();
        assertThat(ProviderCapabilityResolver.supportsToolInvocation(
                "Together",
                visionAndToolsModel,
                baseUrl,
                "secret"
        )).isTrue();
        assertThat(ProviderCapabilityResolver.supportsReasoning(
                "Together",
                visionAndToolsModel,
                baseUrl,
                "secret"
        )).isTrue();
        assertThat(ProviderCapabilityResolver.supportsToolInvocation(
                "Together",
                "Qwen/Qwen3.7-Max",
                baseUrl,
                "secret"
        )).isFalse();
    }

    @Test
    @DisplayName("Together custom and unknown model capability queries remain text only")
    void capabilities_whenTogetherEndpointOrModelIsUntrusted_returnFalse() {
        ProviderCapabilities broadCapabilities = ProviderCapabilities.chatModelsAndImages();

        assertThat(ProviderCapabilityResolver.supportsImageInput(
                broadCapabilities,
                "Together",
                "Qwen/Qwen3.5-9B",
                "https://proxy.example/v1"
        )).isFalse();
        assertThat(ProviderCapabilityResolver.supportsReasoning(
                "Together",
                "Qwen/Qwen3.5-9B"
        )).isFalse();
        assertThat(ProviderCapabilityResolver.supportsToolInvocation(
                "Together",
                "qwen/qwen3.5-9b",
                TOGETHER_BASE_URL
        )).isFalse();
        assertThat(ProviderCapabilityResolver.nativeWebSearchOutcome(
                "Together",
                "Qwen/Qwen3.5-9B",
                TOGETHER_BASE_URL,
                TOGETHER_BASE_URL
        )).isEqualTo(NativeWebSearchOutcome.UNSUPPORTED);
    }

    private HttpServer createLmStudioModelsServer(String responseJson) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/models", exchange -> {
            byte[] body = responseJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/v1/models", exchange -> {
            byte[] body = "{\"data\": []}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return server;
    }
}
