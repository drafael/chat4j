package com.github.drafael.chat4j.chat;

import com.github.drafael.chat4j.chat.agent.external.AgentInstallation;

import java.nio.file.Path;

/** Captured on the EDT before preparation; never consult the current selector from a worker. */
sealed interface ExecutionTarget permits SendRuntimeSnapshot, ExecutionTarget.Agent {
    String providerName();

    String modelId();

    record Agent(AgentInstallation installation, Path workspace, String sessionId) implements ExecutionTarget {
        @Override
        public String providerName() {
            return installation.displayName();
        }

        @Override
        public String modelId() {
            return "Agent default";
        }

        @Override
        public String toString() {
            return "Agent[" + installation.id() + "]";
        }
    }
}
