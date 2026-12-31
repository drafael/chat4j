package com.github.drafael.chat4j.chat.agent.external;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.drafael.chat4j.chat.agent.AgentToolResultLimiter;
import com.github.drafael.chat4j.json.JsonCodec;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.StringJoiner;
import java.util.concurrent.CancellationException;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;

/** Pi RPC has no turn IDs. Only agent_settled (not agent_end) drains a submitted run. */
public final class PiConnection implements AgentConnection {
    // Pi interprets slashes and .jsonl suffixes as paths, and --session-id recreates missing sessions.
    private static final Pattern SESSION_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]*");
    private final AgentInstallation agent;
    private final Map<String, String> environment;
    private final Object promptOrder = new Object();
    private AgentProcess process;
    private boolean closed;
    private int sequence;
    private volatile Turn active;

    public PiConnection(AgentInstallation agent, Map<String, String> environment) {
        this.agent = agent;
        this.environment = Map.copyOf(environment);
    }

    @Override
    public String open(Path workspace, String previousSessionId, AgentEvents events) throws IOException {
        if (events.cancelled()) {
            throw new CancellationException();
        }
        AgentInstallation launch = agent;
        if (previousSessionId != null) {
            if (!SESSION_ID.matcher(previousSessionId).matches()) {
                throw new IOException("Invalid Pi session identifier.");
            }
            var arguments = new ArrayList<>(agent.arguments());
            arguments.add("--session");
            arguments.add(previousSessionId);
            launch = new AgentInstallation(agent.id(), agent.displayName(), agent.executable(), arguments);
        }
        synchronized (this) {
            if (closed || process != null) {
                throw new IOException("Pi connection cannot be reopened.");
            }
            process = new AgentProcess(launch, environment);
        }
        process.start(workspace);
        process.send(Map.of("type", "get_state", "id", "state"));
        while (true) {
            JsonNode frame = process.read();
            if (isResponse(frame, "state", "get_state")) {
                JsonNode state = frame.path("data");
                String id = state.path("sessionId").asText("");
                if (!SESSION_ID.matcher(id).matches() || previousSessionId != null && !previousSessionId.equals(id)) {
                    throw new IOException("Pi did not open the requested session.");
                }
                if (state.path("isStreaming").asBoolean()) {
                    throw new IOException("The Pi session is already running.");
                }
                return id;
            }
            if ("extension_ui_request".equals(frame.path("type").asText())) {
                dialog(frame, events);
            }
        }
    }

    private static boolean isResponse(JsonNode frame, String id, String command) throws IOException {
        if (!"response".equals(frame.path("type").asText()) || !id.equals(frame.path("id").asText())) {
            return false;
        }
        if (!command.equals(frame.path("command").asText()) || !frame.path("success").asBoolean()) {
            throw new IOException("Pi rejected the request.");
        }
        return true;
    }

    @Override
    public void prompt(String text, AgentEvents events) throws IOException {
        var turn = new Turn(events);
        String id = "prompt-" + ++sequence;
        active = turn;
        try {
            synchronized (promptOrder) {
                if (turn.cancelled()) {
                    throw new CancellationException();
                }
                process.send(Map.of("type", "prompt", "id", id, "message", text));
            }
            boolean accepted = false;
            boolean settled = false;
            while (!accepted || !settled) {
                JsonNode frame = process.read();
                if (isResponse(frame, id, "prompt")) {
                    accepted = true;
                    settled |= "handled".equals(frame.path("data").path("disposition").asText());
                    continue;
                }
                switch (frame.path("type").asText()) {
                    case "extension_ui_request" -> dialog(frame, events);
                    case "agent_settled" -> {
                        settled = true;
                        if (frame.path("aborted").asBoolean()) {
                            turn.aborted = true;
                        }
                    }
                    default -> {
                        if (!turn.cancelled()) {
                            turn.update(frame);
                        }
                    }
                }
            }
            if (turn.cancelled()) {
                throw new CancellationException("Pi stopped the turn.");
            }
            if (turn.failed) {
                throw new IOException("Pi could not complete the turn.");
            }
        } finally {
            active = null;
        }
    }

    private void dialog(JsonNode frame, AgentEvents events) throws IOException {
        String id = frame.path("id").asText("");
        switch (frame.path("method").asText()) {
            case "confirm" -> {
                String action = frame.path("title").asText("") + "\n" + frame.path("message").asText("");
                Turn turn = active;
                boolean confirmed = !id.isBlank() && !action.isBlank() && (turn == null || !turn.aborted)
                        && process.approve(events, "Pi extension confirmation", action)
                        && (turn == null || !turn.aborted);
                process.send(Map.of("type", "extension_ui_response", "id", id, "confirmed", confirmed));
            }
            case "notify", "setStatus", "setWidget", "setTitle", "set_editor_text" -> { }
            default -> process.send(Map.of("type", "extension_ui_response", "id", id, "cancelled", true));
        }
    }

    @Override
    public void cancel() {
        Turn turn = active;
        if (turn == null || turn.aborted) {
            return;
        }
        turn.aborted = true;
        process.cancelApproval();
        Thread.ofVirtual().name("chat4j-pi-abort").start(() -> {
            try {
                // Abort is session-wide: never let a delayed send overtake the next prompt.
                synchronized (promptOrder) {
                    if (active == turn) {
                        process.send(Map.of("type", "abort"));
                    }
                }
            } catch (IOException e) {
                close();
            }
        });
    }

    @Override
    public synchronized void close() {
        closed = true;
        if (process != null) {
            process.close();
        }
    }

    private static final class Turn {
        private final AgentEvents events;
        private final Map<String, String> inputs = new HashMap<>();
        private final Map<String, String> childIds = new HashMap<>();
        private final Map<String, AgentActivity> children = new HashMap<>();
        private boolean streamed;
        private boolean failed;
        private volatile boolean aborted;
        private int occurrence;

        private Turn(AgentEvents events) {
            this.events = events;
        }

        private boolean cancelled() {
            return aborted || events.cancelled();
        }

        private void update(JsonNode frame) {
            switch (frame.path("type").asText()) {
                case "message_start" -> streamed = false;
                case "message_update" -> {
                    JsonNode delta = frame.path("assistantMessageEvent");
                    if ("text_delta".equals(delta.path("type").asText())) {
                        streamed = true;
                        events.text(delta.path("delta").asText());
                    }
                }
                case "message_end" -> {
                    JsonNode message = frame.path("message");
                    if ("assistant".equals(message.path("role").asText())) {
                        failed = "error".equals(message.path("stopReason").asText());
                        if (!streamed && !failed) {
                            String text = content(message);
                            if (!text.isEmpty()) {
                                events.text(text);
                            }
                        }
                        streamed = false;
                    }
                }
                case "auto_retry_end" -> failed = !frame.path("success").asBoolean();
                case "tool_execution_start", "tool_execution_update", "tool_execution_end" -> tool(frame);
            }
        }

        private void tool(JsonNode frame) {
            String id = frame.path("toolCallId").asText("");
            if (id.isBlank()) {
                id = "pi-local-" + ++occurrence;
            }
            String kind = kind(frame.path("toolName").asText());
            boolean done = "tool_execution_end".equals(frame.path("type").asText());
            JsonNode result = frame.path(done ? "result" : "partialResult");
            String input = input(kind, frame.path("args"));
            if (!input.isBlank()) {
                inputs.put(id, input);
            }
            String output = content(result);
            if ("codemode".equals(kind) && !output.isBlank()) {
                output = "Output\n" + output;
            }
            String diff = result.path("details").path("diff").asText("");
            String detail = join(inputs.getOrDefault(id, ""), join(diff, output));
            String status = !done ? "RUNNING" : frame.path("isError").asBoolean() ? "FAILED" : "COMPLETED";
            activity(id, null, kind, status, detail, frame);
            if ("codemode".equals(kind)) {
                int index = 0;
                for (JsonNode call : result.path("details").path("calls")) {
                    child(id, index++, call);
                }
            }
            if (done) {
                inputs.remove(id);
            }
        }

        private void child(String parent, int index, JsonNode call) {
            // Pi 1.12 appends calls in order, using the same parent/? until executeTool returns real IDs.
            String slot = parent + ":slot:" + index;
            String reported = call.path("id").asText("");
            String id;
            if (reported.isBlank() || reported.equals(parent + "/?")) {
                id = childIds.computeIfAbsent(slot, ignored -> "pi-child-" + ++occurrence);
            } else {
                String key = parent + ":call:" + reported;
                id = childIds.computeIfAbsent(key, ignored -> childIds.getOrDefault(slot, reported));
            }
            String status = switch (call.path("status").asText()) {
                case "ok", "completed" -> "COMPLETED";
                case "error", "failed" -> "FAILED";
                case "cancelled" -> "CANCELLED";
                default -> "RUNNING";
            };
            String kind = kind(call.path("name").asText());
            JsonNode args = call.path("args");
            if (args.isTextual() && args.textValue().startsWith("{")) {
                try {
                    args = JsonCodec.standard().read(args.textValue(), JsonNode.class);
                } catch (JsonCodec.JsonCodecException ignored) {
                    // Truncated argument previews are not displayable as structured inputs.
                }
            }
            activity(id, parent, kind, status, join(input(kind, args), call.path("error").asText("")), call);
        }

        private void activity(String id, String parent, String kind, String status, String detail, JsonNode source) {
            String title = "codemode".equals(kind) ? "Code Mode" : StringUtils.capitalize(kind);
            long duration = source.path("durationMs").asLong(-1);
            var update = new AgentActivity(id, parent, kind, title, status, AgentToolResultLimiter.limit(detail), duration);
            if (parent == null || !update.equals(children.put(parent + ":" + id, update))) {
                events.activity(update);
            }
        }

        private static String kind(String name) {
            return switch (name) {
                case "codemode", "read", "edit", "write", "search", "list", "plan", "mcp", "web" -> name;
                case "bash", "shell" -> "shell";
                case "grep", "find" -> "search";
                case "ls" -> "list";
                case "subagent" -> "agent";
                default -> "tool";
            };
        }

        private static String input(String kind, JsonNode args) {
            return switch (kind) {
                case "codemode" -> args.hasNonNull("code") ? "JavaScript\n" + args.path("code").asText() : "";
                case "shell" -> args.path("command").asText("");
                case "read", "edit", "write", "list" -> args.path("path").asText("");
                case "search" -> join(args.path("path").asText(""), args.path("pattern").asText(""));
                default -> "";
            };
        }

        private static String content(JsonNode message) {
            var text = new StringJoiner("\n");
            for (JsonNode part : message.path("content")) {
                if ("text".equals(part.path("type").asText())) {
                    text.add(part.path("text").asText(""));
                }
            }
            return text.toString();
        }

        private static String join(String first, String second) {
            return first.isEmpty() ? second : second.isEmpty() ? first : first + "\n\n" + second;
        }
    }
}
