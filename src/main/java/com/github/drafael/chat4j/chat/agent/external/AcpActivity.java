package com.github.drafael.chat4j.chat.agent.external;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.drafael.chat4j.chat.agent.AgentToolResultLimiter;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.commons.lang3.StringUtils;

/** ACP tool updates are partial snapshots, not deltas. Keep private input and content only for this turn. */
final class AcpActivity {
    private static final List<String> INPUT_FIELDS = List.of(
            "command", "cwd", "workdir", "dir_path", "path", "filePath", "file_path", "url", "pattern",
            "patch", "patchText", "oldString", "newString", "old_string", "new_string", "content"
    );
    private final AgentEvents events;
    private final Map<String, ObjectNode> calls = new HashMap<>();
    private final Map<String, Boolean> decisions = new HashMap<>();
    private final String planId = UUID.randomUUID().toString();
    private final AtomicBoolean stopped = new AtomicBoolean();

    AcpActivity(AgentEvents events) {
        this.events = events;
    }

    boolean cancel() {
        return stopped.compareAndSet(false, true);
    }

    boolean cancelled() {
        return stopped.get() || events.cancelled();
    }

    void update(JsonNode update) {
        switch (update.path("sessionUpdate").asText()) {
            case "agent_message_chunk" -> {
                JsonNode content = update.path("content");
                if ("text".equals(content.path("type").textValue()) && content.path("text").isTextual()) {
                    events.text(content.path("text").textValue());
                }
            }
            case "tool_call", "tool_call_update" -> {
                String id = update.path("toolCallId").asText("");
                if (id.isBlank()) {
                    id = UUID.randomUUID().toString();
                }
                JsonNode call = merge(id, update);
                String status = switch (call.path("status").asText()) {
                    case "in_progress" -> "RUNNING";
                    case "completed" -> "COMPLETED";
                    case "failed" -> "FAILED";
                    case "cancelled" -> "CANCELLED";
                    default -> "PENDING";
                };
                report(id, call, status, detail(call));
            }
            case "plan" -> plan(update.path("entries"));
            default -> { } // No user echoes, private reasoning, or arbitrary extension data.
        }
    }

    private void plan(JsonNode entries) {
        var lines = new StringJoiner("\n");
        boolean completed = !entries.isEmpty();
        for (JsonNode entry : entries) {
            String status = entry.path("status").asText("");
            completed &= "completed".equals(status);
            lines.add(status + ": " + entry.path("content").asText(""));
        }
        String detail = AgentToolResultLimiter.limit(lines.toString());
        String status = completed ? "COMPLETED" : "RUNNING";
        events.activity(new AgentActivity(planId, null, "plan", "Plan", status, detail, -1));
    }

    Map<String, String> permission(JsonNode params, AgentProcess process) {
        JsonNode tool = params.path("toolCall");
        String id = tool.path("toolCallId").textValue();
        if (StringUtils.isBlank(id)) {
            return Map.of("outcome", "cancelled");
        }
        JsonNode call = merge(id, tool);
        String action = detail(call);
        JsonNode options = params.path("options");
        String allow = option(options, "allow_once");
        String deny = option(options, "reject_once");
        decisions.remove(id);
        report(id, call, "AWAITING_APPROVAL", action);
        boolean approved = allow != null && !action.isBlank() && !cancelled()
                && process.approve(events, StringUtils.capitalize(kind(call)), action);
        if (cancelled()) {
            report(id, call, "CANCELLED", action);
            return Map.of("outcome", "cancelled");
        }
        decisions.put(id, approved);
        String selected = approved ? allow : deny;
        return selected == null ? Map.of("outcome", "cancelled") : Map.of("outcome", "selected", "optionId", selected);
    }

    // Until the reply is written, disconnect means interrupted, not a decision by the user.
    void permissionSent(JsonNode params) {
        String id = params.path("toolCall").path("toolCallId").textValue();
        Boolean approved = decisions.get(id);
        if (approved != null && !cancelled()) {
            JsonNode call = calls.get(id);
            report(id, call, approved ? "PENDING" : "SKIPPED", detail(call));
        }
    }

    private static String option(JsonNode options, String kind) {
        if (!options.isArray()) {
            return null;
        }
        var ids = new HashSet<String>();
        String selected = null;
        for (JsonNode option : options) {
            String id = option.path("optionId").textValue();
            if (StringUtils.isBlank(id) || !ids.add(id)) {
                return null;
            }
            if (kind.equals(option.path("kind").textValue())) {
                if (selected != null) {
                    return null; // A boolean decision cannot disambiguate multiple actions.
                }
                selected = id;
            }
        }
        return selected;
    }

    private JsonNode merge(String id, JsonNode update) {
        ObjectNode call = calls.computeIfAbsent(id, ignored -> JsonNodeFactory.instance.objectNode());
        for (String field : List.of("kind", "status", "title", "locations", "content", "rawInput", "durationMs")) {
            if (update.hasNonNull(field)) {
                call.set(field, update.get(field));
            }
        }
        return call;
    }

    private void report(String id, JsonNode call, String status, String detail) {
        String kind = kind(call);
        String title = StringUtils.capitalize(kind);
        Boolean approved = decisions.get(id);
        if (approved != null) {
            title += approved ? " · Approved once" : " · Denied";
        }
        long duration = call.path("durationMs").asLong(-1);
        String preview = AgentToolResultLimiter.limit(detail);
        events.activity(new AgentActivity(id, null, kind, title, status, preview, duration));
    }

    private static String kind(JsonNode call) {
        return switch (call.path("kind").asText()) {
            case "read", "search", "list", "write", "mcp", "agent" -> call.get("kind").textValue();
            case "edit", "delete", "move" -> "edit";
            case "execute" -> "shell";
            case "fetch" -> "web";
            default -> "tool";
        };
    }

    private static String detail(JsonNode call) {
        var lines = new StringJoiner("\n");
        if (call.path("title").isTextual()) {
            lines.add(call.get("title").textValue());
        }
        for (JsonNode location : call.path("locations")) {
            String line = location.hasNonNull("line") ? ":" + location.get("line").asText() : "";
            lines.add(location.path("path").asText("") + line);
        }
        JsonNode input = call.path("rawInput");
        for (String field : INPUT_FIELDS) {
            if (input.path(field).isTextual()) {
                lines.add(field + ": " + input.get(field).textValue());
            }
        }
        for (JsonNode item : call.path("content")) {
            if ("diff".equals(item.path("type").textValue())) {
                lines.add(diff(item));
            } else if ("text".equals(item.path("content").path("type").textValue())) {
                lines.add(item.path("content").path("text").asText(""));
            }
        }
        return lines.toString();
    }

    private static String diff(JsonNode item) {
        String path = item.path("path").asText("");
        String before = item.path("oldText").asText("");
        String after = item.path("newText").asText("");
        var lines = new StringJoiner("\n");
        lines.add("--- " + (item.hasNonNull("oldText") ? path : "/dev/null")).add("+++ " + path);
        lines.add("@@ -%s +%s @@".formatted(range(before), range(after)));
        before.lines().forEach(line -> lines.add("-" + line));
        after.lines().forEach(line -> lines.add("+" + line));
        return lines.toString();
    }

    private static String range(String text) {
        return text.isEmpty() ? "0,0" : "1," + text.lines().count();
    }
}
