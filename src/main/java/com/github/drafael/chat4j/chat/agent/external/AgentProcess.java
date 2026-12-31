package com.github.drafael.chat4j.chat.agent.external;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.drafael.chat4j.json.JsonCodec;
import com.github.drafael.chat4j.provider.support.ProcessCommandSupport;
import com.github.drafael.chat4j.provider.support.ProcessHandleSupport;
import java.io.BufferedReader;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.SequencedSet;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * Single-reader UTF-8 JSONL transport shared by ACP, Pi and Codex. Only the supplied environment
 * crosses the process boundary. ACP SDK 0.84's stdio transport stops its private root process,
 * but a launcher can leave another process holding the pipes open.
 */
final class AgentProcess implements AutoCloseable {
    private static final long STOP_GRACE_NANOS = TimeUnit.MILLISECONDS.toNanos(350);
    private final AgentInstallation agent;
    private final Map<String, String> environment;
    private final SequencedSet<ProcessHandle> descendants = new LinkedHashSet<>();
    private BufferedReader reader;
    private volatile Process process;
    private volatile boolean closed;
    private volatile FutureTask<Boolean> pendingApproval;

    AgentProcess(AgentInstallation agent, Map<String, String> environment) {
        this.agent = agent;
        this.environment = Map.copyOf(environment);
    }

    synchronized void start(Path workspace) throws IOException {
        if (closed || process != null) {
            throw new IOException("Agent process cannot be reopened.");
        }
        if (!ProcessCommandSupport.isDirectExecutable(agent.executable())) {
            throw new IOException("Select a directly executable agent, not a shell wrapper.");
        }
        var command = new ArrayList<String>();
        command.add(agent.executable().toString());
        command.addAll(agent.arguments());
        var builder = new ProcessBuilder(command)
                .directory(workspace.toFile())
                .redirectError(ProcessBuilder.Redirect.DISCARD);
        ProcessCommandSupport.applyEnvironment(builder, environment);
        try {
            Process child = builder.start();
            reader = child.inputReader(StandardCharsets.UTF_8);
            process = child;
            Thread.ofVirtual().name("chat4j-agent-descendants").start(this::trackDescendants);
        } catch (IOException e) {
            throw new IOException("Could not launch the installed agent.");
        }
    }

    void send(Object message) throws IOException {
        Process current = started();
        if (!current.isAlive()) {
            throw new EOFException("The agent disconnected unexpectedly.");
        }
        OutputStream output = current.getOutputStream();
        try {
            byte[] bytes = JsonCodec.standard().writeBytes(message);
            synchronized (output) {
                output.write(bytes);
                output.write('\n');
                output.flush();
            }
        } catch (JsonCodec.JsonCodecException | IOException e) {
            throw new IOException("Could not send a message to the agent.");
        }
    }

    JsonNode read() throws IOException {
        started();
        String line = reader.readLine();
        if (line == null) {
            throw new EOFException("The agent disconnected unexpectedly.");
        }
        try {
            JsonNode message = JsonCodec.standard().read(line, JsonNode.class);
            if (message.isObject()) {
                return message;
            }
        } catch (JsonCodec.JsonCodecException ignored) {
            // Parser diagnostics can contain private protocol data.
        }
        throw new IOException("Invalid message from the agent.");
    }

    /** A disconnected agent cannot use an outstanding decision, even if its dialog is still open. */
    boolean approve(AgentEvents events, String title, String action) {
        var request = new FutureTask<>(() -> events.approve(title, action));
        pendingApproval = request;
        try {
            if (closed || !process.isAlive() || events.cancelled()) {
                return false;
            }
            Thread.ofVirtual().name("chat4j-agent-approval").start(request);
            return request.get() && !closed && process.isAlive() && !events.cancelled();
        } catch (InterruptedException e) {
            request.cancel(true);
            Thread.currentThread().interrupt();
            return false;
        } catch (CancellationException | ExecutionException e) {
            return false;
        } finally {
            pendingApproval = null;
        }
    }

    void cancelApproval() {
        FutureTask<Boolean> request = pendingApproval;
        if (request != null) {
            request.cancel(true);
        }
    }

    private Process started() throws IOException {
        Process current = process;
        if (current == null || closed) {
            throw new IOException("Agent process is not connected.");
        }
        return current;
    }

    // A wrapper can exit first, leaving a server holding stdout open and no longer discoverable via descendants().
    private void trackDescendants() {
        try {
            while (!closed && !process.waitFor(200, TimeUnit.MILLISECONDS)) {
                synchronized (this) {
                    descendants.removeIf(handle -> !handle.isAlive());
                    process.descendants().forEach(descendants::add);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            cancelApproval();
            synchronized (this) {
                if (!closed) {
                    stopTree();
                }
            }
        }
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        cancelApproval();
        if (process != null) {
            stopTree();
            try {
                process.getInputStream().close();
                process.getOutputStream().close();
            } catch (IOException ignored) {
                // The process may already have closed its pipes.
            }
        }
    }

    private void stopTree() {
        process.descendants().forEach(descendants::add);
        // Process.destroy() may try to close a pipe while another thread is blocked writing to it.
        descendants.reversed().forEach(ProcessHandle::destroy);
        ProcessHandle root = process.toHandle();
        root.destroy();
        awaitExit(root);
        descendants.reversed().stream().filter(ProcessHandleSupport::isRunning).forEach(ProcessHandle::destroyForcibly);
        if (root.isAlive()) {
            root.destroyForcibly();
        }
        awaitExit(root);
    }

    private void awaitExit(ProcessHandle root) {
        long deadline = System.nanoTime() + STOP_GRACE_NANOS;
        while (!Thread.currentThread().isInterrupted() && System.nanoTime() < deadline) {
            if (!root.isAlive() && descendants.stream().noneMatch(ProcessHandleSupport::isRunning)) {
                return;
            }
            // Include children started while the launcher was processing its termination signal.
            root.descendants().forEach(descendants::add);
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
        }
    }
}
