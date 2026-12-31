package com.github.drafael.chat4j.chat;

import com.formdev.flatlaf.util.SystemFileChooser;
import com.github.drafael.chat4j.chat.agent.external.AgentDiscovery;
import com.github.drafael.chat4j.chat.agent.external.AgentInstallation;
import com.github.drafael.chat4j.chat.composer.InputBar;
import com.github.drafael.chat4j.chat.ui.AgentIcons;
import com.github.drafael.chat4j.menu.ViewMenuFactory;
import com.github.drafael.chat4j.persistence.conversation.ConversationRepository.ConversationRecord;
import com.github.drafael.chat4j.util.Fonts;
import com.github.drafael.chat4j.util.PopupMenuSupport;
import com.github.drafael.chat4j.util.TitleBarUiSupport;
import java.awt.CardLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import static java.util.Collections.emptyList;

/** EDT-owned selection. A saved agent identity is independent of executable availability. */
final class AgentModeBar extends JPanel {
    private final InputBar input;
    private final BooleanSupplier startNew;
    private final BooleanSupplier canChange;
    private final BooleanSupplier hasConversation;
    private final Runnable changed;
    private final Supplier<List<AgentInstallation>> discovery;
    private final JPanel toggle = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
    private final JToggleButton chat = new JToggleButton();
    private final JToggleButton agent = new JToggleButton();
    private final JButton picker = new JButton();
    private final JMenu agentsMenu = new JMenu("Agents");
    private final JPopupMenu agentPopup = PopupMenuSupport.configureNativeSafePopup(new JPopupMenu());
    private JMenu modelsMenu;
    private JMenu viewMenu;
    private final JButton refresh = new JButton("Refresh");
    private final JLabel status = new JLabel();
    private final CardLayout layout = new CardLayout();
    private final JPanel selectors = new JPanel(layout);
    private final AutoCloseable subscription;
    private List<AgentInstallation> installations = emptyList();
    private String agentId;
    private Path workspace;
    private String sessionId;
    private boolean legacy;
    private boolean disposed;
    private long scan;
    private long workspaceCheck;
    private boolean workspaceReady;
    private boolean workspaceMissing;

    AgentModeBar(
            JComponent modelPicker,
            InputBar input,
            BooleanSupplier startNew,
            BooleanSupplier canChange,
            BooleanSupplier hasConversation,
            Runnable changed,
            Supplier<List<AgentInstallation>> discovery
    ) {
        super(new GridBagLayout());
        this.input = input;
        this.startNew = startNew;
        this.canChange = canChange;
        this.hasConversation = hasConversation;
        this.changed = changed;
        this.discovery = discovery;
        setOpaque(false);
        Icon chatIcon = TitleBarUiSupport.loadIcon(AgentModeBar.class, "/icons/titlebar/chat-mode.svg");
        Icon agentIcon = TitleBarUiSupport.loadIcon(AgentModeBar.class, "/icons/titlebar/agent-mode.svg");
        TitleBarUiSupport.configureToggle(chat, "first", "Chat", chatIcon, "Chat");
        TitleBarUiSupport.configureToggle(agent, "last", "Agentic", agentIcon, "Agentic");
        var modes = new ButtonGroup();
        modes.add(chat);
        modes.add(agent);
        chat.addActionListener(e -> select(null, null));
        agent.addActionListener(e -> enterAgentic());
        picker.addActionListener(e -> toggleAgentPopup());
        refresh.addActionListener(e -> discover());
        toggle.setOpaque(false);
        toggle.add(chat);
        toggle.add(agent);
        add(toggle);
        picker.putClientProperty("JButton.buttonType", "borderless");
        picker.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        picker.setRequestFocusEnabled(false);
        picker.setHorizontalAlignment(SwingConstants.LEADING);
        picker.setMargin(new Insets(0, 7, 0, 7));
        picker.setIconTextGap(6);
        Fonts.apply(picker, Font.BOLD, Fonts.SIZE_BODY);
        selectors.setOpaque(false);
        selectors.add(modelPicker, "chat");
        selectors.add(picker, "agent");
        selectors.setMinimumSize(new Dimension());
        var slot = new GridBagConstraints();
        slot.fill = GridBagConstraints.BOTH;
        slot.weightx = 1;
        slot.weighty = 1;
        slot.insets = new Insets(0, 4, 0, 4);
        add(selectors, slot);
        add(status);
        add(refresh);
        input.hideLegacyAgentControls();
        subscription = AgentDiscovery.onChange(() -> SwingUtilities.invokeLater(this::discover));
        render();
        discover();
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension size = super.getPreferredSize();
        if (getParent() != null && getParent().getWidth() > 0) {
            size.width = Math.min(size.width, getParent().getWidth());
        }
        return size;
    }

    void discover() {
        if (disposed) {
            return;
        }
        long request = ++scan;
        CompletableFuture.supplyAsync(discovery, Thread::startVirtualThread)
                .whenComplete((result, error) -> SwingUtilities.invokeLater(() -> {
                    if (disposed || request != scan) {
                        return;
                    }
                    installations = error == null ? result : emptyList();
                    checkWorkspace();
                }));
    }

    boolean available() {
        return !installations.isEmpty();
    }

    boolean agentic() {
        return legacy || agentId != null;
    }

    private AgentInstallation selected() {
        return installations.stream().filter(item -> item.id().equals(agentId)).findFirst().orElse(null);
    }

    ExecutionTarget.Agent target() {
        AgentInstallation selected = selected();
        return selected == null || !workspaceReady ? null : new ExecutionTarget.Agent(selected, workspace, sessionId);
    }

    void toggle() {
        if (agentic()) {
            select(null, null);
        } else {
            enterAgentic();
        }
    }

    void enterAgentic() {
        if (!agentic() && available()) {
            select(installations.getFirst().id(), null);
        } else {
            render();
        }
    }

    void installMenu(JMenuBar bar, JMenu models, JMenu viewMenu) {
        modelsMenu = models;
        this.viewMenu = viewMenu;
        if (agentsMenu.getParent() != bar) {
            // Provider refreshes continue updating the original Model menu while it is hidden.
            agentsMenu.setVisible(agentic());
            bar.add(agentsMenu, bar.getComponentIndex(models) + 1);
        }
        updateMenus();
        updateEnabled();
    }

    private void updateMenus() {
        if (modelsMenu == null) {
            return;
        }
        modelsMenu.setVisible(!agentic());
        agentsMenu.setVisible(agentic());
        agentsMenu.removeAll();
        if (agentic()) {
            installations.forEach(item -> agentsMenu.add(agentOption(item, true)));
        }
    }

    private JMenuItem agentOption(AgentInstallation item, boolean menuBar) {
        boolean selected = item.id().equals(agentId);
        JMenuItem option;
        if (menuBar) {
            option = new JRadioButtonMenuItem(item.displayName(), selected);
            option.setIcon(AgentIcons.forMenuBar(item.id(), option));
        } else {
            // FlatLaf paints a square behind a selected radio item's custom icon.
            String label = selected ? item.displayName() + "  ✓" : item.displayName();
            option = new JMenuItem(label, AgentIcons.forAgent(item.id()));
        }
        option.setToolTipText(item.executable().toString());
        option.addActionListener(e -> select(item.id(), workspace));
        return option;
    }

    boolean canSwitchAgent() {
        return agentic() && canChange.getAsBoolean()
                && installations.stream().anyMatch(item -> !item.id().equals(agentId));
    }

    void toggleAgentPopup() {
        if (agentPopup.isVisible()) {
            agentPopup.setVisible(false);
        } else if (picker.isEnabled() && picker.isShowing()) {
            agentPopup.removeAll();
            installations.forEach(item -> agentPopup.add(agentOption(item, false)));
            agentPopup.show(picker, 0, picker.getHeight());
        }
    }

    boolean canChooseWorkspace() {
        return canChange.getAsBoolean() && selected() != null;
    }

    void chooseWorkspace() {
        if (!canChooseWorkspace()) {
            return;
        }
        var chooser = new SystemFileChooser();
        chooser.setFileSelectionMode(SystemFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("Choose a trusted workspace for " + selected().displayName());
        if (chooser.showOpenDialog(this) == SystemFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null) {
            select(agentId, chooser.getSelectedFile().toPath().toAbsolutePath().normalize());
        }
    }

    private void select(String id, Path folder) {
        if (!canChange.getAsBoolean() || (!legacy && Objects.equals(agentId, id) && Objects.equals(workspace, folder))) {
            render();
            return;
        }
        ComposerState draft = input.getComposerState();
        if (id != null && (!draft.attachments().isEmpty() || !draft.activeSkills().isEmpty())) {
            input.showValidationMessage("Remove attachments and Chat skills before switching to Agentic.");
            render();
            return;
        }
        if (hasConversation.getAsBoolean()) {
            if (!draft.isEmpty()) {
                input.showValidationMessage("Save or clear this draft before starting a different conversation.");
                render();
                return;
            }
            if (!startNew.getAsBoolean()) {
                render();
                return;
            }
        }
        agentId = id;
        workspace = folder;
        sessionId = null;
        legacy = false;
        input.clearValidationMessage();
        checkWorkspace();
        input.requestInputFocus();
    }

    void restore(ConversationRecord record) {
        agentId = record == null ? null : record.agentId();
        legacy = record != null && agentId == null && record.agentModeEnabled();
        sessionId = record == null ? null : record.agentSessionId();
        workspace = null;
        if (agentId != null && record.agentProjectRoot() != null) {
            try {
                Path saved = Path.of(record.agentProjectRoot());
                if (saved.isAbsolute()) {
                    workspace = saved.normalize();
                }
            } catch (InvalidPathException ignored) {
                // Keep the binding visible even if this OS cannot represent the original path.
            }
        }
        checkWorkspace();
    }

    private void checkWorkspace() {
        long request = ++workspaceCheck;
        Path folder = workspace;
        workspaceReady = false;
        workspaceMissing = false;
        render();
        changed.run();
        if (folder == null || selected() == null) {
            return;
        }
        CompletableFuture.supplyAsync(() -> Files.isDirectory(folder), Thread::startVirtualThread)
                .whenComplete((exists, error) -> SwingUtilities.invokeLater(() -> {
                    if (disposed || workspaceCheck != request) {
                        return;
                    }
                    workspaceReady = error == null && Boolean.TRUE.equals(exists);
                    workspaceMissing = !workspaceReady;
                    render();
                    changed.run();
                }));
    }

    void updateEnabled() {
        boolean mutable = canChange.getAsBoolean();
        agent.setEnabled(mutable);
        chat.setEnabled(mutable);
        picker.setEnabled(mutable && available());
        agentsMenu.setEnabled(picker.isEnabled());
        if (viewMenu != null) {
            ViewMenuFactory.syncDropdown(viewMenu, agentic(), picker.isEnabled());
        }
        if (!agentic() || !picker.isEnabled()) {
            agentPopup.setVisible(false);
        }
    }

    private void render() {
        AgentInstallation selected = selected();
        toggle.setVisible(available());
        chat.setSelected(!agentic());
        agent.setSelected(agentic());
        layout.show(selectors, agentic() ? "agent" : "chat");
        updateMenus();
        picker.setText(legacy ? "Legacy Agent" : selected == null ? "Agent unavailable" : selected.displayName() + " ▾");
        picker.setIcon(agentId == null ? null : AgentIcons.forAgent(agentId));
        String tooltip = selected == null ? null : selected.executable().toString();
        if (selected != null && "pi".equals(selected.id())) {
            tooltip = "Pi may run tools without asking. " + tooltip;
        }
        picker.setToolTipText(tooltip);
        refresh.setVisible(agentic() && !legacy && (selected == null || workspaceMissing));
        status.setVisible(agentic() && (legacy || selected == null || workspaceMissing));
        status.setText(legacy ? "Read only · Start a new conversation"
                : selected == null ? "Settings → Agents" : "Workspace unavailable");
        input.setExternalMode(agentic(), target() != null, workspace, this::chooseWorkspace);
        updateEnabled();
    }

    void dispose() {
        disposed = true;
        agentPopup.setVisible(false);
        try {
            subscription.close();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
