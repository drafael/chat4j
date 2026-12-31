package com.github.drafael.chat4j.chat.agent.external;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import org.apache.commons.lang3.StringUtils;

import static java.util.Collections.emptyList;
import static java.util.Collections.emptyMap;

/**
 * ACP v1 over stdio for OpenCode, Copilot CLI and Gemini CLI. One serial request at a time, with
 * interleaved agent notifications and permission requests. Authentication, files, terminals and
 * MCP servers belong to the agent. Never replay a prompt or rebuild an unavailable session.
 */
public final class AcpConnection implements AgentConnection {
    private static final int PROTOCOL_VERSION = 1;
    private final AgentProcess process;
    private final Object promptOrder = new Object();
    private int nextRequestId;
    private String sessionId;
    private volatile AcpActivity activeTurn;

    public AcpConnection(AgentInstallation agent, Map<String, String> environment) {
        process = new AgentProcess(agent, environment);
    }

    @Override
    public String open(Path workspace, String previousSessionId, AgentEvents events) throws IOException {
        checkCancelled(events);
        Path directory = workspace.toAbsolutePath();
        process.start(directory);
        var capabilities = Map.of("protocolVersion", PROTOCOL_VERSION, "clientCapabilities", emptyMap());
        JsonNode init = request("initialize", capabilities, null);
        if (!init.path("protocolVersion").isInt() || init.get("protocolVersion").intValue() != PROTOCOL_VERSION) {
            throw new SetupException("The installed agent does not support ACP version 1.");
        }
        checkCancelled(events);
        String cwd = directory.toString();
        if (previousSessionId == null) {
            JsonNode session = request("session/new", Map.of("cwd", cwd, "mcpServers", emptyList()), null);
            sessionId = session.path("sessionId").textValue();
            if (StringUtils.isBlank(sessionId)) {
                throw new IOException("The agent did not return a session ID.");
            }
        } else {
            if (previousSessionId.isBlank() || !init.path("agentCapabilities").path("loadSession").booleanValue()) {
                throw new SetupException("This agent cannot resume the session. Start a new conversation.");
            }
            var params = Map.of("sessionId", previousSessionId, "cwd", cwd, "mcpServers", emptyList());
            request("session/load", params, null);
            sessionId = previousSessionId;
        }
        return sessionId;
    }

    @Override
    public void prompt(String text, AgentEvents events) throws IOException {
        var turn = new AcpActivity(events);
        activeTurn = turn;
        try {
            var prompt = List.of(Map.of("type", "text", "text", text));
            JsonNode result = request("session/prompt", Map.of("sessionId", sessionId, "prompt", prompt), turn);
            String stopReason = result.path("stopReason").asText();
            if (turn.cancelled() || "cancelled".equals(stopReason)) {
                throw new CancellationException("Agent turn cancelled.");
            }
            switch (stopReason) {
                case "end_turn" -> { }
                case "refusal" -> throw new IOException("The agent refused the request.");
                case "max_tokens", "max_turn_requests" -> throw new IOException("The agent reached its turn limit.");
                default -> throw new IOException("The agent did not confirm completion of the turn.");
            }
        } finally {
            activeTurn = null;
        }
    }

    private static void checkCancelled(AgentEvents events) {
        if (events.cancelled()) {
            throw new CancellationException("Agent request cancelled.");
        }
    }

    private JsonNode request(String method, Map<String, ?> params, AcpActivity turn) throws IOException {
        int id = ++nextRequestId;
        var message = Map.of("jsonrpc", "2.0", "method", method, "id", id, "params", params);
        synchronized (promptOrder) {
            if (turn != null && turn.cancelled()) {
                throw new CancellationException("Agent turn cancelled.");
            }
            process.send(message);
        }
        while (true) {
            JsonNode frame = process.read();
            if (!"2.0".equals(frame.path("jsonrpc").textValue())) {
                throw new IOException("Invalid ACP message.");
            }
            if (frame.has("method")) {
                handleAgentMessage(frame, turn);
            } else if (!frame.path("id").isIntegralNumber()) {
                throw new IOException("Missing or invalid ACP response ID.");
            } else if (frame.get("id").longValue() == id) {
                if (frame.hasNonNull("error")) {
                    throw requestError(frame.path("error"), method);
                }
                if (!frame.has("result")) {
                    throw new IOException("Missing ACP response.");
                }
                return frame.path("result");
            }
        }
    }

    private IOException requestError(JsonNode error, String method) {
        if (error.path("code").intValue() == -32000) {
            return new SetupException("Agent authentication required. Sign in with the agent CLI and retry.");
        }
        if ("session/prompt".equals(method)) {
            return new IOException("The agent could not complete the prompt.");
        }
        return new SetupException(switch (method) {
            case "initialize" -> "This installation did not accept ACP initialization.";
            case "session/load" -> "The agent could not resume this session. Start a new conversation.";
            default -> "The agent could not start a session in this workspace.";
        });
    }

    private void handleAgentMessage(JsonNode frame, AcpActivity turn) throws IOException {
        String method = frame.path("method").asText();
        JsonNode params = frame.path("params");
        // session/load replays old updates before its response. Local history is already present.
        boolean current = turn != null && sessionId.equals(params.path("sessionId").textValue()) && !turn.cancelled();
        if (!frame.hasNonNull("id")) {
            if (current && "session/update".equals(method)) {
                turn.update(params.path("update"));
            }
            return;
        }
        JsonNode id = frame.path("id");
        if ("session/request_permission".equals(method)) {
            Map<String, String> outcome = current ? turn.permission(params, process) : Map.of("outcome", "cancelled");
            process.send(Map.of("jsonrpc", "2.0", "id", id, "result", Map.of("outcome", outcome)));
            if (current) {
                turn.permissionSent(params);
            }
        } else {
            var error = Map.of("code", -32601, "message", "Method not found");
            process.send(Map.of("jsonrpc", "2.0", "id", id, "error", error));
        }
    }

    @Override
    public void cancel() {
        AcpActivity turn = activeTurn;
        if (turn == null || !turn.cancel()) {
            return;
        }
        process.cancelApproval();
        Thread.ofVirtual().name("chat4j-acp-cancel").start(() -> {
            // A delayed notification must not cancel the next prompt on this same session.
            try {
                synchronized (promptOrder) {
                    if (activeTurn == turn) {
                        var params = Map.of("sessionId", sessionId);
                        process.send(Map.of("jsonrpc", "2.0", "method", "session/cancel", "params", params));
                    }
                }
            } catch (IOException e) {
                process.close();
            }
        });
    }

    @Override
    public void close() {
        process.close();
    }
}
