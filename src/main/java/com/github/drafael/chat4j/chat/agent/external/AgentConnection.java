package com.github.drafael.chat4j.chat.agent.external;

import java.io.IOException;
import java.nio.file.Path;

/** One conversation, with serial turns. All calls except cancel run off the EDT. */
public interface AgentConnection extends AutoCloseable {
    /** A local setup instruction safe to display. Never include agent diagnostics or protocol data. */
    final class SetupException extends IOException {
        SetupException(String instruction) {
            super(instruction);
        }
    }

    String open(Path workspace, String previousSessionId, AgentEvents events) throws Exception;

    /** Return only after the turn settles. Never replay a prompt on transport failure. */
    void prompt(String text, AgentEvents events) throws Exception;

    void cancel();

    @Override
    void close();
}
