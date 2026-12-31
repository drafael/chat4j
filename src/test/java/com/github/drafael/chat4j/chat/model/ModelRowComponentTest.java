package com.github.drafael.chat4j.chat.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Font;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseEvent;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class ModelRowComponentTest {

    @Test
    @DisplayName("Model row selects on mouse press so activation clicks are handled")
    void mousePressed_whenRowIsSelectable_selectsModel() throws Exception {
        var selectedProvider = new AtomicReference<String>();
        var selectedModel = new AtomicReference<String>();
        ModelRowComponent row = callOnEdt(() -> selectableRow(new ModelRowComponent.Listener() {
            @Override
            public void onSelect(String providerName, String modelId) {
                selectedProvider.set(providerName);
                selectedModel.set(modelId);
            }

            @Override
            public void onToggleFavorite(String providerName, String modelId) {
            }

            @Override
            public void onMouseEnter(String providerName, String modelId) {
            }
        }));

        SwingUtilities.invokeAndWait(() -> fireMousePressed(row.panel()));

        assertThat(selectedProvider).hasValue("LM Studio");
        assertThat(selectedModel).hasValue("local-model");
    }

    @Test
    @DisplayName("Non-primary mouse presses do not select models or toggle favorites")
    void mousePressed_whenButtonIsNotPrimary_ignoresActivation() throws Exception {
        var selectCalls = new AtomicInteger();
        var toggleCalls = new AtomicInteger();
        ModelRowComponent row = callOnEdt(() -> selectableRow(new ModelRowComponent.Listener() {
            @Override
            public void onSelect(String providerName, String modelId) {
                selectCalls.incrementAndGet();
            }

            @Override
            public void onToggleFavorite(String providerName, String modelId) {
                toggleCalls.incrementAndGet();
            }

            @Override
            public void onMouseEnter(String providerName, String modelId) {
            }
        }));

        SwingUtilities.invokeAndWait(() -> {
            fireMousePressed(row.panel(), MouseEvent.BUTTON3);
            fireMousePressed(favoriteLabel(row), MouseEvent.BUTTON3);
        });

        assertThat(selectCalls).hasValue(0);
        assertThat(toggleCalls).hasValue(0);
    }

    @Test
    @DisplayName("Disabled favorite stars keep the unavailable tooltip after state refreshes")
    void updateFavoriteState_whenRowIsNotSelectable_keepsUnavailableTooltip() throws Exception {
        ModelRowComponent row = callOnEdt(() -> new ModelRowComponent(
                "LM Studio",
                "local-model",
                false,
                false,
                false,
                false,
                false,
                noOpListener()
        ));

        String tooltip = callOnEdt(() -> {
            row.updateFavoriteState(true);
            return disabledFavoriteLabel(row).getToolTipText();
        });

        assertThat(tooltip).isEqualTo("LM Studio server is unavailable");
    }

    @Test
    @DisplayName("Image-capable models show the native image capability icon")
    void updateCapabilities_whenImageInputIsSupported_showsImageCapabilityIcon() throws Exception {
        CapabilityIconState iconState = callOnEdt(() -> {
            var row = new ModelRowComponent(
                    "Anthropic",
                    "claude-sonnet",
                    true,
                    false,
                    true,
                    false,
                    false,
                    noOpListener()
            );
            JLabel capabilityLabel = labelWithTooltip(row, "Supports Image Input Natively");
            return new CapabilityIconState(capabilityLabel.isVisible(), capabilityLabel.getIcon() != null);
        });

        assertThat(iconState.visible()).isTrue();
        assertThat(iconState.iconPresent()).isTrue();
    }

    @Test
    @DisplayName("Favorite star toggles only once on mouse press")
    void mousePressed_whenFavoriteStarPressed_togglesFavoriteOnce() throws Exception {
        var toggleCalls = new AtomicInteger();
        ModelRowComponent row = callOnEdt(() -> selectableRow(new ModelRowComponent.Listener() {
            @Override
            public void onSelect(String providerName, String modelId) {
            }

            @Override
            public void onToggleFavorite(String providerName, String modelId) {
                toggleCalls.incrementAndGet();
            }

            @Override
            public void onMouseEnter(String providerName, String modelId) {
            }
        }));

        SwingUtilities.invokeAndWait(() -> fireMousePressed(favoriteLabel(row)));

        assertThat(toggleCalls).hasValue(1);
    }

    @Test
    @DisplayName("Model row clips at whole code points and restores the full label when widened")
    void resize_whenModelIdContainsSupplementaryCodePoint_clipsWithoutSplittingIt() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            String firstTwoCodePoints = "A\uD83D\uDE00";
            String modelId = firstTwoCodePoints + "-local-model";
            var row = new ModelRowComponent("LM Studio", modelId, true, false, false, false, false, noOpListener());
            JPanel panel = row.panel();
            var label = (JLabel) ((BorderLayout) panel.getLayout()).getLayoutComponent(BorderLayout.CENTER);
            label.setFont(new Font(Font.DIALOG, Font.PLAIN, 24));
            var metrics = label.getFontMetrics(label.getFont());
            int ellipsisWidth = metrics.stringWidth("…");
            int wholeCodePointWidth = metrics.stringWidth(firstTwoCodePoints) + ellipsisWidth;

            resizeNameLabel(panel, label, wholeCodePointWidth - 1);
            assertThat(label.getText()).isEqualTo("A…");
            assertThat(label.getToolTipText()).isEqualTo(modelId);
            assertThat(label.getAccessibleContext().getAccessibleDescription()).isEqualTo(modelId);
            assertThat(row.modelId()).isEqualTo(modelId);

            resizeNameLabel(panel, label, wholeCodePointWidth);
            assertThat(label.getText()).isEqualTo(firstTwoCodePoints + "…");

            resizeNameLabel(panel, label, ellipsisWidth - 1);
            assertThat(label.getText()).isEqualTo("…");

            resizeNameLabel(panel, label, metrics.stringWidth(modelId));
            assertThat(label.getText()).isEqualTo(modelId);
            assertThat(label.getToolTipText()).isNull();
        });
    }

    private static void resizeNameLabel(JPanel panel, JLabel label, int width) {
        label.setSize(width, 32);
        var event = new ComponentEvent(panel, ComponentEvent.COMPONENT_RESIZED);
        for (var listener : panel.getComponentListeners()) {
            listener.componentResized(event);
        }
    }

    private static ModelRowComponent.Listener noOpListener() {
        return new ModelRowComponent.Listener() {
            @Override
            public void onSelect(String providerName, String modelId) {
            }

            @Override
            public void onToggleFavorite(String providerName, String modelId) {
            }

            @Override
            public void onMouseEnter(String providerName, String modelId) {
            }
        };
    }

    private static ModelRowComponent selectableRow(ModelRowComponent.Listener listener) {
        return new ModelRowComponent(
                "LM Studio",
                "local-model",
                true,
                false,
                false,
                false,
                false,
                listener
        );
    }

    private static JLabel disabledFavoriteLabel(ModelRowComponent row) {
        for (Component component : row.panel().getComponents()) {
            if (component instanceof JPanel panel) {
                for (Component child : panel.getComponents()) {
                    if (child instanceof JLabel label && !label.isEnabled()) {
                        return label;
                    }
                }
            }
        }
        throw new AssertionError("Disabled favorite label not found");
    }

    private static JLabel favoriteLabel(ModelRowComponent row) {
        return labelWithTooltip(row, "Add to favorites");
    }

    private static JLabel labelWithTooltip(ModelRowComponent row, String tooltip) {
        for (Component component : row.panel().getComponents()) {
            if (component instanceof JPanel panel) {
                for (Component child : panel.getComponents()) {
                    if (child instanceof JLabel label && tooltip.equals(label.getToolTipText())) {
                        return label;
                    }
                }
            }
        }
        throw new AssertionError("Label with tooltip '%s' not found".formatted(tooltip));
    }

    private static <T> T callOnEdt(Callable<T> action) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            return action.call();
        }

        var result = new AtomicReference<T>();
        var error = new AtomicReference<Throwable>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(action.call());
            } catch (Throwable t) {
                error.set(t);
            }
        });
        if (error.get() instanceof Exception e) {
            throw e;
        }
        if (error.get() instanceof Error e) {
            throw e;
        }
        if (error.get() != null) {
            throw new AssertionError(error.get());
        }
        return result.get();
    }

    private static void fireMousePressed(Component component) {
        fireMousePressed(component, MouseEvent.BUTTON1);
    }

    private static void fireMousePressed(Component component, int button) {
        MouseEvent event = new MouseEvent(
                component,
                MouseEvent.MOUSE_PRESSED,
                System.currentTimeMillis(),
                0,
                1,
                1,
                1,
                false,
                button
        );
        for (var listener : component.getMouseListeners()) {
            listener.mousePressed(event);
        }
    }

    private record CapabilityIconState(boolean visible, boolean iconPresent) {
    }
}
