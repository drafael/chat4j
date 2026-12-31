package com.github.drafael.chat4j.chat.agent.external;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

public record AgentInstallation(String id, String displayName, Path executable, List<String> arguments) {
    public AgentInstallation {
        Objects.requireNonNull(id);
        Objects.requireNonNull(displayName);
        if (!executable.isAbsolute()) {
            throw new IllegalArgumentException("Select an absolute executable path.");
        }
        arguments = List.copyOf(arguments);
    }
}
