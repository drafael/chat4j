package com.github.drafael.chat4j.chat.ui;

import com.github.drafael.chat4j.util.TitleBarUiSupport;

import javax.swing.Icon;
import java.util.HashMap;
import java.util.Map;

/** Shared by the title bar, agent menu and sidebar on the EDT. */
public final class AgentIcons {
    private static final Map<String, Icon> ICONS = new HashMap<>();

    private AgentIcons() {
    }

    public static Icon forAgent(String agentId) {
        String path = switch (agentId) {
            case "opencode", "pi", "codex", "gemini", "claude" -> "/icons/providers/" + agentId + ".svg";
            case "copilot" -> "/icons/providers/githubcopilot.svg";
            default -> "/icons/input/agent.svg";
        };
        return ICONS.computeIfAbsent(path, resource -> TitleBarUiSupport.loadIcon(AgentIcons.class, resource));
    }
}
