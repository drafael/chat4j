package com.github.drafael.chat4j.chat.agent.external;

import static java.util.Collections.emptyMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CancellationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CodexConnectionTest {
    private static final String INITIALIZE = """
            >{"/method":"initialize","/params/clientInfo/name":"chat4j"}
            {"id":@id,"result":{"userAgent":"fixture"}}
            >{"/method":"initialized"}
            """;
    private static final String OPEN = INITIALIZE + """
            >{"/method":"thread/start","/params/approvalsReviewer":"user"}
            {"id":@id,"result":{"thread":{"id":"t"}}}
            """;
    private static final String START = """
            >{"/method":"turn/start","/params/threadId":"t","/params/input":[{"type":"text","text":"first"}]}
            {"id":@id,"result":{"turn":{"id":"one","status":"inProgress"}}}
            """;
    private static final String COMPLETE = """
            {"method":"turn/completed","params":{"threadId":"t","turn":{"id":"one","status":"completed"}}}
            """;
    private final PiCodexFixture events = new PiCodexFixture();
    @TempDir Path workspace;

    @Test
    @DisplayName("A different returned session cannot silently replace the saved Codex conversation")
    void open_mismatchedSession_rejectsContinuation() throws Exception {
        var agent = PiCodexFixture.script(workspace, "codex", INITIALIZE + """
                >{"/method":"thread/resume","/params/threadId":"missing"}
                {"id":@id,"result":{"thread":{"id":"different"}}}
                """);
        try (var subject = new CodexConnection(agent, emptyMap())) {
            assertThatThrownBy(() -> subject.open(workspace, "missing", events)).isInstanceOf(IOException.class)
                    .hasMessageContaining("did not open the requested");
        }
    }

    @Test
    @DisplayName("A resumed thread skips replay and isolates text, completion and late events across two turns")
    void prompt_resumedThread_streamsOnlyCurrentMessagesOnce() throws Exception {
        var agent = PiCodexFixture.script(workspace, "codex", INITIALIZE + """
                >{"/method":"thread/resume","/params/threadId":"t","/params/excludeTurns":true}
                {"method":"item/agentMessage/delta","params":{"threadId":"t","turnId":"old","delta":"replay"}}
                {"id":@id,"result":{"thread":{"id":"t","turns":[{"items":[{"text":"history"}]}]}}}
                """ + START + """
                {"method":"turn/completed","params":{"threadId":"other","turn":{"id":"one","status":"failed"}}}
                {"method":"item/agentMessage/delta","params":{"threadId":"t","turnId":"one","itemId":"a","delta":"one"}}
                {"method":"item/completed","params":{"threadId":"t","turnId":"one","item":{"type":"agentMessage","id":"a","text":"one"}}}
                """ + COMPLETE + """
                >{"/method":"turn/start","/params/threadId":"t","/params/input/0/text":"second"}
                {"method":"item/agentMessage/delta","params":{"threadId":"t","turnId":"one","itemId":"a","delta":"stale"}}
                {"id":@id,"result":{"turn":{"id":"two"}}}
                {"method":"item/completed","params":{"threadId":"t","turnId":"two","item":{"type":"agentMessage","id":"a","text":"two"}}}
                {"method":"turn/completed","params":{"threadId":"t","turn":{"id":"two","status":"completed"}}}
                """);
        try (var subject = new CodexConnection(agent, emptyMap())) {
            assertThat(subject.open(workspace, "t", events)).isEqualTo("t");
            subject.prompt("first", events);
            subject.prompt("second", events);
        }
        assertThat(events.text).containsExactly("one", "two");
    }

    @Test
    @DisplayName("One-time command approval is scoped to the request and shell output remains live-only")
    void prompt_commandRequest_reviewsExactActionAndStreamsOutput() throws Exception {
        var agent = PiCodexFixture.script(workspace, "codex", OPEN + START + """
                {"method":"item/started","params":{"threadId":"t","turnId":"one","item":{"type":"commandExecution","id":"a","command":"echo secret"}}}
                {"id":7,"method":"item/commandExecution/requestApproval","params":{"threadId":"t","turnId":"one","itemId":"a","command":"echo secret","cwd":"/work"}}
                >{"/id":7,"/result/decision":"accept"}
                {"method":"item/commandExecution/outputDelta","params":{"threadId":"t","turnId":"one","itemId":"a","delta":"progress"}}
                {"method":"item/completed","params":{"threadId":"t","turnId":"one","item":{"type":"commandExecution","id":"a","command":"echo secret","status":"completed","aggregatedOutput":"secret","durationMs":21}}}
                """ + COMPLETE);
        events.allow = true;
        try (var subject = new CodexConnection(agent, emptyMap())) {
            subject.open(workspace, null, events);
            subject.prompt("first", events);
        }
        assertThat(events.approvals).containsExactly("Directory: /work\nCommand: echo secret");
        assertThat(events.updates).extracting(AgentActivity::title).containsOnly("Shell");
        assertThat(events.updates).extracting(AgentActivity::status).containsSubsequence("AWAITING_APPROVAL", "RUNNING", "COMPLETED");
        assertThat(events.updates).extracting(AgentActivity::detail).contains("echo secret\n\nprogress");
        assertThat(events.activities.get("a").detail()).isEqualTo("echo secret\n\nsecret");
        assertThat(events.activities.get("a").durationMs()).isEqualTo(21);
    }

    @Test
    @DisplayName("Declining a patch sends no grant, and broader or stale requests cannot open a decision dialog")
    void prompt_fileChangeAndUnsupportedPermissions_declinesByRequestId() throws Exception {
        var agent = PiCodexFixture.script(workspace, "codex", OPEN + START + """
                {"method":"item/started","params":{"threadId":"t","turnId":"one","item":{"type":"fileChange","id":"edit","changes":[{"path":"a.txt","kind":{"type":"update"},"diff":"+private"}]}}}
                {"id":"patch","method":"item/fileChange/requestApproval","params":{"threadId":"t","turnId":"one","itemId":"edit"}}
                >{"/id":"patch","/result/decision":"decline"}
                {"id":2,"method":"item/fileChange/requestApproval","params":{"threadId":"t","turnId":"one","itemId":"edit","grantRoot":"/"}}
                >{"/id":2,"/result/decision":"decline"}
                {"id":3,"method":"item/permissions/requestApproval","params":{"threadId":"t","turnId":"one","permissions":{"network":{"enabled":true}}}}
                >{"/id":3,"/result/permissions":{},"/result/scope":"turn"}
                {"id":4,"method":"item/commandExecution/requestApproval","params":{"threadId":"t","turnId":"old","itemId":"other","command":"stale"}}
                >{"/id":4,"/result/decision":"decline"}
                {"id":"network","method":"item/commandExecution/requestApproval","params":{"threadId":"t","turnId":"one","itemId":"net","command":"run","networkApprovalContext":{"host":"example.invalid"}}}
                >{"/id":"network","/result/decision":"decline"}
                {"id":"grant","method":"item/commandExecution/requestApproval","params":{"threadId":"t","turnId":"one","itemId":"grant","command":"run","availableDecisions":["acceptForSession","decline"]}}
                >{"/id":"grant","/result/decision":"decline"}
                {"id":5,"method":"unknown/request","params":{}}
                >{"/id":5,"/error/code":-32601}
                """ + COMPLETE);
        try (var subject = new CodexConnection(agent, emptyMap())) {
            subject.open(workspace, null, events);
            subject.prompt("first", events);
        }
        assertThat(events.approvals).containsExactly("update a.txt\n+private");
        assertThat(events.activities.get("edit").status()).isEqualTo("SKIPPED");
    }

    @Test
    @DisplayName("A command's display string cannot substitute for a missing file approval diff")
    void prompt_fileApprovalForShellItem_deniesEvenWithApprovalEnabled() throws Exception {
        var agent = PiCodexFixture.script(workspace, "codex", OPEN + START + """
                {"method":"item/started","params":{"threadId":"t","turnId":"one","item":{"type":"commandExecution","id":"a","command":"echo hello"}}}
                {"id":8,"method":"item/fileChange/requestApproval","params":{"threadId":"t","turnId":"one","itemId":"a"}}
                >{"/id":8,"/result/decision":"decline"}
                """ + COMPLETE);
        events.allow = true;
        try (var subject = new CodexConnection(agent, emptyMap())) {
            subject.open(workspace, null, events);
            subject.prompt("first", events);
        }
        assertThat(events.approvals).isEmpty();
    }

    @Test
    @DisplayName("Stop interrupts the exact active Codex turn and waits for its terminal status")
    void cancel_activeTurn_sendsInterrupt() throws Exception {
        var agent = PiCodexFixture.script(workspace, "codex", OPEN + START + """
                {"method":"item/agentMessage/delta","params":{"threadId":"t","turnId":"one","itemId":"a","delta":"hello"}}
                >{"/method":"turn/interrupt","/params/threadId":"t","/params/turnId":"one"}
                {"id":@id,"result":{}}
                {"method":"turn/completed","params":{"threadId":"t","turn":{"id":"one","status":"interrupted"}}}
                """);
        try (var subject = new CodexConnection(agent, emptyMap())) {
            subject.open(workspace, null, events);
            events.onText = subject::cancel;
            assertThatThrownBy(() -> subject.prompt("first", events)).isInstanceOf(CancellationException.class);
        }
    }

    @Test
    @DisplayName("A failed Codex turn is never retried and its error payload is not exposed")
    void prompt_failedTurn_throwsSanitizedFailure() throws Exception {
        var agent = PiCodexFixture.script(workspace, "codex", OPEN + START + """
                {"method":"turn/completed","params":{"threadId":"t","turn":{"id":"one","status":"failed","error":{"message":"secret"}}}}
                """);
        try (var subject = new CodexConnection(agent, emptyMap())) {
            subject.open(workspace, null, events);
            assertThatThrownBy(() -> subject.prompt("first", events)).isInstanceOf(IOException.class)
                    .hasMessage("Codex could not complete the turn.");
        }
    }
}
