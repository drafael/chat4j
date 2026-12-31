package com.github.drafael.chat4j.chat.composer;

import com.github.drafael.chat4j.chat.ui.WrapLayout;
import com.github.drafael.chat4j.chat.ui.RoundedImageIcon;
import com.github.drafael.chat4j.chat.ui.HoverRoundButton;
import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.formdev.flatlaf.icons.FlatFileViewDirectoryIcon;
import com.formdev.flatlaf.icons.FlatFileViewFileIcon;
import com.formdev.flatlaf.util.SystemFileChooser;
import com.formdev.flatlaf.util.SystemInfo;
import com.github.drafael.chat4j.chat.ComposerState;
import com.github.drafael.chat4j.chat.ui.InputComposerShellPanel;
import com.github.drafael.chat4j.chat.ui.InputIconButton;
import com.github.drafael.chat4j.chat.ui.InputIconToggleButton;
import com.github.drafael.chat4j.provider.api.ReasoningLevel;
import com.github.drafael.chat4j.provider.api.ReasoningOptions;
import com.github.drafael.chat4j.util.Fonts;
import com.github.drafael.chat4j.util.PopupMenuSupport;
import com.sun.jna.Callback;
import com.sun.jna.Function;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import java.awt.*;
import java.awt.event.AWTEventListener;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;
import javax.swing.text.DefaultEditorKit;
import javax.swing.text.JTextComponent;
import lombok.NonNull;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.commons.lang3.Validate;
import static java.util.Collections.emptyList;

public class InputBar extends JPanel {

    private static final int SHELL_ARC = 24;
    private static final int CHIP_ICON_SIZE = 12;
    private static final int ATTACH_ICON_SIZE = 16;
    private static final int COMMAND_CENTER_ICON_SIZE = ATTACH_ICON_SIZE;
    private static final int MIC_ICON_SIZE = ATTACH_ICON_SIZE;
    private static final int SEND_ICON_SIZE = ATTACH_ICON_SIZE;
    private static final int THINKING_ICON_SIZE = ATTACH_ICON_SIZE;
    private static final int WEB_SEARCH_ICON_SIZE = ATTACH_ICON_SIZE;
    private static final int AGENT_ICON_SIZE = ATTACH_ICON_SIZE;
    private static final int CLEAR_CHAT_ICON_SIZE = ATTACH_ICON_SIZE;
    private static final int STOP_ICON_SIZE = 24;
    private static final int STOP_BUTTON_SIZE = 28;
    private static final int INPUT_ICON_BUTTON_SIZE = 26;
    private static final int INPUT_ICON_BUTTON_ARC = 9;
    private static final String CHAT_PLACEHOLDER = "Ask a question…  / for skills";
    private static final String INPUT_ICON_BUTTON_ACTIVE = "chat4j.inputIconButton.active";
    private static final int PROJECT_ROOT_BUTTON_HEIGHT = 24;
    private static final int PROJECT_ROOT_BUTTON_MIN_WIDTH = 72;
    private static final int MENU_ICON_SIZE = 14;
    private static final float CHIP_HOVER_BG_DELTA = 0.09f;
    private static final float CHIP_HOVER_BORDER_DELTA = 0.12f;
    private static final Map<String, Icon> CHIP_ICON_CACHE = new ConcurrentHashMap<>();

    private final JTextArea textArea;
    private final JScrollPane scrollPane;
    private final JPanel chipsPanel;
    private final JPanel composerShell;
    private final JButton attachButton;
    private final JButton commandCenterButton;
    private final JButton thinkingButton;
    private final JToggleButton webSearchButton;
    private final JToggleButton agentModeButton;
    private final JButton clearChatButton;
    private final JButton micButton;
    private final JButton sendButton;
    private final InputRecordingPanel recordingPanel;
    private final JPanel actionsRow;
    private final CardLayout modeLayout = new CardLayout();
    private final JPanel modeControls = new JPanel(modeLayout);
    private final JButton workspaceButton = new JButton();
    private final FileDropTransferHandler attachmentTransferHandler = new FileDropTransferHandler(this::addAttachments);
    private final JPanel composerBottomPanel;
    private final JPopupMenu reasoningLevelMenu = PopupMenuSupport.configureNativeSafePopup(new JPopupMenu());
    private final Map<ReasoningLevel, JRadioButtonMenuItem> reasoningLevelItems = new LinkedHashMap<>();
    private final JPanel projectRootRowPanel;
    private final JLabel projectRootIconLabel;
    private final JButton projectRootButton;
    private final JLabel agentAccessLabel;
    private final JLabel validationLabel;
    private JButton cancelGenerationButton;
    private final JPopupMenu slashPopupMenu = PopupMenuSupport.configureNativeSafePopup(new JPopupMenu());
    private final SlashPopupPanel slashPopupContentPanel = new SlashPopupPanel(
            this::resolveListBackground,
            this::resolvePopupBorderColor
    );
    private JScrollPane slashPopupScrollPane;
    private AWTEventListener slashPopupOutsideClickListener;
    private boolean slashPopupOutsideClickListenerInstalled;
    private final DefaultListModel<SkillCommand> slashSuggestions = new DefaultListModel<>();
    private final JList<SkillCommand> slashSuggestionsList = new JList<>(slashSuggestions) {
        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }
    };
    private final List<ComposerAttachment> attachments = new ArrayList<>();
    private final Map<Path, Icon> attachmentThumbnails = new HashMap<>();
    private final Set<Path> pendingAttachmentThumbnails = new HashSet<>();
    private final AtomicLong attachmentWorkCounter = new AtomicLong();
    private final List<String> activeSkills = new ArrayList<>();
    private final List<SkillCommand> availableSkills = new ArrayList<>();
    private final AtomicLong skillRefreshCounter = new AtomicLong();
    private boolean skillRefreshShutdown;
    private AttachmentSelectionPolicy attachmentSelectionPolicy = new AttachmentSelectionPolicy();
    private Runnable attachmentSelectionAppliedListener = () -> {};
    private Runnable nativeFocusRelease = () -> {};
    private final List<ActionListener> sendListeners = new ArrayList<>();
    private final List<ActionListener> commandCenterListeners = new ArrayList<>();
    private final List<ActionListener> clearChatListeners = new ArrayList<>();
    private final List<ActionListener> cancelGenerationListeners = new ArrayList<>();
    private final List<ActionListener> sttStartListeners = new ArrayList<>();
    private final List<ActionListener> sttStopListeners = new ArrayList<>();
    private final List<ActionListener> sttCancelListeners = new ArrayList<>();
    private final List<Consumer<ReasoningLevel>> reasoningLevelListeners = new ArrayList<>();
    private final List<Consumer<Boolean>> webSearchEnabledListeners = new ArrayList<>();
    private final List<Consumer<Boolean>> agentModeListeners = new ArrayList<>();
    private final List<Consumer<Path>> agentProjectRootListeners = new ArrayList<>();
    private boolean sendOnEnter = true;
    private ReasoningLevel reasoningLevel = ReasoningLevel.OFF;
    private ReasoningOptions reasoningOptions = ReasoningOptions.UNAVAILABLE;
    private boolean webSearchAvailable = false;
    private boolean webSearchEnabled = false;
    private boolean webSearchLockedEnabled = false;
    private boolean agentModeAvailable = false;
    private boolean agentModeEnabled = false;
    private boolean agentModeRequested = false;
    private boolean clearChatAvailable = false;
    private Path agentProjectRoot;
    private int slashTokenStart = -1;
    private ProjectRootChooser projectRootChooser = parent -> showProjectRootChooser(parent, null);
    private boolean sttAvailable;
    private boolean preparingSpeechToText;
    private boolean recording;
    private boolean transcribing;
    private boolean normalComposeMode = true;
    private boolean conversationBusy;
    private boolean providerReady;
    private boolean legacyAgentControlsHidden;
    private boolean agentic;
    private boolean externalReady;
    private Runnable chooseWorkspace;

    public InputBar() {
        setLayout(new BorderLayout());

        textArea = new JTextArea(3, 40);
        textArea.setLineWrap(true);
        textArea.setWrapStyleWord(true);
        textArea.setOpaque(false);
        textArea.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        Fonts.apply(textArea, Font.PLAIN, Fonts.SIZE_BODY_LARGE);
        textArea.putClientProperty("JTextField.placeholderText", CHAT_PLACEHOLDER);
        textArea.putClientProperty(FlatClientProperties.STYLE, "border:0,0,0,0;background:null");
        textArea.putClientProperty("JComponent.outline", null);
        textArea.setTransferHandler(attachmentTransferHandler);
        textArea.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (handleSlashPopupKey(e)) {
                    return;
                }

                if (e.getKeyCode() == KeyEvent.VK_ESCAPE && isRecordingOrTranscribing()) {
                    e.consume();
                    fireSttCancel();
                    return;
                }

                if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                    if (sendOnEnter && !e.isShiftDown()) {
                        e.consume();
                        fireSend();
                    } else if (!sendOnEnter && (e.isControlDown() || e.isMetaDown())) {
                        e.consume();
                        fireSend();
                    }
                }
            }
        });
        textArea.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestInputFocus();
            }
        });

        textArea.setComponentPopupMenu(createEditContextMenu(textArea));

        textArea.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) {
                onInputChanged();
            }

            public void removeUpdate(DocumentEvent e) {
                onInputChanged();
            }

            public void changedUpdate(DocumentEvent e) {
                onInputChanged();
            }
        });

        scrollPane = new JScrollPane(textArea);
        scrollPane.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.setBorder(null);
        scrollPane.putClientProperty(FlatClientProperties.STYLE, "border:0,0,0,0");
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        scrollPane.getViewport().setBorder(null);

        chipsPanel = new JPanel(new WrapLayout(FlowLayout.LEFT, 2, 0));
        chipsPanel.setOpaque(false);
        chipsPanel.setVisible(false);

        attachButton = new InputIconButton(this::paintInputIconButtonBackground);
        configureInputIconButton(attachButton);
        attachButton.setIcon(attachIcon(UIManager.getColor("Label.foreground")));
        attachButton.setToolTipText("Attach files/images");
        attachButton.addActionListener(e -> openAttachmentPicker());

        commandCenterButton = new InputIconButton(this::paintInputIconButtonBackground);
        configureInputIconButton(commandCenterButton);
        commandCenterButton.setIcon(commandCenterIcon(UIManager.getColor("Label.foreground")));
        commandCenterButton.setToolTipText("Command center  %sP".formatted(SystemInfo.isMacOS ? "⌘" : "Ctrl+"));
        commandCenterButton.addActionListener(e -> fireCommandCenter());

        thinkingButton = new InputIconButton(this::paintInputIconButtonBackground);
        configureInputIconButton(thinkingButton);
        thinkingButton.addActionListener(e -> toggleReasoningSelector());
        initializeReasoningLevelMenu();

        webSearchButton = new InputIconToggleButton(this::paintInputIconButtonBackground);
        configureInputIconButton(webSearchButton);
        webSearchButton.setToolTipText("Web Search");
        webSearchButton.setVisible(false);
        webSearchButton.addActionListener(e -> onWebSearchButtonClicked());

        agentModeButton = new InputIconToggleButton(this::paintInputIconButtonBackground);
        configureInputIconButton(agentModeButton);
        agentModeButton.setToolTipText("Agent mode");
        agentModeButton.setVisible(false);
        agentModeButton.addActionListener(e -> onAgentModeButtonClicked());

        clearChatButton = new InputIconButton(this::paintInputIconButtonBackground);
        configureInputIconButton(clearChatButton);
        clearChatButton.setToolTipText("Clear chat");
        clearChatButton.setVisible(false);
        clearChatButton.addActionListener(e -> fireClearChat());

        micButton = new InputIconButton(this::paintInputIconButtonBackground);
        configureFocusableInputIconButton(micButton);
        micButton.setIcon(micIcon(UIManager.getColor("Label.foreground")));
        micButton.setToolTipText("Start speech recording (Escape cancels)");
        micButton.getAccessibleContext().setAccessibleName("Start speech recording");
        micButton.addActionListener(e -> fireSttStart());

        sendButton = new InputIconButton(this::paintInputIconButtonBackground);
        configureFocusableInputIconButton(sendButton);
        sendButton.setIcon(sendIcon(UIManager.getColor("Label.foreground")));
        sendButton.setToolTipText("Send message");
        sendButton.getAccessibleContext().setAccessibleName("Send message");
        sendButton.addActionListener(e -> fireSend());

        recordingPanel = new InputRecordingPanel(e -> fireSttStop(), e -> fireSttCancel());

        cancelGenerationButton = new JButton();
        cancelGenerationButton.putClientProperty("JButton.buttonType", "toolBarButton");
        cancelGenerationButton.putClientProperty(
                FlatClientProperties.STYLE,
                "focusWidth:0;innerFocusWidth:0;arc:10"
        );
        cancelGenerationButton.setFocusable(false);
        cancelGenerationButton.setToolTipText("Stop generation");
        cancelGenerationButton.setPreferredSize(new Dimension(STOP_BUTTON_SIZE, STOP_BUTTON_SIZE));
        cancelGenerationButton.setMinimumSize(new Dimension(STOP_BUTTON_SIZE, STOP_BUTTON_SIZE));
        cancelGenerationButton.setMaximumSize(new Dimension(STOP_BUTTON_SIZE, STOP_BUTTON_SIZE));
        cancelGenerationButton.setHorizontalAlignment(SwingConstants.CENTER);
        cancelGenerationButton.setVerticalAlignment(SwingConstants.CENTER);
        cancelGenerationButton.setMargin(new Insets(0, 0, 0, 0));
        cancelGenerationButton.setVisible(false);
        cancelGenerationButton.addActionListener(e -> fireCancelGeneration());

        var actionsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        actionsPanel.setOpaque(false);
        actionsPanel.add(attachButton);
        actionsPanel.add(commandCenterButton);
        actionsPanel.add(clearChatButton);

        var chatControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        chatControls.setOpaque(false);
        chatControls.add(thinkingButton);
        chatControls.add(webSearchButton);
        chatControls.add(agentModeButton);
        modeControls.setOpaque(false);
        modeControls.add(chatControls, "chat");
        modeControls.add(createWorkspaceControls(), "agentic");

        JPanel cancelPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        cancelPanel.setOpaque(false);
        cancelPanel.add(cancelGenerationButton);
        cancelPanel.add(micButton);
        cancelPanel.add(sendButton);

        actionsRow = new JPanel(new BorderLayout(0, 0));
        actionsRow.setOpaque(false);
        actionsRow.add(actionsPanel, BorderLayout.WEST);
        actionsRow.add(modeControls, BorderLayout.CENTER);
        actionsRow.add(cancelPanel, BorderLayout.EAST);

        projectRootIconLabel = new JLabel(new FlatFileViewDirectoryIcon());
        projectRootIconLabel.setVisible(false);

        projectRootButton = new JButton();
        projectRootButton.putClientProperty("JButton.buttonType", "toolBarButton");
        projectRootButton.putClientProperty(FlatClientProperties.STYLE, "focusWidth:0;innerFocusWidth:0;arc:8");
        projectRootButton.setFocusable(false);
        projectRootButton.setHorizontalAlignment(SwingConstants.LEFT);
        projectRootButton.setMargin(new Insets(0, 6, 0, 6));
        projectRootButton.setPreferredSize(new Dimension(PROJECT_ROOT_BUTTON_MIN_WIDTH, PROJECT_ROOT_BUTTON_HEIGHT));
        projectRootButton.setVisible(false);
        projectRootButton.addActionListener(e -> onProjectRootButtonClicked());

        agentAccessLabel = new JLabel("Full access");
        Fonts.apply(agentAccessLabel, Font.PLAIN, Fonts.SIZE_SMALL);
        agentAccessLabel.setVisible(false);

        projectRootRowPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        projectRootRowPanel.setOpaque(false);
        projectRootRowPanel.add(projectRootIconLabel);
        projectRootRowPanel.add(projectRootButton);
        projectRootRowPanel.add(agentAccessLabel);
        projectRootRowPanel.setVisible(false);

        validationLabel = new JLabel();
        Fonts.apply(validationLabel, Font.PLAIN, Fonts.SIZE_SMALL);
        validationLabel.setVisible(false);
        validationLabel.setAlignmentX(LEFT_ALIGNMENT);
        validationLabel.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                activateValidationAction();
            }
        });

        composerBottomPanel = new JPanel();
        composerBottomPanel.setOpaque(false);
        composerBottomPanel.setLayout(new BoxLayout(composerBottomPanel, BoxLayout.Y_AXIS));
        actionsRow.setAlignmentX(LEFT_ALIGNMENT);
        recordingPanel.setAlignmentX(LEFT_ALIGNMENT);
        projectRootRowPanel.setAlignmentX(LEFT_ALIGNMENT);
        composerBottomPanel.add(actionsRow);
        composerBottomPanel.add(recordingPanel);
        composerBottomPanel.add(Box.createVerticalStrut(4));
        composerBottomPanel.add(projectRootRowPanel);
        composerBottomPanel.add(validationLabel);

        composerShell = new InputComposerShellPanel(SHELL_ARC);
        composerShell.setLayout(new BorderLayout(0, 4));
        composerShell.setBorder(BorderFactory.createEmptyBorder(6, 4, 3, 4));
        composerShell.setTransferHandler(attachmentTransferHandler);
        composerShell.add(chipsPanel, BorderLayout.NORTH);
        composerShell.add(scrollPane, BorderLayout.CENTER);
        composerShell.add(composerBottomPanel, BorderLayout.SOUTH);

        configureSlashPopup();
        installSttEscapeBinding();

        applyThemeStyles();
        add(composerShell, BorderLayout.CENTER);

        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                updateProjectRootPresentation();
            }
        });
    }

    @Override
    public void addNotify() {
        super.addNotify();
        if (!skillRefreshShutdown) {
            refreshSkills();
        }
    }

    @Override
    public void removeNotify() {
        invalidateSkillRefresh();
        invalidateAttachmentWork();
        super.removeNotify();
    }

    public void beginShutdown() {
        skillRefreshShutdown = true;
        invalidateSkillRefresh();
        invalidateAttachmentWork();
    }

    void setAttachmentSelectionPolicyForTests(AttachmentSelectionPolicy attachmentSelectionPolicy) {
        this.attachmentSelectionPolicy = attachmentSelectionPolicy;
    }

    void setAttachmentSelectionAppliedListenerForTests(Runnable listener) {
        attachmentSelectionAppliedListener = listener == null ? () -> {} : listener;
    }

    private void invalidateSkillRefresh() {
        skillRefreshCounter.incrementAndGet();
        hideSlashPopup();
    }

    private void invalidateAttachmentWork() {
        attachmentWorkCounter.incrementAndGet();
        pendingAttachmentThumbnails.clear();
    }

    private JPanel createWorkspaceControls() {
        workspaceButton.putClientProperty("JButton.buttonType", "toolBarButton");
        workspaceButton.putClientProperty("html.disable", true);
        workspaceButton.setHorizontalAlignment(SwingConstants.LEFT);
        workspaceButton.setMinimumSize(new Dimension(PROJECT_ROOT_BUTTON_MIN_WIDTH, PROJECT_ROOT_BUTTON_HEIGHT));
        workspaceButton.setIcon(new FlatFileViewDirectoryIcon());
        workspaceButton.addActionListener(e -> chooseWorkspace.run());
        workspaceButton.setEnabled(false);

        var access = new JLabel("Agent-managed");
        Fonts.apply(access, Font.PLAIN, Fonts.SIZE_SMALL);
        var controls = new JPanel();
        controls.setOpaque(false);
        controls.setLayout(new BoxLayout(controls, BoxLayout.X_AXIS));
        controls.add(workspaceButton);
        controls.add(Box.createHorizontalStrut(6));
        controls.add(access);
        return controls;
    }

    private void configureInputIconButton(AbstractButton button) {
        button.putClientProperty("JButton.buttonType", "toolBarButton");
        button.putClientProperty(FlatClientProperties.STYLE, "focusWidth:0;innerFocusWidth:0;arc:8");
        button.setFocusable(false);
        button.setRolloverEnabled(true);
        button.setOpaque(false);
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setMargin(new Insets(0, 0, 0, 0));
        button.setHorizontalAlignment(SwingConstants.CENTER);
        button.setVerticalAlignment(SwingConstants.CENTER);
        Dimension size = new Dimension(INPUT_ICON_BUTTON_SIZE, INPUT_ICON_BUTTON_SIZE);
        button.setPreferredSize(size);
        button.setMinimumSize(size);
        button.setMaximumSize(size);
    }

    private void configureFocusableInputIconButton(AbstractButton button) {
        configureInputIconButton(button);
        button.setFocusable(true);
        button.putClientProperty(FlatClientProperties.STYLE, "focusWidth:1;innerFocusWidth:1;arc:8");
    }

    @Override
    public void updateUI() {
        super.updateUI();
        refreshDetachedPopupUis();
        applyThemeStyles();
        if (chipsPanel != null) {
            refreshChips();
        }
    }

    public String getText() {
        return textArea.getText().trim();
    }

    public String getRawText() {
        return textArea.getText();
    }

    public void setText(String text) {
        textArea.setText(StringUtils.defaultString(text));
        textArea.setCaretPosition(textArea.getDocument().getLength());
    }

    public ComposerState getComposerState() {
        return new ComposerState(textArea.getText(), attachments, activeSkills);
    }

    public void setComposerState(ComposerState state) {
        ComposerState safeState = state == null ? ComposerState.empty() : state;
        textArea.setText(safeState.text());
        textArea.setCaretPosition(textArea.getDocument().getLength());
        invalidateAttachmentWork();
        attachments.clear();
        attachmentThumbnails.clear();
        attachments.addAll(safeState.attachments());
        activeSkills.clear();
        activeSkills.addAll(safeState.activeSkills());
        refreshChips();
        hideSlashPopup();
        clearValidationMessage();
    }

    public void clear() {
        textArea.setText("");
        invalidateAttachmentWork();
        attachments.clear();
        attachmentThumbnails.clear();
        activeSkills.clear();
        refreshChips();
        hideSlashPopup();
        clearValidationMessage();
    }

    public void showValidationMessage(String message) {
        showValidationMessage(message, null, null);
    }

    public void showValidationMessage(String message, String actionLabel, Runnable action) {
        if (StringUtils.isBlank(message)) {
            clearValidationMessage();
            return;
        }

        if (StringUtils.isNotBlank(actionLabel) && action != null) {
            validationLabel.setText("<html>%s <a href='action'>%s</a></html>".formatted(message, actionLabel));
            validationLabel.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            validationLabel.putClientProperty("chat4j.validationAction", action);
        } else {
            validationLabel.setText(message);
            validationLabel.setCursor(Cursor.getDefaultCursor());
            validationLabel.putClientProperty("chat4j.validationAction", null);
        }
        validationLabel.setVisible(true);
        revalidate();
        repaint();
    }

    public void activateValidationAction() {
        Object action = validationLabel.getClientProperty("chat4j.validationAction");
        if (action instanceof Runnable runnable) {
            runnable.run();
        }
    }

    public void clearValidationMessage() {
        validationLabel.setText("");
        validationLabel.putClientProperty("chat4j.validationAction", null);
        validationLabel.setCursor(Cursor.getDefaultCursor());
        validationLabel.setVisible(false);
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        textArea.setEnabled(enabled);
        applyClearChatVisibility();
        recomputeComposerPresentation();
        updateInputButtonIcons();
    }

    public void addSendListener(ActionListener listener) {
        sendListeners.add(listener);
    }

    public void addCommandCenterListener(ActionListener listener) {
        commandCenterListeners.add(listener);
    }

    public void setSendOnEnter(boolean sendOnEnter) {
        this.sendOnEnter = sendOnEnter;
    }

    public void addClearChatListener(ActionListener listener) {
        clearChatListeners.add(listener);
    }

    public void addCancelGenerationListener(ActionListener listener) {
        cancelGenerationListeners.add(listener);
    }

    public void addSpeechToTextStartListener(ActionListener listener) {
        sttStartListeners.add(listener);
    }

    public void addSpeechToTextStopListener(ActionListener listener) {
        sttStopListeners.add(listener);
    }

    public void addSpeechToTextCancelListener(ActionListener listener) {
        sttCancelListeners.add(listener);
    }

    public void setSpeechToTextAvailable(boolean sttAvailable) {
        this.sttAvailable = sttAvailable;
        recomputeComposerPresentation();
    }

    public void setConversationBusy(boolean conversationBusy) {
        this.conversationBusy = conversationBusy;
        recomputeComposerPresentation();
    }

    public void setProviderReady(boolean providerReady) {
        this.providerReady = providerReady;
        recomputeComposerPresentation();
    }

    public void hideLegacyAgentControls() {
        legacyAgentControlsHidden = true;
        updateAgentModePresentation();
    }

    public void setExternalMode(boolean agentic, boolean ready, Path workspace, Runnable chooseWorkspace) {
        if (this.agentic != agentic) {
            this.agentic = agentic;
            textArea.putClientProperty("JTextField.placeholderText", agentic ? "Describe a task…" : CHAT_PLACEHOLDER);
            if (agentic) {
                hideSlashPopup();
                slashSuggestions.clear();
                invalidateAttachmentWork();
            }
            attachmentTransferHandler.setTextPasteOnly(agentic);
            modeLayout.show(modeControls, agentic ? "agentic" : "chat");
            attachButton.setVisible(!agentic);
            updateThinkingTogglePresentation();
            updateWebSearchPresentation();
            updateAgentModePresentation();
        }
        externalReady = ready;
        this.chooseWorkspace = chooseWorkspace;
        String name = workspace == null
                ? "Choose workspace"
                : ObjectUtils.firstNonNull(workspace.getFileName(), workspace).toString();
        workspaceButton.setText(name);
        workspaceButton.setToolTipText(workspace == null ? "Choose workspace" : "Change workspace: " + workspace);
        workspaceButton.getAccessibleContext().setAccessibleName(workspaceButton.getToolTipText());
        recomputeComposerPresentation();
    }

    public void setNormalComposeMode(boolean normalComposeMode) {
        this.normalComposeMode = normalComposeMode;
        recomputeComposerPresentation();
    }

    public void showPreparingSpeechToTextState() {
        preparingSpeechToText = true;
        recording = false;
        transcribing = false;
        textArea.setEditable(false);
        clearValidationMessage();
        hideSlashPopup();
        hideDetachedPopups();
        recordingPanel.startPreparing();
        recomputeComposerPresentation();
    }

    public void showRecordingState() {
        preparingSpeechToText = false;
        recording = true;
        transcribing = false;
        textArea.setEditable(false);
        clearValidationMessage();
        hideSlashPopup();
        hideDetachedPopups();
        recordingPanel.startRecording();
        recomputeComposerPresentation();
    }

    public void showTranscribingState() {
        preparingSpeechToText = false;
        recording = false;
        transcribing = true;
        textArea.setEditable(false);
        clearValidationMessage();
        recordingPanel.setTranscribing();
        recomputeComposerPresentation();
    }

    public void clearSpeechToTextState() {
        preparingSpeechToText = false;
        recording = false;
        transcribing = false;
        textArea.setEditable(true);
        recordingPanel.stop();
        recomputeComposerPresentation();
    }

    public void updateSpeechToTextLevel(double rms, double peak) {
        recordingPanel.addLevel(rms, peak);
    }

    private void hideDetachedPopups() {
        reasoningLevelMenu.setVisible(false);
    }

    public boolean isRecordingOrTranscribing() {
        return preparingSpeechToText || recording || transcribing;
    }

    public boolean isComposerMutable() {
        return !isRecordingOrTranscribing();
    }

    public void appendTranscriptToRawSnapshot(String rawSnapshot, String transcript) {
        String safeRaw = StringUtils.defaultString(rawSnapshot);
        String safeTranscript = StringUtils.trimToEmpty(transcript);
        if (safeTranscript.isBlank()) {
            return;
        }
        String separator = safeRaw.isBlank() || Character.isWhitespace(safeRaw.charAt(safeRaw.length() - 1)) ? "" : "\n";
        setText("%s%s%s".formatted(safeRaw, separator, safeTranscript));
    }

    public boolean isSendable() {
        return normalComposeMode && !conversationBusy && !isRecordingOrTranscribing()
                && (agentic ? externalReady : !isReasoningPending() && providerReady)
                && !getComposerState().isEmpty();
    }

    private void recomputeComposerPresentation() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::recomputeComposerPresentation);
            return;
        }
        boolean sttActive = isRecordingOrTranscribing();
        actionsRow.setVisible(!sttActive);
        recordingPanel.setVisible(sttActive);
        micButton.setVisible(sttAvailable && normalComposeMode && !conversationBusy && !sttActive);
        micButton.setEnabled(isEnabled() && micButton.isVisible());
        sendButton.setVisible(isSendable());
        sendButton.setEnabled(isSendable());
        boolean chatMutable = !agentic && isEnabled() && isComposerMutable();
        attachButton.setEnabled(chatMutable);
        commandCenterButton.setEnabled(isEnabled() && isComposerMutable());
        thinkingButton.setEnabled(chatMutable && !isReasoningPending());
        webSearchButton.setEnabled(chatMutable && webSearchAvailable && !webSearchLockedEnabled);
        agentModeButton.setEnabled(chatMutable && isAgentModeAvailable());
        workspaceButton.setEnabled(agentic && isEnabled() && !conversationBusy && !sttActive && chooseWorkspace != null);
        clearChatButton.setEnabled(isEnabled() && isComposerMutable());
        updateProjectRootPresentation();
        refreshChips();
        revalidate();
        repaint();
    }

    public void addReasoningLevelListener(Consumer<ReasoningLevel> listener) {
        if (listener != null) {
            reasoningLevelListeners.add(listener);
        }
    }

    public void addWebSearchEnabledListener(Consumer<Boolean> listener) {
        if (listener != null) {
            webSearchEnabledListeners.add(listener);
        }
    }

    public ReasoningLevel getReasoningLevel() {
        Validate.validState(!isReasoningPending(), "Reasoning options have not been resolved yet");
        return reasoningLevel;
    }

    public boolean isReasoningPending() {
        return reasoningOptions == null;
    }

    public void beginReasoningRefresh() {
        reasoningOptions = null;
        reasoningLevelMenu.setVisible(false);
        initializeReasoningLevelMenu();
        updateThinkingTogglePresentation();
        recomputeComposerPresentation();
    }

    public void setReasoningOptions(@NonNull ReasoningOptions options) {
        if (options.equals(reasoningOptions)) {
            return;
        }
        ReasoningLevel previous = reasoningLevel;
        reasoningOptions = options;
        reasoningLevel = reasoningLevel == null ? options.defaultLevel() : options.select(reasoningLevel);
        reasoningLevelMenu.setVisible(false);
        initializeReasoningLevelMenu();
        updateThinkingTogglePresentation();
        recomputeComposerPresentation();
        if (previous != reasoningLevel) {
            notifyReasoningLevelChanged(reasoningLevel);
        }
    }

    /** Restores a saved selection without emitting a user/settings event. */
    public void setReasoningLevel(ReasoningLevel reasoningLevel) {
        if (isReasoningPending()) {
            this.reasoningLevel = reasoningLevel;
            return;
        }
        ReasoningLevel selected = reasoningLevel == null ? reasoningOptions.defaultLevel() : reasoningOptions.select(reasoningLevel);
        if (this.reasoningLevel == selected) {
            return;
        }
        this.reasoningLevel = selected;
        updateThinkingTogglePresentation();
    }

    public boolean isWebSearchAvailable() {
        return webSearchAvailable;
    }

    private void setWebSearchEnabled(boolean enabled) {
        webSearchEnabled = enabled;
        updateWebSearchPresentation();
    }

    public void requestWebSearchEnabled(boolean enabled) {
        if (agentic) {
            return;
        }
        if (enabled && !webSearchAvailable) {
            showValidationMessage("Web Search is not available for the selected model.");
            updateWebSearchPresentation();
            return;
        }
        if (webSearchLockedEnabled) {
            updateWebSearchPresentation();
            return;
        }
        boolean previous = webSearchEnabled;
        setWebSearchEnabled(enabled);
        if (previous != webSearchEnabled) {
            notifyWebSearchEnabledChanged(webSearchEnabled);
        }
    }

    public void setWebSearchPresentation(boolean available, boolean effectiveEnabled, boolean required) {
        webSearchAvailable = available;
        webSearchLockedEnabled = required;
        webSearchEnabled = available && effectiveEnabled;
        updateWebSearchPresentation();
    }

    public boolean isAgentModeAvailable() {
        return !legacyAgentControlsHidden && !agentic && agentModeAvailable;
    }

    public void setAgentModeAvailable(boolean agentModeAvailable) {
        if (this.agentModeAvailable == agentModeAvailable) {
            return;
        }

        this.agentModeAvailable = agentModeAvailable;
        updateAgentModeEffectiveState();
    }

    public boolean isAgentModeEnabled() {
        return agentModeEnabled;
    }

    public boolean isAgentModeRequested() {
        return agentModeRequested;
    }

    public void requestAgentModeEnabled(boolean enabled) {
        if (legacyAgentControlsHidden || agentic) {
            return;
        }
        if (enabled && !agentModeAvailable) {
            showValidationMessage("Agent Mode is not available for the selected model.");
            updateAgentModePresentation();
            return;
        }

        if (enabled && !agentModeEnabled) {
            onAgentModeButtonClicked();
            return;
        }

        if (!enabled && agentModeEnabled) {
            setAgentModeEnabled(false);
        }
    }

    public void setAgentModeEnabled(boolean enabled) {
        this.agentModeRequested = enabled;
        updateAgentModeEffectiveState();
    }

    public Path getAgentProjectRoot() {
        return agentProjectRoot;
    }

    public void setAgentProjectRoot(Path projectRoot) {
        Path normalized = projectRoot == null ? null : projectRoot.normalize();
        if (normalized != null && !Files.isDirectory(normalized)) {
            showValidationMessage("Selected project folder no longer exists.");
            normalized = null;
        }

        if ((agentProjectRoot == null && normalized == null)
                || (agentProjectRoot != null && agentProjectRoot.equals(normalized))
        ) {
            updateProjectRootPresentation();
            return;
        }

        agentProjectRoot = normalized;
        updateAgentModeEffectiveState();
        notifyAgentProjectRootChanged(normalized);
    }

    public void addAgentModeListener(Consumer<Boolean> listener) {
        if (listener != null) {
            agentModeListeners.add(listener);
        }
    }

    public void addAgentProjectRootListener(Consumer<Path> listener) {
        if (listener != null) {
            agentProjectRootListeners.add(listener);
        }
    }

    void setProjectRootChooserForTests(ProjectRootChooser chooser) {
        if (chooser != null) {
            this.projectRootChooser = chooser;
        }
    }

    private void initializeReasoningLevelMenu() {
        reasoningLevelMenu.removeAll();
        reasoningLevelItems.clear();
        if (isReasoningPending()) {
            return;
        }
        ButtonGroup buttonGroup = new ButtonGroup();
        for (ReasoningLevel level : reasoningOptions.levels()) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(reasoningLabel(level));
            item.addActionListener(e -> {
                ReasoningLevel previousLevel = this.reasoningLevel;
                setReasoningLevel(level);
                if (previousLevel != this.reasoningLevel) {
                    notifyReasoningLevelChanged(this.reasoningLevel);
                }
            });
            buttonGroup.add(item);
            reasoningLevelItems.put(level, item);
            reasoningLevelMenu.add(item);
        }
    }

    private void toggleReasoningSelector() {
        if (isReasoningPending() || reasoningOptions.levels().size() < 2) {
            return;
        }

        if (reasoningLevelMenu.isVisible()) {
            reasoningLevelMenu.setVisible(false);
            return;
        }

        reasoningLevelItems.forEach((level, item) -> item.setSelected(level == reasoningLevel));
        reasoningLevelMenu.show(thinkingButton, 0, -reasoningLevelMenu.getPreferredSize().height - 4);
    }

    private String reasoningLabel(ReasoningLevel level) {
        if (level.enabled() && reasoningOptions.levels().size() == 2 && reasoningOptions.levels().contains(ReasoningLevel.OFF)) {
            return "On";
        }
        return switch (level) {
            case OFF -> "Off";
            case MINIMAL -> "Minimal";
            case LOW -> "Low";
            case MEDIUM -> "Medium";
            case HIGH -> "High";
            case EXTRA_HIGH -> "Extra High";
            case MAX -> "Max";
            case ULTRA -> "Ultra";
        };
    }

    private void onWebSearchButtonClicked() {
        if (!webSearchAvailable || webSearchLockedEnabled) {
            updateWebSearchPresentation();
            return;
        }
        requestWebSearchEnabled(!webSearchEnabled);
    }

    private void updateWebSearchPresentation() {
        if (webSearchButton == null) {
            return;
        }
        boolean selected = webSearchAvailable && webSearchEnabled;
        webSearchButton.setVisible(!agentic && webSearchAvailable && !isRecordingOrTranscribing());
        webSearchButton.setEnabled(webSearchButton.isVisible() && isEnabled() && !webSearchLockedEnabled);
        webSearchButton.setSelected(selected);
        applyToolbarToggleSelection(webSearchButton, selected);
        webSearchButton.setIcon(webSearchIcon(resolveInputIconTint(selected)));
        String description = webSearchLockedEnabled
                ? "Web Search is required by the selected model"
                : "Toggle native Web Search for the selected model";
        webSearchButton.setToolTipText(webSearchAvailable ? description : null);
        webSearchButton.getAccessibleContext().setAccessibleName(webSearchAvailable ? description : "Web Search unavailable");
        revalidate();
        repaint();
    }

    private void onAgentModeButtonClicked() {
        if (legacyAgentControlsHidden || agentic || !isComposerMutable()) {
            return;
        }
        if (!agentModeAvailable) {
            setAgentModeEnabled(false);
            return;
        }

        if (agentModeEnabled) {
            setAgentModeEnabled(false);
            clearValidationMessage();
            return;
        }

        Path projectRoot = agentProjectRoot;
        if (projectRoot == null || !Files.isDirectory(projectRoot)) {
            Optional<Path> selectedProjectRoot = chooseProjectRoot();
            if (selectedProjectRoot.isEmpty()) {
                showValidationMessage("Select a project folder to enable Agent Mode.");
                setAgentModeEnabled(false);
                return;
            }

            setAgentProjectRoot(selectedProjectRoot.get());
        }

        clearValidationMessage();
        setAgentModeEnabled(true);
    }

    private void onProjectRootButtonClicked() {
        if (!isComposerMutable() || !isAgentModeAvailable()) {
            return;
        }

        Optional<Path> selectedProjectRoot = chooseProjectRoot();
        if (selectedProjectRoot.isEmpty()) {
            return;
        }

        clearValidationMessage();
        setAgentProjectRoot(selectedProjectRoot.get());
    }

    private Optional<Path> chooseProjectRoot() {
        return projectRootChooser.choose(this)
                .map(Path::normalize)
                .filter(Files::isDirectory);
    }

    private Optional<Path> showProjectRootChooser(Component parent, Path initialDirectory) {
        SystemFileChooser chooser = new SystemFileChooser();
        chooser.setDialogTitle("Select project folder");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        chooser.setMultiSelectionEnabled(false);
        chooser.setAcceptAllFileFilterUsed(false);
        chooser.setFileHidingEnabled(false);

        File initialDirFile = initialDirectory == null
                ? null
                : initialDirectory.toFile();
        if (initialDirFile != null && initialDirFile.isDirectory()) {
            chooser.setCurrentDirectory(initialDirFile);
            chooser.setSelectedFile(initialDirFile);
        }

        int result = chooser.showOpenDialog(parent);
        if (result != SystemFileChooser.APPROVE_OPTION) {
            return Optional.empty();
        }

        File selectedFile = chooser.getSelectedFile();
        if (selectedFile == null) {
            return Optional.empty();
        }

        return Optional.of(selectedFile.toPath());
    }

    private void updateAgentModeEffectiveState() {
        boolean effectiveEnabled = agentModeRequested && agentModeAvailable && agentProjectRoot != null;
        if (this.agentModeEnabled != effectiveEnabled) {
            this.agentModeEnabled = effectiveEnabled;
            notifyAgentModeChanged(effectiveEnabled);
        }

        updateAgentModePresentation();
    }

    private void updateAgentModePresentation() {
        if (agentModeButton == null) {
            return;
        }

        boolean selected = isEnabled() && agentModeAvailable && agentModeEnabled;
        agentModeButton.setVisible(isAgentModeAvailable() && !isRecordingOrTranscribing());
        agentModeButton.setEnabled(isEnabled() && agentModeButton.isVisible());
        agentModeButton.setSelected(selected);
        applyToolbarToggleSelection(agentModeButton, selected);
        agentModeButton.setIcon(agentModeIcon(resolveInputIconTint(agentModeAvailable && agentModeEnabled)));
        agentModeButton.setToolTipText(agentModeAvailable ? "Agent mode" : null);
        updateProjectRootPresentation();
        revalidate();
        repaint();
    }

    private void updateProjectRootPresentation() {
        if (projectRootButton == null) {
            return;
        }

        boolean showProjectRoot = isAgentModeAvailable() && agentModeEnabled && agentProjectRoot != null && isComposerMutable();
        if (!showProjectRoot) {
            if (projectRootRowPanel != null) {
                projectRootRowPanel.setVisible(false);
            }
            if (projectRootIconLabel != null) {
                projectRootIconLabel.setVisible(false);
                projectRootIconLabel.setToolTipText(null);
            }
            projectRootButton.setVisible(false);
            projectRootButton.setEnabled(false);
            projectRootButton.setText("");
            projectRootButton.setToolTipText(null);
            if (agentAccessLabel != null) {
                agentAccessLabel.setVisible(false);
                agentAccessLabel.setToolTipText(null);
            }
            return;
        }

        String folderName = StringUtils.defaultIfBlank(agentProjectRoot.getFileName().toString(), agentProjectRoot.toString());
        String absolutePath = agentProjectRoot.toAbsolutePath().toString();

        if (projectRootRowPanel != null) {
            projectRootRowPanel.setVisible(true);
        }

        if (projectRootIconLabel != null) {
            projectRootIconLabel.setVisible(true);
            projectRootIconLabel.setToolTipText(absolutePath);
        }

        int maxButtonWidth = resolveProjectRootButtonMaxWidth();
        String displayName = abbreviateToWidth(folderName, projectRootButton, maxButtonWidth);
        int buttonWidth = measureButtonWidth(displayName, projectRootButton, maxButtonWidth);

        projectRootButton.setText(displayName);
        projectRootButton.setToolTipText("Selected folder: %s\nClick to change folder".formatted(absolutePath));
        projectRootButton.setPreferredSize(new Dimension(buttonWidth, PROJECT_ROOT_BUTTON_HEIGHT));
        projectRootButton.setMinimumSize(new Dimension(PROJECT_ROOT_BUTTON_MIN_WIDTH, PROJECT_ROOT_BUTTON_HEIGHT));
        projectRootButton.setMaximumSize(new Dimension(maxButtonWidth, PROJECT_ROOT_BUTTON_HEIGHT));
        projectRootButton.setVisible(true);
        projectRootButton.setEnabled(isEnabled() && agentModeAvailable && isComposerMutable());

        if (agentAccessLabel != null) {
            agentAccessLabel.setVisible(agentModeEnabled);
            agentAccessLabel.setToolTipText(agentModeEnabled
                    ? "Agent has full access to files and commands in the selected folder."
                    : null);
        }
    }

    private int resolveProjectRootButtonMaxWidth() {
        int referenceWidth = Math.max(getWidth(), composerShell == null ? 0 : composerShell.getWidth());
        if (referenceWidth <= 0) {
            referenceWidth = Math.max(getPreferredSize().width, 360);
        }

        return Math.max(PROJECT_ROOT_BUTTON_MIN_WIDTH, referenceWidth / 2);
    }

    private int measureButtonWidth(String text, JButton button, int maxButtonWidth) {
        FontMetrics metrics = button.getFontMetrics(button.getFont());
        int textWidth = metrics.stringWidth(StringUtils.defaultString(text));
        Insets insets = button.getInsets();
        int horizontalInsets = Math.max(12, insets.left + insets.right + 8);
        int targetWidth = textWidth + horizontalInsets;
        targetWidth = Math.max(PROJECT_ROOT_BUTTON_MIN_WIDTH, targetWidth);
        return Math.min(targetWidth, maxButtonWidth);
    }

    private String abbreviateToWidth(String text, JButton button, int maxButtonWidth) {
        String normalized = StringUtils.defaultString(text);
        FontMetrics metrics = button.getFontMetrics(button.getFont());
        Insets insets = button.getInsets();
        int horizontalInsets = Math.max(12, insets.left + insets.right + 8);
        int maxTextWidth = Math.max(10, maxButtonWidth - horizontalInsets);

        if (metrics.stringWidth(normalized) <= maxTextWidth) {
            return normalized;
        }

        String ellipsis = "…";
        int ellipsisWidth = metrics.stringWidth(ellipsis);
        if (ellipsisWidth >= maxTextWidth) {
            return ellipsis;
        }

        int low = 1;
        int high = normalized.length();
        int best = 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            String candidate = normalized.substring(0, mid) + ellipsis;
            if (metrics.stringWidth(candidate) <= maxTextWidth) {
                best = mid;
                low = mid + 1;
            } else {
                high = mid - 1;
            }
        }

        return normalized.substring(0, best) + ellipsis;
    }

    public void setNativeFocusRelease(Runnable nativeFocusRelease) {
        this.nativeFocusRelease = nativeFocusRelease == null ? () -> {} : nativeFocusRelease;
    }

    public void requestInputFocus() {
        Runnable request = () -> {
            nativeFocusRelease.run();
            // AWT can still report this text area as focused while WKWebView remains AppKit's first responder.
            if (SystemInfo.isMacOS) {
                MacAwtFocusBridge.restoreAwtFirstResponder();
            }
            if (textArea.isShowing()) {
                textArea.requestFocusInWindow();
                return;
            }

            SwingUtilities.invokeLater(textArea::requestFocusInWindow);
        };

        if (SwingUtilities.isEventDispatchThread()) {
            request.run();
        } else {
            SwingUtilities.invokeLater(request);
        }
    }

    public void setCancelGenerationVisible(boolean visible) {
        Runnable update = () -> {
            cancelGenerationButton.setVisible(visible);
            revalidate();
            repaint();
        };

        if (SwingUtilities.isEventDispatchThread()) {
            update.run();
        } else {
            SwingUtilities.invokeLater(update);
        }
    }

    public boolean isCancelGenerationVisible() {
        return cancelGenerationButton.isVisible();
    }

    public void setClearChatVisible(boolean visible) {
        Runnable update = () -> {
            clearChatAvailable = visible;
            applyClearChatVisibility();
        };

        if (SwingUtilities.isEventDispatchThread()) {
            update.run();
        } else {
            SwingUtilities.invokeLater(update);
        }
    }

    public boolean isClearChatVisible() {
        return clearChatButton.isVisible();
    }

    private void applyClearChatVisibility() {
        clearChatButton.setVisible(clearChatAvailable && isEnabled() && !isRecordingOrTranscribing());
        revalidate();
        repaint();
    }

    private void fireSend() {
        if (isRecordingOrTranscribing()) {
            showValidationMessage("Finish or cancel transcription before sending.");
            return;
        }
        var event = new ActionEvent(this, ActionEvent.ACTION_PERFORMED, "send");
        for (ActionListener l : sendListeners) {
            l.actionPerformed(event);
        }
    }

    private void fireCommandCenter() {
        var event = new ActionEvent(this, ActionEvent.ACTION_PERFORMED, "commandCenter");
        for (ActionListener l : commandCenterListeners) {
            l.actionPerformed(event);
        }
    }

    private void fireClearChat() {
        var event = new ActionEvent(this, ActionEvent.ACTION_PERFORMED, "clearChat");
        for (ActionListener l : clearChatListeners) {
            l.actionPerformed(event);
        }
    }

    private void fireCancelGeneration() {
        var event = new ActionEvent(this, ActionEvent.ACTION_PERFORMED, "cancelGeneration");
        for (ActionListener l : cancelGenerationListeners) {
            l.actionPerformed(event);
        }
    }

    private void fireSttStart() {
        var event = new ActionEvent(this, ActionEvent.ACTION_PERFORMED, "speechToTextStart");
        for (ActionListener listener : sttStartListeners) {
            listener.actionPerformed(event);
        }
    }

    private void fireSttStop() {
        var event = new ActionEvent(this, ActionEvent.ACTION_PERFORMED, "speechToTextStop");
        for (ActionListener listener : sttStopListeners) {
            listener.actionPerformed(event);
        }
    }

    private void fireSttCancel() {
        var event = new ActionEvent(this, ActionEvent.ACTION_PERFORMED, "speechToTextCancel");
        for (ActionListener listener : sttCancelListeners) {
            listener.actionPerformed(event);
        }
    }

    private void installSttEscapeBinding() {
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancelSpeechToText");
        getActionMap().put("cancelSpeechToText", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (isRecordingOrTranscribing()) {
                    fireSttCancel();
                }
            }
        });
    }

    private void notifyReasoningLevelChanged(ReasoningLevel level) {
        for (Consumer<ReasoningLevel> listener : reasoningLevelListeners) {
            listener.accept(level);
        }
    }

    private void notifyWebSearchEnabledChanged(boolean enabled) {
        for (Consumer<Boolean> listener : webSearchEnabledListeners) {
            listener.accept(enabled);
        }
    }

    private void notifyAgentModeChanged(boolean enabled) {
        for (Consumer<Boolean> listener : agentModeListeners) {
            listener.accept(enabled);
        }
    }

    private void notifyAgentProjectRootChanged(Path projectRoot) {
        for (Consumer<Path> listener : agentProjectRootListeners) {
            listener.accept(projectRoot);
        }
    }

    public void requestAttachmentPicker() {
        if (!isComposerMutable()) {
            return;
        }
        openAttachmentPicker();
    }

    private void onInputChanged() {
        adjustHeight();
        clearValidationMessage();
        if (!isComposerMutable()) {
            recomputeComposerPresentation();
            return;
        }
        updateSlashSuggestions();
        recomputeComposerPresentation();
    }

    private void adjustHeight() {
        int lineCount = Math.min(textArea.getLineCount(), 5);
        textArea.setRows(Math.max(2, lineCount));
        revalidate();
    }

    private void openAttachmentPicker() {
        if (agentic || !isComposerMutable()) {
            return;
        }
        SystemFileChooser chooser = new SystemFileChooser();
        chooser.setDialogTitle("Attach files");
        chooser.setMultiSelectionEnabled(true);
        chooser.addChoosableFileFilter(new SystemFileChooser.FileNameExtensionFilter(
                "Allowed files",
                attachmentSelectionPolicy.allowedExtensions().toArray(String[]::new)
        ));

        int result = chooser.showOpenDialog(this);
        if (result != SystemFileChooser.APPROVE_OPTION) {
            return;
        }

        File[] selectedFiles = chooser.getSelectedFiles();
        List<Path> selectedPaths = new ArrayList<>();
        if (selectedFiles != null && selectedFiles.length > 0) {
            for (File selectedFile : selectedFiles) {
                selectedPaths.add(selectedFile.toPath());
            }
        } else if (chooser.getSelectedFile() != null) {
            selectedPaths.add(chooser.getSelectedFile().toPath());
        }

        addAttachments(selectedPaths);
    }

    private void addAttachments(List<Path> candidatePaths) {
        if (agentic || !isComposerMutable() || ObjectUtils.isEmpty(candidatePaths)) {
            return;
        }
        clearValidationMessage();
        long workId = attachmentWorkCounter.get();
        List<Path> paths = List.copyOf(candidatePaths);
        Thread.startVirtualThread(() -> {
            List<ComposerAttachment> accepted = new ArrayList<>();
            List<String> errors = new ArrayList<>();
            paths.forEach(path -> {
                try {
                    accepted.add(attachmentSelectionPolicy.create(path));
                } catch (IllegalArgumentException e) {
                    errors.add(e.getMessage());
                } catch (IOException e) {
                    errors.add("Failed to read attachment: %s".formatted(path.getFileName()));
                }
            });
            SwingUtilities.invokeLater(() -> applyAttachmentSelection(workId, accepted, errors));
        });
    }

    private void applyAttachmentSelection(
            long workId,
            List<ComposerAttachment> accepted,
            List<String> errors
    ) {
        try {
            if (workId != attachmentWorkCounter.get() || !isComposerMutable()) {
                return;
            }
            accepted.stream()
                    .filter(this::isNewAttachment)
                    .forEach(attachments::add);
            if (!errors.isEmpty()) {
                showValidationMessage(errors.getLast());
            }
            refreshChips();
        } finally {
            attachmentSelectionAppliedListener.run();
        }
    }

    private boolean isNewAttachment(ComposerAttachment candidate) {
        return attachments.stream().noneMatch(existing -> existing.path().equals(candidate.path()));
    }

    private void refreshChips() {
        chipsPanel.removeAll();

        Icon attachmentIcon = new FlatFileViewFileIcon();

        new ArrayList<>(attachments).forEach(attachment -> {
            Runnable onRemove = () -> {
                attachments.remove(attachment);
                attachmentThumbnails.remove(attachment.path());
                refreshChips();
            };
            if (attachment.image()) {
                chipsPanel.add(createImageAttachmentChip(
                        attachment,
                        attachmentThumbnail(attachment),
                        onRemove
                ));
            } else {
                chipsPanel.add(createAttachmentChip(
                        ellipsize(attachment.displayName(), 26),
                        attachmentIcon,
                        onRemove
                ));
            }
        });

        new ArrayList<>(activeSkills).forEach(skill -> chipsPanel.add(createSkillChip(
                ellipsize(skill, 20),
                () -> {
                    activeSkills.remove(skill);
                    refreshChips();
                }
        )));

        chipsPanel.setVisible(!attachments.isEmpty() || !activeSkills.isEmpty());
        chipsPanel.revalidate();
        composerShell.revalidate();
        revalidate();
        chipsPanel.repaint();
    }

    private JComponent createAttachmentChip(String text, Icon leadingIcon, Runnable onRemove) {
        InputChipPanel chip = new InputChipPanel(
                this::resolveChipBackground,
                this::resolveChipBorderColor,
                this::adjustBrightness,
                CHIP_HOVER_BG_DELTA,
                CHIP_HOVER_BORDER_DELTA
        );
        chip.setLayout(new FlowLayout(FlowLayout.LEFT, 4, 0));
        chip.setBorder(BorderFactory.createEmptyBorder(1, 4, 1, 3));

        JLabel label = new JLabel(text, leadingIcon, SwingConstants.LEADING);
        Fonts.apply(label, Font.PLAIN, Fonts.SIZE_COMPACT);
        label.setForeground(UIManager.getColor("Label.foreground"));
        label.setIconTextGap(4);
        chip.add(label);

        JButton remove = createChipRemoveButton(onRemove);
        chip.add(remove);

        chip.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                chip.setHovered(true);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                chip.setHovered(false);
            }
        });

        return chip;
    }

    private Icon attachmentThumbnail(ComposerAttachment attachment) {
        Icon thumbnail = attachmentThumbnails.get(attachment.path());
        if (thumbnail != null) {
            return thumbnail;
        }
        scheduleAttachmentThumbnail(attachment);
        return new FlatFileViewFileIcon();
    }

    private void scheduleAttachmentThumbnail(ComposerAttachment attachment) {
        Path path = attachment.path();
        if (!pendingAttachmentThumbnails.add(path)) {
            return;
        }
        long workId = attachmentWorkCounter.get();
        Thread.startVirtualThread(() -> {
            RoundedImageIcon thumbnail = new RoundedImageIcon(path, 36);
            Icon icon = thumbnail.hasImage() ? thumbnail : new FlatFileViewFileIcon();
            SwingUtilities.invokeLater(() -> {
                pendingAttachmentThumbnails.remove(path);
                if (workId != attachmentWorkCounter.get()
                        || attachments.stream().noneMatch(candidate -> candidate.path().equals(path))
                ) {
                    return;
                }
                attachmentThumbnails.put(path, icon);
                refreshChips();
            });
        });
    }

    private JComponent createImageAttachmentChip(
            ComposerAttachment attachment,
            Icon thumbnail,
            Runnable onRemove
    ) {
        InputChipPanel chip = new InputChipPanel(
                this::resolveChipBackground,
                this::resolveChipBorderColor,
                this::adjustBrightness,
                CHIP_HOVER_BG_DELTA,
                CHIP_HOVER_BORDER_DELTA
        );
        chip.setLayout(new FlowLayout(FlowLayout.LEFT, 6, 0));
        chip.setBorder(BorderFactory.createEmptyBorder(3, 4, 3, 4));

        chip.add(new JLabel(thumbnail));

        JPanel textStack = new JPanel();
        textStack.setOpaque(false);
        textStack.setLayout(new BoxLayout(textStack, BoxLayout.Y_AXIS));

        JLabel nameLabel = new JLabel(ellipsize(attachment.displayName(), 22));
        Fonts.apply(nameLabel, Font.PLAIN, Fonts.SIZE_COMPACT);
        nameLabel.setForeground(UIManager.getColor("Label.foreground"));
        nameLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        textStack.add(nameLabel);

        JLabel sizeLabel = new JLabel(formatSize(attachment.sizeBytes()));
        Fonts.apply(sizeLabel, Font.PLAIN, Fonts.SIZE_SMALL);
        Color disabled = UIManager.getColor("Label.disabledForeground");
        if (disabled == null) {
            disabled = UIManager.getColor("Label.foreground");
        }
        sizeLabel.setForeground(disabled);
        sizeLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        textStack.add(sizeLabel);

        chip.add(textStack);

        JButton remove = createChipRemoveButton(onRemove);
        chip.add(remove);

        chip.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                chip.setHovered(true);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                chip.setHovered(false);
            }
        });

        chip.setToolTipText(attachment.displayName());
        return chip;
    }

    private static String formatSize(long bytes) {
        if (bytes <= 0) {
            return "";
        }
        if (bytes < 1_000) {
            return "%d B".formatted(bytes);
        }
        if (bytes < 1_000_000) {
            return "%.1f kB".formatted(bytes / 1_000.0);
        }
        if (bytes < 1_000_000_000) {
            return "%.1f MB".formatted(bytes / 1_000_000.0);
        }
        return "%.1f GB".formatted(bytes / 1_000_000_000.0);
    }

    private JComponent createSkillChip(String text, Runnable onRemove) {
        SkillChipPanel chip = new SkillChipPanel(
                this::resolveSkillChipBackground,
                this::resolveSkillChipBorder
        );
        chip.setLayout(new FlowLayout(FlowLayout.LEFT, 6, 0));
        chip.setBorder(BorderFactory.createEmptyBorder(3, 10, 3, 8));

        JLabel label = new JLabel(text);
        Fonts.apply(label, Font.PLAIN, Fonts.SIZE_BODY_LARGE);
        label.setForeground(resolveSkillChipForeground());
        chip.add(label);

        JButton remove = createSkillRemoveButton(onRemove);
        chip.add(remove);

        chip.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent e) {
                chip.setHovered(true);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                chip.setHovered(false);
            }
        });

        return chip;
    }

    private JButton createChipRemoveButton(Runnable onRemove) {
        JButton remove = new HoverRoundButton(18, 8, this::resolveChipRemoveHoverBackground);
        remove.setIcon(svgIcon("/icons/input/x.svg", CHIP_ICON_SIZE, resolveChipRemoveForeground()));
        remove.setRolloverIcon(svgIcon("/icons/input/x.svg", CHIP_ICON_SIZE, resolveChipRemoveHoverForeground()));
        remove.setToolTipText("Remove");
        remove.setVisible(isComposerMutable());
        remove.addActionListener(e -> {
            if (isComposerMutable()) {
                onRemove.run();
            }
        });
        return remove;
    }

    private JButton createSkillRemoveButton(Runnable onRemove) {
        JButton remove = new HoverRoundButton(20, 9, this::resolveSkillRemoveHoverBackground);
        Color foreground = resolveSkillChipForeground();
        remove.setIcon(svgIcon("/icons/input/x.svg", 14, foreground));
        remove.setRolloverIcon(svgIcon("/icons/input/x.svg", 14, resolveSkillRemoveHoverForeground()));
        remove.setToolTipText("Remove skill");
        remove.setVisible(isComposerMutable());
        remove.addActionListener(e -> {
            if (isComposerMutable()) {
                onRemove.run();
            }
        });
        return remove;
    }

    private String ellipsize(String value, int maxLength) {
        if (value == null) {
            return "";
        }

        String trimmed = value.trim();
        if (trimmed.length() <= maxLength) {
            return trimmed;
        }

        return "%s…".formatted(trimmed.substring(0, Math.max(0, maxLength - 1)));
    }

    private JPopupMenu createEditContextMenu(JTextComponent target) {
        int shortcut = menuShortcutKeyMask();

        JMenuItem cutItem = buildEditMenuItem(
                target,
                "Cut",
                DefaultEditorKit.cutAction,
                KeyStroke.getKeyStroke(KeyEvent.VK_X, shortcut),
                "/icons/input/scissors.svg"
        );
        JMenuItem copyItem = buildEditMenuItem(
                target,
                "Copy",
                DefaultEditorKit.copyAction,
                KeyStroke.getKeyStroke(KeyEvent.VK_C, shortcut),
                "/icons/input/copy.svg"
        );
        JMenuItem pasteItem = buildEditMenuItem(
                target,
                "Paste",
                DefaultEditorKit.pasteAction,
                KeyStroke.getKeyStroke(KeyEvent.VK_V, shortcut),
                "/icons/input/clipboard-paste.svg"
        );

        JPopupMenu popup = PopupMenuSupport.configureNativeSafePopup(new JPopupMenu());
        popup.add(cutItem);
        popup.add(copyItem);
        popup.add(pasteItem);

        popup.addPopupMenuListener(new PopupMenuListener() {
            @Override
            public void popupMenuWillBecomeVisible(PopupMenuEvent e) {
                boolean hasSelection = target.getSelectionStart() != target.getSelectionEnd();
                boolean editable = target.isEditable() && target.isEnabled();
                cutItem.setEnabled(editable && hasSelection);
                copyItem.setEnabled(hasSelection);
                pasteItem.setEnabled(editable);
            }

            @Override
            public void popupMenuWillBecomeInvisible(PopupMenuEvent e) {
            }

            @Override
            public void popupMenuCanceled(PopupMenuEvent e) {
            }
        });

        return popup;
    }

    private int menuShortcutKeyMask() {
        return GraphicsEnvironment.isHeadless()
                ? InputEvent.CTRL_DOWN_MASK
                : Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
    }

    private JMenuItem buildEditMenuItem(
            JTextComponent target,
            String label,
            String actionName,
            KeyStroke accelerator,
            String iconPath
    ) {
        Action action = target.getActionMap().get(actionName);
        JMenuItem item = new JMenuItem(label);
        Fonts.apply(item, Font.PLAIN, Fonts.SIZE_BODY);
        item.setIcon(svgIcon(iconPath, MENU_ICON_SIZE, UIManager.getColor("Label.foreground")));
        item.setAccelerator(accelerator);
        if (action != null) {
            item.addActionListener(e -> {
                ActionEvent forwarded = new ActionEvent(target, ActionEvent.ACTION_PERFORMED, actionName);
                action.actionPerformed(forwarded);
            });
        }
        return item;
    }

    private void configureSlashPopup() {
        slashSuggestionsList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        Fonts.apply(slashSuggestionsList, Font.PLAIN, Fonts.SIZE_BODY);
        slashSuggestionsList.setVisibleRowCount(5);
        slashSuggestionsList.setFixedCellHeight(46);
        slashSuggestionsList.setCellRenderer((list, value, index, isSelected, cellHasFocus) -> {
            JPanel row = new JPanel(new BorderLayout(14, 0));
            row.setBorder(BorderFactory.createEmptyBorder(6, 14, 6, 12));

            SkillBadgeLabel badge = new SkillBadgeLabel(
                    this::resolveSkillBadgeBackground,
                    this::resolveSkillBadgeBorder
            );
            badge.setColors(
                    resolveSkillBadgeBackground(),
                    resolveSkillBadgeBorder(),
                    resolveSkillBadgeForeground()
            );
            JPanel badgeContainer = new JPanel(new GridBagLayout());
            badgeContainer.setOpaque(false);
            badgeContainer.add(badge);
            row.add(badgeContainer, BorderLayout.WEST);

            JPanel textStack = new JPanel();
            textStack.setOpaque(false);
            textStack.setLayout(new BoxLayout(textStack, BoxLayout.Y_AXIS));

            JLabel title = new JLabel(value.name());
            Fonts.apply(title, Font.BOLD, Fonts.SIZE_BODY_LARGE);
            title.setAlignmentX(Component.LEFT_ALIGNMENT);
            textStack.add(title);

            JLabel desc = new JLabel(value.description());
            Fonts.apply(desc, Font.PLAIN, Fonts.SIZE_BODY);
            desc.setAlignmentX(Component.LEFT_ALIGNMENT);
            textStack.add(desc);
            row.add(textStack, BorderLayout.CENTER);

            row.setBackground(isSelected ? resolveSkillPopupSelectionBackground(list.getBackground()) : list.getBackground());
            title.setForeground(resolveSkillPopupTitleForeground(list));
            desc.setForeground(resolveMutedForeground(list));
            row.setOpaque(true);
            return row;
        });

        slashSuggestionsList.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() >= 2) {
                    applySelectedSlashSkill();
                }
            }
        });

        slashSuggestionsList.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "selectSkill");
        slashSuggestionsList.getActionMap().put("selectSkill", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                applySelectedSlashSkill();
            }
        });

        slashPopupMenu.setBorder(null);
        slashPopupMenu.setOpaque(false);
        slashPopupMenu.setFocusable(false);
        slashPopupScrollPane = new JScrollPane(slashSuggestionsList);
        slashPopupScrollPane.setBorder(null);
        slashPopupScrollPane.setViewportBorder(null);
        slashPopupScrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        slashPopupScrollPane.setPreferredSize(new Dimension(320, 220));
        slashPopupContentPanel.setLayout(new BorderLayout());
        slashPopupContentPanel.setOpaque(true);
        slashPopupContentPanel.add(slashPopupScrollPane, BorderLayout.CENTER);
        slashPopupMenu.add(slashPopupContentPanel);
        applySlashPopupBorder();
    }

    private void refreshSkills() {
        long refreshId = skillRefreshCounter.incrementAndGet();
        Thread.startVirtualThread(() -> {
            Map<String, SkillCommand> byName = new LinkedHashMap<>();
            skillSearchPaths().forEach(path ->
                    loadSkills(path).forEach(skill -> byName.putIfAbsent(skill.name(), skill))
            );
            List<SkillCommand> loadedSkills = List.copyOf(byName.values());
            SwingUtilities.invokeLater(() -> {
                if (skillRefreshShutdown || skillRefreshCounter.get() != refreshId) {
                    return;
                }
                availableSkills.clear();
                availableSkills.addAll(loadedSkills);
                updateSlashSuggestions();
            });
        });
    }

    private List<Path> skillSearchPaths() {
        List<Path> paths = new ArrayList<>();
        String userDir = System.getProperty("user.dir");
        if (StringUtils.isNotBlank(userDir)) {
            paths.add(Path.of(userDir, ".agents", "skills"));
        }

        String userHome = System.getProperty("user.home");
        if (StringUtils.isNotBlank(userHome)) {
            paths.add(Path.of(userHome, ".agents", "skills"));
        }

        return paths;
    }

    private List<SkillCommand> loadSkills(Path skillRoot) {
        if (!Files.isDirectory(skillRoot)) {
            return emptyList();
        }

        List<SkillCommand> skills = new ArrayList<>();
        try (var stream = Files.list(skillRoot)) {
            stream.filter(Files::isDirectory)
                    .map(dir -> dir.resolve("SKILL.md"))
                    .filter(Files::isRegularFile)
                    .map(this::parseSkillFile)
                    .flatMap(Optional::stream)
                    .forEach(skills::add);
        } catch (IOException e) {
            return emptyList();
        }

        return skills;
    }

    private Optional<SkillCommand> parseSkillFile(Path file) {
        String fallbackName = file.getParent() == null ? "skill" : file.getParent().getFileName().toString();
        String name = fallbackName;
        String description = "";

        try {
            List<String> lines = Files.readAllLines(file);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                String trimmed = line.trim();
                if ("---".equals(trimmed) && i > 0) {
                    break;
                }

                if (trimmed.startsWith("name:")) {
                    name = normalizeYamlScalar(trimmed.substring("name:".length()));
                } else if (trimmed.startsWith("description:")) {
                    String rawDescription = trimmed.substring("description:".length()).trim();
                    description = rawDescription.startsWith("|") || rawDescription.startsWith(">")
                            ? parseYamlBlockScalar(lines, i + 1, leadingWhitespace(line))
                            : normalizeYamlScalar(rawDescription);
                }

                if (!description.isBlank() && !name.isBlank()) {
                    break;
                }
            }
        } catch (IOException e) {
            return Optional.empty();
        }

        String finalDescription = description.isBlank() ? "No description" : description;
        return Optional.of(new SkillCommand(name, finalDescription));
    }

    private String parseYamlBlockScalar(List<String> lines, int startIndex, int parentIndent) {
        List<String> blockLines = new ArrayList<>();
        for (int i = startIndex; i < lines.size(); i++) {
            String line = lines.get(i);
            if ("---".equals(line.trim())) {
                break;
            }
            if (StringUtils.isNotBlank(line) && leadingWhitespace(line) <= parentIndent) {
                break;
            }
            blockLines.add(line);
        }

        int contentIndent = blockLines.stream()
                .filter(StringUtils::isNotBlank)
                .mapToInt(this::leadingWhitespace)
                .min()
                .orElse(parentIndent + 1);

        String text = blockLines.stream()
                .map(line -> line.length() >= contentIndent ? line.substring(contentIndent) : line.trim())
                .reduce("", (left, right) -> "%s %s".formatted(left, right));
        return normalizeYamlScalar(text);
    }

    private String normalizeYamlScalar(String value) {
        String normalized = StringUtils.normalizeSpace(value);
        if (normalized.length() >= 2) {
            char first = normalized.charAt(0);
            char last = normalized.charAt(normalized.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return normalized.substring(1, normalized.length() - 1).trim();
            }
        }
        return normalized;
    }

    private int leadingWhitespace(String value) {
        int count = 0;
        while (count < value.length() && Character.isWhitespace(value.charAt(count))) {
            count++;
        }
        return count;
    }

    private void updateSlashSuggestions() {
        SlashToken slashToken = agentic ? null : detectSlashToken();
        if (slashToken == null) {
            hideSlashPopup();
            return;
        }

        List<SkillCommand> matches = availableSkills.stream()
                .filter(skill -> slashToken.query().isBlank()
                        || skill.name().toLowerCase().contains(slashToken.query().toLowerCase())
                        || skill.description().toLowerCase().contains(slashToken.query().toLowerCase()))
                .limit(20)
                .toList();

        if (matches.isEmpty()) {
            hideSlashPopup();
            return;
        }

        slashSuggestions.clear();
        matches.forEach(slashSuggestions::addElement);
        slashSuggestionsList.setSelectedIndex(0);
        slashTokenStart = slashToken.startIndex();
        showSlashPopup();
    }

    private SlashToken detectSlashToken() {
        int caret = textArea.getCaretPosition();
        String text = textArea.getText();
        if (caret <= 0 || caret > text.length()) {
            return null;
        }

        int tokenStart = caret - 1;
        while (tokenStart >= 0 && !Character.isWhitespace(text.charAt(tokenStart))) {
            tokenStart--;
        }
        tokenStart += 1;

        String token = text.substring(tokenStart, caret);
        if (!token.startsWith("/")) {
            return null;
        }

        return new SlashToken(tokenStart, token.substring(1));
    }

    private void showSlashPopup() {
        if (slashSuggestions.isEmpty()) {
            return;
        }

        int popupWidth = Math.max(240, (int) (getWidth() * 0.8));
        int visibleRows = Math.max(1, Math.min(slashSuggestionsList.getVisibleRowCount(), slashSuggestions.size()));
        int rowHeight = Math.max(1, slashSuggestionsList.getFixedCellHeight());
        int popupHeight = (visibleRows * rowHeight) + 2;
        if (!isShowing()) {
            return;
        }

        int decorationInset = slashPopupContentPanel.decorationInset();
        slashPopupContentPanel.setPreferredSize(new Dimension(
                popupWidth + (decorationInset * 2),
                popupHeight + (decorationInset * 2)
        ));
        applySlashPopupBorder();

        int popupX = Math.max(6, (getWidth() - popupWidth) / 2) - decorationInset;
        int popupY = -popupHeight - 8 - decorationInset;
        slashPopupMenu.setPopupSize(
                popupWidth + (decorationInset * 2),
                popupHeight + (decorationInset * 2)
        );
        slashPopupMenu.show(this, popupX, popupY);
        installSlashPopupOutsideClickListener();
    }

    private void hideSlashPopup() {
        slashTokenStart = -1;
        slashPopupMenu.setVisible(false);
        uninstallSlashPopupOutsideClickListener();
    }

    private boolean isSlashPopupVisible() {
        return slashPopupMenu.isVisible();
    }

    private void installSlashPopupOutsideClickListener() {
        if (slashPopupOutsideClickListenerInstalled) {
            return;
        }

        if (slashPopupOutsideClickListener == null) {
            slashPopupOutsideClickListener = event -> {
                if (!(event instanceof MouseEvent mouseEvent)
                        || mouseEvent.getID() != MouseEvent.MOUSE_PRESSED
                        || !isSlashPopupVisible()) {
                    return;
                }

                Component source = mouseEvent.getComponent();
                if (source != null && (SwingUtilities.isDescendingFrom(source, slashPopupContentPanel)
                        || SwingUtilities.isDescendingFrom(source, this))) {
                    return;
                }

                hideSlashPopup();
            };
        }

        Toolkit.getDefaultToolkit().addAWTEventListener(slashPopupOutsideClickListener, AWTEvent.MOUSE_EVENT_MASK);
        slashPopupOutsideClickListenerInstalled = true;
    }

    private void uninstallSlashPopupOutsideClickListener() {
        if (!slashPopupOutsideClickListenerInstalled || slashPopupOutsideClickListener == null) {
            return;
        }

        Toolkit.getDefaultToolkit().removeAWTEventListener(slashPopupOutsideClickListener);
        slashPopupOutsideClickListenerInstalled = false;
    }

    private boolean handleSlashPopupKey(KeyEvent e) {
        if (!isSlashPopupVisible()) {
            return false;
        }

        switch (e.getKeyCode()) {
            case KeyEvent.VK_UP -> {
                e.consume();
                int index = Math.max(0, slashSuggestionsList.getSelectedIndex() - 1);
                slashSuggestionsList.setSelectedIndex(index);
                slashSuggestionsList.ensureIndexIsVisible(index);
                return true;
            }
            case KeyEvent.VK_DOWN -> {
                e.consume();
                int index = Math.min(slashSuggestions.size() - 1, slashSuggestionsList.getSelectedIndex() + 1);
                slashSuggestionsList.setSelectedIndex(index);
                slashSuggestionsList.ensureIndexIsVisible(index);
                return true;
            }
            case KeyEvent.VK_ENTER -> {
                e.consume();
                applySelectedSlashSkill();
                return true;
            }
            case KeyEvent.VK_ESCAPE -> {
                e.consume();
                hideSlashPopup();
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    private void applySelectedSlashSkill() {
        SkillCommand selected = slashSuggestionsList.getSelectedValue();
        if (selected == null) {
            hideSlashPopup();
            return;
        }

        removeSlashTokenFromText();
        if (activeSkills.stream().noneMatch(skill -> Strings.CI.equals(skill, selected.name()))) {
            activeSkills.add(selected.name());
            refreshChips();
        }
        hideSlashPopup();
    }

    private void removeSlashTokenFromText() {
        int caret = textArea.getCaretPosition();
        if (slashTokenStart < 0 || slashTokenStart > caret) {
            return;
        }

        String current = textArea.getText();
        String before = current.substring(0, slashTokenStart);
        String after = current.substring(caret);

        boolean needsSeparator = !before.isEmpty()
                && !Character.isWhitespace(before.charAt(before.length() - 1))
                && !after.isEmpty()
                && !Character.isWhitespace(after.charAt(0));
        String separator = needsSeparator ? " " : "";

        String updated = before + separator + after;
        textArea.setText(updated);
        textArea.setCaretPosition(Math.min(before.length() + separator.length(), updated.length()));
    }

    private void refreshDetachedPopupUis() {
        refreshDetachedPopupUi(reasoningLevelMenu);
        refreshSlashPopupUi();
        if (textArea != null) {
            refreshDetachedPopupUi(textArea.getComponentPopupMenu());
        }
    }

    private void refreshDetachedPopupUi(JPopupMenu popupMenu) {
        if (popupMenu == null) {
            return;
        }

        SwingUtilities.updateComponentTreeUI(popupMenu);
        popupMenu.invalidate();
        popupMenu.validate();
        popupMenu.repaint();
    }

    private void refreshSlashPopupUi() {
        if (slashPopupContentPanel == null) {
            return;
        }

        SwingUtilities.updateComponentTreeUI(slashPopupMenu);
        SwingUtilities.updateComponentTreeUI(slashPopupContentPanel);
        applySlashPopupBorder();
    }

    private void applySlashPopupBorder() {
        if (slashPopupContentPanel == null) {
            return;
        }

        slashPopupMenu.setBorder(null);
        slashPopupMenu.setOpaque(false);
        slashPopupContentPanel.applyThemeBorder();
        if (slashPopupScrollPane != null) {
            slashPopupScrollPane.setBorder(null);
            slashPopupScrollPane.setViewportBorder(null);
            slashPopupScrollPane.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        }
    }

    private void applyThemeStyles() {
        setBorder(BorderFactory.createEmptyBorder(8, 16, 12, 16));
        applySlashPopupBorder();

        if (scrollPane != null) {
            scrollPane.setBorder(null);
            scrollPane.setViewportBorder(null);
            scrollPane.putClientProperty(FlatClientProperties.STYLE, "border:0,0,0,0");
            if (scrollPane.getViewport() != null) {
                scrollPane.getViewport().setBorder(null);
                scrollPane.getViewport().setOpaque(false);
            }
        }

        if (textArea != null) {
            Color textColor = UIManager.getColor("TextArea.foreground");
            if (textColor == null) {
                textColor = UIManager.getColor("Label.foreground");
            }
            textArea.setForeground(textColor);
            textArea.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
            textArea.setMargin(new Insets(0, 0, 0, 0));
            textArea.setOpaque(false);
            textArea.putClientProperty(FlatClientProperties.STYLE, "border:0,0,0,0;background:null");
            textArea.putClientProperty("JComponent.outline", null);
        }

        Color attachColor = UIManager.getColor("Label.foreground");
        if (attachColor == null) {
            attachColor = new Color(120, 120, 120);
        }

        updateInputButtonIcons();

        Color mutedText = UIManager.getColor("Label.disabledForeground");
        if (mutedText == null) {
            mutedText = attachColor;
        }

        if (projectRootIconLabel != null) {
            projectRootIconLabel.setForeground(mutedText);
        }

        if (projectRootButton != null) {
            projectRootButton.setForeground(mutedText);
        }

        if (agentAccessLabel != null) {
            Color accessColor = UIManager.getColor("Component.warning.focusedBorderColor");
            if (accessColor == null) {
                accessColor = new Color(226, 97, 22);
            }
            agentAccessLabel.setForeground(accessColor);
        }

        if (validationLabel != null) {
            Color errorColor = UIManager.getColor("Component.error.focusedBorderColor");
            if (errorColor == null) {
                errorColor = new Color(190, 58, 58);
            }
            validationLabel.setForeground(errorColor);
        }
    }

    private void updateInputButtonIcons() {
        Color tint = resolveInputIconTint(false);
        if (attachButton != null) {
            attachButton.setForeground(tint);
            attachButton.setIcon(attachIcon(tint));
        }
        if (commandCenterButton != null) {
            commandCenterButton.setForeground(tint);
            commandCenterButton.setIcon(commandCenterIcon(tint));
        }
        if (thinkingButton != null) {
            thinkingButton.setForeground(tint);
            updateThinkingTogglePresentation();
        }
        if (webSearchButton != null) {
            webSearchButton.setForeground(tint);
            updateWebSearchPresentation();
        }
        if (agentModeButton != null) {
            agentModeButton.setForeground(tint);
            updateAgentModePresentation();
        }
        if (clearChatButton != null) {
            clearChatButton.setForeground(tint);
            clearChatButton.setIcon(clearChatIcon(tint));
        }
        if (micButton != null) {
            micButton.setForeground(tint);
            micButton.setIcon(micIcon(tint));
        }
        if (sendButton != null) {
            sendButton.setForeground(tint);
            sendButton.setIcon(sendIcon(tint));
        }
        if (cancelGenerationButton != null) {
            Color cancelTint = enabledInputIconTint();
            cancelGenerationButton.setForeground(cancelTint);
            cancelGenerationButton.setIcon(stopIcon(cancelTint));
        }
    }

    private Color resolveInputIconTint(boolean active) {
        Color inactive = baseInputIconTint();
        if (!isEnabled() || !active) {
            return inactive;
        }
        return resolveThinkingActiveTint(inactive);
    }

    private Color baseInputIconTint() {
        Color tint = isEnabled() ? UIManager.getColor("Label.foreground") : UIManager.getColor("Label.disabledForeground");
        if (tint == null) {
            tint = enabledInputIconTint();
        }
        return tint;
    }

    private Color enabledInputIconTint() {
        Color tint = UIManager.getColor("Label.foreground");
        return tint == null ? new Color(120, 120, 120) : tint;
    }

    private void paintInputIconButtonBackground(Graphics g, AbstractButton button) {
        Color fill = resolveInputIconButtonBackground(button);
        if (fill == null) {
            return;
        }

        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(fill);
        g2.fillRoundRect(1, 1, button.getWidth() - 2, button.getHeight() - 2,
                INPUT_ICON_BUTTON_ARC, INPUT_ICON_BUTTON_ARC);
        g2.dispose();
    }

    private Color resolveInputIconButtonBackground(AbstractButton button) {
        ButtonModel model = button.getModel();
        if (isInputIconButtonActive(button)) {
            Color background = button.getBackground();
            if (background == null) {
                background = resolveThinkingSelectedBackground();
            }
            return background;
        }

        if (model.isPressed()) {
            return resolveToolbarButtonPressedBackground();
        }

        if (model.isRollover()) {
            return resolveToolbarButtonHoverBackground();
        }

        return null;
    }

    private boolean isInputIconButtonActive(AbstractButton button) {
        Object active = button.getClientProperty(INPUT_ICON_BUTTON_ACTIVE);
        return Boolean.TRUE.equals(active) || button.isSelected();
    }

    private Color resolveToolbarButtonHoverBackground() {
        Color background = ObjectUtils.firstNonNull(
                UIManager.getColor("Button.toolbar.hoverBackground"),
                UIManager.getColor("Button.hoverBackground"),
                UIManager.getColor("Component.hoverColor")
        );

        Color base = resolveChipBackground();
        if (background == null || colorDistance(background, base) < 18) {
            background = blendColors(base, enabledInputIconTint(), isDark(base) ? 0.20f : 0.08f);
        }
        return background;
    }

    private Color resolveToolbarButtonPressedBackground() {
        Color background = UIManager.getColor("Button.toolbar.pressedBackground");
        if (background == null) {
            background = UIManager.getColor("Button.pressedBackground");
        }

        Color base = resolveChipBackground();
        if (background == null || colorDistance(background, base) < 22) {
            background = blendColors(base, enabledInputIconTint(), isDark(base) ? 0.28f : 0.13f);
        }
        return background;
    }

    private Color resolveChipRemoveForeground() {
        Color foreground = UIManager.getColor("Label.foreground");
        if (foreground == null) {
            foreground = new Color(120, 120, 120);
        }
        return foreground;
    }

    private Color resolveChipRemoveHoverForeground() {
        Color background = resolveChipBackground();
        return isDark(background) ? Color.WHITE : Color.BLACK;
    }

    private Color resolveChipRemoveHoverBackground() {
        Color chipBackground = resolveChipBackground();
        Color foreground = resolveChipRemoveForeground();
        return blendColors(chipBackground, foreground, isDark(chipBackground) ? 0.24f : 0.10f);
    }

    private Color resolveSkillChipBackground(boolean hovered) {
        Color base = resolveChipBackground();
        Color fill = isDark(base) ? blendColors(base, skillGreen(), hovered ? 0.34f : 0.26f) : new Color(214, 250, 232);
        return hovered ? adjustBrightness(fill, 0.05f) : fill;
    }

    private Color resolveSkillChipBorder(boolean hovered) {
        Color base = resolveChipBackground();
        Color border = isDark(base) ? blendColors(skillGreen(), Color.WHITE, 0.18f) : new Color(125, 239, 183);
        return hovered ? adjustBrightness(border, 0.04f) : border;
    }

    private Color resolveSkillChipForeground() {
        return isDark(resolveChipBackground()) ? new Color(181, 255, 218) : new Color(0, 95, 70);
    }

    private Color resolveSkillRemoveHoverForeground() {
        return isDark(resolveChipBackground()) ? Color.WHITE : new Color(0, 74, 55);
    }

    private Color resolveSkillRemoveHoverBackground() {
        Color chipBackground = resolveSkillChipBackground(false);
        Color foreground = resolveSkillChipForeground();
        return blendColors(chipBackground, foreground, isDark(chipBackground) ? 0.22f : 0.12f);
    }

    private Color resolveSkillBadgeBackground() {
        Color listBackground = resolveListBackground();
        return isDark(listBackground) ? blendColors(listBackground, skillGreen(), 0.30f) : new Color(219, 252, 235);
    }

    private Color resolveSkillBadgeBorder() {
        return isDark(resolveListBackground()) ? blendColors(skillGreen(), Color.WHITE, 0.16f) : new Color(132, 242, 190);
    }

    private Color resolveSkillBadgeForeground() {
        return isDark(resolveListBackground()) ? new Color(181, 255, 218) : new Color(0, 95, 70);
    }

    private Color resolveSkillPopupSelectionBackground(Color listBackground) {
        Color background = listBackground == null ? resolveListBackground() : listBackground;
        Color foreground = resolveContrastingForeground(background);
        return blendColors(background, foreground, isDark(background) ? 0.12f : 0.07f);
    }

    private Color resolveSkillPopupTitleForeground(JList<?> list) {
        return ObjectUtils.firstNonNull(
                list.getForeground(),
                UIManager.getColor("Label.foreground"),
                resolveContrastingForeground(resolveListBackground())
        );
    }

    private Color resolveMutedForeground(JList<?> list) {
        return ObjectUtils.firstNonNull(
                UIManager.getColor("Label.disabledForeground"),
                list.getForeground(),
                new Color(110, 110, 120)
        );
    }

    private Color resolveListBackground() {
        Color background = ObjectUtils.firstNonNull(
                UIManager.getColor("List.background"),
                UIManager.getColor("PopupMenu.background"),
                UIManager.getColor("Panel.background")
        );
        return background == null ? Color.WHITE : background;
    }

    private Color resolvePopupBorderColor() {
        Color background = resolveListBackground();
        Color foreground = resolveContrastingForeground(background);
        return blendColors(background, foreground, isDark(background) ? 0.18f : 0.12f);
    }

    private Color resolveContrastingForeground(Color background) {
        return isDark(background) ? Color.WHITE : Color.BLACK;
    }

    private boolean isDark(Color color) {
        return color != null && relativeLuminance(color) < 0.45d;
    }

    private Color skillGreen() {
        return new Color(16, 185, 129);
    }

    private Color blendColors(Color base, Color overlay, float ratio) {
        float clamped = Math.max(0f, Math.min(1f, ratio));
        int red = Math.round(base.getRed() * (1f - clamped) + overlay.getRed() * clamped);
        int green = Math.round(base.getGreen() * (1f - clamped) + overlay.getGreen() * clamped);
        int blue = Math.round(base.getBlue() * (1f - clamped) + overlay.getBlue() * clamped);
        return new Color(red, green, blue);
    }

    private Color resolveChipBackground() {
        Color background = ObjectUtils.firstNonNull(
                UIManager.getColor("TextField.background"),
                UIManager.getColor("Panel.background"),
                getBackground()
        );
        return background == null ? new Color(90, 90, 90) : background;
    }

    private Color resolveChipBorderColor(Color background) {
        Color border = ObjectUtils.firstNonNull(
                UIManager.getColor("TextField.borderColor"),
                UIManager.getColor("Component.borderColor"),
                UIManager.getColor("Separator.foreground"),
                new Color(150, 150, 150)
        );

        if (colorDistance(background, border) < 24) {
            border = adjustBrightness(background, 0.22f);
        }

        return border;
    }

    private int colorDistance(Color c1, Color c2) {
        return Math.abs(c1.getRed() - c2.getRed())
                + Math.abs(c1.getGreen() - c2.getGreen())
                + Math.abs(c1.getBlue() - c2.getBlue());
    }

    private double contrastRatio(Color c1, Color c2) {
        double l1 = relativeLuminance(c1);
        double l2 = relativeLuminance(c2);
        double lighter = Math.max(l1, l2);
        double darker = Math.min(l1, l2);
        return (lighter + 0.05d) / (darker + 0.05d);
    }

    private double relativeLuminance(Color color) {
        double red = linearized(color.getRed() / 255.0d);
        double green = linearized(color.getGreen() / 255.0d);
        double blue = linearized(color.getBlue() / 255.0d);
        return 0.2126d * red + 0.7152d * green + 0.0722d * blue;
    }

    private double linearized(double channel) {
        return channel <= 0.03928d ? channel / 12.92d : Math.pow((channel + 0.055d) / 1.055d, 2.4d);
    }

    private Color adjustBrightness(Color color, float amount) {
        if (color == null) {
            return null;
        }

        float[] hsb = Color.RGBtoHSB(color.getRed(), color.getGreen(), color.getBlue(), null);
        float brightness = Math.max(0f, Math.min(1f, hsb[2] + (hsb[2] < 0.5f ? amount : -amount / 2f)));
        float saturation = Math.max(0f, Math.min(1f, hsb[1] + (hsb[2] < 0.5f ? -amount / 2f : amount / 3f)));
        return Color.getHSBColor(hsb[0], saturation, brightness);
    }

    private void updateThinkingTogglePresentation() {
        if (thinkingButton == null) {
            return;
        }

        boolean reasoningEnabled = !isReasoningPending() && reasoningLevel.enabled();
        boolean selectable = !agentic && !isReasoningPending() && reasoningOptions.levels().size() > 1;
        thinkingButton.setVisible(selectable && !isRecordingOrTranscribing());
        if (!selectable) {
            reasoningLevelMenu.setVisible(false);
        }

        Color tint = resolveInputIconTint(reasoningEnabled);
        boolean selected = isEnabled() && isComposerMutable() && reasoningEnabled;
        thinkingButton.setSelected(selected);
        applyToolbarToggleSelection(thinkingButton, selected);
        thinkingButton.setIcon(thinkingIcon(tint));
        thinkingButton.setToolTipText(isReasoningPending() ? "Checking reasoning options…"
                : "Reasoning: %s".formatted(reasoningLabel(reasoningLevel)));
        reasoningLevelItems.forEach((level, item) -> item.setSelected(level == reasoningLevel));
        revalidate();
        repaint();
    }

    private void applyToolbarToggleSelection(AbstractButton button, boolean selected) {
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.putClientProperty(INPUT_ICON_BUTTON_ACTIVE, selected);
        button.setBackground(selected ? resolveThinkingSelectedBackground() : null);
    }

    private Color resolveThinkingActiveTint(Color inactiveTint) {
        Color preferred = ObjectUtils.firstNonNull(
                UIManager.getColor("Button.toolbar.selectedForeground"),
                UIManager.getColor("ToggleButton.selectedForeground"),
                UIManager.getColor("Button.selectedForeground"),
                UIManager.getColor("Component.accentColor"),
                new Color(84, 142, 255)
        );

        Color selectedBackground = resolveThinkingSelectedBackground();
        if (selectedBackground == null) {
            return preferred;
        }

        Color candidate = preferred;
        double bestContrast = contrastRatio(candidate, selectedBackground);

        double inactiveContrast = contrastRatio(inactiveTint, selectedBackground);
        if (inactiveContrast > bestContrast) {
            candidate = inactiveTint;
            bestContrast = inactiveContrast;
        }

        double whiteContrast = contrastRatio(Color.WHITE, selectedBackground);
        if (whiteContrast > bestContrast) {
            candidate = Color.WHITE;
            bestContrast = whiteContrast;
        }

        double blackContrast = contrastRatio(Color.BLACK, selectedBackground);
        if (blackContrast > bestContrast) {
            candidate = Color.BLACK;
        }

        return candidate;
    }

    private Color resolveThinkingSelectedBackground() {
        Color background = ObjectUtils.firstNonNull(
                UIManager.getColor("Button.toolbar.selectedBackground"),
                UIManager.getColor("ToggleButton.selectedBackground"),
                UIManager.getColor("Button.selectedBackground"),
                UIManager.getColor("Component.accentColor")
        );
        return background;
    }

    private Icon attachIcon(Color tint) {
        Icon icon = svgIcon("/icons/input/paperclip.svg", ATTACH_ICON_SIZE, tint);
        return icon != null ? icon : new FlatFileViewFileIcon();
    }

    private Icon commandCenterIcon(Color tint) {
        Icon icon = svgIcon("/icons/input/command.svg", COMMAND_CENTER_ICON_SIZE, tint);
        return icon != null ? icon : UIManager.getIcon("OptionPane.informationIcon");
    }

    private Icon thinkingIcon(Color tint) {
        Icon icon = svgIcon("/icons/sidebar/brain.svg", THINKING_ICON_SIZE, tint);
        return icon != null ? icon : UIManager.getIcon("OptionPane.questionIcon");
    }

    private Icon webSearchIcon(Color tint) {
        Icon icon = svgIcon("/icons/input/globe.svg", WEB_SEARCH_ICON_SIZE, tint);
        return icon != null ? icon : UIManager.getIcon("OptionPane.informationIcon");
    }

    private Icon agentModeIcon(Color tint) {
        Icon icon = svgIcon("/icons/input/agent.svg", AGENT_ICON_SIZE, tint);
        return icon != null ? icon : UIManager.getIcon("OptionPane.informationIcon");
    }

    private Icon clearChatIcon(Color tint) {
        Icon icon = svgIcon("/icons/input/eraser.svg", CLEAR_CHAT_ICON_SIZE, tint);
        return icon != null ? icon : UIManager.getIcon("OptionPane.warningIcon");
    }

    private Icon micIcon(Color tint) {
        Icon icon = svgIcon("/icons/chat/mic.svg", MIC_ICON_SIZE, tint);
        return icon != null ? icon : UIManager.getIcon("OptionPane.informationIcon");
    }

    private Icon sendIcon(Color tint) {
        Icon icon = svgIcon("/icons/chat/arrow-up.svg", SEND_ICON_SIZE, tint);
        return icon != null ? icon : UIManager.getIcon("OptionPane.informationIcon");
    }

    private Icon stopIcon(Color tint) {
        Icon icon = svgIcon("/icons/input/stop-circle.svg", STOP_ICON_SIZE, tint);
        if (icon != null) {
            return icon;
        }

        Icon fallback = svgIcon("/icons/input/stop.svg", STOP_ICON_SIZE, tint);
        return fallback != null ? fallback : UIManager.getIcon("OptionPane.errorIcon");
    }

    private Icon svgIcon(String path, int size, Color tint) {
        String tintKey = tint == null ? "default" : String.valueOf(tint.getRGB());
        String key = "%s#%d#%s".formatted(path, size, tintKey);
        return CHIP_ICON_CACHE.computeIfAbsent(key, ignored -> {
            URL iconUrl = InputBar.class.getResource(path);
            if (iconUrl == null) {
                return null;
            }

            FlatSVGIcon svgIcon = new FlatSVGIcon(iconUrl).derive(size, size);
            Color resolvedTint = tint != null ? tint : UIManager.getColor("Label.foreground");
            if (resolvedTint == null) {
                resolvedTint = new Color(90, 90, 90);
            }

            Color finalResolvedTint = resolvedTint;
            svgIcon.setColorFilter(new FlatSVGIcon.ColorFilter((component, color) -> new Color(
                    finalResolvedTint.getRed(),
                    finalResolvedTint.getGreen(),
                    finalResolvedTint.getBlue(),
                    color.getAlpha()
            )));
            return svgIcon.hasFound() ? svgIcon : null;
        });
    }

    private static final class MacAwtFocusBridge {

        private static final NativeLibrary SYSTEM_LIBRARY = NativeLibrary.getInstance("System");
        private static final NativeLibrary OBJECTIVE_C_RUNTIME = NativeLibrary.getInstance("objc");
        private static final Function DISPATCH_ASYNC = SYSTEM_LIBRARY.getFunction("dispatch_async_f");
        private static final Pointer MAIN_QUEUE = SYSTEM_LIBRARY.getGlobalVariableAddress("_dispatch_main_q");
        private static final Function GET_CLASS = OBJECTIVE_C_RUNTIME.getFunction("objc_getClass");
        private static final Function REGISTER_SELECTOR = OBJECTIVE_C_RUNTIME.getFunction("sel_registerName");
        private static final Function SEND_MESSAGE = OBJECTIVE_C_RUNTIME.getFunction("objc_msgSend");
        // Window/view lookup and mutation are AppKit-main-thread confined.
        private static final DispatchCallback RESTORE_AWT_FIRST_RESPONDER = ignored -> {
            try {
                Pointer applicationClass = GET_CLASS.invokePointer(new Object[]{"NSApplication"});
                Pointer application = sendPointer(applicationClass, "sharedApplication");
                Pointer window = sendPointer(application, "mainWindow");
                Pointer contentView = sendPointer(window, "contentView");
                if (contentView != null) {
                    SEND_MESSAGE.invokeInt(new Object[]{window, selector("makeFirstResponder:"), contentView});
                }
            } catch (RuntimeException | LinkageError ignoredError) {
            }
        };

        private MacAwtFocusBridge() {
        }

        private static void restoreAwtFirstResponder() {
            try {
                DISPATCH_ASYNC.invokeVoid(new Object[]{MAIN_QUEUE, null, RESTORE_AWT_FIRST_RESPONDER});
            } catch (RuntimeException | LinkageError ignored) {
            }
        }

        private static Pointer sendPointer(Pointer receiver, String selectorName) {
            return receiver == null
                    ? null
                    : SEND_MESSAGE.invokePointer(new Object[]{receiver, selector(selectorName)});
        }

        private static Pointer selector(String name) {
            return REGISTER_SELECTOR.invokePointer(new Object[]{name});
        }

        @FunctionalInterface
        private interface DispatchCallback extends Callback {
            void invoke(Pointer context);
        }
    }

}
