package com.github.drafael.chat4j.chat;

import com.github.drafael.chat4j.chat.agent.external.AcpConnection;
import com.github.drafael.chat4j.chat.agent.external.AgentActivity;
import com.github.drafael.chat4j.chat.agent.external.AgentConnection;
import com.github.drafael.chat4j.chat.agent.external.AgentDiscovery;
import com.github.drafael.chat4j.chat.agent.external.AgentEvents;
import com.github.drafael.chat4j.chat.agent.external.AgentInstallation;
import com.github.drafael.chat4j.chat.agent.external.CodexConnection;
import com.github.drafael.chat4j.chat.agent.external.PiConnection;
import com.github.drafael.chat4j.persistence.conversation.ConversationRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;

/** Conversation lifetime is longer than a turn. Never retry a prompt after losing a pipe. */
final class AgentSessions {
    private final ConversationRepository repository;
    private final Function<AgentInstallation, AgentConnection> connect;
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, String> bindings = new ConcurrentHashMap<>();
    private volatile boolean stopped;

    AgentSessions(ConversationRepository repository, Function<AgentInstallation, AgentConnection> connect) {
        this.repository = repository;
        this.connect = connect;
    }

    static AgentConnection connect(AgentInstallation installation) {
        Map<String, String> environment = AgentDiscovery.environment();
        return switch (installation.id()) {
            case "pi" -> new PiConnection(installation, environment);
            case "codex" -> new CodexConnection(installation, environment);
            case "opencode", "copilot", "gemini", "claude" -> new AcpConnection(installation, environment);
            default -> throw new IllegalArgumentException("Unsupported agent.");
        };
    }

    // Initialize before accepting the draft. Replayed history is already in Chat4J.
    void prepare(UUID id, ExecutionTarget.Agent target, BooleanSupplier cancelled) throws Exception {
        if (!Files.isDirectory(target.workspace()) || !Files.isExecutable(target.installation().executable())) {
            throw new IOException("Check the workspace and installed agent in Settings → Agents.");
        }
        if (AgentDiscovery.isWorkspaceLocal(target.installation(), target.workspace())) {
            throw new IOException("Select an agent executable outside this workspace.");
        }
        if (stopped || cancelled.getAsBoolean()) {
            throw new CancellationException();
        }
        Session existing = sessions.get(id);
        if (existing != null && existing.stopping) {
            throw new IOException("The previous task is still stopping. Wait before sending another task.");
        }
        if (existing != null && existing.target.installation().equals(target.installation())
                && existing.target.workspace().equals(target.workspace()) && existing.reference != null) {
            return;
        }
        if (existing != null) {
            discard(id, existing);
        }
        Session session = new Session(target, connect.apply(target.installation()));
        sessions.put(id, session);
        boolean ready = false;
        try {
            if (stopped || cancelled.getAsBoolean()) {
                throw new CancellationException();
            }
            String previous = bindings.getOrDefault(id, target.sessionId());
            var opening = CompletableFuture.supplyAsync(() -> {
                try {
                    return session.connection.open(target.workspace(), previous, new AgentEvents() {
                        @Override public void text(String delta) {}
                        @Override public void activity(AgentActivity update) {}
                        @Override public boolean approve(String title, String action) { return false; }
                        @Override public boolean cancelled() { return stopped || cancelled.getAsBoolean(); }
                    });
                } catch (AgentConnection.SetupException e) {
                    throw new CompletionException(e);
                } catch (Exception e) {
                    throw new IllegalStateException("Agent initialization failed.");
                }
            }, Thread::startVirtualThread);
            String reference = opening.get(45, TimeUnit.SECONDS);
            if (reference == null || reference.isBlank() || previous != null && !previous.equals(reference)) {
                throw new IOException("Could not resume this agent session. Start a new conversation.");
            }
            if (stopped || cancelled.getAsBoolean() || sessions.get(id) != session) {
                throw new CancellationException();
            }
            session.reference = reference;
            ready = true;
        } catch (ExecutionException | TimeoutException e) {
            if (e.getCause() instanceof AgentConnection.SetupException setup) {
                throw setup;
            }
            throw new IOException("Agent unavailable. Check its installation, sign in with its CLI and retry. "
                    + "If this session no longer exists, start a new conversation.");
        } finally {
            if (!ready) {
                discard(id, session);
            }
        }
    }

    void prompt(UUID id, String text, AgentEvents events, Consumer<AutoCloseable> register) throws Exception {
        Session session = sessions.get(id);
        if (session == null || session.reference == null) {
            throw new IOException("The agent session closed before the task started.");
        }
        register.accept(() -> {
            session.stopping = true;
            session.connection.cancel();
            // Cancellation is a protocol exchange. Give the agent time to reply before killing a stuck child.
            CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS, Thread::startVirtualThread)
                    .execute(() -> discard(id, session));
        });
        try {
            if (events.cancelled()) {
                throw new CancellationException();
            }
            // Commit the binding before any operation with side effects.
            if (!bindings.containsKey(id)) {
                repository.bindAgentSession(id, session.target.installation().id(), session.reference);
                bindings.put(id, session.reference);
            }
            if (!events.cancelled() && sessions.get(id) == session) {
                session.connection.prompt(text, events);
            }
            if (session.stopping) {
                discard(id, session);
            }
        } catch (SQLException e) {
            discard(id, session);
            throw new IOException("Could not save the agent session. No task was sent.");
        } catch (Exception e) {
            discard(id, session);
            throw new IOException("Agent interrupted. Check the workspace before sending another task.");
        }
    }

    private void discard(UUID id, Session session) {
        session.connection.close();
        sessions.remove(id, session);
    }

    void remove(UUID id) {
        bindings.remove(id);
        Session session = sessions.remove(id);
        if (session != null) {
            Thread.startVirtualThread(session.connection::close);
        }
    }

    void close() {
        stopped = true;
        sessions.forEach(this::discard);
        bindings.clear();
    }

    private static final class Session {
        final ExecutionTarget.Agent target;
        final AgentConnection connection;
        volatile String reference;
        volatile boolean stopping;

        Session(ExecutionTarget.Agent target, AgentConnection connection) {
            this.target = target;
            this.connection = connection;
        }
    }
}
