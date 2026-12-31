package com.github.drafael.chat4j.chat.agent.external;

import static java.util.Collections.emptyMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.github.drafael.chat4j.chat.agent.AgentToolResultLimiter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CancellationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PiConnectionTest {
    private static final String OPEN = """
            >{"/type":"get_state"}
            {"id":@id,"type":"response","command":"get_state","success":true,"data":{"sessionId":"pi-1"}}
            """;
    private static final String PROMPT = """
            >{"/type":"prompt","/message":"first"}
            {"id":@id,"type":"response","command":"prompt","success":true,"data":{"disposition":"started"}}
            """;
    private final PiCodexFixture events = new PiCodexFixture();
    @TempDir Path workspace;

    @Test
    @DisplayName("A different returned session cannot silently replace the saved Pi conversation")
    void open_mismatchedSession_rejectsContinuation() throws Exception {
        var agent = PiCodexFixture.script(workspace, "pi", OPEN);
        try (var subject = new PiConnection(agent, emptyMap())) {
            assertThatThrownBy(() -> subject.open(workspace, "pi-2", events)).isInstanceOf(IOException.class)
                    .hasMessageContaining("did not open the requested");
        }
    }

    @Test
    @DisplayName("A resumed Pi session waits through a retry and accepts another prompt without replaying history")
    void prompt_retryThenHandledCommand_completesEachTurnOnce() throws Exception {
        var agent = PiCodexFixture.script(workspace, "pi", OPEN + PROMPT + """
                {"type":"message_end","message":{"role":"assistant","stopReason":"error","errorMessage":"private"}}
                {"type":"agent_end","willRetry":true}
                {"type":"message_update","assistantMessageEvent":{"type":"text_delta","delta":"answer"}}
                {"type":"message_end","message":{"role":"assistant","stopReason":"stop","content":[{"type":"text","text":"answer"}]}}
                {"type":"agent_settled","aborted":false}
                >{"/type":"prompt","/message":"second"}
                {"id":@id,"type":"response","command":"prompt","success":true,"data":{"disposition":"handled"}}
                """);
        try (var subject = new PiConnection(agent, emptyMap())) {
            assertThat(subject.open(workspace, "pi-1", events)).isEqualTo("pi-1");
            subject.prompt("first", events);
            assertThat(events.text).containsExactly("answer");
            subject.prompt("second", events);
        }
        assertThat(Files.readAllLines(workspace.resolve("arguments"))).containsExactly("--session", "pi-1");
        assertThat(events.text).containsExactly("answer");
    }

    @ParameterizedTest
    @ValueSource(strings = {"../private", "history.jsonl", "C:\\temp\\history", "--resume"})
    @DisplayName("A transcript cannot turn a session ID into a Pi file or option")
    void open_invalidSessionId_rejectsBeforeLaunch(String id) throws Exception {
        var agent = PiCodexFixture.script(workspace, "pi", OPEN);
        try (var subject = new PiConnection(agent, emptyMap())) {
            assertThatThrownBy(() -> subject.open(workspace, id, events)).isInstanceOf(IOException.class);
        }
        assertThat(workspace.resolve("arguments")).doesNotExist();
    }

    @Test
    @DisplayName("Code Mode reconciles parallel provisional IDs, retains a caught error and keeps source out of titles")
    void prompt_codeModeSnapshots_reconcilesChildrenAcrossIdChangeAndReordering() throws Exception {
        var agent = PiCodexFixture.script(workspace, "pi", OPEN + PROMPT + """
                {"type":"tool_execution_start","toolCallId":"p","toolName":"codemode","args":{"code":"secret()"}}
                {"type":"tool_execution_update","toolCallId":"p","toolName":"codemode","partialResult":{"details":{"calls":[{"id":"p/?","name":"read","status":"running"},{"id":"p/?","name":"read","status":"running"}]}}}
                {"type":"tool_execution_update","toolCallId":"p","toolName":"codemode","partialResult":{"details":{"calls":[{"id":"a","name":"read","status":"error","error":"denied"},{"id":"b","name":"read","status":"ok"}]}}}
                {"type":"tool_execution_end","toolCallId":"p","toolName":"codemode","isError":false,"durationMs":25,"result":{"content":[{"type":"text","text":"script output"}],"details":{"fullOutputPath":"never-open","calls":[{"id":"b","name":"read","status":"ok"},{"id":"a","name":"read","status":"error","error":"denied","durationMs":4.2}]}}}
                {"type":"agent_settled"}
                """);
        try (var subject = new PiConnection(agent, emptyMap())) {
            subject.open(workspace, null, events);
            subject.prompt("first", events);
        }
        assertThat(events.activities).hasSize(3);
        var parent = events.activities.get("p");
        assertThat(parent.title()).isEqualTo("Code Mode");
        assertThat(parent.status()).isEqualTo("COMPLETED");
        assertThat(parent.durationMs()).isEqualTo(25);
        assertThat(parent.detail()).isEqualTo("JavaScript\nsecret()\n\nOutput\nscript output");
        var children = events.activities.values().stream().filter(a -> "p".equals(a.parentId())).toList();
        assertThat(children).extracting(AgentActivity::status).containsExactlyInAnyOrder("FAILED", "COMPLETED");
        assertThat(children).filteredOn(a -> a.status().equals("FAILED")).singleElement().satisfies(child -> {
            assertThat(child.detail()).isEqualTo("denied");
            assertThat(child.durationMs()).isEqualTo(4);
        });
    }

    @Test
    @DisplayName("Missing call details never cause source parsing, and oversized script output stays bounded")
    void prompt_codeModeWithoutDetails_keepsOnlyTruncatedParent() throws Exception {
        String output = "x".repeat(AgentToolResultLimiter.MAX_BYTES);
        var agent = PiCodexFixture.script(workspace, "pi", OPEN + PROMPT + """
                {"type":"tool_execution_start","toolCallId":"p","toolName":"codemode","args":{"code":"tools.read()"}}
                {"type":"tool_execution_end","toolCallId":"p","toolName":"codemode","result":{"content":[{"type":"text","text":"%s"}]}}
                {"type":"agent_settled"}
                """.formatted(output));
        try (var subject = new PiConnection(agent, emptyMap())) {
            subject.open(workspace, null, events);
            subject.prompt("first", events);
        }
        assertThat(events.activities).containsOnlyKeys("p");
        assertThat(events.activities.get("p").detail()).startsWith("JavaScript\ntools.read()\n\nOutput\n")
                .contains("[truncated");
    }

    @Test
    @DisplayName("Pi confirms only a supported dialog and cancels free-form input")
    void prompt_extensionDialogs_repliesUsingOriginalRequestIds() throws Exception {
        var agent = PiCodexFixture.script(workspace, "pi", OPEN + PROMPT + """
                {"type":"extension_ui_request","method":"confirm","id":"a","title":"Allow?","message":"do work"}
                >{"/type":"extension_ui_response","/id":"a","/confirmed":true}
                {"type":"extension_ui_request","method":"input","id":"b","title":"Free form"}
                >{"/type":"extension_ui_response","/id":"b","/cancelled":true}
                {"type":"agent_settled"}
                """);
        events.allow = true;
        try (var subject = new PiConnection(agent, emptyMap())) {
            subject.open(workspace, null, events);
            subject.prompt("first", events);
        }
        assertThat(events.approvals).containsExactly("Allow?\ndo work");
    }

    @Test
    @DisplayName("Pi cancellation sends abort and waits for settlement")
    void cancel_activeTurn_aborts() throws Exception {
        var agent = PiCodexFixture.script(workspace, "pi", OPEN + PROMPT + """
                {"type":"message_update","assistantMessageEvent":{"type":"text_delta","delta":"start"}}
                >{"/type":"abort"}
                {"type":"agent_settled","aborted":true}
                """);
        try (var subject = new PiConnection(agent, emptyMap())) {
            subject.open(workspace, null, events);
            events.onText = subject::cancel;
            assertThatThrownBy(() -> subject.prompt("first", events)).isInstanceOf(CancellationException.class);
        }
    }

    @Test
    @DisplayName("A final provider failure is not reported as a successful Pi turn")
    void prompt_finalError_throwsWithoutProviderPayload() throws Exception {
        var agent = PiCodexFixture.script(workspace, "pi", OPEN + PROMPT + """
                {"type":"message_end","message":{"role":"assistant","stopReason":"error","errorMessage":"private"}}
                {"type":"agent_settled"}
                """);
        try (var subject = new PiConnection(agent, emptyMap())) {
            subject.open(workspace, null, events);
            assertThatThrownBy(() -> subject.prompt("first", events)).isInstanceOf(IOException.class)
                    .hasMessage("Pi could not complete the turn.");
        }
    }
}
