package com.github.drafael.chat4j.chat.render;

import com.github.drafael.chat4j.chat.render.MarkdownInlineRenderer.InlineCodeSpan;
import org.apache.commons.lang3.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class SourceReferenceLinkifier {

    private static final Pattern CODE_FENCE_PATTERN = Pattern.compile(" {0,3}(`{3,})([^`]*)");
    private static final Pattern SOURCE_LINE_PATTERN = Pattern.compile(
            "^(\\s*(?:[-*]\\s*)?)\\[(\\d+)](?::)?\\s+((?:https?)://\\S+)(.*)$"
    );
    private static final Pattern CITATION_MARKER_PATTERN = Pattern.compile("\\[(\\d+)](?!\\()");

    private SourceReferenceLinkifier() {
    }

    static String linkify(String markdown) {
        if (StringUtils.isBlank(markdown)) {
            return markdown;
        }

        String[] lines = markdown.split("\\n", -1);
        Map<String, String> sourcesByNumber = new LinkedHashMap<>();
        forEachProseLine(lines, i -> {
            SourceLine source = parseSourceLine(lines[i]);
            if (source != null) {
                sourcesByNumber.putIfAbsent(source.number(), source.url());
            }
        });
        if (sourcesByNumber.isEmpty()) {
            return markdown;
        }

        forEachProseLine(lines, i -> {
            SourceLine source = parseSourceLine(lines[i]);
            lines[i] = source == null ? linkCitationMarkers(lines[i], sourcesByNumber) : renderSourceLine(source);
        });
        return String.join("\n", lines);
    }

    private static void forEachProseLine(String[] lines, IntConsumer action) {
        int fenceLength = 0;
        for (int i = 0; i < lines.length; i++) {
            Matcher fence = CODE_FENCE_PATTERN.matcher(lines[i]);
            if (fence.matches()) {
                int length = fence.end(1) - fence.start(1);
                if (fenceLength == 0) {
                    fenceLength = length;
                } else if (length >= fenceLength && fence.group(2).isBlank()) {
                    fenceLength = 0;
                }
            } else if (fenceLength == 0) {
                action.accept(i);
            }
        }
    }

    private static SourceLine parseSourceLine(String line) {
        Matcher matcher = SOURCE_LINE_PATTERN.matcher(line);
        if (!matcher.matches()) {
            return null;
        }

        String rawUrl = matcher.group(3);
        String url = trimTrailingUrlPunctuation(rawUrl);
        String suffix = rawUrl.substring(url.length()) + matcher.group(4);
        return new SourceLine(matcher.group(1), matcher.group(2), url, suffix);
    }

    private static String renderSourceLine(SourceLine sourceLine) {
        return "%s[%s](%s) <%s>%s".formatted(
                sourceLine.prefix(),
                sourceLine.number(),
                sourceLine.url(),
                sourceLine.url(),
                sourceLine.suffix()
        );
    }

    private static String linkCitationMarkers(String line, Map<String, String> sourcesByNumber) {
        Matcher matcher = CITATION_MARKER_PATTERN.matcher(line);
        StringBuilder linked = new StringBuilder(line.length());
        InlineCodeSpan code = MarkdownInlineRenderer.nextInlineCodeSpan(line, 0);
        while (matcher.find()) {
            while (code != null && code.end() <= matcher.start()) {
                code = MarkdownInlineRenderer.nextInlineCodeSpan(line, code.end());
            }
            if (code != null && matcher.start() >= code.start()) {
                continue;
            }

            String sourceNumber = matcher.group(1);
            String sourceUrl = sourcesByNumber.get(sourceNumber);
            if (sourceUrl == null) {
                continue;
            }

            String replacement = " [%s](%s)".formatted(sourceNumber, sourceUrl);
            matcher.appendReplacement(linked, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(linked);
        return linked.toString();
    }

    private static String trimTrailingUrlPunctuation(String url) {
        int end = url.length();
        while (end > 0 && isTrailingUrlPunctuation(url.charAt(end - 1))) {
            end--;
        }
        return url.substring(0, end);
    }

    private static boolean isTrailingUrlPunctuation(char value) {
        return value == '.' || value == ',' || value == ';' || value == ':';
    }

    private record SourceLine(String prefix, String number, String url, String suffix) {
        @Override
        public String toString() {
            return "SourceLine[prefix=%s, number=%s, url=<masked>, suffix=%s]".formatted(prefix, number, suffix);
        }
    }
}
