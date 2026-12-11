package com.github.drafael.chat4j.provider.capability.chat.impl;

import com.github.drafael.chat4j.json.JsonCodec;
import com.github.drafael.chat4j.provider.support.AttachmentProjectionPlan;
import com.github.drafael.chat4j.provider.support.ProviderAttachmentSupport;

import com.github.drafael.chat4j.provider.api.AuthType;
import com.github.drafael.chat4j.provider.api.Message;
import com.github.drafael.chat4j.provider.api.ProviderCapabilities;
import com.github.drafael.chat4j.provider.api.ProviderDescriptor;
import com.github.drafael.chat4j.provider.api.ReasoningLevel;
import com.github.drafael.chat4j.provider.api.Role;
import com.github.drafael.chat4j.provider.api.WebSearchRequestOptions;
import com.github.drafael.chat4j.provider.api.content.CitationRef;
import com.github.drafael.chat4j.provider.api.content.AttachmentRef;
import com.github.drafael.chat4j.provider.api.content.FilePart;
import com.github.drafael.chat4j.provider.api.content.TextPart;
import com.github.drafael.chat4j.provider.core.ProviderRuntime;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnthropicChatCompletionClientTest {

    @TempDir
    Path tempDir;

    private AnthropicChatCompletionClient subject;

    @BeforeEach
    void setUp() throws Exception {
        subject = new AnthropicChatCompletionClient(
                new ProviderAttachmentSupport(tempDir)
        );
    }

    @Test
    @DisplayName("Every system part is retained as an ordered Anthropic system text block")
    void systemBlocks_whenHistoryContainsMultipleSystemMessages_preservesAllPartsInOrder() {
        var firstAttachment = unavailableAttachment("first.txt");
        var secondAttachment = unavailableAttachment("second.txt");
        List<Message> history = List.of(
                new Message(Role.SYSTEM, List.of(
                        new TextPart("first text"),
                        new FilePart(firstAttachment)
                ), Instant.now()),
                new Message(Role.USER, "question", Instant.now()),
                new Message(Role.SYSTEM, List.of(
                        new FilePart(secondAttachment),
                        new TextPart("last text")
                ), Instant.now())
        );
        AttachmentProjectionPlan plan = AttachmentProjectionPlan.create(
                history,
                newAuthority(),
                AttachmentProjectionPlan.anthropic(true, true),
                () -> false
        );

        var blocks = subject.systemBlocks(plan);

        assertThat(blocks).extracting(block -> block.text()).containsExactly(
                "first text",
                "[File attached: first.txt]",
                "[File attached: second.txt]",
                "last text"
        );
    }

    @Test
    @DisplayName("Thinking budgets leave room for answer tokens at every supported reasoning level")
    void completionTokenLimit_whenReasoningIsEnabled_exceedsThinkingBudget() {
        assertThat(subject.completionTokenLimit(ReasoningLevel.HIGH, true)).isEqualTo(8192);
        assertThat(subject.completionTokenLimit(ReasoningLevel.EXTRA_HIGH, true)).isEqualTo(12288);
        assertThat(subject.completionTokenLimit(ReasoningLevel.EXTRA_HIGH, false)).isEqualTo(4096);
    }

    @ParameterizedTest
    @CsvSource({
            "claude-haiku-5-5, MEDIUM, medium, 6144",
            "claude-haiku-5-5, EXTRA_HIGH, xhigh, 12288",
            "claude-haiku-5-5, MAX, max, 12288",
            "claude-mythos-5, HIGH, high, 8192",
            "claude-mythos-5-1, MAX, max, 12288",
            "claude-fable-5-2, HIGH, high, 8192",
            "claude-mythos-5-2, MAX, max, 12288",
            "claude-sonnet-5-5, MEDIUM, medium, 6144",
            "claude-sonnet-5-5, HIGH, high, 8192",
            "claude-opus-5-5, MEDIUM, medium, 6144",
            "claude-opus-5-5, HIGH, high, 8192",
            "claude-sonnet-4-6, HIGH, high, 8192",
            "claude-opus-4-6, MEDIUM, medium, 6144",
            "claude-opus-4-7, HIGH, high, 8192",
            "claude-opus-4-8, MEDIUM, medium, 6144",
            "claude-sonnet-5, HIGH, high, 8192",
            "claude-opus-5, MEDIUM, medium, 6144",
            "claude-fable-5, MEDIUM, medium, 6144",
            "claude-fable-5-1, HIGH, high, 8192",
            "claude-sonnet-5-5, LOW, low, 5120",
            "claude-sonnet-5-5, EXTRA_HIGH, xhigh, 12288",
            "claude-opus-5-5, EXTRA_HIGH, xhigh, 12288",
            "claude-opus-5-5, MAX, max, 12288",
            "claude-opus-5-5, ULTRA, max, 12288",
            "claude-sonnet-4-6, EXTRA_HIGH, max, 12288",
            "claude-opus-4-6, EXTRA_HIGH, max, 12288"
    })
    @DisplayName("Recent Claude requests use adaptive thinking and explicit reasoning effort")
    void streamCompletion_whenRecentModelUsesReasoning_sendsAdaptiveThinking(
            String model,
            ReasoningLevel reasoningLevel,
            String effort,
            int maxTokens
    ) throws Exception {
        List<String> thinking = new ArrayList<>();

        Map<?, ?> request = captureRequest(model, reasoningLevel, thinking::add);

        assertThat(request.get("model")).isEqualTo(model);
        assertThat(request.get("thinking")).isEqualTo(Map.of("type", "adaptive", "display", "summarized"));
        assertThat(request.get("output_config")).isEqualTo(Map.of("effort", effort));
        assertThat(request.get("max_tokens")).isEqualTo(maxTokens);
        assertThat(request.get("stream")).isEqualTo(true);
        assertThat(thinking).containsExactly("Checking the answer.");
    }

    @ParameterizedTest
    @CsvSource({
            "claude-haiku-4-5-20251001, MEDIUM, 2048, 6144",
            "claude-haiku-4-5-20251001, HIGH, 4096, 8192",
            "claude-sonnet-4-5-20250929, MEDIUM, 2048, 6144",
            "claude-sonnet-4-5-20250929, HIGH, 4096, 8192",
            "claude-opus-4-5-20251101, MEDIUM, 2048, 6144",
            "claude-opus-4-5-20251101, HIGH, 4096, 8192"
    })
    @DisplayName("Older Claude models retain supported manual thinking budgets")
    void streamCompletion_whenLegacyModelUsesReasoning_preservesManualBudget(
            String model,
            ReasoningLevel reasoningLevel,
            int budgetTokens,
            int maxTokens
    ) throws Exception {
        Map<?, ?> request = captureRequest(model, reasoningLevel, ignored -> {
        });

        assertThat(request.get("thinking")).isEqualTo(Map.of("type", "enabled", "budget_tokens", budgetTokens));
        assertThat(request.get("output_config")).isNull();
        assertThat(request.get("max_tokens")).isEqualTo(maxTokens);
    }

    @ParameterizedTest
    @CsvSource({
            "claude-haiku-5-5, disabled,",
            "claude-mythos-5, adaptive, omitted",
            "claude-mythos-5-1, adaptive, omitted",
            "claude-fable-5-2, adaptive, omitted",
            "claude-mythos-5-2, adaptive, omitted",
            "claude-sonnet-5-5, between_tools,",
            "claude-opus-5-5, adaptive, omitted",
            "claude-fable-5, adaptive, omitted",
            "claude-fable-5-1, adaptive, omitted",
            "claude-sonnet-5, disabled,",
            "claude-opus-5, disabled,",
            "claude-opus-4-8,,",
            "claude-opus-4-7,,",
            "claude-opus-4-6,,",
            "claude-sonnet-4-6,,",
            "claude-haiku-4-5-20251001,,"
    })
    @DisplayName("Reasoning Off uses each model's supported minimum thinking configuration")
    void streamCompletion_whenReasoningIsOff_usesModelSpecificConfiguration(
            String model,
            String thinkingType,
            String display
    ) throws Exception {
        List<String> thinking = new ArrayList<>();

        Map<?, ?> request = captureRequest(model, ReasoningLevel.OFF, thinking::add);

        if (thinkingType == null) {
            assertThat(request.get("thinking")).isNull();
            assertThat(request.get("output_config")).isNull();
        } else {
            Map<String, String> expectedThinking = display == null
                    ? Map.of("type", thinkingType)
                    : Map.of("type", thinkingType, "display", display);
            assertThat(request.get("thinking")).isEqualTo(expectedThinking);
            assertThat(request.get("output_config")).isEqualTo(Map.of("effort", "low"));
        }
        assertThat(request.get("max_tokens")).isEqualTo(4096);
        assertThat(thinking).isEmpty();
    }

    @Test
    @DisplayName("Anthropic streams require a message stop event")
    void streamCompletion_whenStreamEndsAfterPartialOutput_throws() throws Exception {
        HttpServer server = startServer("""
                event: content_block_delta
                data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Partial"}}

                """);
        try {
            assertThatThrownBy(() -> streamFrom(server, WebSearchRequestOptions.disabled(), ignored -> {
            }, ignored -> {
            }, () -> false)).hasMessage("Anthropic stream ended before message_stop.");
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Anthropic message stop events require assistant output")
    void streamCompletion_whenMessageStopsWithoutOutput_throws() throws Exception {
        HttpServer server = startServer("""
                event: message_stop
                data: {"type":"message_stop"}

                """);
        try {
            assertThatThrownBy(() -> streamFrom(server, WebSearchRequestOptions.disabled(), ignored -> {
            }, ignored -> {
            }, () -> false)).hasMessage("Anthropic completed without assistant output.");
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("Anthropic citation metadata is delivered before its marker")
    void streamCompletion_whenCitationCallbackCancels_omitsDanglingMarker() throws Exception {
        HttpServer server = startServer("""
                event: content_block_delta
                data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Answer"}}

                event: content_block_delta
                data: {"type":"content_block_delta","index":0,"delta":{"type":"citations_delta","citation":{"type":"web_search_result_location","cited_text":"Evidence","url":"https://example.com/source","title":"Source","encrypted_index":"encrypted"}}}

                event: message_stop
                data: {"type":"message_stop"}

                """);
        var cancelled = new AtomicBoolean();
        List<String> tokens = new ArrayList<>();
        List<CitationRef> citations = new ArrayList<>();
        try {
            assertThatCode(() -> streamFrom(
                    server,
                    WebSearchRequestOptions.disabled(),
                    tokens::add,
                    citation -> {
                        citations.add(citation);
                        cancelled.set(true);
                    },
                    cancelled::get
            )).doesNotThrowAnyException();
        } finally {
            server.stop(0);
        }

        assertThat(citations).hasSize(1);
        assertThat(tokens).containsExactly("Answer");
    }

    @Test
    @DisplayName("Anthropic native Web Search is rejected for custom endpoints")
    void streamCompletion_whenSearchUsesCustomEndpoint_rejectsBeforeRequest() {
        ProviderRuntime runtime = runtime("http://127.0.0.1:1");

        assertThatThrownBy(() -> subject.streamCompletion(
                runtime,
                List.of(Message.user("question")),
                ReasoningLevel.OFF,
                new WebSearchRequestOptions(true),
                ignored -> {
                },
                ignored -> {
                },
                ignored -> {
                },
                ignored -> {
                },
                () -> false,
                ignored -> {
                },
                () -> {
                }
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Native Web Search is unavailable for this Anthropic model or endpoint.");
    }

    @Test
    @DisplayName("Anthropic projects documents only in user turns and retains the compatible wire headers")
    void streamCompletion_whenHistoryContainsDocuments_preservesRoleSpecificWireContract() throws Exception {
        Path document = Files.writeString(tempDir.resolve("notes.txt"), "Document evidence");
        var file = new FilePart(new AttachmentRef(null, document.toString(), "notes.txt", "text/plain", Files.size(document), "sha"));
        var request = new AtomicReference<Map<?, ?>>();
        var apiVersion = new AtomicReference<List<String>>();
        var apiKey = new AtomicReference<String>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            try (exchange) {
                request.set(JsonCodec.standard().read(exchange.getRequestBody().readAllBytes(), Map.class));
                apiVersion.set(exchange.getRequestHeaders().get("anthropic-version"));
                apiKey.set(exchange.getRequestHeaders().getFirst("x-api-key"));
                byte[] body = """
                        event: content_block_delta
                        data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Answer"}}

                        event: message_stop
                        data: {"type":"message_stop"}

                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        try {
            String endpoint = "http://127.0.0.1:%d".formatted(server.getAddress().getPort());
            subject.streamCompletion(
                    runtime(endpoint),
                    List.of(Message.system("Instructions"), Message.user(List.of(file)),
                            Message.assistant(List.of(file)), Message.user("Continue")),
                    ReasoningLevel.OFF,
                    ignored -> { },
                    ignored -> { },
                    () -> false,
                    ignored -> { },
                    () -> { }
            );

            assertThat(apiVersion.get()).containsExactly("2023-06-01");
            assertThat(apiKey.get()).isEqualTo("test-key");
            assertThat(request.get().keySet().stream().map(Object::toString)).doesNotContain("temperature", "top_p", "top_k");
            assertThat(request.get().get("system")).isEqualTo(List.of(Map.of("type", "text", "text", "Instructions")));
            var messages = (List<?>) request.get().get("messages");
            assertThat(messages).hasSize(3);
            var user = (Map<?, ?>) messages.getFirst();
            var assistant = (Map<?, ?>) messages.get(1);
            assertThat(user.get("role")).isEqualTo("user");
            assertThat((List<?>) user.get("content")).singleElement().satisfies(block -> {
                var content = (Map<?, ?>) block;
                assertThat(content.get("type")).isEqualTo("document");
                assertThat(content.get("citations")).isEqualTo(Map.of("enabled", true));
            });
            assertThat(assistant.get("role")).isEqualTo("assistant");
            assertThat((List<?>) assistant.get("content")).singleElement().satisfies(block -> {
                var content = (Map<?, ?>) block;
                assertThat(content.get("type")).isEqualTo("text");
                assertThat(content.get("text")).asString().contains("notes.txt");
            });
        } finally {
            server.stop(0);
        }
    }

    private Map<?, ?> captureRequest(String model, ReasoningLevel reasoningLevel, Consumer<String> onThinkingToken) throws Exception {
        var capturedRequest = new AtomicReference<Map<?, ?>>();
        HttpServer server = startServer("""
                event: content_block_delta
                data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"Checking the answer."}}

                event: content_block_delta
                data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"Answer"}}

                event: message_stop
                data: {"type":"message_stop"}

                """, body -> capturedRequest.set(JsonCodec.standard().read(body, Map.class)));
        List<String> tokens = new ArrayList<>();
        try {
            subject.streamCompletion(
                    runtime("http://127.0.0.1:%d".formatted(server.getAddress().getPort()), model),
                    List.of(Message.user("question")),
                    reasoningLevel,
                    tokens::add,
                    onThinkingToken,
                    () -> false,
                    ignored -> {
                    },
                    () -> {
                    }
            );
        } finally {
            server.stop(0);
        }
        assertThat(tokens).containsExactly("Answer");
        assertThat(capturedRequest.get()).isNotNull();
        return capturedRequest.get();
    }

    private HttpServer startServer(String responseBody) throws Exception {
        return startServer(responseBody, ignored -> {
        });
    }

    private HttpServer startServer(String responseBody, Consumer<byte[]> onRequest) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            onRequest.accept(exchange.getRequestBody().readAllBytes());
            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        return server;
    }

    private void streamFrom(
            HttpServer server,
            WebSearchRequestOptions webSearchOptions,
            Consumer<String> onToken,
            Consumer<CitationRef> onCitation,
            BooleanSupplier isCancelled
    ) throws Exception {
        subject.streamCompletion(
                runtime("http://127.0.0.1:%d".formatted(server.getAddress().getPort())),
                List.of(Message.user("question")),
                ReasoningLevel.OFF,
                webSearchOptions,
                onToken,
                ignored -> {
                },
                ignored -> {
                },
                onCitation,
                isCancelled,
                ignored -> {
                },
                () -> {
                }
        );
    }

    private ProviderRuntime runtime(String baseUrl) {
        return runtime(baseUrl, "claude-sonnet-4-6");
    }

    private ProviderRuntime runtime(String baseUrl, String model) {
        var descriptor = new ProviderDescriptor(
                "Anthropic",
                AuthType.ENV_VAR,
                "ANTHROPIC_API_KEY",
                null,
                "https://api.anthropic.com",
                List.of(),
                ProviderCapabilities.chatModelsImagesAndFiles(),
                value -> value
        );
        return new ProviderRuntime(descriptor, "ANTHROPIC_API_KEY", baseUrl, "test-key", model);
    }

    private AttachmentRef unavailableAttachment(String name) {
        return new AttachmentRef(null, "/unavailable", name, "text/plain", 1L, "sha");
    }

    private ProviderAttachmentSupport newAuthority() {
        try {
            return new ProviderAttachmentSupport(tempDir);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

}
