package com.github.drafael.chat4j.chat.render;

import com.github.drafael.chat4j.provider.support.WebSearchSourceUrlNormalizer;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;

public final class WebSearchActivityNormalizer {

    private WebSearchActivityNormalizer() {
    }

    public static String normalize(String activity) {
        if (StringUtils.isBlank(activity)) {
            return "";
        }

        LinkedHashSet<String> searched = new LinkedHashSet<>();
        LinkedHashMap<String, String> sources = new LinkedHashMap<>();
        LinkedHashMap<String, String> consultedSources = new LinkedHashMap<>();
        WebActivitySection section = WebActivitySection.NONE;
        for (String rawLine : activity.split("\\R")) {
            String line = rawLine.trim();
            WebActivitySection heading = sectionFromHeading(line);
            if (heading != WebActivitySection.NONE) {
                section = heading;
                continue;
            }
            if (StringUtils.isBlank(line)) {
                continue;
            }
            addLine(searched, sources, consultedSources, section, line);
        }

        removeNativePlaceholders(sources);
        return render(searched, sources, consultedSources);
    }

    private static WebActivitySection sectionFromHeading(String line) {
        String heading = line.replaceFirst("^#+\\s*", "").trim();
        heading = Strings.CS.removeEnd(heading, ":").trim();
        heading = Strings.CS.removeEnd(Strings.CS.removeStart(heading, "**"), "**").trim();
        heading = Strings.CS.removeEnd(heading, ":").trim();
        return switch (heading.toLowerCase()) {
            case "searched" -> WebActivitySection.SEARCHED;
            case "sources", "visited sources", "browsed pages" -> WebActivitySection.SOURCES;
            case "sources consulted" -> WebActivitySection.SOURCES_CONSULTED;
            default -> WebActivitySection.NONE;
        };
    }

    private static void addLine(
            LinkedHashSet<String> searched,
            LinkedHashMap<String, String> sources,
            LinkedHashMap<String, String> consultedSources,
            WebActivitySection section,
            String line
    ) {
        String item = stripListMarker(line);
        if (StringUtils.isBlank(item)) {
            return;
        }

        switch (section) {
            case SEARCHED -> searched.add(item);
            case SOURCES -> addSource(sources, item);
            case SOURCES_CONSULTED -> addSource(consultedSources, item);
            case NONE -> {
                // Ignore stray markdown outside known sections.
            }
        }
    }

    private static void addSource(LinkedHashMap<String, String> target, String item) {
        target.merge(dedupeKey(item), "- %s".formatted(item), WebSearchActivityNormalizer::preferSourceLine);
    }

    private static String preferSourceLine(String existing, String candidate) {
        return sourceLineScore(candidate) > sourceLineScore(existing) ? candidate : existing;
    }

    private static int sourceLineScore(String line) {
        String item = stripListMarker(line);
        if (item.matches("^<?https?://\\S+>?$")) {
            return 0;
        }
        if (item.matches("^\\[\\d+]\\(<?https?://.*>?\\)$")) {
            return 1;
        }
        return item.contains("](") ? 2 : 1;
    }

    private static String stripListMarker(String line) {
        String item = line.replaceFirst("^[-*]\\s+", "");
        item = item.replaceFirst("^\\d+\\.\\s+", "");
        return item.trim();
    }

    private static String dedupeKey(String item) {
        String rawUrl = firstSourceUrl(item);
        if (rawUrl != null) {
            int end = rawUrl.length();
            while (end > 0 && ".,;:".indexOf(rawUrl.charAt(end - 1)) >= 0) {
                end--;
            }
            return WebSearchSourceUrlNormalizer.normalize(rawUrl.substring(0, end))
                    .map(normalized -> "url:%s".formatted(normalized.key()))
                    .orElseGet(() -> "text:%s".formatted(item.toLowerCase()));
        }
        return "text:%s".formatted(item.toLowerCase());
    }

    private static String firstSourceUrl(String item) {
        int labelEnd = -1;
        for (int start = 0; start < item.length(); start++) {
            char c = item.charAt(start);
            String url = null;
            if (c == '[' && start > labelEnd) {
                // A complete link takes precedence over URLs inside its label.
                // Open brackets before the same closing bracket share its destination.
                labelEnd = item.indexOf(']', start + 1);
                if (labelEnd == -1) {
                    labelEnd = item.length();
                }
                if (labelEnd > start + 1 && item.startsWith("](", labelEnd)) {
                    url = sourceUrlAt(item, labelEnd + 2, true);
                }
            } else if (c == '<' || c == 'h') {
                url = sourceUrlAt(item, start, false);
            }
            if (url != null) {
                return url;
            }
        }
        return null;
    }

    private static String sourceUrlAt(String item, int start, boolean destination) {
        boolean angle = start < item.length() && item.charAt(start) == '<';
        int urlStart = angle ? start + 1 : start;
        int bodyStart;
        if (item.startsWith("https://", urlStart)) {
            bodyStart = urlStart + "https://".length();
        } else if (item.startsWith("http://", urlStart)) {
            bodyStart = urlStart + "http://".length();
        } else {
            return null;
        }

        if (angle) {
            int end = bodyStart;
            while (end < item.length() && item.charAt(end) != '>' && !isUrlWhitespace(item.charAt(end))) {
                end++;
            }
            return end > bodyStart && item.startsWith(destination ? ">)" : ">", end)
                    ? item.substring(urlStart, end) : null;
        }

        int end = balancedUrlEnd(item, bodyStart);
        if (end == bodyStart || (destination && (end == item.length() || item.charAt(end) != ')'))) {
            return null;
        }
        return item.substring(urlStart, end);
    }

    private static int balancedUrlEnd(String item, int start) {
        int depth = 0;
        int end = start;
        for (int i = start; i < item.length(); i++) {
            char c = item.charAt(i);
            if (c == '<' || c == '>' || isUrlWhitespace(c)) {
                break;
            }
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                if (depth == 0) {
                    break;
                }
                depth--;
            }
            // Leave any unmatched opening group out of the URL.
            if (depth == 0) {
                end = i + 1;
            }
        }
        return end;
    }

    private static boolean isUrlWhitespace(char c) {
        // Match the original pattern's ASCII whitespace delimiters.
        return c == ' ' || (c >= '\t' && c <= '\r');
    }

    private static void removeNativePlaceholders(LinkedHashMap<String, String> sources) {
        sources.entrySet().removeIf(entry -> !entry.getKey().startsWith("url:")
                && entry.getValue().contains("Native web search is handled"));
    }

    private static String render(
            LinkedHashSet<String> searched,
            LinkedHashMap<String, String> sources,
            LinkedHashMap<String, String> consultedSources
    ) {
        StringBuilder normalized = new StringBuilder();
        if (!searched.isEmpty()) {
            normalized.append("**Searched**\n");
            searched.forEach(query -> normalized.append("- ").append(query).append("\n"));
        }
        appendSection(normalized, "Sources", sources);
        appendSection(normalized, "Sources consulted", consultedSources);
        return normalized.toString().trim();
    }

    private static void appendSection(StringBuilder normalized, String title, LinkedHashMap<String, String> lines) {
        if (lines.isEmpty()) {
            return;
        }
        trimTrailingWhitespace(normalized);
        if (!normalized.isEmpty()) {
            normalized.append("\n\n");
        }
        normalized.append("**").append(title).append("**\n");
        lines.values().forEach(line -> normalized.append(line).append("\n"));
    }

    private static void trimTrailingWhitespace(StringBuilder value) {
        while (!value.isEmpty() && Character.isWhitespace(value.charAt(value.length() - 1))) {
            value.setLength(value.length() - 1);
        }
    }

    private enum WebActivitySection {
        NONE,
        SEARCHED,
        SOURCES,
        SOURCES_CONSULTED
    }
}
