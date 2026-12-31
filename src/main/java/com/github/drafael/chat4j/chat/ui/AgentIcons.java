package com.github.drafael.chat4j.chat.ui;

import com.github.drafael.chat4j.provider.support.ProviderMenuIconResolver;
import com.github.drafael.chat4j.provider.support.ProviderMenuIconTintResolver;
import com.github.drafael.chat4j.util.TitleBarUiSupport;

import javax.swing.Icon;
import javax.swing.JMenuItem;
import java.util.HashMap;
import java.util.Map;

/** Shared by the title bar, agent menu and sidebar on the EDT. */
public final class AgentIcons {
    private static final Map<String, Icon> ICONS = new HashMap<>();

    private static final ProviderMenuIconResolver MENU_ICONS =
            new ProviderMenuIconResolver(new ProviderMenuIconTintResolver(), AgentIcons.class);

    private AgentIcons() {
    }

    public static Icon forAgent(String agentId) {
        return ICONS.computeIfAbsent(path(agentId), resource -> TitleBarUiSupport.loadIcon(AgentIcons.class, resource));
    }

    public static Icon forMenuBar(String agentId, JMenuItem item) {
        // The macOS screen menu can be light even when the Swing theme is dark.
        return Boolean.getBoolean("apple.laf.useScreenMenuBar")
                ? MENU_ICONS.resolveMenuItemIcon(path(agentId), item)
                : forAgent(agentId);
    }

    private static String path(String agentId) {
        return switch (agentId) {
            case "opencode", "pi", "codex", "gemini", "claude" -> "/icons/providers/" + agentId + ".svg";
            case "copilot" -> "/icons/providers/githubcopilot.svg";
            default -> "/icons/input/agent.svg";
        };
    }
}
