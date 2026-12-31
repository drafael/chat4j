package com.github.drafael.chat4j.chat.agent.external;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.drafael.chat4j.json.JsonCodec;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static java.util.Collections.emptyMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AcpConnectionTest {
    private static final String INITIALIZE = """
            ?
            {"jsonrpc":"2.0","id":1,"result":{"protocolVersion":1,"agentCapabilities":{"loadSession":true}}}
            """;
    private static final String NEW_SESSION = INITIALIZE + """
            ?
            {"jsonrpc":"2.0","id":2,"result":{"sessionId":"opaque"}}
            ?
            """;
    private static final String PERMISSION = """
            {"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"opaque","update":{"sessionUpdate":"tool_call","kind":"execute","title":"private title","toolCallId":"a","rawInput":{"command":"private command","secret":"hidden"}}}}
            {"jsonrpc":"2.0","id":"decision","method":"session/request_permission","params":{"sessionId":"opaque","toolCall":{"toolCallId":"a"},"options":[{"kind":"allow_always","optionId":"never"},{"kind":"allow_once","optionId":"yes-1"},{"kind":"reject_once","optionId":"no-1"}]}}
            """;
    private static final String COMPLETE = """
            {"jsonrpc":"2.0","id":3,"result":{"stopReason":"end_turn"}}
            """;
    @TempDir
    Path workspace;
    private final Events events = new Events();

    @Test
    @DisplayName("Serial turns send only new text, handle interleaved requests and stream updates for the active session")
    void prompt_twoTurns_reusesSessionAndFiltersUnrelatedTraffic() throws Exception {
        String script = NEW_SESSION + """
                {"jsonrpc":"2.0","id":0,"result":{"stopReason":"end_turn"}}
                {"jsonrpc":"2.0","id":77,"method":"fs/read_text_file","params":{"path":"private"}}
                ?
                {"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"other","update":{"sessionUpdate":"agent_message_chunk","content":{"type":"text","text":"wrong session"}}}}
                {"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"opaque","update":{"sessionUpdate":"agent_thought_chunk","content":{"type":"text","text":"private"}}}}
                {"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"opaque","update":{"sessionUpdate":"agent_message_chunk","content":{"type":"text","text":"first"}}}}
                {"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"opaque","update":{"sessionUpdate":"tool_call","kind":"edit","status":"in_progress","toolCallId":"edit"}}}
                {"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"opaque","update":{"sessionUpdate":"tool_call_update","toolCallId":"edit","status":"completed","content":[{"type":"diff","path":"private.txt","oldText":"before","newText":"after"}]}}}
                """ + COMPLETE + """
                ?
                {"jsonrpc":"2.0","method":"session/update","params":{"sessionId":"opaque","update":{"sessionUpdate":"agent_message_chunk","content":{"type":"text","text":"second"}}}}
                {"jsonrpc":"2.0","id":4,"result":{"stopReason":"end_turn"}}
                """;
        try (var subject = connection(script)) {
            assertThat(subject.open(workspace, null, events)).isEqualTo("opaque");
            subject.prompt("one", events);
            subject.prompt("two\nλ", events);
        }

        var frames = requests();
        assertThat(frames).extracting(frame -> frame.path("method").asText("response"))
                .containsExactly("initialize", "session/new", "session/prompt", "response", "session/prompt");
        assertThat(frames.getFirst().at("/params/clientCapabilities").isEmpty()).isTrue();
        assertThat(frames.get(1).at("/params/cwd").textValue()).isEqualTo(workspace.toString());
        assertThat(frames.get(1).at("/params/mcpServers").isEmpty()).isTrue();
        assertThat(frames.get(3).at("/error/code").intValue()).isEqualTo(-32601);
        assertThat(frames.getLast().at("/params/sessionId").textValue()).isEqualTo("opaque");
        assertThat(frames.getLast().at("/params/prompt")).hasSize(1);
        assertThat(frames.getLast().at("/params/prompt/0/text").textValue()).isEqualTo("two\nλ");
        assertThat(events.order).containsExactly("first", "RUNNING", "COMPLETED", "second");
        assertThat(events.activities).extracting(AgentActivity::title).containsOnly("Edit");
        assertThat(events.activities.getLast().detail()).contains("--- private.txt", "-before", "+after");
    }

    @ParameterizedTest
    @CsvSource({"true,yes-1,PENDING", "false,no-1,SKIPPED"})
    @DisplayName("Only the offered one-time option is returned for the original permission request")
    void prompt_permission_bindsDecisionToRequestAndRedactsTitle(boolean accepted, String option, String status) throws Exception {
        events.accept = accepted;
        try (var subject = connection(NEW_SESSION + PERMISSION + "?\n" + COMPLETE)) {
            subject.open(workspace, null, events);
            subject.prompt("run", events);
        }

        JsonNode reply = requests().getLast();
        assertThat(reply.path("id").textValue()).isEqualTo("decision");
        assertThat(reply.at("/result/outcome/optionId").textValue()).isEqualTo(option);
        assertThat(events.action).contains("private command").doesNotContain("hidden");
        assertThat(events.order).containsExactly("PENDING", "AWAITING_APPROVAL", status);
        assertThat(events.activities).extracting(AgentActivity::id).containsOnly("a");
        assertThat(events.activities).allMatch(activity -> !activity.title().contains("private"));
    }

    @Test
    @DisplayName("An ambiguous option ID shared with a permanent grant is never selected")
    void prompt_duplicatePermissionOptionId_failsClosed() throws Exception {
        events.accept = true;
        String request = PERMISSION.replace("yes-1", "never");
        try (var subject = connection(NEW_SESSION + request + "?\n" + COMPLETE)) {
            subject.open(workspace, null, events);
            subject.prompt("run", events);
        }

        assertThat(events.action).isNull();
        assertThat(requests().getLast().at("/result/outcome/outcome").textValue()).isEqualTo("cancelled");
    }

    @Test
    @DisplayName("A session load discards history and cancels stale permission requests")
    void open_savedSession_loadsWithoutReplayOrApproval() throws Exception {
        try (var subject = connection(INITIALIZE + "?\n" + PERMISSION + """
                ?
                {"jsonrpc":"2.0","id":2,"result":{}}
                ?
                """ + COMPLETE)) {
            assertThat(subject.open(workspace, "opaque", events)).isEqualTo("opaque");
            subject.prompt("continue", events);
        }

        var frames = requests();
        assertThat(frames.get(1).path("method").textValue()).isEqualTo("session/load");
        assertThat(frames.get(1).at("/params/sessionId").textValue()).isEqualTo("opaque");
        assertThat(frames.get(2).at("/result/outcome/outcome").textValue()).isEqualTo("cancelled");
        assertThat(events.action).isNull();
        assertThat(events.order).isEmpty();
    }

    @Test
    @DisplayName("An incompatible agent cannot silently replace the saved session with a new one")
    void open_noLoadCapability_rejectsContinuation() throws Exception {
        try (var subject = connection(INITIALIZE.replace("true", "false") + "?\n")) {
            assertThatThrownBy(() -> subject.open(workspace, "saved", events))
                    .isInstanceOf(IOException.class).hasMessageContaining("cannot resume");
        }
        assertThat(requests()).hasSize(1);
    }

    @Test
    @DisplayName("Authentication errors give sign-in guidance without forwarding private diagnostics")
    void open_signInRequired_reportsSanitizedError() throws Exception {
        try (var subject = connection(INITIALIZE + """
                ?
                {"jsonrpc":"2.0","id":2,"error":{"code":-32000,"message":"private"}}
                """)) {
            assertThatThrownBy(() -> subject.open(workspace, null, events))
                    .hasMessageContaining("Sign in").hasMessageNotContaining("private").hasNoCause();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "private malformed", "{\"jsonrpc\":\"2.0\",\"id\":3,\"result\":{\"stopReason\":\"refusal\"}}"})
    @DisplayName("Unexpected EOF, malformed output and refusal cannot complete a prompt or leak protocol payloads")
    void prompt_incompleteOrRefusedTurn_failsWithoutRetry(String finalFrame) throws Exception {
        try (var subject = connection(NEW_SESSION + finalFrame)) {
            subject.open(workspace, null, events);
            assertThatThrownBy(() -> subject.prompt("text", events))
                    .isInstanceOf(IOException.class).hasMessageNotContaining("private").hasNoCause();
        }
        assertThat(requests()).hasSize(3);
    }

    @Test
    @DisplayName("Stop interrupts the approval and sends both the cancelled response and session cancellation")
    void cancel_pendingPermission_doesNotWaitForDecision() throws Exception {
        try (var subject = connection(NEW_SESSION + PERMISSION + """
                ?
                ?
                {"jsonrpc":"2.0","id":3,"result":{"stopReason":"cancelled"}}
                """)) {
            FutureTask<Void> turn = awaitingPermission(subject);
            subject.cancel();
            assertThatThrownBy(() -> turn.get(5, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(CancellationException.class);
            assertThat(events.interrupted.await(5, TimeUnit.SECONDS)).isTrue();
        }
        var frames = requests().subList(3, 5);
        assertThat(frames).anyMatch(frame -> "session/cancel".equals(frame.path("method").textValue())
                && "opaque".equals(frame.at("/params/sessionId").textValue()) && !frame.has("id"));
        assertThat(frames).anyMatch(frame -> "cancelled".equals(frame.at("/result/outcome/outcome").textValue()));
    }

    @Test
    @DisplayName("A non-cooperative agent can be closed after it ignores session cancellation")
    void close_agentIgnoresCancellation_releasesPromptWorker() throws Exception {
        String script = NEW_SESSION + PERMISSION + "?\n?\nhold\n";
        try (var subject = connection(script)) {
            FutureTask<Void> turn = awaitingPermission(subject);
            subject.cancel();
            assertThat(events.interrupted.await(5, TimeUnit.SECONDS)).isTrue();
            Path holding = workspace.resolve("holding");
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (Files.notExists(holding) && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertThat(holding).exists();
            subject.close();
            assertThatThrownBy(() -> turn.get(5, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(IOException.class);
        }
    }

    @Test
    @DisplayName("Process exit dismisses an outstanding permission without a user decision")
    void prompt_disconnectDuringApproval_interruptsApprovalAndFails() throws Exception {
        try (var subject = connection(NEW_SESSION + PERMISSION + "disconnect\n")) {
            FutureTask<Void> turn = awaitingPermission(subject);
            Files.createFile(workspace.resolve("disconnect"));
            assertThatThrownBy(() -> turn.get(5, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(IOException.class);
            assertThat(events.interrupted.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(events.order).containsExactly("PENDING", "AWAITING_APPROVAL");
        }
    }

    private FutureTask<Void> awaitingPermission(AcpConnection subject) throws IOException, InterruptedException {
        subject.open(workspace, null, events);
        events.waitForInterrupt = true;
        var turn = new FutureTask<Void>(() -> {
            subject.prompt("run", events);
            return null;
        });
        Thread.startVirtualThread(turn);
        assertThat(events.waiting.await(5, TimeUnit.SECONDS)).isTrue();
        return turn;
    }

    private AcpConnection connection(String script) throws Exception {
        return new AcpConnection(AcpScript.installation(workspace, script), emptyMap());
    }

    private List<JsonNode> requests() throws IOException {
        return Files.readAllLines(workspace.resolve("requests")).stream()
                .map(line -> JsonCodec.standard().read(line, JsonNode.class)).toList();
    }

    private static final class Events implements AgentEvents {
        private final List<String> order = new ArrayList<>();
        private final List<AgentActivity> activities = new ArrayList<>();
        private final CountDownLatch waiting = new CountDownLatch(1);
        private final CountDownLatch interrupted = new CountDownLatch(1);
        private boolean accept;
        private boolean waitForInterrupt;
        private String action;

        @Override
        public void text(String delta) {
            order.add(delta);
        }

        @Override
        public void activity(AgentActivity update) {
            activities.add(update);
            order.add(update.status());
        }

        @Override
        public boolean approve(String title, String action) {
            this.action = action;
            waiting.countDown();
            if (waitForInterrupt) {
                try {
                    new CountDownLatch(1).await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    interrupted.countDown();
                }
            }
            return accept;
        }

        @Override
        public boolean cancelled() {
            return false;
        }
    }
}
