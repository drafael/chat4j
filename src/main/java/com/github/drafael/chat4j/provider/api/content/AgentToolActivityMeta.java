package com.github.drafael.chat4j.provider.api.content;

import org.apache.commons.lang3.StringUtils;

public record AgentToolActivityMeta(
        String invocationId,
        String toolName,
        String status,
        String argumentsSummary,
        String message,
        int textOffset,
        String parentId,
        String kind,
        long durationMs
) {

    public AgentToolActivityMeta(
            String invocationId,
            String toolName,
            String status,
            String argumentsSummary,
            String message
    ) {
        this(invocationId, toolName, status, argumentsSummary, message, -1, "", "", -1);
    }

    public AgentToolActivityMeta {
        invocationId = StringUtils.defaultString(invocationId);
        toolName = StringUtils.defaultIfBlank(toolName, "unknown");
        status = StringUtils.defaultIfBlank(status, "STARTED");
        // Ordered activities carry only a redacted title in toolName; the free-text fields are legacy-only.
        textOffset = Math.max(-1, textOffset);
        argumentsSummary = textOffset < 0 ? StringUtils.defaultString(argumentsSummary) : "";
        message = textOffset < 0 ? StringUtils.defaultString(message) : "";
        parentId = StringUtils.defaultString(parentId);
        kind = StringUtils.defaultString(kind);
        durationMs = Math.max(-1, durationMs);
    }

    @Override
    public String toString() {
        return "AgentToolActivityMeta[invocationId=%s, toolName=%s, status=%s]"
                .formatted(invocationId, toolName, status);
    }
}
