package com.github.drafael.chat4j.chat.agent.external;

import com.github.drafael.chat4j.provider.support.ProcessHandleSupport;
import java.io.EOFException;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static java.util.Collections.emptyMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AgentProcessTest {
    @TempDir
    Path workspace;

    @Test
    @DisplayName("The agent receives only the selected environment and stderr cannot corrupt JSONL")
    void start_filteredEnvironment_isolatesTheChild() throws Exception {
        var installation = AcpScript.installation(workspace, "environment\n");
        try (var subject = new AgentProcess(installation, Map.of("TEST_MARKER", "present"))) {
            assertThatThrownBy(subject::read).isInstanceOf(IOException.class);
            subject.start(workspace);

            assertThat(subject.read().path("filtered").booleanValue()).isTrue();
            assertThatThrownBy(subject::read).isInstanceOf(EOFException.class);
        }
    }

    @Test
    @DisplayName("A blocked reader cannot prevent a write, forced shutdown or descendant cleanup")
    void close_agentIgnoresStopAndChildInheritsPipes_unblocksReadAndStopsBoth() throws Exception {
        var installation = AcpScript.installation(workspace, "spawn\n?\n{\"received\":true}\nhold\n");
        try (var subject = new AgentProcess(installation, emptyMap())) {
            subject.start(workspace);
            long pid = subject.read().path("pid").longValue();
            var child = ProcessHandle.of(pid).orElseThrow();
            var response = new FutureTask<>(subject::read);
            Thread.startVirtualThread(response);
            subject.send(Map.of("method", "cancel"));
            assertThat(response.get(5, TimeUnit.SECONDS).path("received").booleanValue()).isTrue();

            var pending = new FutureTask<>(subject::read);
            Thread.startVirtualThread(pending);
            subject.close();

            assertThatThrownBy(() -> pending.get(5, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(IOException.class);
            assertThat(ProcessHandleSupport.isRunning(child)).isFalse();
            assertThatThrownBy(() -> subject.start(workspace)).isInstanceOf(IOException.class);
        }
    }
}
