package com.github.drafael.chat4j.chat.agent.external;

/** Title is a redacted summary. Detail is untrusted plain text for the live view only. */
public record AgentActivity(
        String id,
        String parentId,
        String kind,
        String title,
        String status,
        String detail,
        long durationMs
) {
    @Override
    public String toString() {
        return "AgentActivity[kind=%s, status=%s, durationMs=%d]".formatted(kind, status, durationMs);
    }
}
