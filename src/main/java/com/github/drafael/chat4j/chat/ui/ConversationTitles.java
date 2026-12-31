package com.github.drafael.chat4j.chat.ui;

import org.apache.commons.lang3.StringUtils;

public final class ConversationTitles {
    private ConversationTitles() {
    }

    public static String workspaceName(String agentId, String root) {
        if (agentId == null || StringUtils.isBlank(root)) {
            return null;
        }
        // The saved folder may be offline or from another OS.
        String path = StringUtils.stripEnd(root, "/\\");
        int separator = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));
        return path.isEmpty() ? root : path.substring(separator + 1);
    }

    public static String displayTitle(String title, String workspaceName) {
        return workspaceName == null ? title : workspaceName + " · " + title;
    }
}
