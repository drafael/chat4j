package com.github.drafael.chat4j.chat.agent.external;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.drafael.chat4j.chat.agent.AgentToolResultLimiter;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.commons.lang3.StringUtils;

import static java.util.Collections.emptyMap;

/** Stateful Codex app-server v2 client. No exec fallback: a lost response may follow a write. */
public final class CodexConnection implements AgentConnection {
    private final AgentProcess process;
    private String threadId;
    private int sequence;
    private volatile Turn active;

    public CodexConnection(AgentInstallation agent, Map<String, String> environment) {
        process = new AgentProcess(agent, environment);
    }

    @Override
    public String open(Path workspace, String previousSessionId, AgentEvents events) throws IOException {
        if (events.cancelled()) {
            throw new CancellationException();
        }
        process.start(workspace);
        request("initialize", Map.of("clientInfo", Map.of("name", "chat4j", "title", "Chat4J", "version", "1.0")));
        process.send(Map.of("method", "initialized", "params", emptyMap()));
        var params = new HashMap<String, Object>();
        params.put("cwd", workspace.toAbsolutePath().toString());
        params.put("approvalsReviewer", "user");
        if (previousSessionId != null) {
            params.put("threadId", previousSessionId);
            params.put("excludeTurns", true);
        }
        JsonNode result = request(previousSessionId == null ? "thread/start" : "thread/resume", params);
        threadId = result.path("thread").path("id").asText("");
        if (threadId.isBlank() || previousSessionId != null && !previousSessionId.equals(threadId)) {
            throw new IOException("Codex did not open the requested thread.");
        }
        return threadId;
    }

    private JsonNode request(String method, Map<String, ?> params) throws IOException {
        int id = ++sequence;
        process.send(Map.of("id", id, "method", method, "params", params));
        while (true) {
            JsonNode frame = process.read();
            if (frame.hasNonNull("method")) {
                if (frame.hasNonNull("id")) {
                    // No active turn identity yet: never authorize requests during initialization or replay.
                    respond(frame, null);
                } else if (active != null && threadId.equals(frame.path("params").path("threadId").asText())) {
                    active.early.add(frame);
                }
            } else if (frame.path("id").isIntegralNumber() && frame.path("id").longValue() == id) {
                if (frame.hasNonNull("error") || !frame.path("result").isObject()) {
                    throw new IOException("Codex rejected the request.");
                }
                return frame.path("result");
            }
        }
    }

    @Override
    public void prompt(String text, AgentEvents events) throws IOException {
        var turn = new Turn(events);
        active = turn;
        try {
            if (turn.cancelled()) {
                throw new CancellationException();
            }
            var input = List.of(Map.of("type", "text", "text", text));
            JsonNode result = request("turn/start", Map.of("threadId", threadId, "input", input));
            turn.id = result.path("turn").path("id").asText("");
            if (turn.id.isBlank()) {
                throw new IOException("Codex did not identify the turn.");
            }
            if (turn.cancelled()) {
                turn.interrupt();
            }
            for (JsonNode frame : turn.early) {
                if (turn.update(frame)) {
                    return;
                }
            }
            turn.early.clear();
            while (!turn.update(process.read())) {
                // A turn/start reply or final assistant item alone is not settlement.
            }
        } finally {
            active = null;
        }
    }

    @Override
    public void cancel() {
        Turn turn = active;
        if (turn != null) {
            turn.interrupt();
        }
    }

    @Override
    public void close() {
        process.close();
    }

    private void respond(JsonNode frame, Turn turn) throws IOException {
        String method = frame.path("method").asText();
        JsonNode params = frame.path("params");
        Map<String, ?> result = switch (method) {
            case "item/commandExecution/requestApproval", "item/fileChange/requestApproval" -> {
                boolean command = method.equals("item/commandExecution/requestApproval");
                boolean approved = turn != null && turn.approve(params, command);
                yield Map.of("decision", approved ? "accept" : "decline");
            }
            case "item/permissions/requestApproval" -> Map.of("permissions", emptyMap(), "scope", "turn");
            case "mcpServer/elicitation/request" -> Map.of("action", "decline");
            case "item/tool/requestUserInput" -> Map.of("answers", emptyMap());
            default -> null;
        };
        if (result == null) {
            process.send(Map.of("id", frame.get("id"), "error", Map.of("code", -32601, "message", "Unsupported request")));
        } else {
            process.send(Map.of("id", frame.get("id"), "result", result));
        }
    }

    private final class Turn {
        private final AgentEvents events;
        private final List<JsonNode> early = new ArrayList<>();
        private final Set<String> streamed = new HashSet<>();
        private final Map<String, String> commands = new HashMap<>();
        private final Map<String, String> patches = new HashMap<>();
        private final Map<String, String> output = new HashMap<>();
        private final AtomicBoolean interruptSent = new AtomicBoolean();
        private volatile String id;
        private volatile boolean stopped;

        private Turn(AgentEvents events) {
            this.events = events;
        }

        private boolean cancelled() {
            return stopped || events.cancelled();
        }

        private void interrupt() {
            stopped = true;
            process.cancelApproval();
            if (StringUtils.isBlank(id) || !interruptSent.compareAndSet(false, true)) {
                return;
            }
            Thread.ofVirtual().name("chat4j-codex-interrupt").start(() -> {
                try {
                    Map<String, String> params = Map.of("threadId", threadId, "turnId", id);
                    process.send(Map.of("id", "interrupt-" + id, "method", "turn/interrupt", "params", params));
                } catch (IOException e) {
                    close();
                }
            });
        }

        private boolean update(JsonNode frame) throws IOException {
            String method = frame.path("method").asText("");
            JsonNode params = frame.path("params");
            boolean sameThread = threadId.equals(params.path("threadId").asText());
            boolean current = sameThread && id.equals(params.path("turnId").asText());
            if (frame.hasNonNull("id")) {
                if (!method.isBlank()) {
                    respond(frame, current ? this : null);
                }
                return false;
            }
            if ("turn/completed".equals(method) && sameThread && id.equals(params.path("turn").path("id").asText())) {
                String status = params.path("turn").path("status").asText();
                if (cancelled() || "interrupted".equals(status)) {
                    throw new CancellationException("Codex stopped the turn.");
                }
                if (!"completed".equals(status)) {
                    throw new IOException("Codex could not complete the turn.");
                }
                return true;
            }
            if (!current || cancelled()) {
                return false;
            }
            String itemId = params.path("itemId").asText("");
            switch (method) {
                case "item/agentMessage/delta" -> {
                    streamed.add(itemId);
                    events.text(params.path("delta").asText(""));
                }
                case "item/started", "item/completed" -> item(params.path("item"), "item/completed".equals(method));
                case "item/commandExecution/outputDelta", "item/fileChange/outputDelta", "item/plan/delta" -> {
                    String kind = switch (method) {
                        case "item/plan/delta" -> "plan";
                        case "item/fileChange/outputDelta" -> "edit";
                        default -> "shell";
                    };
                    String previous = output.getOrDefault(itemId, "");
                    String next = AgentToolResultLimiter.limit(previous + params.path("delta").asText(""));
                    if (!next.equals(previous)) {
                        output.put(itemId, next);
                        activity(itemId, kind, "RUNNING", detail(itemId), -1);
                    }
                }
                case "item/fileChange/patchUpdated" -> {
                    patches.put(itemId, patch(params));
                    activity(itemId, "edit", "RUNNING", detail(itemId), -1);
                }
                case "turn/plan/updated" -> plan(params);
            }
            return false;
        }

        private boolean approve(JsonNode params, boolean command) {
            String itemId = params.path("itemId").asText("");
            if (cancelled() || itemId.isBlank() || params.hasNonNull("grantRoot")
                    || params.hasNonNull("networkApprovalContext") || params.hasNonNull("additionalPermissions")
                    || !"command".equals(params.path("kind").asText("command"))) {
                return false;
            }
            if (params.hasNonNull("availableDecisions") && params.path("availableDecisions").valueStream()
                    .noneMatch(value -> "accept".equals(value.asText()))) {
                return false;
            }
            String kind = command ? "shell" : "edit";
            String action = command ? params.path("command").textValue() : patches.get(itemId);
            if (StringUtils.isBlank(action)) {
                return false;
            }
            if (command && params.hasNonNull("cwd")) {
                action = "Directory: " + params.path("cwd").asText() + "\nCommand: " + action;
            }
            activity(itemId, kind, "AWAITING_APPROVAL", action, -1);
            String title = command ? "Run Codex command?" : "Apply Codex changes?";
            boolean approved = process.approve(events, title, action);
            if (cancelled()) {
                activity(itemId, kind, "CANCELLED", action, -1);
                return false;
            }
            activity(itemId, kind, approved ? "PENDING" : "SKIPPED", action, -1);
            return approved;
        }

        private void item(JsonNode item, boolean done) {
            String itemId = item.path("id").asText("");
            String type = item.path("type").asText();
            if ("agentMessage".equals(type)) {
                if (done && streamed.add(itemId)) {
                    events.text(item.path("text").asText(""));
                }
                return;
            }
            String kind = switch (type) {
                case "commandExecution" -> commandKind(item.path("commandActions"));
                case "fileChange" -> "edit";
                case "plan" -> "plan";
                case "mcpToolCall" -> "mcp";
                case "collabAgentToolCall", "subAgentActivity" -> "agent";
                case "webSearch" -> "web";
                case "imageView" -> "read";
                case "dynamicToolCall", "imageGeneration" -> "tool";
                default -> null;
            };
            if (kind == null) {
                return;
            }
            String status = switch (item.path("status").asText()) {
                case "failed" -> "FAILED";
                case "declined" -> "SKIPPED";
                case "interrupted" -> "INTERRUPTED";
                default -> done ? "COMPLETED" : "RUNNING";
            };
            String detail = switch (type) {
                case "commandExecution" -> {
                    commands.put(itemId, item.path("command").asText(""));
                    if (item.hasNonNull("aggregatedOutput")) {
                        output.put(itemId, item.path("aggregatedOutput").asText());
                    }
                    String exit = item.path("exitCode").isIntegralNumber() ? "\nExit: " + item.path("exitCode").asInt() : "";
                    yield detail(itemId) + exit;
                }
                case "fileChange" -> {
                    patches.put(itemId, patch(item));
                    yield detail(itemId);
                }
                case "plan" -> item.path("text").asText("");
                case "mcpToolCall" -> item.path("server").asText() + " / " + item.path("tool").asText();
                case "collabAgentToolCall" -> item.path("tool").asText("");
                case "webSearch" -> item.path("query").asText("");
                case "imageView" -> item.path("path").asText("");
                default -> "";
            };
            activity(itemId, kind, status, detail, item.path("durationMs").asLong(-1));
            if (done) {
                commands.remove(itemId);
                patches.remove(itemId);
                output.remove(itemId);
            }
        }

        private String detail(String itemId) {
            String action = patches.getOrDefault(itemId, commands.getOrDefault(itemId, ""));
            String result = output.getOrDefault(itemId, "");
            return result.isEmpty() ? action : action.isEmpty() ? result : action + "\n\n" + result;
        }

        private void plan(JsonNode params) {
            var rows = new StringJoiner("\n");
            boolean completed = true;
            for (JsonNode step : params.path("plan")) {
                String status = step.path("status").asText();
                completed &= "completed".equals(status);
                rows.add(status + ": " + step.path("step").asText());
            }
            activity("turn-plan", "plan", completed ? "COMPLETED" : "RUNNING", rows.toString(), -1);
        }

        private void activity(String id, String kind, String status, String detail, long duration) {
            String title = "mcp".equals(kind) ? "MCP tool" : StringUtils.capitalize(kind);
            events.activity(new AgentActivity(id, null, kind, title, status, AgentToolResultLimiter.limit(detail), duration));
        }
    }

    private static String commandKind(JsonNode actions) {
        if (actions.size() != 1) {
            return "shell";
        }
        return switch (actions.path(0).path("type").asText()) {
            case "read" -> "read";
            case "search" -> "search";
            case "listFiles" -> "list";
            default -> "shell";
        };
    }

    private static String patch(JsonNode item) {
        var changes = new StringJoiner("\n\n");
        for (JsonNode change : item.path("changes")) {
            JsonNode kind = change.path("kind");
            String path = change.path("path").textValue();
            if (StringUtils.isBlank(path) || !change.path("diff").isTextual()
                    || !List.of("add", "update", "delete").contains(kind.path("type").asText())) {
                return "";
            }
            String target = kind.hasNonNull("move_path") ? " → " + kind.path("move_path").asText() : "";
            changes.add(kind.path("type").asText("change") + " " + path + target + "\n" + change.path("diff").asText());
        }
        return changes.toString();
    }
}
