package com.github.drafael.chat4j.chat.agent.external;

import com.github.drafael.chat4j.provider.api.content.AgentToolActivityMeta;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.regex.Pattern;

import static java.util.Collections.emptyMap;
import static java.util.stream.Collectors.groupingBy;

/** One assistant turn. Offsets refer to the original, unsplit UTF-16 prose, not rendered Markdown. */
public final class AgentTimeline {

    private static final Set<String> EXPLORATION = Set.of("read", "search", "list");
    private static final Pattern TERMINAL_CONTROLS = Pattern.compile(
            "\\x1B\\][^\\x07\\x1B]*(?:\\x07|\\x1B\\\\)|\\x1B\\[[0-?]*[ -/]*[@-~]|[\\p{Cc}&&[^\\n\\t]]"
    );
    private static final String NOT_SAVED = "Detailed output was not saved";

    private final Map<Key, AgentToolActivityMeta> activities = new LinkedHashMap<>();
    private final Map<Key, String> details = new HashMap<>();
    private boolean finished;

    public synchronized void update(AgentActivity activity, int textOffset) {
        if (finished) {
            return;
        }
        String id = StringUtils.isBlank(activity.id()) ? UUID.randomUUID().toString() : activity.id();
        var key = new Key(StringUtils.defaultIfBlank(activity.parentId(), ""), id);
        AgentToolActivityMeta previous = activities.get(key);
        String title = plainText(activity.title()).replace('\n', ' ').replace('\t', ' ');
        activities.put(key, new AgentToolActivityMeta(
                id,
                StringUtils.defaultIfBlank(title, previous == null ? "Tool" : previous.toolName()),
                StringUtils.defaultIfBlank(activity.status(), "PENDING"),
                "",
                "",
                previous == null ? Math.max(0, textOffset) : previous.textOffset(),
                key.parentId(),
                StringUtils.defaultIfBlank(activity.kind(), previous == null ? "tool" : previous.kind()),
                activity.durationMs() < 0 && previous != null ? previous.durationMs() : activity.durationMs()
        ));
        if (StringUtils.isNotBlank(activity.detail())) {
            details.put(key, plainText(activity.detail()));
        }
    }

    public synchronized void finish(String unfinishedStatus) {
        finished = true;
        activities.replaceAll((key, meta) -> switch (meta.status()) {
            case "PENDING", "RUNNING", "AWAITING_APPROVAL" -> new AgentToolActivityMeta(
                    meta.invocationId(),
                    meta.toolName(),
                    unfinishedStatus,
                    "",
                    "",
                    meta.textOffset(),
                    meta.parentId(),
                    meta.kind(),
                    meta.durationMs()
            );
            default -> meta;
        });
    }

    public synchronized List<AgentToolActivityMeta> snapshot() {
        return List.copyOf(activities.values());
    }

    public synchronized List<Row> rows(String assistantText) {
        return render(StringUtils.defaultString(assistantText), snapshot(), details, false);
    }

    public static List<Row> restore(String assistantText, List<AgentToolActivityMeta> activities) {
        List<AgentToolActivityMeta> ordered = activities.stream().filter(meta -> meta.textOffset() >= 0).toList();
        return render(StringUtils.defaultString(assistantText), ordered.isEmpty() ? activities : ordered, emptyMap(), true);
    }

    private static List<Row> render(
            String text,
            List<AgentToolActivityMeta> activities,
            Map<Key, String> details,
            boolean restored
    ) {
        List<Node> roots = roots(activities, details);
        List<Row> rows = new ArrayList<>();
        int offset = 0;
        for (int i = 0; i < roots.size();) {
            Node first = roots.get(i);
            offset = appendText(rows, text, offset, first.meta.textOffset());

            int end = i + 1;
            if (first.isExploration()) {
                while (end < roots.size() && roots.get(end).isExploration()
                        && roots.get(end).meta.textOffset() == first.meta.textOffset()) {
                    end++;
                }
            }
            var detail = new StringJoiner("\n\n");
            String title = end == i + 1 ? first.describe(detail) : exploration(roots.subList(i, end), detail);
            if (restored) {
                detail.add(NOT_SAVED);
            }
            rows.add(new Row("activity-" + first.index, title, detail.toString(), ""));
            i = end;
        }
        appendText(rows, text, offset, text.length());
        return List.copyOf(rows);
    }

    private static int appendText(List<Row> rows, String text, int start, int offset) {
        int end = Math.clamp(offset, start, text.length());
        if (end > start) {
            if (end < text.length() && Character.isSurrogatePair(text.charAt(end - 1), text.charAt(end))) {
                end++;
            }
            rows.add(new Row("text-" + start, "", "", text.substring(start, end)));
        }
        return end;
    }

    private static List<Node> roots(List<AgentToolActivityMeta> activities, Map<Key, String> details) {
        List<Node> nodes = new ArrayList<>();
        for (AgentToolActivityMeta meta : activities) {
            String detail = details.getOrDefault(new Key(meta.parentId(), meta.invocationId()), "");
            nodes.add(new Node(nodes.size(), meta, detail));
        }
        // Resolve after collecting all calls: snapshots can report a child before its parent.
        Map<String, List<Node>> byId = nodes.stream().collect(groupingBy(node -> node.meta.invocationId()));
        List<Node> roots = new ArrayList<>();
        for (Node node : nodes) {
            List<Node> parents = byId.get(node.meta.parentId());
            if (node.meta.parentId().isEmpty() || parents == null || parents.size() != 1 || !node.attach(parents.getFirst())) {
                roots.add(node);
            }
        }
        return roots;
    }

    private static String exploration(List<Node> group, StringJoiner detail) {
        var counts = new LinkedHashMap<String, Integer>();
        for (Node node : group) {
            counts.merge(node.meta.kind(), 1, Integer::sum);
            detail.add(node.label() + (node.detail.isEmpty() ? "" : "\n" + node.detail));
        }
        var summary = new StringJoiner(", ");
        counts.forEach((kind, count) -> {
            String suffix = count == 1 ? "" : "search".equals(kind) ? "es" : "s";
            summary.add(count + " " + kind + suffix);
        });
        return statusLabel("COMPLETED") + " · Explored workspace · " + summary;
    }

    private static String plainText(String value) {
        String normalized = StringUtils.defaultString(value).replace("\r\n", "\n").replace('\r', '\n');
        return TERMINAL_CONTROLS.matcher(normalized).replaceAll("");
    }

    private static String statusLabel(String status) {
        return switch (status) {
            case "PENDING" -> "○ Pending";
            case "RUNNING", "STARTED" -> "◌ Running";
            case "AWAITING_APPROVAL" -> "? Awaiting approval";
            case "COMPLETED", "SUCCEEDED" -> "✓ Completed";
            case "FAILED" -> "✗ Failed";
            case "CANCELLED" -> "⊘ Cancelled";
            case "SKIPPED" -> "↷ Skipped";
            case "INTERRUPTED" -> "! Interrupted";
            default -> "? Unknown";
        };
    }

    private record Key(String parentId, String id) {
    }

    private static final class Node {
        private final int index;
        private final AgentToolActivityMeta meta;
        private final String detail;
        private final List<Node> children = new ArrayList<>();
        private Node parent;

        private Node(int index, AgentToolActivityMeta meta, String detail) {
            this.index = index;
            this.meta = meta;
            this.detail = detail;
        }

        private boolean attach(Node candidate) {
            for (Node ancestor = candidate; ancestor != null; ancestor = ancestor.parent) {
                if (ancestor == this) {
                    return false;
                }
            }
            parent = candidate;
            parent.children.add(this);
            return true;
        }

        private boolean isExploration() {
            return children.isEmpty() && meta.parentId().isEmpty() && "COMPLETED".equals(meta.status())
                    && EXPLORATION.contains(meta.kind());
        }

        private String label() {
            long ms = meta.durationMs();
            String duration = ms < 0 ? "" : " · " + (ms >= 1000 && ms % 1000 == 0 ? ms / 1000 + "s" : ms + "ms");
            return statusLabel(meta.status()) + " · " + meta.toolName() + duration;
        }

        private String describe(StringJoiner sections) {
            String title = label();
            if (!children.isEmpty()) {
                var alerts = new LinkedHashSet<String>();
                var operations = new StringBuilder("Operations\n");
                appendChildren(operations, alerts, 2);
                sections.add(operations.toString().stripTrailing());
                title += " · " + children.size() + (children.size() == 1 ? " operation" : " operations");
                // The renderer expands rows whose leading status needs attention, including caught child errors.
                alerts.remove(meta.status());
                for (String status : alerts) {
                    title = switch (status) {
                        case "FAILED" -> statusLabel(status) + " operation · " + title;
                        case "AWAITING_APPROVAL" -> statusLabel(status) + " · " + title;
                        default -> title + " · " + statusLabel(status) + " operation";
                    };
                }
            }
            // Code Mode adapters label JavaScript and Output; never parse the script to infer operations.
            if (!detail.isEmpty()) {
                sections.add(detail);
            }
            return title;
        }

        private void appendChildren(StringBuilder lines, Set<String> alerts, int indent) {
            for (Node child : children) {
                String status = child.meta.status();
                if (!"COMPLETED".equals(status)) {
                    alerts.add(status);
                }
                lines.append(child.label().indent(indent));
                if (!child.detail.isEmpty()) {
                    lines.append(child.detail.indent(indent + 2));
                }
                child.appendChildren(lines, alerts, indent + 2);
            }
        }
    }

    /** Plain text only. Live details may contain private commands, source and output. */
    public record Row(String id, String title, String detail, String text) {
        public boolean isText() {
            return !text.isEmpty();
        }

        @Override
        public String toString() {
            return "Row[id=" + id + "]";
        }
    }
}
