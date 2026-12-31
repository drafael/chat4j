package com.github.drafael.chat4j.chat.agent.external;

public interface AgentEvents {
    void text(String delta);

    void activity(AgentActivity update);

    boolean approve(String title, String action);

    boolean cancelled();
}
