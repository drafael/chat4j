package com.github.drafael.chat4j.sidebar;

import com.github.drafael.chat4j.chat.ui.ConversationTitles;

import java.time.LocalDateTime;
import java.util.UUID;

public record ConversationItem(
    UUID id,
    String title,
    String provider,
    String model,
    boolean isFavorite,
    LocalDateTime updatedAt,
    String agentId,
    String workspaceName
) {
    public ConversationItem(UUID id, String title, String provider, String model, boolean isFavorite, LocalDateTime updatedAt) {
        this(id, title, provider, model, isFavorite, updatedAt, null, null);
    }

    String displayTitle() {
        return ConversationTitles.displayTitle(title, workspaceName);
    }
}
