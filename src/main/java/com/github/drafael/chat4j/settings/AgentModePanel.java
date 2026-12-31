package com.github.drafael.chat4j.settings;

import com.formdev.flatlaf.util.SystemFileChooser;
import com.formdev.flatlaf.util.SystemInfo;
import com.github.drafael.chat4j.chat.agent.external.AgentDiscovery;
import com.github.drafael.chat4j.chat.agent.external.AgentDiscovery.Candidate;
import com.github.drafael.chat4j.persistence.settings.SettingsRepository;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.HierarchyEvent;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

import static java.util.Collections.emptyList;

public class AgentModePanel extends AbstractSettingsPanel implements AsyncPendingSettingsSaveParticipant {

    private static final int PROMPT_SAVE_DEBOUNCE_MILLIS = 300;

    private final AgentModeSettings agentModeSettings;
    private final SettingsWriteQueue writeQueue = new SettingsWriteQueue("agent-mode-settings-save-");
    private final JComboBox<String> agents = new JComboBox<>();
    private final JTextField executablePath = new JTextField();
    private final JButton refresh = new JButton("Refresh");
    private final JButton choose = new JButton("Choose executable…");
    private final JButton reset = new JButton("Use PATH");
    private List<Candidate> candidates = emptyList();
    private CompletableFuture<Boolean> agentOperation = CompletableFuture.completedFuture(true);
    private final JTextArea promptAppendArea;
    private final Timer promptSaveTimer;
    private SaveRequest latestRequest;
    private SaveRequest failedRequest;
    private String lastEnqueuedPrompt;
    private String lastSaveError = "";
    private boolean disposed;

    public AgentModePanel(SettingsRepository settingsRepo) {
        this(settingsRepo, null);
    }

    AgentModePanel(SettingsRepository settingsRepo, Function<String, Path> executableChooser) {
        super(settingsRepo);
        agentModeSettings = new AgentModeSettings(settingsRepo);

        JPanel form = createFormPanel("Agents");
        GridBagConstraints gbc = createFormConstraints();
        int row = addAgentControls(form, gbc, executableChooser == null ? this::chooseExecutable : executableChooser);
        row = addSectionHeader(form, gbc, row, "Legacy Agent Mode");

        promptAppendArea = new JTextArea(6, 40);
        promptAppendArea.setName("agentSystemPromptAppendArea");
        promptAppendArea.setLineWrap(true);
        promptAppendArea.setWrapStyleWord(true);
        promptAppendArea.setText(agentModeSettings.resolveSystemPromptAppend());
        lastEnqueuedPrompt = promptAppendArea.getText();

        JScrollPane promptScrollPane = new JScrollPane(promptAppendArea);
        promptScrollPane.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        promptScrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        promptScrollPane.setPreferredSize(new Dimension(420, 130));
        addRow(form, gbc, row++, "Prompt addendum", promptScrollPane);
        row = addSectionHint(form, gbc, row, "This addendum is not sent to installed agents.");
        addVerticalSpacer(form, gbc, row);

        promptSaveTimer = new Timer(PROMPT_SAVE_DEBOUNCE_MILLIS, e -> enqueuePromptSave());
        promptSaveTimer.setRepeats(false);
        installPromptPersistence();
    }

    private int addAgentControls(JPanel form, GridBagConstraints gbc, Function<String, Path> executableChooser) {
        int row = addSectionHint(form, gbc, 0, "Refresh does not start agents. Sign in with the agent’s CLI.");
        agents.setName("agentSelector");
        agents.getAccessibleContext().setAccessibleName("Installed agent and availability");
        agents.addActionListener(e -> showCandidate());
        refresh.setName("agentRefresh");
        refresh.addActionListener(e -> loadCandidates(true, null));
        addRow(form, gbc, row++, "Agent", controls(withPreferredWidth(agents, 300), refresh));

        executablePath.setName("agentExecutablePath");
        executablePath.setEditable(false);
        addRow(form, gbc, row++, "Executable", withPreferredWidth(executablePath, 400));
        choose.setName("agentChooseExecutable");
        choose.addActionListener(e -> {
            Candidate selected = candidates.get(agents.getSelectedIndex());
            Path path = executableChooser.apply("Select " + selected.displayName() + " executable");
            if (path != null) {
                loadCandidates(true, settings -> AgentDiscovery.setOverride(settings, selected.id(), path));
            }
        });
        reset.setName("agentUsePath");
        reset.addActionListener(e -> {
            Candidate selected = candidates.get(agents.getSelectedIndex());
            loadCandidates(true, settings -> AgentDiscovery.setOverride(settings, selected.id(), null));
        });
        row = addFullWidthRow(form, gbc, row, controls(choose, reset));
        if (SystemInfo.isWindows) {
            row = addSectionHint(form, gbc, row, "Select a native .exe file. Windows .cmd and .bat shims are not supported.");
        }
        row = addSectionHint(form, gbc, row, "Claude Code requires the claude-agent-acp adapter, not the claude CLI alone.");
        row = addSectionHint(form, gbc, row, "Pi can run tools without asking for approval. Only open workspaces you trust.");
        showCandidate();
        addHierarchyListener(e -> {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0 && isShowing() && candidates.isEmpty()) {
                loadCandidates(false, null);
            }
        });
        return row;
    }

    private JPanel controls(JComponent first, JButton second) {
        var panel = new JPanel(new BorderLayout(6, 0));
        panel.setOpaque(false);
        panel.add(first, BorderLayout.CENTER);
        panel.add(second, BorderLayout.EAST);
        return panel;
    }

    private Path chooseExecutable(String title) {
        var chooser = new SystemFileChooser();
        chooser.setDialogTitle(title);
        chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        chooser.setFileHidingEnabled(false);
        return chooser.showOpenDialog(this) == SystemFileChooser.APPROVE_OPTION && chooser.getSelectedFile() != null
                ? chooser.getSelectedFile().toPath() : null;
    }

    private void showCandidate() {
        int index = agents.getSelectedIndex();
        Candidate selected = index < 0 ? null : candidates.get(index);
        agents.setEnabled(selected != null);
        choose.setEnabled(selected != null);
        reset.setEnabled(selected != null && selected.overridden());
        String path = selected == null ? "" : selected.path();
        executablePath.setText(selected != null && path.isEmpty() ? "Not found on PATH" : path);
        executablePath.setCaretPosition(0);
    }

    private void loadCandidates(boolean notify, Consumer<SettingsRepository> change) {
        if (disposed || !agentOperation.isDone()) {
            return;
        }
        int selection = Math.max(0, agents.getSelectedIndex());
        agents.setEnabled(false);
        choose.setEnabled(false);
        reset.setEnabled(false);
        refresh.setEnabled(false);
        setStatusInfo("Checking installed agents…");
        SettingsRepository settings = settingsRepo();
        agentOperation = CompletableFuture.supplyAsync(() -> {
            if (change != null) {
                change.accept(settings);
            }
            return AgentDiscovery.candidates(settings);
        }, Thread::startVirtualThread).handleAsync((result, error) -> {
            if (disposed) {
                return false;
            }
            refresh.setEnabled(true);
            if (error != null) {
                showCandidate();
                if (change == null) {
                    setStatusError("Could not check installed agents.");
                    return true;
                }
                lastSaveError = error.getCause() instanceof IllegalArgumentException
                        ? "Select a directly executable agent file."
                        : "Could not save the agent executable setting.";
                setStatusError(lastSaveError);
                return false;
            }
            displayCandidates(result, selection);
            setStatusInfo(change == null ? "" : STATUS_SAVED);
            if (notify) {
                AgentDiscovery.refresh();
            }
            return true;
        }, SwingUtilities::invokeLater);
    }

    private void displayCandidates(List<Candidate> result, int selection) {
        candidates = result;
        agents.removeAllItems();
        for (Candidate candidate : candidates) {
            String status = candidate.installation() == null ? "Unavailable" : "Found (unverified)";
            agents.addItem(candidate.displayName() + " — " + status);
        }
        agents.setSelectedIndex(selection);
        showCandidate();
    }

    private void installPromptPersistence() {
        promptAppendArea.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                enqueuePromptSave();
            }
        });
        promptAppendArea.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                promptSaveTimer.restart();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                promptSaveTimer.restart();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                promptSaveTimer.restart();
            }
        });
    }

    private void enqueuePromptSave() {
        promptSaveTimer.stop();
        String prompt = promptAppendArea.getText();
        if (prompt.equals(lastEnqueuedPrompt)) {
            return;
        }
        lastEnqueuedPrompt = prompt;
        enqueueSave(() -> agentModeSettings.persistSystemPromptAppend(prompt), false);
    }

    private void enqueueSave(Runnable mutation, boolean retry) {
        if (disposed) {
            return;
        }
        var completion = new CompletableFuture<Void>();
        var request = new SaveRequest(mutation, completion);
        latestRequest = request;
        if (!retry) {
            failedRequest = null;
            lastSaveError = "";
        }
        writeQueue.submit(mutation).whenComplete((ignored, error) ->
                SwingUtilities.invokeLater(() -> finishSave(request, error)));
    }

    private void finishSave(SaveRequest request, Throwable writeError) {
        Error fatalError = SettingsWriteQueue.fatalError(writeError);
        try {
            if (latestRequest == request) {
                if (writeError == null) {
                    failedRequest = null;
                    lastSaveError = "";
                    if (!disposed) {
                        setStatusInfo(STATUS_SAVED);
                    }
                } else {
                    failedRequest = request;
                    lastSaveError = "Failed to save prompt addendum setting";
                    if (!disposed) {
                        setStatusError(lastSaveError);
                    }
                }
            }
        } finally {
            request.completion().complete(null);
        }
        if (fatalError != null) {
            throw fatalError;
        }
    }

    @Override
    public CompletableFuture<Boolean> savePendingChangesAsync() {
        enqueuePromptSave();
        if (failedRequest != null) {
            enqueueSave(failedRequest.mutation(), true);
        }
        var result = new CompletableFuture<Boolean>();
        awaitStableSave(result);
        return agentOperation.isDone() ? result : result.thenCombine(agentOperation, (prompt, agent) -> prompt && agent);
    }

    private void awaitStableSave(CompletableFuture<Boolean> result) {
        SaveRequest observed = latestRequest;
        CompletableFuture<Void> completion = observed == null
                ? CompletableFuture.completedFuture(null)
                : observed.completion();
        completion.whenComplete((ignored, error) -> SwingUtilities.invokeLater(() -> {
            if (latestRequest != observed) {
                awaitStableSave(result);
            } else {
                result.complete(failedRequest == null);
            }
        }));
    }

    @Override
    public String lastSaveError() {
        return lastSaveError;
    }

    @Override
    public String settingsSectionName() {
        return "Agents";
    }

    void disposePanel() {
        if (disposed) {
            return;
        }
        disposed = true;
        promptSaveTimer.stop();
        writeQueue.close();
        disposeSettingsPanel();
    }

    private record SaveRequest(Runnable mutation, CompletableFuture<Void> completion) {
    }
}
