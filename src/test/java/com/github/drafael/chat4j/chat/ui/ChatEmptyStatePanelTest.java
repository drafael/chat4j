package com.github.drafael.chat4j.chat.ui;

import com.github.drafael.chat4j.chat.ChatPanel;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import javax.swing.JButton;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ChatEmptyStatePanelTest {

    @Test
    @DisplayName("Chat without a harness offers file, web and prompt actions only")
    void constructor_whenNoHarness_hidesAgentEntry() throws Exception {
        withPanel(true, false, false, (buttons, events) -> {
            assertThat(buttons).extracting(JButton::getText)
                    .containsExactly("Explain selected file", "Search the web", "Custom prompt");
        });
    }

    @Test
    @DisplayName("An installed agent offers one mode switch that leaves the draft alone")
    void constructor_whenAgenticOffered_opensAgentWithoutReplacingDraft() throws Exception {
        withPanel(false, true, false, (buttons, events) -> {
            assertThat(buttons).extracting(JButton::getText)
                    .containsExactly("Explain selected file", "Agentic", "Custom prompt");
            buttons.get(1).doClick(0);
            assertThat(events).containsExactly("agent");
        });
    }

    @Test
    @DisplayName("An active Agentic conversation offers workspace selection instead of Chat actions")
    void constructor_whenAgentic_opensWorkspaceWithoutReplacingDraft() throws Exception {
        withPanel(true, true, true, (buttons, events) -> {
            assertThat(buttons).extracting(JButton::getText).containsExactly("Choose workspace");
            buttons.getFirst().doClick(0);
            assertThat(events).containsExactly("agent");
        });
    }

    private void withPanel(
            boolean webSearchAvailable,
            boolean offerAgentic,
            boolean agentic,
            BiConsumer<List<JButton>, List<String>> verify
    ) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var events = new ArrayList<String>();
            var subject = new ChatEmptyStatePanel(prompts(), actions(events), webSearchAvailable, offerAgentic, agentic);
            try {
                verify.accept(buttons(subject).toList(), events);
            } finally {
                subject.removeNotify();
            }
        });
    }

    private List<ChatPanel.PromptQuickAction> prompts() {
        return List.of(new ChatPanel.PromptQuickAction("Custom prompt", () -> {}));
    }

    private EmptyStateActions actions(List<String> events) {
        return new EmptyStateActions(
                events::add,
                () -> events.add("agent"),
                () -> events.add("attach"),
                () -> events.add("web"),
                () -> events.add("focus")
        );
    }

    private Stream<JButton> buttons(Component component) {
        if (component instanceof JButton button) {
            return Stream.of(button);
        }
        if (component instanceof Container container) {
            return Arrays.stream(container.getComponents()).flatMap(this::buttons);
        }
        return Stream.empty();
    }
}
