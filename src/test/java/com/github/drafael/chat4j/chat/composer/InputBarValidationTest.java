package com.github.drafael.chat4j.chat.composer;

import com.github.drafael.chat4j.provider.api.ReasoningLevel;
import com.github.drafael.chat4j.provider.api.ReasoningOptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.InvocationInterceptor;
import org.junit.jupiter.api.extension.ReflectiveInvocationContext;
import org.junit.jupiter.api.extension.ExtensionContext;

import javax.swing.*;
import javax.swing.plaf.basic.BasicListUI;
import java.awt.Dimension;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(InputBarValidationTest.EdtInvocationExtension.class)
class InputBarValidationTest {

    @Test
    @DisplayName("Unavailable reasoning hides the selector and discards the previous selection")
    void setReasoningOptions_whenUnavailable_hidesSelectorWithoutRememberingPreference() throws Exception {
        var subject = new InputBar();
        try {
            subject.setReasoningOptions(ReasoningOptions.of(ReasoningLevel.standardLevels()));
            subject.setReasoningLevel(ReasoningLevel.EXTRA_HIGH);
            assertThat(readThinkingButton(subject).isVisible()).isTrue();

            subject.setReasoningOptions(ReasoningOptions.UNAVAILABLE);
            assertThat(readThinkingButton(subject).isVisible()).isFalse();
            assertThat(subject.getReasoningLevel()).isEqualTo(ReasoningLevel.OFF);

            subject.setReasoningOptions(ReasoningOptions.of(ReasoningLevel.standardLevels()));
            assertThat(subject.getReasoningLevel()).isEqualTo(ReasoningLevel.OFF);
        } finally {
            subject.removeNotify();
        }
    }

    @Test
    @DisplayName("An unsupported choice uses the recommendation and does not return when switching back")
    void setReasoningOptions_whenSelectionUnsupported_replacesAndNotifiesOnce() throws Exception {
        var subject = new InputBar();
        var selections = new ArrayList<ReasoningLevel>();
        try {
            subject.setReasoningOptions(ReasoningOptions.of(List.of(ReasoningLevel.values())));
            subject.setReasoningLevel(ReasoningLevel.ULTRA);
            subject.addReasoningLevelListener(selections::add);
            var options = ReasoningOptions.of(ReasoningLevel.standardLevels(), ReasoningLevel.HIGH);

            subject.setReasoningOptions(options);
            subject.setReasoningOptions(options);

            assertThat(subject.getReasoningLevel()).isEqualTo(ReasoningLevel.HIGH);
            assertThat(readReasoningLevelItems(subject).get(ReasoningLevel.HIGH).isSelected()).isTrue();
            assertThat(readReasoningLevelItems(subject)).doesNotContainKey(ReasoningLevel.ULTRA);
            assertThat(selections).containsExactly(ReasoningLevel.HIGH);

            subject.setReasoningOptions(ReasoningOptions.of(List.of(ReasoningLevel.values())));
            assertThat(subject.getReasoningLevel()).isEqualTo(ReasoningLevel.HIGH);
            assertThat(selections).containsExactly(ReasoningLevel.HIGH);
        } finally {
            subject.removeNotify();
        }
    }

    @Test
    @DisplayName("Mandatory reasoning omits Off and falls back to Medium")
    void setReasoningOptions_whenMandatory_selectsMedium() throws Exception {
        var subject = new InputBar();
        try {
            subject.setReasoningOptions(ReasoningOptions.of(List.of(ReasoningLevel.LOW, ReasoningLevel.MEDIUM, ReasoningLevel.HIGH)));

            assertThat(subject.getReasoningLevel()).isEqualTo(ReasoningLevel.MEDIUM);
            assertThat(readReasoningLevelItems(subject)).containsOnlyKeys(ReasoningLevel.LOW, ReasoningLevel.MEDIUM, ReasoningLevel.HIGH);
            assertThat(readReasoningLevelItems(subject).get(ReasoningLevel.MEDIUM).isSelected()).isTrue();
            assertThat(readThinkingButton(subject).getToolTipText()).isEqualTo("Reasoning: Medium");
        } finally {
            subject.removeNotify();
        }
    }

    @Test
    @DisplayName("A fixed enabled configuration hides the selector without disabling reasoning")
    void setReasoningOptions_whenFixedEnabled_hidesSelectorAndKeepsRequiredLevel() throws Exception {
        var subject = new InputBar();
        try {
            subject.setReasoningOptions(ReasoningOptions.of(List.of(ReasoningLevel.HIGH)));

            assertThat(subject.getReasoningLevel()).isEqualTo(ReasoningLevel.HIGH);
            assertThat(readThinkingButton(subject).isVisible()).isFalse();
            assertThat(readReasoningLevelItems(subject).get(ReasoningLevel.HIGH).isSelected()).isTrue();
        } finally {
            subject.removeNotify();
        }
    }

    @Test
    @DisplayName("Binary reasoning is labeled On instead of advertising an unsupported effort level")
    void setReasoningOptions_whenBinary_displaysOnAndOff() throws Exception {
        var subject = new InputBar();
        try {
            subject.setReasoningOptions(ReasoningOptions.of(List.of(ReasoningLevel.OFF, ReasoningLevel.MEDIUM)));
            assertThat(readReasoningLevelItems(subject).values()).extracting(JRadioButtonMenuItem::getText)
                    .containsExactly("Off", "On");

            readReasoningLevelItems(subject).get(ReasoningLevel.MEDIUM).doClick();
            assertThat(subject.getReasoningLevel()).isEqualTo(ReasoningLevel.MEDIUM);
            assertThat(readThinkingButton(subject).getToolTipText()).isEqualTo("Reasoning: On");
        } finally {
            subject.removeNotify();
        }
    }

    @Test
    @DisplayName("Restoring unsupported or unrecognized settings uses the default without emitting intermediate writes")
    void setReasoningLevel_whenRestoredValueUnsupported_selectsDefaultWithoutNotification() throws Exception {
        var subject = new InputBar();
        var selections = new ArrayList<ReasoningLevel>();
        try {
            subject.setReasoningOptions(ReasoningOptions.of(ReasoningLevel.standardLevels()));
            subject.addReasoningLevelListener(selections::add);

            subject.setReasoningLevel(ReasoningLevel.ULTRA);
            assertThat(subject.getReasoningLevel()).isEqualTo(ReasoningLevel.MEDIUM);
            subject.setReasoningLevel(null);
            assertThat(subject.getReasoningLevel()).isEqualTo(ReasoningLevel.MEDIUM);
            assertThat(selections).isEmpty();
        } finally {
            subject.removeNotify();
        }
    }

    @Test
    @DisplayName("Pending reasoning hides old choices and defers saved-value validation until options arrive")
    void beginReasoningRefresh_savedValueChanges_resolvesOnceWithoutInterimNotifications() throws Exception {
        var subject = new InputBar();
        var changes = new ArrayList<ReasoningLevel>();
        try {
            subject.setReasoningOptions(ReasoningOptions.of(ReasoningLevel.standardLevels()));
            subject.setReasoningLevel(ReasoningLevel.HIGH);
            subject.addReasoningLevelListener(changes::add);

            subject.beginReasoningRefresh();
            subject.setReasoningLevel(ReasoningLevel.ULTRA);
            assertThat(readReasoningLevelItems(subject)).isEmpty();
            assertThat(readThinkingButton(subject).isVisible()).isFalse();
            assertThat(changes).isEmpty();
            assertThatThrownBy(subject::getReasoningLevel).isInstanceOf(IllegalStateException.class);

            subject.setReasoningOptions(ReasoningOptions.of(ReasoningLevel.standardLevels()));
            assertThat(subject.isReasoningPending()).isFalse();
            assertThat(subject.getReasoningLevel()).isEqualTo(ReasoningLevel.MEDIUM);
            assertThat(changes).containsExactly(ReasoningLevel.MEDIUM);

            subject.beginReasoningRefresh();
            subject.setReasoningLevel(null);
            subject.setReasoningOptions(ReasoningOptions.of(ReasoningLevel.standardLevels(), ReasoningLevel.HIGH));
            assertThat(subject.getReasoningLevel()).isEqualTo(ReasoningLevel.HIGH);
            assertThat(changes).containsExactly(ReasoningLevel.MEDIUM, ReasoningLevel.HIGH);
        } finally {
            subject.removeNotify();
        }
    }

    @Test
    @DisplayName("Agentic readiness ignores provider refreshes but still requires a draft and idle composer")
    void setExternalMode_whenProviderIsPending_usesExternalAndSharedReadiness() {
        var subject = new InputBar();
        try {
            subject.beginReasoningRefresh();
            subject.setExternalMode(true, true, Path.of("workspace"), null);
            assertThat(subject.isSendable()).isFalse();

            subject.setText("  draft  ");
            assertThat(subject.isSendable()).isTrue();
            subject.setProviderReady(true);
            subject.setExternalMode(true, false, null, null);
            assertThat(subject.isSendable()).isFalse();
            subject.setExternalMode(true, true, Path.of("workspace"), null);
            subject.setProviderReady(false);
            assertThat(subject.isSendable()).isTrue();

            subject.setConversationBusy(true);
            assertThat(subject.isSendable()).isFalse();
            subject.setConversationBusy(false);
            subject.showTranscribingState();
            assertThat(subject.isSendable()).isFalse();
            subject.clearSpeechToTextState();
            assertThat(subject.isSendable()).isTrue();

            subject.setExternalMode(false, true, null, null);
            assertThat(subject.getRawText()).isEqualTo("  draft  ");
            assertThat(subject.isSendable()).isFalse();
            subject.setProviderReady(true);
            assertThat(subject.isSendable()).isFalse();
            subject.setReasoningOptions(ReasoningOptions.UNAVAILABLE);
            assertThat(subject.isSendable()).isTrue();
        } finally {
            subject.removeNotify();
        }
    }

    @Test
    @DisplayName("Dictation is available in both modes without a chat provider or workspace when speech is configured")
    void setSpeechToTextAvailable_withoutSendTarget_controlsMicrophoneInBothModes() throws Exception {
        var subject = new InputBar();
        try {
            var microphone = readComponent(subject, "micButton", JButton.class);
            subject.setProviderReady(false);
            assertThat(microphone.isVisible()).isFalse();
            subject.setSpeechToTextAvailable(true);
            assertThat(microphone.isVisible()).isTrue();
            assertThat(microphone.isEnabled()).isTrue();

            subject.setExternalMode(true, false, null, () -> {});
            assertThat(microphone.isVisible()).isTrue();
            assertThat(microphone.isEnabled()).isTrue();
            subject.setSpeechToTextAvailable(false);
            assertThat(microphone.isVisible()).isFalse();
        } finally {
            subject.removeNotify();
        }
    }

    @Test
    @DisplayName("The workspace link follows the active agent and does not change legacy settings")
    void setExternalMode_whenWorkspaceChanges_replacesCallbackAndKeepsChatControlsHidden() throws Exception {
        var subject = new InputBar();
        var selections = new ArrayList<String>();
        try {
            subject.setSpeechToTextAvailable(true);
            subject.setExternalMode(true, false, null, () -> selections.add("old"));
            var workspace = readComponent(subject, "workspaceButton", JButton.class);
            assertThat(workspace.getText()).isEqualTo("Choose workspace");
            assertThat(workspace.isEnabled()).isTrue();

            subject.setExternalMode(true, true, Path.of("project"), () -> selections.add("new"));
            subject.setReasoningOptions(ReasoningOptions.of(ReasoningLevel.standardLevels()));
            subject.setWebSearchPresentation(true, true, false);
            subject.setAgentModeAvailable(true);
            subject.updateUI();
            assertThat(workspace.getParent().isVisible()).isTrue();
            assertThat(workspace.getText()).isEqualTo("project");
            assertThat(workspace.getParent().getComponents())
                    .anyMatch(component -> component instanceof JLabel label && "Agent-managed".equals(label.getText()));
            assertThat(readComponent(subject, "attachButton", JButton.class).isVisible()).isFalse();
            assertThat(readThinkingButton(subject).isVisible()).isFalse();
            assertThat(readWebSearchButton(subject).isVisible()).isFalse();
            assertThat(readAgentModeButton(subject).isVisible()).isFalse();
            assertThat(readCommandCenterButton(subject).isEnabled()).isTrue();
            assertThat(readComponent(subject, "micButton", JButton.class).isVisible()).isTrue();

            workspace.doClick(0);
            subject.setConversationBusy(true);
            workspace.doClick(0);
            assertThat(selections).containsExactly("new");
            assertThat(subject.getAgentProjectRoot()).isNull();
            subject.setConversationBusy(false);
            subject.setExternalMode(false, false, null, null);
            assertThat(workspace.getParent().isVisible()).isFalse();
            assertThat(readComponent(subject, "attachButton", JButton.class).isVisible()).isTrue();
            assertThat(readWebSearchButton(subject).isVisible()).isTrue();
            assertThat(readThinkingButton(subject).isVisible()).isTrue();
        } finally {
            subject.removeNotify();
        }
    }

    @Test
    @DisplayName("Agentic keeps slash input as text and never offers Chat skills")
    @SuppressWarnings("unchecked")
    void setExternalMode_withSlashDraft_hidesChatSkillsUntilChatReturns() throws Exception {
        var subject = new InputBar();
        try {
            var field = InputBar.class.getDeclaredField("availableSkills");
            field.setAccessible(true);
            var skills = (List<SkillCommand>) field.get(subject);
            skills.add(new SkillCommand("review", "Review files"));
            var refresh = InputBar.class.getDeclaredMethod("updateSlashSuggestions");
            refresh.setAccessible(true);
            var list = readSlashSuggestionsList(subject);
            var editor = readInputTextArea(subject);
            subject.setText("/review");
            refresh.invoke(subject);
            assertThat(list.getModel().getSize()).isOne();

            subject.setExternalMode(true, false, null, null);
            assertThat(list.getModel().getSize()).isZero();
            refresh.invoke(subject);
            assertThat(list.getModel().getSize()).isZero();
            assertThat(editor.getClientProperty("JTextField.placeholderText").toString()).doesNotContain("skills");
            assertThat(subject.getRawText()).isEqualTo("/review");

            subject.setExternalMode(false, false, null, null);
            refresh.invoke(subject);
            assertThat(list.getModel().getSize()).isOne();
            assertThat(editor.getClientProperty("JTextField.placeholderText").toString()).contains("/ for skills");
        } finally {
            subject.removeNotify();
        }
    }

    @Test
    @DisplayName("Agentic accepts text paste but rejects file transfers and drops until Chat returns")
    void setExternalMode_whenAgentic_allowsOnlyPlainTextPaste() throws Exception {
        var subject = new InputBar();
        try {
            var editor = readInputTextArea(subject);
            var handler = editor.getTransferHandler();
            var files = new TransferHandler.TransferSupport(editor, new StringSelection("file path") {
                @Override
                public boolean isDataFlavorSupported(DataFlavor flavor) {
                    return DataFlavor.javaFileListFlavor.equals(flavor) || super.isDataFlavorSupported(flavor);
                }
            });
            var drop = mock(TransferHandler.TransferSupport.class);
            when(drop.isDrop()).thenReturn(true);
            when(drop.getComponent()).thenReturn(editor);
            when(drop.isDataFlavorSupported(DataFlavor.stringFlavor)).thenReturn(true);

            subject.setExternalMode(true, false, null, null);
            subject.requestAttachmentPicker();
            assertThat(handler.canImport(files)).isFalse();
            assertThat(handler.importData(files)).isFalse();
            assertThat(handler.canImport(drop)).isFalse();
            var shell = readComponent(subject, "composerShell", JPanel.class);
            assertThat(shell.getTransferHandler().canImport(new TransferHandler.TransferSupport(shell, files.getTransferable())))
                    .isFalse();
            var paste = new TransferHandler.TransferSupport(editor, new StringSelection("draft"));
            assertThat(handler.importData(paste)).isTrue();
            assertThat(subject.getRawText()).isEqualTo("draft");
            assertThat(subject.getComposerState().attachments()).isEmpty();

            subject.setExternalMode(false, false, null, null);
            assertThat(editor.getTransferHandler().canImport(files)).isTrue();
            assertThat(editor.getTransferHandler().canImport(drop)).isTrue();
        } finally {
            subject.removeNotify();
        }
    }

    @Test
    @DisplayName("Hiding the legacy toggle suppresses its shortcuts and survives provider and theme changes")
    void hideLegacyAgentControls_whenCapabilitiesRefresh_keepsLegacyControlsInert() throws Exception {
        var subject = new InputBar();
        try {
            subject.setAgentModeAvailable(true);
            subject.setAgentProjectRoot(Path.of(".").toAbsolutePath().normalize());
            subject.setAgentModeEnabled(true);
            subject.hideLegacyAgentControls();
            subject.setAgentModeAvailable(false);
            subject.setAgentModeAvailable(true);
            subject.setEnabled(false);
            subject.setEnabled(true);
            subject.updateUI();

            assertThat(subject.isAgentModeAvailable()).isFalse();
            assertThat(readAgentModeButton(subject).isVisible()).isFalse();
            assertThat(readProjectRootButton(subject).isVisible()).isFalse();
            assertThat(readComponent(subject, "agentAccessLabel", JLabel.class).isVisible()).isFalse();
            readAgentModeButton(subject).doClick(0);
            subject.requestAgentModeEnabled(false);
            assertThat(subject.isAgentModeEnabled()).isTrue();
            subject.setAgentModeEnabled(false);
            subject.requestAgentModeEnabled(true);
            assertThat(subject.isAgentModeEnabled()).isFalse();
        } finally {
            subject.removeNotify();
        }
    }

    @Test
    @DisplayName("Agent toggle visibility follows tool capability and disables mode when unavailable")
    void setAgentModeAvailable_whenCapabilityChanges_updatesToggleVisibilityAndState() throws Exception {
        InputBar subject = new InputBar();
        JToggleButton agentModeButton = readAgentModeButton(subject);

        subject.setAgentModeAvailable(true);
        subject.setAgentProjectRoot(Files.createTempDirectory("chat4j-agent-project"));
        subject.setAgentModeEnabled(true);

        assertThat(agentModeButton.isVisible()).isTrue();
        assertThat(subject.isAgentModeEnabled()).isTrue();

        subject.setAgentModeAvailable(false);

        assertThat(agentModeButton.isVisible()).isFalse();
        assertThat(subject.isAgentModeEnabled()).isFalse();

        subject.setAgentModeAvailable(true);

        assertThat(agentModeButton.isVisible()).isTrue();
        assertThat(subject.isAgentModeEnabled()).isTrue();
    }



    @Test
    @DisplayName("Enabling agent mode requires selecting a project folder")
    void agentModeButtonClick_whenFolderSelectionCancelled_keepsModeDisabledAndShowsValidation() throws Exception {
        InputBar subject = new InputBar();
        JToggleButton agentModeButton = readAgentModeButton(subject);
        JLabel validationLabel = readValidationLabel(subject);

        subject.setAgentModeAvailable(true);
        subject.setProjectRootChooserForTests(parent -> Optional.empty());

        runOnEdt(agentModeButton::doClick);

        assertThat(subject.isAgentModeEnabled()).isFalse();
        assertThat(subject.getAgentProjectRoot()).isNull();
        assertThat(validationLabel.isVisible()).isTrue();
        assertThat(validationLabel.getText()).contains("Select a project folder");
    }

    @Test
    @DisplayName("Selected folder indicator is hidden when agent mode is off")
    void setAgentProjectRoot_whenAgentModeDisabled_hidesSelectedFolderIndicator() throws Exception {
        InputBar subject = new InputBar();
        JButton projectRootButton = readProjectRootButton(subject);
        Path projectRoot = Files.createTempDirectory("chat4j-agent-project-hidden");

        subject.setAgentModeAvailable(true);
        subject.setAgentProjectRoot(projectRoot);
        subject.setAgentModeEnabled(false);

        assertThat(projectRootButton.isVisible()).isFalse();
    }

    @Test
    @DisplayName("Selecting project folder enables agent mode and shows root indicator")
    void agentModeButtonClick_whenFolderSelected_enablesModeAndShowsProjectRoot() throws Exception {
        InputBar subject = new InputBar();
        JToggleButton agentModeButton = readAgentModeButton(subject);
        JButton projectRootButton = readProjectRootButton(subject);
        Path projectRoot = Files.createTempDirectory("chat4j-agent-project");
        AtomicReference<Path> notifiedRoot = new AtomicReference<>();

        subject.addAgentProjectRootListener(notifiedRoot::set);
        subject.setAgentModeAvailable(true);
        subject.setProjectRootChooserForTests(parent -> Optional.of(projectRoot));

        runOnEdt(agentModeButton::doClick);

        assertThat(subject.isAgentModeEnabled()).isTrue();
        assertThat(subject.getAgentProjectRoot()).isEqualTo(projectRoot.normalize());
        assertThat(projectRootButton.isVisible()).isTrue();
        assertThat(projectRootButton.getText()).startsWith(projectRoot.getFileName().toString().substring(0, 8));
        assertThat(projectRootButton.getToolTipText()).contains(projectRoot.toAbsolutePath().toString());
        assertThat(notifiedRoot.get()).isEqualTo(projectRoot.normalize());
    }

    @Test
    @DisplayName("Selected folder button width is capped to half of input bar and text is truncated")
    void setAgentProjectRoot_whenFolderNameIsLong_capsButtonWidthAndTrimsLabel() throws Exception {
        InputBar subject = new InputBar();
        JButton projectRootButton = readProjectRootButton(subject);
        Path longNamedRoot = Files.createTempDirectory("chat4j-agent-project-name-is-intentionally-very-long-for-ui-width-test-");

        runOnEdt(() -> {
            subject.setSize(600, 220);
            subject.doLayout();
        });

        subject.setAgentModeAvailable(true);
        subject.setAgentProjectRoot(longNamedRoot);
        subject.setAgentModeEnabled(true);

        assertThat(projectRootButton.getPreferredSize().width).isLessThanOrEqualTo(300);
        assertThat(projectRootButton.getText()).endsWith("…");
    }

    @Test
    @DisplayName("Clicking selected folder button reopens chooser and updates project root")
    void projectRootButtonClick_whenAgentModeEnabled_updatesSelectedProjectRoot() throws Exception {
        InputBar subject = new InputBar();
        JButton projectRootButton = readProjectRootButton(subject);
        Path firstRoot = Files.createTempDirectory("chat4j-agent-project-first");
        Path secondRoot = Files.createTempDirectory("chat4j-agent-project-second");

        subject.setAgentModeAvailable(true);
        subject.setProjectRootChooserForTests(parent -> Optional.of(secondRoot));
        subject.setAgentProjectRoot(firstRoot);
        subject.setAgentModeEnabled(true);

        runOnEdt(projectRootButton::doClick);

        assertThat(subject.getAgentProjectRoot()).isEqualTo(secondRoot.normalize());
        assertThat(projectRootButton.getText()).startsWith(secondRoot.getFileName().toString().substring(0, 8));
    }

    @Test
    @DisplayName("Command center button fires listener using toolbar presentation")
    void commandCenterButtonClick_whenListenerRegistered_notifiesListener() throws Exception {
        InputBar subject = new InputBar();
        JButton commandCenterButton = readCommandCenterButton(subject);
        AtomicBoolean notified = new AtomicBoolean(false);

        subject.addCommandCenterListener(e -> notified.set(true));
        runOnEdt(commandCenterButton::doClick);

        assertThat(notified).isTrue();
        assertThat(commandCenterButton.getToolTipText()).contains("Command center");
        assertThat(commandCenterButton.getToolTipText()).contains("P");
        assertThat(commandCenterButton.getPreferredSize()).isEqualTo(new Dimension(26, 26));

        subject.setEnabled(false);
        assertThat(commandCenterButton.isEnabled()).isFalse();
    }

    @Test
    @DisplayName("Clear chat button fires listener using toolbar presentation")
    void clearChatButtonClick_whenListenerRegistered_notifiesListener() throws Exception {
        InputBar subject = new InputBar();
        JButton clearChatButton = readClearChatButton(subject);
        AtomicBoolean notified = new AtomicBoolean(false);

        assertThat(subject.isClearChatVisible()).isFalse();

        subject.addClearChatListener(e -> notified.set(true));
        subject.setClearChatVisible(true);
        runOnEdt(clearChatButton::doClick);

        assertThat(notified).isTrue();
        assertThat(subject.isClearChatVisible()).isTrue();

        subject.setEnabled(false);
        assertThat(subject.isClearChatVisible()).isFalse();

        subject.setEnabled(true);
        assertThat(subject.isClearChatVisible()).isTrue();
        assertThat(clearChatButton.getToolTipText()).isEqualTo("Clear chat");
        assertThat(clearChatButton.getPreferredSize()).isEqualTo(new Dimension(26, 26));
    }

    @Test
    @DisplayName("Send action still reaches ChatPanel validation when composer is not sendable")
    void fireSend_whenComposerNotSendableNotRecording_notifiesListener() throws Exception {
        InputBar subject = new InputBar();
        AtomicBoolean notified = new AtomicBoolean(false);

        subject.setText("hello");
        subject.setProviderReady(false);
        subject.addSendListener(e -> notified.set(true));

        invokeFireSend(subject);

        assertThat(notified).isTrue();
    }

    @Test
    @DisplayName("Send action is blocked with inline feedback while recording")
    void fireSend_whenRecording_blocksSendAndShowsValidation() throws Exception {
        InputBar subject = new InputBar();
        AtomicBoolean notified = new AtomicBoolean(false);

        subject.addSendListener(e -> notified.set(true));
        subject.showRecordingState();

        invokeFireSend(subject);

        assertThat(notified).isFalse();
        assertThat(readValidationLabel(subject).getText()).isEqualTo("Finish or cancel transcription before sending.");
    }

    @Test
    @DisplayName("Preparing speech state uses cancel control instead of stop-transcribe")
    void recordingPanelButton_whenPreparing_invokesCancelListener() throws Exception {
        AtomicBoolean stopInvoked = new AtomicBoolean(false);
        AtomicBoolean cancelInvoked = new AtomicBoolean(false);
        var subject = new InputRecordingPanel(e -> stopInvoked.set(true), e -> cancelInvoked.set(true));
        JButton stopButton = readStopButton(subject);
        JLabel statusLabel = readStatusLabel(subject);

        subject.startPreparing();
        runOnEdt(stopButton::doClick);

        assertThat(stopInvoked).isFalse();
        assertThat(cancelInvoked).isTrue();
        assertThat(statusLabel.getText()).isEqualTo("Preparing speech model...");
        assertThat(stopButton.getToolTipText()).isEqualTo("Cancel speech preparation");
        assertThat(stopButton.getAccessibleContext().getAccessibleName()).isEqualTo("Cancel speech preparation");
    }

    @Test
    @DisplayName("Recording panel control cancels while transcribing")
    void recordingPanelButton_whenTranscribing_invokesCancelListener() throws Exception {
        AtomicBoolean stopInvoked = new AtomicBoolean(false);
        AtomicBoolean cancelInvoked = new AtomicBoolean(false);
        var subject = new InputRecordingPanel(e -> stopInvoked.set(true), e -> cancelInvoked.set(true));
        JButton stopButton = readStopButton(subject);

        subject.startRecording();
        runOnEdt(stopButton::doClick);

        assertThat(stopInvoked).isTrue();
        assertThat(cancelInvoked).isFalse();
        assertThat(stopButton.getToolTipText()).isEqualTo("Stop recording and transcribe");

        stopInvoked.set(false);
        subject.setTranscribing();
        runOnEdt(stopButton::doClick);

        assertThat(stopInvoked).isFalse();
        assertThat(cancelInvoked).isTrue();
        assertThat(stopButton.getToolTipText()).isEqualTo("Cancel transcription");
        assertThat(stopButton.getAccessibleContext().getAccessibleName()).isEqualTo("Cancel transcription");
    }

    @Test
    @DisplayName("Agent mode request shows validation when unavailable")
    void requestAgentModeEnabled_whenUnavailable_showsValidation() throws Exception {
        InputBar subject = new InputBar();

        runOnEdt(() -> subject.requestAgentModeEnabled(true));

        assertThat(subject.isAgentModeEnabled()).isFalse();
        assertThat(readValidationLabel(subject).getText()).isEqualTo("Agent Mode is not available for the selected model.");
    }

    @Test
    @DisplayName("Web search request shows validation when unavailable")
    void requestWebSearchEnabled_whenUnavailable_showsValidation() throws Exception {
        InputBar subject = new InputBar();

        runOnEdt(() -> subject.requestWebSearchEnabled(true));

        assertThat(readWebSearchButton(subject).isSelected()).isFalse();
        assertThat(readValidationLabel(subject).getText()).isEqualTo("Web Search is not available for the selected model.");
    }







    @Test
    @DisplayName("Block YAML skill descriptions are flattened for popup display")
    void parseSkillFile_whenDescriptionUsesBlockScalar_returnsReadableDescription() throws Exception {
        InputBar subject = new InputBar();
        Path skillDir = Files.createTempDirectory("chat4j-skill-block-description");
        Path skillFile = skillDir.resolve("SKILL.md");
        Files.writeString(skillFile, """
                ---
                name: humanizer
                description: |
                  Remove signs of AI-generated writing from text. Use when editing or reviewing
                  text to make it sound more natural and human-written.
                allowed-tools:
                  - Read
                ---
                # Humanizer
                """);

        Optional<?> result = invokeParseSkillFile(subject, skillFile);

        assertThat(result).isPresent();
        assertThat(readSkillDescription(result.orElseThrow()))
                .isEqualTo("Remove signs of AI-generated writing from text. Use when editing or reviewing text to make it sound more natural and human-written.");
    }

    @Test
    @DisplayName("Theme refresh updates detached skills popup components")
    void updateUI_whenThemeChanges_refreshesDetachedSlashPopupComponents() throws Exception {
        InputBar subject = new InputBar();
        JList<?> slashSuggestionsList = readSlashSuggestionsList(subject);
        slashSuggestionsList.setUI(new SentinelListUi());

        subject.updateUI();

        assertThat(slashSuggestionsList.getUI()).isNotInstanceOf(SentinelListUi.class);
    }

    @Test
    @DisplayName("Optional native Web Search is visible and directly toggleable")
    void setWebSearchPresentation_whenOptional_showsDirectToggle() throws Exception {
        var subject = new InputBar();
        var notifications = new AtomicReference<Boolean>();
        subject.addWebSearchEnabledListener(notifications::set);

        subject.setWebSearchPresentation(true, false, false);
        JToggleButton button = readWebSearchButton(subject);
        button.doClick();

        assertThat(button.isVisible()).isTrue();
        assertThat(button.isSelected()).isTrue();
        assertThat(notifications).hasValue(true);
        assertThat(button.getToolTipText()).contains("Toggle native Web Search");
    }

    @Test
    @DisplayName("Required native Web Search is selected and locked")
    void setWebSearchPresentation_whenRequired_showsLockedSelection() throws Exception {
        var subject = new InputBar();

        subject.setWebSearchPresentation(true, true, true);
        JToggleButton button = readWebSearchButton(subject);

        assertThat(button.isVisible()).isTrue();
        assertThat(button.isSelected()).isTrue();
        assertThat(button.isEnabled()).isFalse();
        assertThat(button.getAccessibleContext().getAccessibleName()).contains("required");

        subject.setEnabled(false);
        subject.setEnabled(true);
        subject.setConversationBusy(true);
        subject.setConversationBusy(false);

        assertThat(button.isEnabled()).isFalse();
    }

    @Test
    @DisplayName("Unsupported native Web Search is hidden")
    void setWebSearchPresentation_whenUnsupported_hidesControl() throws Exception {
        var subject = new InputBar();

        subject.setWebSearchPresentation(false, false, false);

        assertThat(readWebSearchButton(subject).isVisible()).isFalse();
    }

    @SuppressWarnings("unchecked")
    private Optional<?> invokeParseSkillFile(InputBar inputBar, Path path) throws Exception {
        Method method = InputBar.class.getDeclaredMethod("parseSkillFile", Path.class);
        method.setAccessible(true);
        return (Optional<?>) method.invoke(inputBar, path);
    }

    private void invokeFireSend(InputBar inputBar) throws Exception {
        Method method = InputBar.class.getDeclaredMethod("fireSend");
        method.setAccessible(true);
        method.invoke(inputBar);
    }

    private JButton readStopButton(InputRecordingPanel panel) throws Exception {
        Field field = InputRecordingPanel.class.getDeclaredField("stopButton");
        field.setAccessible(true);
        return (JButton) field.get(panel);
    }

    private JLabel readStatusLabel(InputRecordingPanel panel) throws Exception {
        Field field = InputRecordingPanel.class.getDeclaredField("statusLabel");
        field.setAccessible(true);
        return (JLabel) field.get(panel);
    }

    private String readSkillDescription(Object skillCommand) throws Exception {
        Method method = skillCommand.getClass().getDeclaredMethod("description");
        method.setAccessible(true);
        return (String) method.invoke(skillCommand);
    }

    private JLabel readValidationLabel(InputBar inputBar) throws Exception {
        Field field = InputBar.class.getDeclaredField("validationLabel");
        field.setAccessible(true);
        return (JLabel) field.get(inputBar);
    }

    private <T extends JComponent> T readComponent(InputBar inputBar, String name, Class<T> type) throws Exception {
        Field field = InputBar.class.getDeclaredField(name);
        field.setAccessible(true);
        return type.cast(field.get(inputBar));
    }

    private JButton readProjectRootButton(InputBar inputBar) throws Exception {
        Field field = InputBar.class.getDeclaredField("projectRootButton");
        field.setAccessible(true);
        return (JButton) field.get(inputBar);
    }

    private JButton readThinkingButton(InputBar inputBar) throws Exception {
        Field field = InputBar.class.getDeclaredField("thinkingButton");
        field.setAccessible(true);
        return (JButton) field.get(inputBar);
    }

    @SuppressWarnings("unchecked")
    private Map<ReasoningLevel, JRadioButtonMenuItem> readReasoningLevelItems(InputBar inputBar) throws Exception {
        Field field = InputBar.class.getDeclaredField("reasoningLevelItems");
        field.setAccessible(true);
        return (Map<ReasoningLevel, JRadioButtonMenuItem>) field.get(inputBar);
    }

    private JToggleButton readAgentModeButton(InputBar inputBar) throws Exception {
        Field field = InputBar.class.getDeclaredField("agentModeButton");
        field.setAccessible(true);
        return (JToggleButton) field.get(inputBar);
    }

    private JButton readClearChatButton(InputBar inputBar) throws Exception {
        Field field = InputBar.class.getDeclaredField("clearChatButton");
        field.setAccessible(true);
        return (JButton) field.get(inputBar);
    }

    private JButton readCommandCenterButton(InputBar inputBar) throws Exception {
        Field field = InputBar.class.getDeclaredField("commandCenterButton");
        field.setAccessible(true);
        return (JButton) field.get(inputBar);
    }

    private JToggleButton readWebSearchButton(InputBar inputBar) throws Exception {
        Field field = InputBar.class.getDeclaredField("webSearchButton");
        field.setAccessible(true);
        return (JToggleButton) field.get(inputBar);
    }

    private JList<?> readSlashSuggestionsList(InputBar inputBar) throws Exception {
        Field field = InputBar.class.getDeclaredField("slashSuggestionsList");
        field.setAccessible(true);
        return (JList<?>) field.get(inputBar);
    }

    private JTextArea readInputTextArea(InputBar inputBar) throws Exception {
        Field field = InputBar.class.getDeclaredField("textArea");
        field.setAccessible(true);
        return (JTextArea) field.get(inputBar);
    }

    private static void runOnEdt(ThrowingAction action) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            action.run();
            return;
        }
        var failure = new AtomicReference<Throwable>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                action.run();
            } catch (Throwable t) {
                failure.set(t);
            }
        });
        if (failure.get() instanceof Exception e) {
            throw e;
        }
        if (failure.get() instanceof Error e) {
            throw e;
        }
    }

    @FunctionalInterface
    private interface ThrowingAction {
        void run() throws Exception;
    }

    static final class EdtInvocationExtension implements InvocationInterceptor {
        @Override
        public void interceptTestMethod(
                Invocation<Void> invocation,
                ReflectiveInvocationContext<Method> invocationContext,
                ExtensionContext extensionContext
        ) throws Throwable {
            var failure = new AtomicReference<Throwable>();
            SwingUtilities.invokeAndWait(() -> {
                try {
                    invocation.proceed();
                } catch (Throwable t) {
                    failure.set(t);
                }
            });
            if (failure.get() != null) {
                throw failure.get();
            }
        }
    }

    private static class SentinelListUi extends BasicListUI {
    }
}
