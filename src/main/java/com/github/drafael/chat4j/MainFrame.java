package com.github.drafael.chat4j;

import com.formdev.flatlaf.util.SystemFileChooser;
import com.formdev.flatlaf.util.SystemInfo;
import com.github.drafael.chat4j.chat.ChatPanel;
import com.github.drafael.chat4j.chat.export.pdf.ConversationPdfExportService;
import com.github.drafael.chat4j.chat.export.pdf.PdfExportFileNames;
import com.github.drafael.chat4j.chat.export.pdf.PdfExportMode;
import com.github.drafael.chat4j.chat.export.pdf.PdfExportProgressDialog;
import com.github.drafael.chat4j.chat.export.pdf.PdfExportSettings;
import com.github.drafael.chat4j.chat.NewChatCoordinator;
import com.github.drafael.chat4j.chat.agent.McpSwingApprovalHandler;
import com.github.drafael.chat4j.chat.agent.external.AgentDiscovery;
import com.github.drafael.chat4j.chat.message.ChatMessageViewFactory;
import com.github.drafael.chat4j.chat.render.RenderMode;
import com.github.drafael.chat4j.chat.search.ChatSearchPopup;
import com.github.drafael.chat4j.chat.search.ChatSearchPopupCoordinator;
import com.github.drafael.chat4j.chat.webview.WebViewEngine;
import com.github.drafael.chat4j.chat.webview.WebViewRuntimeStatus;
import com.github.drafael.chat4j.chat.webview.WebViewRuntimeStatusResolver;
import com.github.drafael.chat4j.menu.BoundMenuFactory;
import com.github.drafael.chat4j.menu.FileMenuFactory;
import com.github.drafael.chat4j.menu.HelpMenuFactory;
import com.github.drafael.chat4j.menu.HelpMenuVisibilityResolver;
import com.github.drafael.chat4j.menu.MainMenuBarApplyStateCoordinator;
import com.github.drafael.chat4j.menu.MainMenuBarBuilder;
import com.github.drafael.chat4j.menu.MainMenuBarCreateDispatchCoordinator;
import com.github.drafael.chat4j.menu.MainMenuBarCreatedApplyCoordinator;
import com.github.drafael.chat4j.menu.MainMenuBarEnsureApplyFlowCoordinator;
import com.github.drafael.chat4j.menu.MainMenuBarEnsureCoordinator;
import com.github.drafael.chat4j.menu.MainMenuBarEnsureDispatchCoordinator;
import com.github.drafael.chat4j.menu.MainMenuBarEnsureResultApplyCoordinator;
import com.github.drafael.chat4j.menu.MainMenuBarEnsureStateResolver;
import com.github.drafael.chat4j.menu.MenuBarAssemblyFactory;
import com.github.drafael.chat4j.menu.MenuSectionHeaderFactory;
import com.github.drafael.chat4j.menu.MenuSelectionListenerBinder;
import com.github.drafael.chat4j.menu.ViewMenuFactory;
import com.github.drafael.chat4j.mcp.McpManager;
import com.github.drafael.chat4j.persistence.StoragePaths;
import com.github.drafael.chat4j.persistence.catalog.CatalogSnapshotStore;
import com.github.drafael.chat4j.persistence.conversation.ConversationLoadApplyDispatchCoordinator;
import com.github.drafael.chat4j.persistence.conversation.ConversationHistoryEntry;
import com.github.drafael.chat4j.persistence.conversation.ConversationLoadCoordinator;
import com.github.drafael.chat4j.persistence.conversation.ConversationLoadDispatchCoordinator;
import com.github.drafael.chat4j.persistence.conversation.ConversationLoadFailureCoordinator;
import com.github.drafael.chat4j.persistence.conversation.ConversationLoadResultPlanner;
import com.github.drafael.chat4j.persistence.conversation.ConversationPersistenceCoordinator;
import com.github.drafael.chat4j.persistence.conversation.ConversationPersistenceIndeterminateException;
import com.github.drafael.chat4j.persistence.conversation.ConversationPersistencePrerequisiteIndeterminateException;
import com.github.drafael.chat4j.persistence.conversation.ConversationRepository.MessageRecord;
import com.github.drafael.chat4j.persistence.conversation.ConversationRepository;
import com.github.drafael.chat4j.persistence.conversation.ConversationTitleDeriver;
import com.github.drafael.chat4j.persistence.model.ModelFavoritesService;
import com.github.drafael.chat4j.persistence.model.ProviderModelCacheService;
import com.github.drafael.chat4j.persistence.settings.SettingsRepository;
import com.github.drafael.chat4j.persistence.shutdown.ShutdownSaveDispatchCoordinator;
import com.github.drafael.chat4j.prompts.BuiltInPromptCatalog;
import com.github.drafael.chat4j.prompts.CommandCenterAction;
import com.github.drafael.chat4j.prompts.PromptCatalogRepo;
import com.github.drafael.chat4j.prompts.PromptCommandCenter;
import com.github.drafael.chat4j.prompts.PromptTemplate;
import com.github.drafael.chat4j.prompts.PromptTemplateRenderer;
import com.github.drafael.chat4j.prompts.PromptVariable;
import com.github.drafael.chat4j.provider.api.ReasoningLevel;
import com.github.drafael.chat4j.provider.registry.ProviderRegistry;
import com.github.drafael.chat4j.provider.support.CodexAuthResolver;
import com.github.drafael.chat4j.provider.support.CopilotAuthResolver;
import com.github.drafael.chat4j.provider.support.CopilotModelMetadataStore;
import com.github.drafael.chat4j.provider.support.CredentialMutationService;
import com.github.drafael.chat4j.provider.support.CredentialResolver;
import com.github.drafael.chat4j.provider.support.ModelMenuDirtyRefreshCoordinator;
import com.github.drafael.chat4j.provider.support.ProviderAttachmentSupport;
import com.github.drafael.chat4j.provider.support.ModelMenuDirtyRefreshTriggerCoordinator;
import com.github.drafael.chat4j.provider.support.ModelMenuStructureRebuildApplyCoordinator;
import com.github.drafael.chat4j.provider.support.ModelMenuStructureRebuildCoordinator;
import com.github.drafael.chat4j.provider.support.ModelSelectionCodec;
import com.github.drafael.chat4j.provider.support.ProviderAvailabilityLabelFormatter;
import com.github.drafael.chat4j.provider.support.ProviderAvailabilityResolver;
import com.github.drafael.chat4j.provider.support.ProviderCatalogSectionAppender;
import com.github.drafael.chat4j.provider.support.ProviderFavoritesResolver;
import com.github.drafael.chat4j.provider.support.ProviderFavoritesSectionAppender;
import com.github.drafael.chat4j.provider.support.ProviderHeaderMenuItemFactory;
import com.github.drafael.chat4j.provider.support.ProviderMenuAvailabilityApplier;
import com.github.drafael.chat4j.provider.support.ProviderMenuAvailabilityRefreshCoordinator;
import com.github.drafael.chat4j.provider.support.ProviderMenuAvailabilityRefreshDispatchCoordinator;
import com.github.drafael.chat4j.provider.support.ProviderMenuDataResolver;
import com.github.drafael.chat4j.provider.support.ProviderMenuEmptyStateFactory;
import com.github.drafael.chat4j.provider.support.ProviderMenuIconRenderer;
import com.github.drafael.chat4j.provider.support.ProviderMenuIconResolver;
import com.github.drafael.chat4j.provider.support.ProviderMenuIconTintResolver;
import com.github.drafael.chat4j.provider.support.ProviderMenuStructureRebuilder;
import com.github.drafael.chat4j.provider.support.ProviderModelMenuItemFactory;
import com.github.drafael.chat4j.provider.support.ProviderModelsResolver;
import com.github.drafael.chat4j.provider.support.ProviderSelectableResolver;
import com.github.drafael.chat4j.settings.AgentModeSettings;
import com.github.drafael.chat4j.settings.AppFontSizeAdjustCoordinator;
import com.github.drafael.chat4j.settings.AppearancePanel;
import com.github.drafael.chat4j.settings.SettingsCredentialChangeListener;
import com.github.drafael.chat4j.settings.CredentialChangeEffects;
import com.github.drafael.chat4j.settings.FontMenuApplyCoordinator;
import com.github.drafael.chat4j.settings.FontMenuApplyDispatchCoordinator;
import com.github.drafael.chat4j.settings.FontMenuReadyCoordinator;
import com.github.drafael.chat4j.settings.FontMenuReadyDispatchCoordinator;
import com.github.drafael.chat4j.settings.FontMenuSelectionApplyCoordinator;
import com.github.drafael.chat4j.settings.FontMenuSelectionDispatchCoordinator;
import com.github.drafael.chat4j.settings.FontMenuSelectionFlowCoordinator;
import com.github.drafael.chat4j.settings.FontMenuSelectionRefreshCoordinator;
import com.github.drafael.chat4j.settings.FontMenuSelectionSynchronizer;
import com.github.drafael.chat4j.settings.FontMenuStructureRebuildApplyCoordinator;
import com.github.drafael.chat4j.settings.FontMenuStructureRebuildCoordinator;
import com.github.drafael.chat4j.settings.FontMenuStructureRebuilder;
import com.github.drafael.chat4j.settings.FontPreviewApplier;
import com.github.drafael.chat4j.settings.FontSelectionNormalizer;
import com.github.drafael.chat4j.settings.FontSettingsPersister;
import com.github.drafael.chat4j.settings.FontSettingsResolver;
import com.github.drafael.chat4j.settings.GeneralSettingsApplyCoordinator;
import com.github.drafael.chat4j.settings.GeneralSettingsApplyDispatchCoordinator;
import com.github.drafael.chat4j.settings.GeneralSettingsDefaultModeApplyCoordinator;
import com.github.drafael.chat4j.settings.GeneralSettingsResolver;
import com.github.drafael.chat4j.settings.GeneralSettingsUiApplyCoordinator;
import com.github.drafael.chat4j.settings.MenuBarSettingCoordinator;
import com.github.drafael.chat4j.settings.MenuBarSettingDispatchCoordinator;
import com.github.drafael.chat4j.settings.ProviderSettingsApplyCoordinator;
import com.github.drafael.chat4j.settings.RenderModeChangeCoordinator;
import com.github.drafael.chat4j.settings.RenderModeChangeDispatchCoordinator;
import com.github.drafael.chat4j.settings.RenderModeChangeUiApplyCoordinator;
import com.github.drafael.chat4j.settings.RenderModeSelectionResolver;
import com.github.drafael.chat4j.settings.RenderModeToggleCoordinator;
import com.github.drafael.chat4j.settings.RenderModeToggleSelectionSyncCoordinator;
import com.github.drafael.chat4j.settings.SettingsDialog;
import com.github.drafael.chat4j.settings.SettingsDialogCoordinator;
import com.github.drafael.chat4j.settings.SettingsOpenDispatchCoordinator;
import com.github.drafael.chat4j.settings.SettingsOpenFlowCoordinator;
import com.github.drafael.chat4j.settings.ThemeMenuApplyCoordinator;
import com.github.drafael.chat4j.settings.ThemeMenuApplyDispatchCoordinator;
import com.github.drafael.chat4j.settings.ThemeMenuReadyCoordinator;
import com.github.drafael.chat4j.settings.ThemeMenuReadyDispatchCoordinator;
import com.github.drafael.chat4j.settings.ThemeMenuSelectionApplyCoordinator;
import com.github.drafael.chat4j.settings.ThemeMenuSelectionDispatchCoordinator;
import com.github.drafael.chat4j.settings.ThemeMenuSelectionFlowCoordinator;
import com.github.drafael.chat4j.settings.ThemeMenuSelectionRefreshCoordinator;
import com.github.drafael.chat4j.settings.ThemeMenuSelectionSynchronizer;
import com.github.drafael.chat4j.settings.ThemeMenuStructureRebuildApplyCoordinator;
import com.github.drafael.chat4j.settings.ThemeMenuStructureRebuildCoordinator;
import com.github.drafael.chat4j.settings.ThemeMenuStructureRebuilder;
import com.github.drafael.chat4j.settings.WindowPlacementCoordinator;
import com.github.drafael.chat4j.stt.provider.SpeechToTextCatalogStore;
import com.github.drafael.chat4j.tts.provider.TextToSpeechCatalogStore;
import com.github.drafael.chat4j.sidebar.SidebarPanel;
import com.github.drafael.chat4j.stt.SpeechToTextService;
import com.github.drafael.chat4j.stt.provider.vosk.VoskModelManagementService;
import com.github.drafael.chat4j.stt.provider.whisper.WhisperModelManagementService;
import com.github.drafael.chat4j.stt.provider.whisper.WhisperModelUsageTracker;
import com.github.drafael.chat4j.stt.provider.whisper.WhisperNativeRuntime;
import com.github.drafael.chat4j.tts.TextToSpeechService;
import com.github.drafael.chat4j.sidebar.SidebarToggleCoordinator;
import com.github.drafael.chat4j.sidebar.SidebarToggleStateApplyCoordinator;
import com.github.drafael.chat4j.util.LookAndFeelMenuRefreshCoordinator;
import com.github.drafael.chat4j.util.MenuPopupVisibleRunner;
import com.github.drafael.chat4j.util.PopupMenuSupport;
import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.beans.PropertyChangeListener;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.*;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;

import static com.github.drafael.chat4j.util.ModalDialogSupport.showConfirmDialog;
import static com.github.drafael.chat4j.util.ModalDialogSupport.showMessageDialog;
import static java.lang.Math.max;
import static java.util.Collections.emptyList;
import static java.util.stream.Collectors.toMap;

@Slf4j
public class MainFrame extends JFrame {
    private static final long SHUTDOWN_HARD_TIMEOUT_MILLIS = 3_000;
    private static final int EMPTY_STATE_PROMPT_ACTION_LIMIT = 7;

    private final ChatPanel chatPanel;
    private final SidebarPanel sidebarPanel;
    private final NewChatCoordinator newChatCoordinator = new NewChatCoordinator();
    private final HelpMenuVisibilityResolver helpMenuVisibilityResolver = new HelpMenuVisibilityResolver();
    private final HelpMenuFactory helpMenuFactory = new HelpMenuFactory();
    private final MenuBarAssemblyFactory menuBarAssemblyFactory =
            new MenuBarAssemblyFactory(helpMenuVisibilityResolver, helpMenuFactory);
    private final FileMenuFactory fileMenuFactory = new FileMenuFactory();
    private final MenuSectionHeaderFactory menuSectionHeaderFactory = new MenuSectionHeaderFactory();
    private final MenuSelectionListenerBinder menuSelectionListenerBinder = new MenuSelectionListenerBinder();
    private final BoundMenuFactory boundMenuFactory = new BoundMenuFactory(menuSelectionListenerBinder);
    private final ViewMenuFactory viewMenuFactory = new ViewMenuFactory(menuSelectionListenerBinder);
    private final MainMenuBarBuilder mainMenuBarBuilder =
            new MainMenuBarBuilder(fileMenuFactory, viewMenuFactory, boundMenuFactory, menuBarAssemblyFactory);
    private final MainMenuBarCreateDispatchCoordinator mainMenuBarCreateDispatchCoordinator =
            new MainMenuBarCreateDispatchCoordinator(mainMenuBarBuilder);
    private final MainMenuBarEnsureCoordinator mainMenuBarEnsureCoordinator = new MainMenuBarEnsureCoordinator();
    private final MainMenuBarCreatedApplyCoordinator mainMenuBarCreatedApplyCoordinator =
            new MainMenuBarCreatedApplyCoordinator();
    private final MainMenuBarEnsureDispatchCoordinator mainMenuBarEnsureDispatchCoordinator =
            new MainMenuBarEnsureDispatchCoordinator(mainMenuBarEnsureCoordinator, mainMenuBarCreatedApplyCoordinator);
    private final MainMenuBarEnsureResultApplyCoordinator mainMenuBarEnsureResultApplyCoordinator =
            new MainMenuBarEnsureResultApplyCoordinator();
    private final MainMenuBarEnsureStateResolver mainMenuBarEnsureStateResolver =
            new MainMenuBarEnsureStateResolver(
                    mainMenuBarEnsureDispatchCoordinator,
                    mainMenuBarEnsureResultApplyCoordinator
            );
    private final MainMenuBarApplyStateCoordinator mainMenuBarApplyStateCoordinator =
            new MainMenuBarApplyStateCoordinator();
    private final MainMenuBarEnsureApplyFlowCoordinator mainMenuBarEnsureApplyFlowCoordinator =
            new MainMenuBarEnsureApplyFlowCoordinator(
                    mainMenuBarEnsureStateResolver,
                    mainMenuBarApplyStateCoordinator
            );
    private final SidebarToggleCoordinator sidebarToggleCoordinator = new SidebarToggleCoordinator();
    private final SidebarToggleStateApplyCoordinator sidebarToggleStateApplyCoordinator =
            new SidebarToggleStateApplyCoordinator();
    private final MainFrameDependenciesFactory mainFrameDependenciesFactory = new MainFrameDependenciesFactory();
    private final MainFrameTitleBarFactory titleBarFactory = new MainFrameTitleBarFactory();
    private final ClearChatConfirmationDialog clearChatConfirmationDialog = new ClearChatConfirmationDialog();
    private final JSplitPane splitPane;
    private final ConversationRepository conversationRepo;
    private final SettingsRepository settingsRepo;
    private final ConversationPdfExportService pdfExportService;
    private final WebViewRuntimeStatus chatWebViewRuntimeStatus;
    private final PromptCatalogRepo promptCatalogRepo;
    private final PromptTemplateRenderer promptTemplateRenderer = new PromptTemplateRenderer();
    private final PromptVariablesDialog promptVariablesDialog = new PromptVariablesDialog();
    private PromptCommandCenter promptCommandCenter;
    private long promptQuickActionsRequest;
    private final ProviderModelCacheService modelCacheService;
    private final ModelFavoritesService modelFavoritesService;
    private final ProviderRegistry providerRegistry;
    private final CopilotAuthResolver copilotAuthResolver;
    private final CodexAuthResolver codexAuthResolver;
    private final CopilotModelMetadataStore copilotModelMetadataStore;
    private final CredentialResolver credentialResolver;
    private final CredentialMutationService credentialMutationService;
    private final Map<String, String> subprocessEnvironment;
    private final StoragePaths storagePaths;
    private final ProviderAttachmentSupport attachmentSupport;
    private final McpManager mcpManager;
    private final Path sttModelsDirectory;
    private final Path sttTempDirectory;
    private final VoskModelManagementService voskModelManagementService;
    private final WhisperModelManagementService whisperModelManagementService;
    private final WhisperNativeRuntime whisperNativeRuntime;
    private final TextToSpeechService textToSpeechService;
    private final SpeechToTextService speechToTextService;
    private final CatalogSnapshotStore catalogSnapshots;
    private final SpeechToTextCatalogStore sttCatalogStore;
    private final TextToSpeechCatalogStore ttsCatalogStore;
    private final ProviderSettingsApplyCoordinator providerSettingsApplyCoordinator;
    private final ProviderModelsResolver providerModelsResolver;
    private final ProviderFavoritesResolver providerFavoritesResolver;
    private final ProviderAvailabilityResolver providerAvailabilityResolver;
    private final ProviderSelectableResolver providerSelectableResolver = new ProviderSelectableResolver();
    private final ProviderMenuDataResolver providerMenuDataResolver;
    private final ProviderAvailabilityLabelFormatter providerAvailabilityLabelFormatter =
            new ProviderAvailabilityLabelFormatter();
    private final ProviderMenuAvailabilityApplier providerMenuAvailabilityApplier = new ProviderMenuAvailabilityApplier();
    private final ProviderMenuAvailabilityRefreshCoordinator providerMenuAvailabilityRefreshCoordinator;
    private final ProviderMenuAvailabilityRefreshDispatchCoordinator providerMenuAvailabilityRefreshDispatchCoordinator;
    private final ProviderMenuEmptyStateFactory providerMenuEmptyStateFactory = new ProviderMenuEmptyStateFactory();
    private final ProviderMenuIconTintResolver providerMenuIconTintResolver = new ProviderMenuIconTintResolver();
    private final ProviderMenuIconResolver providerMenuIconResolver =
            new ProviderMenuIconResolver(providerMenuIconTintResolver, MainFrame.class);
    private final ProviderModelMenuItemFactory providerModelMenuItemFactory =
            new ProviderModelMenuItemFactory(providerMenuIconResolver);
    private final ProviderHeaderMenuItemFactory providerHeaderMenuItemFactory =
            new ProviderHeaderMenuItemFactory(providerMenuIconResolver::resolveHeaderIcon);
    private final ProviderFavoritesSectionAppender providerFavoritesSectionAppender =
            new ProviderFavoritesSectionAppender(providerModelMenuItemFactory);
    private final ProviderCatalogSectionAppender providerCatalogSectionAppender;
    private final ProviderMenuStructureRebuilder providerMenuStructureRebuilder;
    private final ModelMenuStructureRebuildCoordinator modelMenuStructureRebuildCoordinator;
    private final ModelMenuStructureRebuildApplyCoordinator modelMenuStructureRebuildApplyCoordinator =
            new ModelMenuStructureRebuildApplyCoordinator();
    private final MainFrameConversationRuntimeSettingsCoordinator conversationRuntimeSettingsCoordinator;
    private final RenderModeChangeCoordinator renderModeChangeCoordinator;
    private final RenderModeChangeUiApplyCoordinator renderModeChangeUiApplyCoordinator =
            new RenderModeChangeUiApplyCoordinator();
    private final RenderModeChangeDispatchCoordinator renderModeChangeDispatchCoordinator;
    private final RenderModeToggleCoordinator renderModeToggleCoordinator =
            new RenderModeToggleCoordinator();
    private final RenderModeToggleSelectionSyncCoordinator renderModeToggleSelectionSyncCoordinator =
            new RenderModeToggleSelectionSyncCoordinator();
    private final RenderModeSelectionResolver renderModeSelectionResolver =
            new RenderModeSelectionResolver();
    private final GeneralSettingsResolver generalSettingsResolver;
    private final GeneralSettingsApplyCoordinator generalSettingsApplyCoordinator;
    private final GeneralSettingsUiApplyCoordinator generalSettingsUiApplyCoordinator =
            new GeneralSettingsUiApplyCoordinator();
    private final GeneralSettingsApplyDispatchCoordinator generalSettingsApplyDispatchCoordinator;
    private final GeneralSettingsDefaultModeApplyCoordinator generalSettingsDefaultModeApplyCoordinator =
            new GeneralSettingsDefaultModeApplyCoordinator();
    private final MenuBarSettingCoordinator menuBarSettingCoordinator = new MenuBarSettingCoordinator();
    private final MenuBarSettingDispatchCoordinator menuBarSettingDispatchCoordinator =
            new MenuBarSettingDispatchCoordinator(menuBarSettingCoordinator);
    private final FontSettingsResolver fontSettingsResolver;
    private final FontSelectionNormalizer fontSelectionNormalizer = new FontSelectionNormalizer();
    private final FontPreviewApplier fontPreviewApplier = new FontPreviewApplier();
    private final FontSettingsPersister fontSettingsPersister;
    private final FontMenuApplyCoordinator fontMenuApplyCoordinator;
    private final FontMenuApplyDispatchCoordinator fontMenuApplyDispatchCoordinator =
            new FontMenuApplyDispatchCoordinator();
    private final AppFontSizeAdjustCoordinator appFontSizeAdjustCoordinator;
    private final ThemeMenuApplyCoordinator themeMenuApplyCoordinator;
    private final ThemeMenuApplyDispatchCoordinator themeMenuApplyDispatchCoordinator =
            new ThemeMenuApplyDispatchCoordinator();
    private final ThemeMenuStructureRebuilder themeMenuStructureRebuilder =
            new ThemeMenuStructureRebuilder(menuSectionHeaderFactory);
    private final ThemeMenuStructureRebuildCoordinator themeMenuStructureRebuildCoordinator =
            new ThemeMenuStructureRebuildCoordinator(themeMenuStructureRebuilder);
    private final ThemeMenuStructureRebuildApplyCoordinator themeMenuStructureRebuildApplyCoordinator =
            new ThemeMenuStructureRebuildApplyCoordinator();
    private final ThemeMenuSelectionSynchronizer themeMenuSelectionSynchronizer = new ThemeMenuSelectionSynchronizer();
    private final ThemeMenuReadyCoordinator themeMenuReadyCoordinator = new ThemeMenuReadyCoordinator();
    private final ThemeMenuReadyDispatchCoordinator themeMenuReadyDispatchCoordinator =
            new ThemeMenuReadyDispatchCoordinator(themeMenuReadyCoordinator);
    private final ThemeMenuSelectionRefreshCoordinator themeMenuSelectionRefreshCoordinator;
    private final ThemeMenuSelectionDispatchCoordinator themeMenuSelectionDispatchCoordinator;
    private final ThemeMenuSelectionApplyCoordinator themeMenuSelectionApplyCoordinator =
            new ThemeMenuSelectionApplyCoordinator();
    private final ThemeMenuSelectionFlowCoordinator themeMenuSelectionFlowCoordinator;
    private final MainFrameThemeMenuCoordinator themeMenuCoordinator;
    private final FontMenuStructureRebuilder fontMenuStructureRebuilder =
            new FontMenuStructureRebuilder(menuSectionHeaderFactory);
    private final FontMenuStructureRebuildCoordinator fontMenuStructureRebuildCoordinator =
            new FontMenuStructureRebuildCoordinator(fontMenuStructureRebuilder);
    private final FontMenuStructureRebuildApplyCoordinator fontMenuStructureRebuildApplyCoordinator =
            new FontMenuStructureRebuildApplyCoordinator();
    private final FontMenuSelectionSynchronizer fontMenuSelectionSynchronizer = new FontMenuSelectionSynchronizer();
    private final FontMenuReadyCoordinator fontMenuReadyCoordinator = new FontMenuReadyCoordinator();
    private final FontMenuReadyDispatchCoordinator fontMenuReadyDispatchCoordinator =
            new FontMenuReadyDispatchCoordinator(fontMenuReadyCoordinator);
    private final FontMenuSelectionRefreshCoordinator fontMenuSelectionRefreshCoordinator;
    private final FontMenuSelectionDispatchCoordinator fontMenuSelectionDispatchCoordinator;
    private final FontMenuSelectionApplyCoordinator fontMenuSelectionApplyCoordinator =
            new FontMenuSelectionApplyCoordinator();
    private final FontMenuSelectionFlowCoordinator fontMenuSelectionFlowCoordinator;
    private final MainFrameFontMenuCoordinator fontMenuCoordinator;
    private final WindowPlacementCoordinator windowPlacementCoordinator;
    private final ConversationLoadCoordinator conversationLoadCoordinator;
    private final ConversationLoadDispatchCoordinator conversationLoadDispatchCoordinator =
            new ConversationLoadDispatchCoordinator();
    private final ConversationLoadFailureCoordinator conversationLoadFailureCoordinator =
            new ConversationLoadFailureCoordinator();
    private final ConversationLoadResultPlanner conversationLoadResultPlanner;
    private final ConversationLoadApplyDispatchCoordinator conversationLoadApplyDispatchCoordinator;
    private final ConversationPersistenceCoordinator conversationPersistenceCoordinator;
    private final ConversationTitleDeriver conversationTitleDeriver = new ConversationTitleDeriver();
    private final ShutdownSaveDispatchCoordinator shutdownSaveDispatchCoordinator = new ShutdownSaveDispatchCoordinator();
    private final MainFrameConversationState conversationState = new MainFrameConversationState();
    private final Set<UUID> clearedConversationIds = new HashSet<>();
    private UUID pendingLoadConversationId;
    private final MainFrameShutdownState shutdownState = new MainFrameShutdownState();
    private boolean permanentCleanupStarted;
    private volatile boolean sharedServiceOwnershipAccepted;
    private CompletableFuture<Void> permanentCleanupFuture = CompletableFuture.completedFuture(null);
    private volatile CompletableFuture<Void> mcpRuntimeShutdownFuture = CompletableFuture.completedFuture(null);
    private boolean mcpRuntimeShutdownStarted;
    private final MainFrameSidebarState sidebarState = new MainFrameSidebarState();
    private final MainFrameSidebarToggleState sidebarToggleState = new MainFrameSidebarToggleState();
    private final ChatSearchPopupCoordinator chatSearchPopupCoordinator = new ChatSearchPopupCoordinator();
    private final MainFrameRenderModeState renderModeState = new MainFrameRenderModeState();
    private final SettingsDialogCoordinator settingsDialogCoordinator = new SettingsDialogCoordinator();
    private final SettingsOpenDispatchCoordinator settingsOpenDispatchCoordinator = new SettingsOpenDispatchCoordinator();
    private final SettingsOpenFlowCoordinator settingsOpenFlowCoordinator =
            new SettingsOpenFlowCoordinator(settingsOpenDispatchCoordinator, settingsDialogCoordinator);
    private final MainFrameTopMenusState topMenusState = new MainFrameTopMenusState();
    private final MainFrameBoundMenusState boundMenusState = new MainFrameBoundMenusState();
    private final MainFrameMenuItemsState menuItemsState = new MainFrameMenuItemsState();
    private final ModelMenuSelectionSynchronizer modelMenuSelectionSynchronizer = new ModelMenuSelectionSynchronizer();
    private final ModelMenuSelectionDispatchCoordinator modelMenuSelectionDispatchCoordinator =
            new ModelMenuSelectionDispatchCoordinator(modelMenuSelectionSynchronizer);
    private final ModelMenuSelectionApplyCoordinator modelMenuSelectionApplyCoordinator =
            new ModelMenuSelectionApplyCoordinator();
    private final ModelMenuSelectionChangeCoordinator modelMenuSelectionChangeCoordinator =
            new ModelMenuSelectionChangeCoordinator();
    private final MenuPopupVisibleRunner menuPopupVisibleRunner = new MenuPopupVisibleRunner();
    private final ModelMenuDirtyRefreshCoordinator modelMenuDirtyRefreshCoordinator;
    private final ModelMenuDirtyRefreshTriggerCoordinator modelMenuDirtyRefreshTriggerCoordinator;
    private final MainFrameModelMenuCoordinator modelMenuCoordinator;
    private final LookAndFeelMenuRefreshCoordinator lookAndFeelMenuRefreshCoordinator;
    private final MainFrameModelMenuState modelMenuState = new MainFrameModelMenuState();
    private final MainFrameThemeMenuState themeMenuState = new MainFrameThemeMenuState();
    private final MainFrameFontMenuState fontMenuState = new MainFrameFontMenuState();
    private long appliedFontCatalogGeneration = -1;
    private boolean conversationMutationPending;
    private final Set<UUID> conversationReconciliationPending = new HashSet<>();
    private final Set<UUID> pendingDeletionConversationIds = new HashSet<>();
    private final Set<UUID> indeterminateUserConversationIds = new HashSet<>();
    private final Set<UUID> indeterminateNewConversationIds = new HashSet<>();
    private final Set<UUID> indeterminateHistoryConversationIds = new HashSet<>();
    private final Set<UUID> indeterminateClearConversationIds = new HashSet<>();
    private final MainFramePreviewMenuState previewMenuState = new MainFramePreviewMenuState();
    private JMenuItem exportPdfMenuItem;
    private final PropertyChangeListener lookAndFeelListener = event -> {
        if (!"lookAndFeel".equals(event.getPropertyName())) {
            return;
        }

        SwingUtilities.invokeLater(this::onLookAndFeelChanged);
    };

    public MainFrame(
            @NonNull ConversationRepository conversationRepo,
            @NonNull SettingsRepository settingsRepo,
            @NonNull ProviderModelCacheService modelCacheService,
            @NonNull ModelFavoritesService modelFavoritesService,
            @NonNull StoragePaths storagePaths,
            @NonNull CatalogSnapshotStore catalogSnapshots,
            @NonNull ProviderRegistry providerRegistry,
            @NonNull CopilotAuthResolver copilotAuthResolver,
            @NonNull CodexAuthResolver codexAuthResolver,
            @NonNull CopilotModelMetadataStore copilotModelMetadataStore,
            @NonNull CredentialResolver credentialResolver,
            @NonNull CredentialMutationService credentialMutationService,
            @NonNull Map<String, String> subprocessEnvironment,
            @NonNull ProviderAttachmentSupport attachmentSupport,
            @NonNull McpManager mcpManager
    ) {
        super("Chat4J");
        this.conversationRepo = conversationRepo;
        this.settingsRepo = settingsRepo;
        this.storagePaths = storagePaths;
        this.sttModelsDirectory = storagePaths.sttModelsDirectory();
        this.sttTempDirectory = storagePaths.sttTempDirectory();
        this.catalogSnapshots = catalogSnapshots;
        this.sttCatalogStore = new SpeechToTextCatalogStore(catalogSnapshots);
        this.ttsCatalogStore = new TextToSpeechCatalogStore(catalogSnapshots);
        this.chatWebViewRuntimeStatus = new WebViewRuntimeStatusResolver(settingsRepo).resolve();
        if (chatWebViewRuntimeStatus.activeEngine() == WebViewEngine.SYSTEM
                || chatWebViewRuntimeStatus.activeEngine() == WebViewEngine.JCEF
        ) {
            PopupMenuSupport.preferHeavyweightPopups();
        }
        this.promptCatalogRepo = new PromptCatalogRepo(storagePaths.promptsFile());
        this.modelCacheService = modelCacheService;
        this.modelFavoritesService = modelFavoritesService;
        this.providerRegistry = providerRegistry;
        this.copilotAuthResolver = copilotAuthResolver;
        this.codexAuthResolver = codexAuthResolver;
        this.copilotModelMetadataStore = copilotModelMetadataStore;
        this.credentialResolver = credentialResolver;
        this.credentialMutationService = credentialMutationService;
        this.subprocessEnvironment = Map.copyOf(subprocessEnvironment);
        this.pdfExportService = new ConversationPdfExportService(
                conversationRepo,
                settingsRepo,
                this.subprocessEnvironment
        );
        this.attachmentSupport = attachmentSupport;
        this.mcpManager = mcpManager;
        var dependencies = mainFrameDependenciesFactory.create(new MainFrameDependenciesFactory.DependenciesContext(
                conversationRepo,
                settingsRepo,
                new SettingsRepository(storagePaths.windowStateFile()),
                providerRegistry,
                modelCacheService,
                modelFavoritesService,
                providerSelectableResolver,
                providerMenuAvailabilityApplier,
                providerAvailabilityLabelFormatter,
                providerHeaderMenuItemFactory,
                providerMenuEmptyStateFactory,
                providerModelMenuItemFactory,
                providerFavoritesSectionAppender,
                renderModeSelectionResolver,
                renderModeChangeUiApplyCoordinator,
                generalSettingsUiApplyCoordinator,
                fontSelectionNormalizer,
                fontPreviewApplier,
                fontMenuSelectionSynchronizer,
                fontMenuSelectionApplyCoordinator,
                themeMenuSelectionSynchronizer,
                themeMenuSelectionApplyCoordinator,
                menuPopupVisibleRunner
        ));

        var providerMenuWiring = dependencies.providerMenuWiring();
        this.providerSettingsApplyCoordinator = providerMenuWiring.providerSettingsApplyCoordinator();
        this.providerModelsResolver = providerMenuWiring.providerModelsResolver();
        this.providerFavoritesResolver = providerMenuWiring.providerFavoritesResolver();
        this.providerAvailabilityResolver = providerMenuWiring.providerAvailabilityResolver();
        this.providerMenuDataResolver = providerMenuWiring.providerMenuDataResolver();
        this.providerMenuAvailabilityRefreshCoordinator =
                providerMenuWiring.providerMenuAvailabilityRefreshCoordinator();
        this.providerMenuAvailabilityRefreshDispatchCoordinator =
                providerMenuWiring.providerMenuAvailabilityRefreshDispatchCoordinator();
        this.providerCatalogSectionAppender = providerMenuWiring.providerCatalogSectionAppender();
        this.providerMenuStructureRebuilder = providerMenuWiring.providerMenuStructureRebuilder();
        this.modelMenuStructureRebuildCoordinator = providerMenuWiring.modelMenuStructureRebuildCoordinator();

        var settingsWiring = dependencies.settingsWiring();
        this.renderModeChangeCoordinator = settingsWiring.renderModeChangeCoordinator();
        this.renderModeChangeDispatchCoordinator =
                settingsWiring.renderModeChangeDispatchCoordinator();
        this.generalSettingsResolver = settingsWiring.generalSettingsResolver();
        this.generalSettingsApplyCoordinator = settingsWiring.generalSettingsApplyCoordinator();
        this.generalSettingsApplyDispatchCoordinator = settingsWiring.generalSettingsApplyDispatchCoordinator();
        this.fontSettingsResolver = settingsWiring.fontSettingsResolver();
        this.fontSettingsPersister = settingsWiring.fontSettingsPersister();
        this.fontMenuApplyCoordinator = settingsWiring.fontMenuApplyCoordinator();
        this.fontMenuSelectionRefreshCoordinator = settingsWiring.fontMenuSelectionRefreshCoordinator();
        this.fontMenuSelectionDispatchCoordinator = settingsWiring.fontMenuSelectionDispatchCoordinator();
        this.fontMenuSelectionFlowCoordinator = settingsWiring.fontMenuSelectionFlowCoordinator();
        this.appFontSizeAdjustCoordinator = settingsWiring.appFontSizeAdjustCoordinator();
        this.fontMenuCoordinator = new MainFrameFontMenuCoordinator(
                fontMenuReadyDispatchCoordinator,
                fontMenuStructureRebuildCoordinator,
                fontMenuStructureRebuildApplyCoordinator,
                fontMenuSelectionFlowCoordinator,
                fontMenuApplyDispatchCoordinator,
                fontMenuApplyCoordinator,
                fontSettingsResolver,
                appFontSizeAdjustCoordinator
        );
        AppearancePanel.prepareFontCatalogAsync();
        this.themeMenuApplyCoordinator = settingsWiring.themeMenuApplyCoordinator();
        this.themeMenuSelectionRefreshCoordinator = settingsWiring.themeMenuSelectionRefreshCoordinator();
        this.themeMenuSelectionDispatchCoordinator = settingsWiring.themeMenuSelectionDispatchCoordinator();
        this.themeMenuSelectionFlowCoordinator = settingsWiring.themeMenuSelectionFlowCoordinator();
        this.themeMenuCoordinator = new MainFrameThemeMenuCoordinator(
                themeMenuReadyDispatchCoordinator,
                themeMenuStructureRebuildCoordinator,
                themeMenuStructureRebuildApplyCoordinator,
                themeMenuSelectionFlowCoordinator,
                themeMenuApplyDispatchCoordinator,
                themeMenuApplyCoordinator
        );

        var lifecycleWiring = dependencies.lifecycleWiring();
        this.modelMenuDirtyRefreshCoordinator = lifecycleWiring.modelMenuDirtyRefreshCoordinator();
        this.modelMenuDirtyRefreshTriggerCoordinator = lifecycleWiring.modelMenuDirtyRefreshTriggerCoordinator();
        this.modelMenuCoordinator = new MainFrameModelMenuCoordinator(
                providerMenuDataResolver,
                modelMenuStructureRebuildCoordinator,
                modelMenuStructureRebuildApplyCoordinator,
                modelMenuSelectionDispatchCoordinator,
                modelMenuSelectionApplyCoordinator,
                modelMenuSelectionChangeCoordinator,
                modelMenuDirtyRefreshTriggerCoordinator,
                providerMenuAvailabilityRefreshDispatchCoordinator,
                providerMenuIconResolver,
                providerRegistry
        );
        this.lookAndFeelMenuRefreshCoordinator = lifecycleWiring.lookAndFeelMenuRefreshCoordinator();
        this.windowPlacementCoordinator = lifecycleWiring.windowPlacementCoordinator();

        var conversationWiring = dependencies.conversationWiring();
        this.conversationLoadCoordinator = conversationWiring.conversationLoadCoordinator();
        this.conversationLoadResultPlanner = conversationWiring.conversationLoadResultPlanner();
        this.conversationLoadApplyDispatchCoordinator = conversationWiring.conversationLoadApplyDispatchCoordinator();
        this.conversationPersistenceCoordinator = conversationWiring.conversationPersistenceCoordinator();
        this.conversationRuntimeSettingsCoordinator = new MainFrameConversationRuntimeSettingsCoordinator(
                conversationPersistenceCoordinator,
                new AgentModeSettings(settingsRepo)
        );

        configureWindowChrome();
        restoreWindowState();

        VoskModelManagementService createdVoskModelManagementService = new VoskModelManagementService(
                settingsRepo,
                sttModelsDirectory,
                sttTempDirectory,
                catalogSnapshots
        );
        this.whisperNativeRuntime = WhisperNativeRuntime.shared();
        WhisperModelManagementService createdWhisperModelManagementService;
        try {
            createdWhisperModelManagementService = new WhisperModelManagementService(
                    settingsRepo,
                    sttModelsDirectory,
                    sttTempDirectory,
                    whisperNativeRuntime,
                    new WhisperModelUsageTracker()
            );
        } catch (RuntimeException | Error e) {
            runPreShutdownAction(
                    "Failed to close Vosk after Whisper.cpp startup failure",
                    createdVoskModelManagementService::close
            );
            throw e;
        }
        this.voskModelManagementService = createdVoskModelManagementService;
        this.whisperModelManagementService = createdWhisperModelManagementService;
        TextToSpeechService createdTextToSpeechService;
        try {
            createdTextToSpeechService = TextToSpeechService.createDefault(
                    settingsRepo,
                    credentialResolver,
                    subprocessEnvironment
            );
        } catch (RuntimeException | Error e) {
            runPreShutdownAction("Failed to close Vosk after startup failure", voskModelManagementService::close);
            runPreShutdownAction("Failed to close Whisper.cpp after startup failure", whisperModelManagementService::close);
            throw e;
        }
        SpeechToTextService createdSpeechToTextService;
        try {
            createdSpeechToTextService = SpeechToTextService.createDefault(
                    settingsRepo,
                    sttModelsDirectory,
                    sttTempDirectory,
                    voskModelManagementService,
                    whisperModelManagementService,
                    credentialResolver,
                    whisperNativeRuntime
            );
        } catch (RuntimeException | Error e) {
            runPreShutdownAction(
                    "Failed to close Text to Speech after startup failure",
                    createdTextToSpeechService::dispose
            );
            runPreShutdownAction("Failed to close Vosk after startup failure", voskModelManagementService::close);
            runPreShutdownAction("Failed to close Whisper.cpp after startup failure", whisperModelManagementService::close);
            throw e;
        }
        this.textToSpeechService = createdTextToSpeechService;
        this.speechToTextService = createdSpeechToTextService;
        try {
            AgentDiscovery.configure(settingsRepo, subprocessEnvironment);
            chatPanel = createConfiguredChatPanel();
            refreshPromptQuickActionsAsync();
            providerRegistry.setAuthStatusRefreshListener(this::onProviderAuthStatusRefreshed);
            voskModelManagementService.addListener(snapshot -> SwingUtilities.invokeLater(() -> {
                if (!shutdownState.shutdownInProgress() && !chatPanel.isSpeechToTextActive()) {
                    chatPanel.reloadSpeechToTextSettings();
                }
            }));
            whisperModelManagementService.addListener(snapshot -> SwingUtilities.invokeLater(() -> {
                if (!shutdownState.shutdownInProgress() && !chatPanel.isSpeechToTextActive()) {
                    chatPanel.reloadSpeechToTextSettings();
                }
            }));
            voskModelManagementService.refreshAsync();
            whisperModelManagementService.refreshAsync();
            JComponent selector = chatPanel.installAgentSelector(conversationRepo, this::startNewChat, AgentDiscovery::discover);
            applyProviderSettings();
            applyGeneralSettings();
            UIManager.addPropertyChangeListener(lookAndFeelListener);

            MainFrameTitleBarFactory.TitleBar titleBar = titleBarFactory.create(
                    MainFrame.class,
                    selector,
                    chatPanel.getRenderTogglePanel(),
                    this::toggleSidebar,
                    this::openChatSearch,
                    this::newChat
            );
            sidebarToggleState.setSidebarToggleFilledIcon(titleBar.sidebarToggleFilledIcon());
            sidebarToggleState.setSidebarToggleOutlineIcon(titleBar.sidebarToggleOutlineIcon());
            sidebarToggleState.setSidebarToggleButton(titleBar.sidebarToggleButton());
            sidebarToggleState.setSearchButton(titleBar.searchButton());
            sidebarToggleState.setLeftButtons(titleBar.leftButtons());
            sidebarToggleState.setRightPanel(titleBar.rightPanel());
            updateTitleBarSearchVisibility(sidebarState.sidebarVisible());
            add(titleBar.panel(), BorderLayout.NORTH);
            sidebarPanel = new SidebarPanel(conversationRepo, conversationPersistenceCoordinator);
            sidebarPanel.setLifecycleCurrent(() -> !shutdownState.shutdownInProgress());
            chatPanel.setOnConversationStreamingChanged(event ->
                    sidebarPanel.setConversationStreaming(event.conversationId(), event.streaming()));

            sidebarPanel.setGuardedActionAllowed(this::allowSidebarGuardedAction);
            sidebarPanel.setGuardedConversationActionAllowed(this::allowSidebarConversationAction);
            sidebarPanel.setOnConversationSelected(this::loadConversation);
            sidebarPanel.setOnConversationPersistenceIndeterminate(this::reconcileBlockedConversation);
            sidebarPanel.setOnNewChat(this::newChat);
            sidebarPanel.setOnConversationsDeleteRequested(this::handleConversationsDeleteRequested);
            sidebarPanel.setOnConversationsDeleteSettled(this::handleConversationsDeleteSettled);
            sidebarPanel.setOnConversationsDeleted(this::handleConversationsDeleted);
            sidebarPanel.setOnSettings(this::openSettings);

            splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, sidebarPanel, chatPanel);
            splitPane.setBorder(null);
            splitPane.setDividerLocation(300);
            splitPane.setDividerSize(1);
            splitPane.setContinuousLayout(true);

            add(splitPane, BorderLayout.CENTER);

            installCloseHandlers();
            windowPlacementCoordinator.registerDisplayChangeHandler(this);
            installDesktopHandlers();
            setupKeyboardShortcuts();
            showChatWebViewFallbackWarningIfNeeded();

            chatPanel.getInputBar().requestInputFocus();
        } catch (RuntimeException | Error e) {
            try {
                beginPermanentCleanup();
            } catch (Throwable cleanupFailure) {
                e.addSuppressed(cleanupFailure);
                warnWithoutStack("Failed to clean up after main-window construction failure", cleanupFailure);
            }
            throw e;
        }
    }

    public void acceptSharedServiceOwnership() {
        sharedServiceOwnershipAccepted = true;
    }

    private void configureWindowChrome() {
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(600, 400));
        var iconImage = new ImageIcon(getClass().getResource("/icons/icon.png")).getImage();
        setIconImage(iconImage);
        if (Taskbar.isTaskbarSupported()) {
            var taskbar = Taskbar.getTaskbar();
            if (taskbar.isSupported(Taskbar.Feature.ICON_IMAGE)) {
                taskbar.setIconImage(iconImage);
            }
        }

        getRootPane().putClientProperty("apple.awt.fullWindowContent", true);
        getRootPane().putClientProperty("apple.awt.transparentTitleBar", true);
        getRootPane().putClientProperty("apple.awt.fullscreenable", true);
        setTitle("");
    }

    private ChatPanel createConfiguredChatPanel() {
        ChatPanel panel = new ChatPanel(
                modelCacheService,
                modelFavoritesService,
                new ChatMessageViewFactory(),
                chatWebViewRuntimeStatus.activeEngine(),
                textToSpeechService,
                speechToTextService,
                providerRegistry,
                copilotAuthResolver,
                codexAuthResolver,
                credentialResolver,
                storagePaths,
                attachmentSupport,
                mcpManager,
                new McpSwingApprovalHandler(() -> {
                    Window settingsWindow = settingsDialogCoordinator.activeWindow();
                    return settingsWindow == null ? this : settingsWindow;
                })
        );
        panel.setOnRenderModeChanged(this::onRenderModeChanged);
        panel.setOnModelSelectionRequested(this::requestModelSelection);
        panel.setOnSelectedModelChanged(this::onSelectedModelChanged);
        panel.setOnModelFavoritesChanged(this::onModelFavoritesChanged);
        panel.setOnModelCatalogChanged(this::onModelCatalogChanged);
        panel.setOnDurableUserMessageSubmitted(this::onUserMessageSubmitted);
        panel.setOnWebSearchSettingsChanged(event -> conversationRuntimeSettingsCoordinator.persistWebSearchSettings(
                event.conversationId(),
                event.requestedEnabled()
        ).whenComplete((ignored, error) -> handleRuntimeSettingsPersistenceFailure(event.conversationId(), error)));
        panel.setOnAgentSettingsChanged(event -> conversationRuntimeSettingsCoordinator.persistAgentSettings(
                event.conversationId(),
                event.requestedEnabled(),
                event.projectRoot()
        ).whenComplete((ignored, error) -> handleRuntimeSettingsPersistenceFailure(event.conversationId(), error)));
        panel.setOnDurableUserMessageFailureDelivered(
                conversationPersistenceCoordinator::markUserMessageFailureDelivered
        );
        panel.setOnClearChatRequested(this::confirmClearCurrentChat);
        panel.setOnExportPdfRequested(this::exportCurrentConversationToPdf);
        panel.setPromptQuickActions(promptQuickActions(BuiltInPromptCatalog.prompts()));
        panel.getInputBar().addCommandCenterListener(e -> openCommandCenter());
        panel.getInputBar().addReasoningLevelListener(this::onReasoningLevelChanged);
        panel.setConversationIdSupplier(conversationState::currentConversationId);
        panel.setOnDurableAssistantMessageCompleted(this::onAssistantMessageCompleted);
        panel.setOnDurableHistoryMutation(this::onHistoryMutation);
        panel.setOnDurableHistoryMutationFailureDelivered(event ->
                conversationPersistenceCoordinator.markHistoryMutationFailureDelivered(
                        event.conversationId(),
                        event.retainedEntry().messageId()
                )
        );
        panel.setActiveConversationId(conversationState.currentConversationId());
        return panel;
    }

    private void showChatWebViewFallbackWarningIfNeeded() {
        if (!chatWebViewRuntimeStatus.hasFallback()) {
            return;
        }

        SwingUtilities.invokeLater(() -> {
            if (shutdownState.shutdownInProgress() || !isDisplayable()) {
                return;
            }
            showMessageDialog(
                    this,
                    "%s could not start, so Chat4J is using %s for this session.\n\n%s"
                            .formatted(
                                    chatWebViewRuntimeStatus.configuredEngine().displayName(),
                                    chatWebViewRuntimeStatus.activeEngine().displayName(),
                                    chatWebViewRuntimeStatus.fallbackReason()
                            ),
                    JOptionPane.WARNING_MESSAGE
            );
        });
    }

    private void exportCurrentConversationToPdf() {
        UUID conversationId = conversationState.currentConversationId();
        if (conversationId == null || !chatPanel.canExportPdf() || pdfExportService.isExporting()) {
            chatPanel.getInputBar().showValidationMessage("Wait for the current response or export to finish.");
            return;
        }
        if (new PdfExportSettings(settingsRepo).mode() != PdfExportMode.PUBLICATION) {
            choosePdfDestinationAndExport(conversationId);
            return;
        }

        var progressDialog = new PdfExportProgressDialog(this);
        progressDialog.setStage(ConversationPdfExportService.ExportStage.CHECKING_PUBLICATION_TOOLS);
        chatPanel.setPdfExportRunning(true);
        progressDialog.show();
        pdfExportService.validatePublicationBackend(progressDialog::isCancelled)
                .whenComplete((reason, error) -> SwingUtilities.invokeLater(() -> {
                    progressDialog.close();
                    chatPanel.setPdfExportRunning(false);
                    if (shutdownState.shutdownInProgress() || !isDisplayable()) {
                        return;
                    }
                    if (error != null) {
                        showMessageDialog(
                                this,
                                "Could not check the Publication tools.\n\n%s".formatted(
                                        StringUtils.defaultIfBlank(
                                                ExceptionUtils.getRootCauseMessage(error),
                                                "Unknown validation error"
                                        )
                                ),
                                JOptionPane.ERROR_MESSAGE
                        );
                        return;
                    }
                    if (progressDialog.isCancelled()) {
                        return;
                    }
                    if (reason.isPresent()) {
                        showMessageDialog(
                                this,
                                "%s\n\nConfigure the executable paths in Settings → PDF Export.".formatted(reason.get()),
                                JOptionPane.WARNING_MESSAGE
                        );
                        return;
                    }
                    if (Objects.equals(conversationState.currentConversationId(), conversationId)
                            && chatPanel.canExportPdf()
                    ) {
                        choosePdfDestinationAndExport(conversationId);
                    }
                }));
    }

    private void choosePdfDestinationAndExport(UUID conversationId) {
        if (!canExportConversation(conversationId)) {
            return;
        }
        SystemFileChooser chooser = new SystemFileChooser();
        chooser.setDialogTitle("Export Conversation to PDF");
        chooser.setSelectedFile(new File(PdfExportFileNames.suggestedFileName(
                sidebarPanel.selectedConversationTitle().orElse("Chat4J Conversation")
        )));
        chooser.setFileFilter(new SystemFileChooser.FileNameExtensionFilter("PDF documents (*.pdf)", "pdf"));
        chooser.putPlatformProperty(SystemFileChooser.WINDOWS_DEFAULT_EXTENSION, "pdf");
        if (chooser.showSaveDialog(this) != SystemFileChooser.APPROVE_OPTION || chooser.getSelectedFile() == null) {
            return;
        }
        if (!canExportConversation(conversationId)) {
            return;
        }

        Path selectedDestination = chooser.getSelectedFile().toPath();
        Path destination = PdfExportFileNames.ensurePdfExtension(selectedDestination);
        // SystemFileChooser already confirms replacement. Ask only if adding .pdf changes the selected target.
        if (!destination.equals(selectedDestination) && Files.exists(destination)) {
            int overwrite = showConfirmDialog(
                    this,
                    "Replace the existing file?\n%s".formatted(destination),
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE
            );
            if (overwrite != JOptionPane.YES_OPTION) {
                return;
            }
        }
        if (!canExportConversation(conversationId)) {
            return;
        }

        var enhancedAutoExporter = chatPanel.activeEnhancedPdfExporter().orElse(null);
        var progressDialog = new PdfExportProgressDialog(this);
        chatPanel.setPdfExportRunning(true);
        progressDialog.show();
        var exportHandle = pdfExportService.export(
                conversationId,
                destination,
                progressDialog::setStage,
                enhancedAutoExporter
        );
        progressDialog.setCancelAction(exportHandle::cancel);
        exportHandle.completion().whenComplete((result, error) -> SwingUtilities.invokeLater(() -> {
            progressDialog.close();
            chatPanel.setPdfExportRunning(false);
            if (shutdownState.shutdownInProgress() || !isDisplayable()) {
                return;
            }
            if (error != null) {
                Throwable cause = unwrapCompletionFailure(error);
                showMessageDialog(
                        this,
                        "Could not export the conversation.\n\n%s".formatted(
                                StringUtils.defaultIfBlank(ExceptionUtils.getRootCauseMessage(cause), "Unknown export error")
                        ),
                        JOptionPane.ERROR_MESSAGE
                );
                return;
            }
            if (result.cancelled()) {
                return;
            }
            showMessageDialog(
                    this,
                    "Exported with %s:\n%s".formatted(result.backend(), destination),
                    JOptionPane.INFORMATION_MESSAGE
            );
        }));
    }

    private boolean canExportConversation(UUID conversationId) {
        return Objects.equals(conversationState.currentConversationId(), conversationId)
                && chatPanel.canExportPdf()
                && !pdfExportService.isExporting();
    }

    private void installCloseHandlers() {
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                SwingUtilities.invokeLater(() -> chatPanel.getInputBar().requestInputFocus());
            }

            @Override
            public void windowClosing(WindowEvent e) {
                requestApplicationExit();
            }
        });
    }

    private void installDesktopHandlers() {
        if (!Desktop.isDesktopSupported()) {
            return;
        }

        Desktop desktop = Desktop.getDesktop();
        desktop.setPreferencesHandler(e -> openSettings());
        if (desktop.isSupported(Desktop.Action.APP_ABOUT)) {
            desktop.setAboutHandler(e -> {
                if (chatPanel.isSpeechToTextActive()) {
                    chatPanel.getInputBar().showValidationMessage("Finish or cancel transcription before opening About.");
                    return;
                }
                showAboutDialog();
            });
        }
        desktop.setQuitHandler((e, response) -> {
            response.cancelQuit();
            requestApplicationExit();
        });
    }

    private boolean allowSidebarGuardedAction() {
        return allowSidebarGuardedAction(false);
    }

    private boolean allowSidebarGuardedAction(boolean allowFailedProvisionalDiscard) {
        if (shutdownState.shutdownInProgress()) {
            return false;
        }
        if (pdfExportService.isExporting()) {
            chatPanel.getInputBar().showValidationMessage("Wait for the PDF export to finish.");
            return false;
        }
        if (chatPanel.isSpeechToTextActive()) {
            chatPanel.getInputBar().showValidationMessage("Finish or cancel transcription before changing conversations.");
            return false;
        }
        UUID currentConversationId = conversationState.currentConversationId();
        if (conversationActionPending(conversationReconciliationPending, currentConversationId)
                || conversationActionPending(pendingDeletionConversationIds, currentConversationId)
        ) {
            chatPanel.getInputBar().showValidationMessage("Checking the last conversation change. Try again shortly.");
            return false;
        }
        if (conversationPersistenceCoordinator.hasIndeterminateMutation(currentConversationId)) {
            reconcileBlockedConversation(currentConversationId);
            chatPanel.getInputBar().showValidationMessage("Checking the last conversation change. Try again shortly.");
            return false;
        }
        if (conversationChangePending(
                conversationMutationPending,
                pendingLoadConversationId,
                chatPanel.hasPendingConversationMutation()
        )) {
            chatPanel.getInputBar().showValidationMessage("Wait for the conversation change to finish.");
            return false;
        }
        if (conversationPersistenceCoordinator.isConversationBlocked(currentConversationId)) {
            chatPanel.getInputBar().showValidationMessage("Wait for the conversation change to finish.");
            return false;
        }
        if (chatPanel.hasFailedProvisionalUserSend() && !allowFailedProvisionalDiscard) {
            chatPanel.getInputBar().showValidationMessage("Send or start a new chat to discard the unsaved message first.");
            return false;
        }
        if (chatPanel.isEditingUserMessage()) {
            chatPanel.getInputBar().showValidationMessage("Save or cancel the message edit before changing conversations.");
            return false;
        }
        return true;
    }

    static boolean conversationChangePending(
            boolean mutationPending,
            UUID pendingLoadConversationId,
            boolean chatMutationPending
    ) {
        return mutationPending || pendingLoadConversationId != null || chatMutationPending;
    }

    static boolean conversationActionPending(Set<UUID> pendingConversationIds, UUID conversationId) {
        return conversationId != null && pendingConversationIds.contains(conversationId);
    }

    private boolean allowSidebarConversationAction(UUID conversationId) {
        if (conversationActionPending(conversationReconciliationPending, conversationId)
                || conversationActionPending(pendingDeletionConversationIds, conversationId)
        ) {
            chatPanel.getInputBar().showValidationMessage("Checking the last conversation change. Try again shortly.");
            return false;
        }
        if (conversationPersistenceCoordinator.hasIndeterminateMutation(conversationId)) {
            reconcileBlockedConversation(conversationId);
            chatPanel.getInputBar().showValidationMessage("Checking the last conversation change. Try again shortly.");
            return false;
        }
        if (conversationPersistenceCoordinator.isConversationBlocked(conversationId)) {
            chatPanel.getInputBar().showValidationMessage("Wait for the conversation change to finish.");
            return false;
        }
        return true;
    }

    private void handleRuntimeSettingsPersistenceFailure(UUID conversationId, Throwable error) {
        if (error == null || conversationId == null) {
            return;
        }
        Throwable failure = error instanceof CompletionException && error.getCause() != null
                ? error.getCause()
                : error;
        SwingUtilities.invokeLater(() -> {
            if (shutdownState.shutdownInProgress()) {
                return;
            }
            warnWithoutStack("Failed to persist conversation runtime settings", failure);
            if (failure instanceof ConversationPersistenceIndeterminateException
                    || failure instanceof ConversationPersistencePrerequisiteIndeterminateException) {
                chatPanel.setConversationPersistenceBlocked(conversationId, true);
                reconcileBlockedConversation(conversationId);
                return;
            }
            chatPanel.setConversationPersistenceBlocked(conversationId, false);
            if (Objects.equals(conversationState.currentConversationId(), conversationId)) {
                chatPanel.getInputBar().showValidationMessage("Failed to save conversation settings. Try again.");
            }
        });
    }

    private void reconcileBlockedConversation(UUID conversationId) {
        if (conversationId == null) {
            return;
        }
        List<UUID> deletingConversationIds =
                conversationPersistenceCoordinator.indeterminateDeleteConversationIds(conversationId);
        if (!deletingConversationIds.isEmpty()) {
            reconcileBlockedDeletion(deletingConversationIds);
            return;
        }
        if (!conversationReconciliationPending.add(conversationId)) {
            return;
        }
        conversationPersistenceCoordinator.reconcileBlocked(conversationId)
                .whenComplete((reconciliation, error) -> SwingUtilities.invokeLater(() -> {
                    conversationReconciliationPending.remove(conversationId);
                    if (shutdownState.shutdownInProgress()) {
                        return;
                    }
                    if (error != null) {
                        Throwable failure = error instanceof CompletionException && error.getCause() != null
                                ? error.getCause()
                                : error;
                        warnWithoutStack("Conversation persistence reconciliation failed", failure);
                        chatPanel.getInputBar().showValidationMessage(
                                "The last conversation change is still unresolved. Try again shortly."
                        );
                        return;
                    }
                    if (reconciliation.reconcilesDelete()) {
                        List<UUID> deleteConversationIds = reconciliation.deleteConversationIds();
                        if (deleteConversationIds.stream().anyMatch(pendingDeletionConversationIds::contains)) {
                            completeDeletionReconciliation(deleteConversationIds, reconciliation.canonical());
                        }
                        return;
                    }
                    boolean canonical = reconciliation.canonical();
                    if (!conversationPersistenceCoordinator.hasIndeterminateMutation(conversationId)) {
                        finishSidebarRecoveryDelivery(conversationId);
                    }
                    boolean userMessageReconciliation = indeterminateUserConversationIds.remove(conversationId);
                    if (userMessageReconciliation) {
                        boolean newConversation = indeterminateNewConversationIds.remove(conversationId);
                        chatPanel.resolveIndeterminateUserMessage(conversationId, canonical);
                        if (!canonical
                                && newConversation
                                && Objects.equals(conversationState.currentConversationId(), conversationId)
                        ) {
                            conversationState.setCurrentConversationId(null);
                        }
                        if (canonical) {
                            clearedConversationIds.remove(conversationId);
                        }
                        sidebarPanel.refresh();
                        if (Objects.equals(conversationState.currentConversationId(), conversationId)) {
                            sidebarPanel.selectConversation(conversationId);
                        }
                        reconcileFollowOnIfBlocked(conversationId);
                        return;
                    }
                    boolean clearReconciliation = indeterminateClearConversationIds.remove(conversationId);
                    if (clearReconciliation) {
                        chatPanel.setConversationPersistenceBlocked(conversationId, false);
                        if (canonical) {
                            applyCanonicalClear(conversationId);
                        } else {
                            reloadConversationAfterReconciliation(conversationId);
                        }
                        reconcileFollowOnIfBlocked(conversationId);
                        return;
                    }
                    boolean historyMutationReconciliation = indeterminateHistoryConversationIds.remove(conversationId);
                    if (historyMutationReconciliation) {
                        chatPanel.resolveIndeterminateHistoryMutation(conversationId, canonical);
                        reconcileFollowOnIfBlocked(conversationId);
                        return;
                    }
                    if (conversationPersistenceCoordinator.hasIndeterminateMutation(conversationId)) {
                        chatPanel.setConversationPersistenceBlocked(conversationId, true);
                        reconcileBlockedConversation(conversationId);
                        return;
                    }
                    chatPanel.setConversationPersistenceBlocked(conversationId, false);
                    reloadConversationAfterReconciliation(conversationId);
                }));
    }

    private void finishSidebarRecoveryDelivery(UUID conversationId) {
        sidebarPanel.settlePendingFavoriteReconciliation(conversationId);
        if (conversationPersistenceCoordinator.consumeFailedSidebarRecovery(conversationId)) {
            chatPanel.getInputBar().showValidationMessage("Failed to save the conversation name or favorite.");
        }
    }

    private void reconcileFollowOnIfBlocked(UUID conversationId) {
        if (!conversationPersistenceCoordinator.hasIndeterminateMutation(conversationId)) {
            return;
        }
        chatPanel.setConversationPersistenceBlocked(conversationId, true);
        reconcileBlockedConversation(conversationId);
    }

    private void reloadConversationAfterReconciliation(UUID conversationId) {
        sidebarPanel.refresh();
        if (!Objects.equals(conversationState.currentConversationId(), conversationId)) {
            return;
        }
        pendingLoadConversationId = conversationId;
        chatPanel.setConversationLoading(true);
        conversationLoadDispatchCoordinator.dispatch(
                conversationId,
                conversationLoadCoordinator::loadAsync,
                this::applyLoadedConversation,
                this::handleConversationLoadFailure
        );
    }

    private void applyCanonicalClear(UUID conversationId) {
        clearedConversationIds.add(conversationId);
        chatPanel.applyCanonicalClear(conversationId);
        sidebarPanel.refresh();
        if (Objects.equals(conversationState.currentConversationId(), conversationId)) {
            sidebarPanel.selectConversation(conversationId);
            chatPanel.getInputBar().requestInputFocus();
        }
    }

    private void reconcileBlockedDeletion(List<UUID> conversationIds) {
        List<UUID> ids = conversationIds.stream().distinct().toList();
        if (ids.isEmpty() || ids.stream().anyMatch(conversationReconciliationPending::contains)) {
            return;
        }
        conversationReconciliationPending.addAll(ids);
        conversationPersistenceCoordinator.reconcileBlocked(ids.getFirst())
                .whenComplete((reconciliation, error) -> SwingUtilities.invokeLater(() -> {
                    conversationReconciliationPending.removeAll(ids);
                    if (shutdownState.shutdownInProgress()) {
                        return;
                    }
                    if (error != null) {
                        pendingDeletionConversationIds.removeAll(ids);
                        Throwable failure = error instanceof CompletionException && error.getCause() != null
                                ? error.getCause()
                                : error;
                        warnWithoutStack("Conversation delete reconciliation failed", failure);
                        chatPanel.getInputBar().showValidationMessage(
                                "The conversation deletion is still unresolved. Try again shortly."
                        );
                        return;
                    }
                    List<UUID> reconciledIds = reconciliation.reconcilesDelete()
                            ? reconciliation.deleteConversationIds()
                            : ids;
                    completeDeletionReconciliation(reconciledIds, reconciliation.canonical());
                }));
    }

    private void completeDeletionReconciliation(List<UUID> conversationIds, boolean canonical) {
        pendingDeletionConversationIds.removeAll(conversationIds);
        if (canonical) {
            handleConversationsDeleted(conversationIds);
            sidebarPanel.refresh();
            return;
        }
        chatPanel.finishConversationDeletion(conversationIds);
        sidebarPanel.refresh();
        UUID currentConversationId = conversationState.currentConversationId();
        if (currentConversationId != null && conversationIds.contains(currentConversationId)) {
            pendingLoadConversationId = currentConversationId;
            chatPanel.setConversationLoading(true);
            conversationLoadDispatchCoordinator.dispatch(
                    currentConversationId,
                    conversationLoadCoordinator::loadAsync,
                    this::applyLoadedConversation,
                    this::handleConversationLoadFailure
            );
        }
    }

    private void showAboutDialog() {
        if (shutdownState.shutdownInProgress()) {
            return;
        }
        if (chatPanel.isSpeechToTextActive()) {
            chatPanel.getInputBar().showValidationMessage("Finish or cancel transcription before opening About.");
            return;
        }
        AboutDialog.show(this, settingsRepo, chatWebViewRuntimeStatus);
    }

    private void toggleSidebar() {
        if (shutdownState.shutdownInProgress()) {
            return;
        }
        SidebarToggleCoordinator.ToggleState toggleState = sidebarToggleCoordinator.toggle(
                sidebarState.sidebarVisible(),
                sidebarState.lastDividerLocation(),
                splitPane.getDividerLocation(),
                splitPane,
                sidebarToggleState.sidebarToggleButton(),
                sidebarToggleState.sidebarToggleFilledIcon(),
                sidebarToggleState.sidebarToggleOutlineIcon()
        );

        sidebarToggleStateApplyCoordinator.apply(
                toggleState,
                sidebarState::setSidebarVisible,
                sidebarState::setLastDividerLocation
        );
        updateTitleBarSearchVisibility(toggleState.sidebarVisible());
    }

    private void updateTitleBarSearchVisibility(boolean sidebarVisible) {
        JButton searchButton = sidebarToggleState.searchButton();
        if (searchButton == null) {
            return;
        }

        searchButton.setVisible(!sidebarVisible);
        rebalanceTitleBarActionPanels();
    }

    private void rebalanceTitleBarActionPanels() {
        JPanel leftButtons = sidebarToggleState.leftButtons();
        JPanel rightPanel = sidebarToggleState.rightPanel();
        if (leftButtons == null || rightPanel == null) {
            return;
        }

        Dimension leftSize = layoutPreferredSize(leftButtons);
        Dimension rightSize = layoutPreferredSize(rightPanel);
        Dimension balancedSize = new Dimension(
                max(leftSize.width, rightSize.width),
                max(leftSize.height, rightSize.height)
        );
        leftButtons.setPreferredSize(balancedSize);
        leftButtons.setMinimumSize(balancedSize);
        rightPanel.setPreferredSize(balancedSize);
        rightPanel.setMinimumSize(balancedSize);
        leftButtons.revalidate();
        leftButtons.repaint();
        rightPanel.revalidate();
        rightPanel.repaint();
    }

    private Dimension layoutPreferredSize(JPanel panel) {
        LayoutManager layout = panel.getLayout();
        return layout != null ? layout.preferredLayoutSize(panel) : panel.getPreferredSize();
    }

    private void newChat() {
        startNewChat();
    }

    private boolean startNewChat() {
        if (!allowSidebarGuardedAction(true)) {
            return false;
        }
        chatPanel.discardFailedProvisionalUserSend();
        chatPanel.abandonVisibleUnsubmittedPreparation();
        pendingLoadConversationId = null;
        chatPanel.setConversationLoading(false);
        conversationLoadCoordinator.invalidatePendingLoads();
        newChatCoordinator.start(
                conversationState::clearCurrentConversationId,
                () -> chatPanel.setActiveConversationId(null),
                sidebarPanel::clearSelection,
                chatPanel::clearChatView,
                () -> chatPanel.getInputBar().requestInputFocus()
        );
        applyCurrentRenderMode();
        return true;
    }

    private void handleConversationsDeleteRequested(List<UUID> conversationIds) {
        pendingDeletionConversationIds.addAll(conversationIds);
        chatPanel.cancelConversationsForDeletion(conversationIds);
    }

    private void handleConversationsDeleteSettled(List<UUID> conversationIds) {
        var settledOutcome = conversationPersistenceCoordinator.consumeSettledDeleteReconciliation(conversationIds);
        if (settledOutcome.isPresent()) {
            completeDeletionReconciliation(conversationIds, settledOutcome.get());
            return;
        }
        List<UUID> indeterminateDeleteIds = conversationIds.stream()
                .map(conversationPersistenceCoordinator::indeterminateDeleteConversationIds)
                .filter(ids -> !ids.isEmpty())
                .findFirst()
                .orElse(emptyList());
        if (!indeterminateDeleteIds.isEmpty()) {
            reconcileBlockedDeletion(indeterminateDeleteIds);
            return;
        }

        chatPanel.finishConversationDeletion(conversationIds);
        pendingDeletionConversationIds.removeAll(conversationIds);
        conversationIds.stream()
                .filter(conversationPersistenceCoordinator::hasIndeterminateMutation)
                .forEach(conversationId -> {
                    chatPanel.setConversationPersistenceBlocked(conversationId, true);
                    reconcileBlockedConversation(conversationId);
                });
    }

    private void handleConversationsDeleted(List<UUID> deletedConversationIds) {
        if (deletedConversationIds == null || deletedConversationIds.isEmpty()) {
            return;
        }

        pendingDeletionConversationIds.removeAll(deletedConversationIds);
        sidebarPanel.removeConversationProjections(deletedConversationIds);
        clearedConversationIds.removeAll(deletedConversationIds);
        if (pendingLoadConversationId != null && deletedConversationIds.contains(pendingLoadConversationId)) {
            pendingLoadConversationId = null;
            chatPanel.setConversationLoading(false);
            conversationLoadCoordinator.invalidatePendingLoads();
        }
        chatPanel.discardConversations(deletedConversationIds);

        UUID currentConversationId = conversationState.currentConversationId();
        if (currentConversationId == null || !deletedConversationIds.contains(currentConversationId)) {
            return;
        }

        chatPanel.clearChat();
        conversationState.clearCurrentConversationId();
        chatPanel.setActiveConversationId(null);
        sidebarPanel.clearSelection();
        resetConversationRuntimeState();
        chatPanel.getInputBar().requestInputFocus();
        applyCurrentRenderMode();
    }

    private void loadConversation(UUID id) {
        if (!allowSidebarGuardedAction()) {
            return;
        }
        if (!allowSidebarConversationAction(id)) {
            return;
        }
        chatPanel.abandonVisibleUnsubmittedPreparation();
        pendingLoadConversationId = id;
        chatPanel.setConversationLoading(true);
        conversationLoadDispatchCoordinator.dispatch(
                id,
                conversationLoadCoordinator::loadAsync,
                this::applyLoadedConversation,
                this::handleConversationLoadFailure
        );
        applyCurrentRenderMode();
    }

    private void confirmClearCurrentChat() {
        if (conversationMutationPending || shutdownState.shutdownInProgress()) {
            chatPanel.getInputBar().showValidationMessage("Wait for the conversation change to finish.");
            return;
        }
        if (chatPanel.isSpeechToTextActive()) {
            chatPanel.getInputBar().showValidationMessage("Finish or cancel transcription before clearing the chat.");
            return;
        }
        if (chatPanel.isEditingUserMessage()) {
            chatPanel.getInputBar().showValidationMessage("Save or cancel the message edit before clearing the chat.");
            return;
        }
        if (!clearChatConfirmationDialog.confirm(this)) {
            return;
        }

        clearCurrentChatMessages();
    }

    private void clearCurrentChatMessages() {
        UUID currentConversationId = conversationState.currentConversationId();
        if (currentConversationId == null) {
            chatPanel.clearChat();
            chatPanel.getInputBar().requestInputFocus();
            return;
        }

        conversationMutationPending = true;
        chatPanel.setConversationMutationPending(true);
        conversationPersistenceCoordinator.submitClear(currentConversationId)
                .whenComplete((ignored, error) -> SwingUtilities.invokeLater(() -> {
                    if (shutdownState.shutdownInProgress()) {
                        conversationMutationPending = false;
                        return;
                    }
                    Throwable failure = error instanceof CompletionException && error.getCause() != null
                            ? error.getCause()
                            : error;
                    if (failure instanceof ConversationPersistencePrerequisiteIndeterminateException) {
                        conversationMutationPending = false;
                        chatPanel.setConversationMutationPending(false);
                        chatPanel.setConversationPersistenceBlocked(currentConversationId, true);
                        chatPanel.getInputBar().showValidationMessage(
                                "Checking the previous conversation change."
                        );
                        reconcileBlockedConversation(currentConversationId);
                        return;
                    }
                    if (error != null
                            && conversationPersistenceCoordinator.hasIndeterminateMutation(currentConversationId)
                    ) {
                        conversationMutationPending = false;
                        chatPanel.setConversationMutationPending(false);
                        warnWithoutStack("Could not determine whether the conversation was cleared", failure);
                        indeterminateClearConversationIds.add(currentConversationId);
                        chatPanel.setConversationPersistenceBlocked(currentConversationId, true);
                        chatPanel.getInputBar().showValidationMessage(
                                "Checking whether the clear operation completed."
                        );
                        reconcileBlockedConversation(currentConversationId);
                        return;
                    }
                    conversationMutationPending = false;
                    chatPanel.setConversationMutationPending(false);
                    if (error != null) {
                        warnWithoutStack("Failed to clear current conversation messages", failure);
                        showMessageDialog(
                                this,
                                "Failed to clear chat: %s".formatted(failure.getMessage()),
                                JOptionPane.ERROR_MESSAGE
                        );
                        return;
                    }
                    if (!Objects.equals(conversationState.currentConversationId(), currentConversationId)) {
                        return;
                    }
                    applyCanonicalClear(currentConversationId);
                }));
    }

    @Override
    public void dispose() {
        requestApplicationExit();
    }

    public void disposeAfterStartupFailure() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::disposeAfterStartupFailure);
            return;
        }
        if (!shutdownState.shutdownInProgress()) {
            shutdownState.setShutdownInProgress(true);
            chatPanel.beginShutdown();
            conversationLoadCoordinator.invalidatePendingLoads();
        }
        invalidatePromptUi();
        disposeNativeWindow();
    }

    private void disposeNativeWindow() {
        try {
            beginPermanentCleanup();
        } catch (Throwable cleanupFailure) {
            warnWithoutStack("Failed to clean up while disposing the main window", cleanupFailure);
        } finally {
            super.dispose();
        }
    }

    private void requestApplicationExit() {
        long deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(SHUTDOWN_HARD_TIMEOUT_MILLIS);
        requestApplicationExit(deadlineNanos);
    }

    private void requestApplicationExit(long deadlineNanos) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> requestApplicationExit(deadlineNanos));
            return;
        }
        long hardDeadlineNanos = beginApplicationExit(deadlineNanos);
        settingsDialogCoordinator.requestApplicationExit(
                hardDeadlineNanos,
                () -> requestWindowClose(hardDeadlineNanos)
        );
    }

    long beginApplicationExit(long requestedDeadlineNanos) {
        long hardDeadlineNanos = max(
                requestedDeadlineNanos,
                System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(SHUTDOWN_HARD_TIMEOUT_MILLIS)
        );
        chatPanel.beginShutdown();
        beginMcpRuntimeShutdown();
        return hardDeadlineNanos;
    }

    CompletableFuture<Void> beginMcpRuntimeShutdown() {
        if (!mcpRuntimeShutdownStarted) {
            mcpRuntimeShutdownStarted = true;
            mcpRuntimeShutdownFuture = CompletableFuture.runAsync(mcpManager::beginRuntimeShutdown);
        }
        return mcpRuntimeShutdownFuture;
    }

    private void requestWindowClose(long deadlineNanos) {
        runShutdownFlow(() -> {
            disposeNativeWindow();
            System.exit(0);
        }, deadlineNanos);
    }

    private void runShutdownFlow(Runnable finishAction, long deadlineNanos) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> runShutdownFlow(finishAction, deadlineNanos));
            return;
        }
        if (shutdownState.shutdownInProgress()) {
            return;
        }
        shutdownState.setShutdownInProgress(true);
        invalidatePromptUi();
        List<CompletableFuture<Void>> admissionBranches = List.of(
                cleanupAction(chatPanel::beginShutdown),
                cleanupAction(conversationLoadCoordinator::invalidatePendingLoads)
        );
        CompletableFuture<Void> admission = combineCleanupBranches(admissionBranches);
        runPreShutdownAction("Failed to save window state during shutdown", this::saveWindowState);

        CompletableFuture<Void> terminal;
        try {
            long remainingNanos = deadlineNanos - System.nanoTime();
            terminal = remainingNanos > 0 && !admission.isCompletedExceptionally()
                    ? conversationPersistenceCoordinator.sealWithFinal()
                    : conversationPersistenceCoordinator.sealWithoutFinal();
        } catch (Throwable t) {
            terminal = CompletableFuture.failedFuture(t);
        }
        CompletableFuture<Void> persistence = combineCleanupBranches(List.of(admission, terminal));

        CompletableFuture<Void> cleanup;
        try {
            cleanup = beginPermanentCleanup();
        } catch (Throwable t) {
            cleanup = CompletableFuture.failedFuture(t);
        }

        shutdownSaveDispatchCoordinator.dispatchStages(
                deadlineNanos,
                persistence,
                cleanup,
                () -> mcpRuntimeShutdownFuture.whenComplete((ignored, error) -> SwingUtilities.invokeLater(() -> {
                    if (error != null) {
                        warnWithoutStack("Failed to clean up MCP processes during shutdown", error);
                    }
                    finishAction.run();
                })),
                () -> log.warn("Timed out persisting current conversation during shutdown"),
                error -> warnWithoutStack("Failed to finish application shutdown", error)
        );
    }

    private synchronized CompletableFuture<Void> beginPermanentCleanup() {
        if (permanentCleanupStarted) {
            return permanentCleanupFuture;
        }
        permanentCleanupStarted = true;
        permanentCleanupFuture = new CompletableFuture<>();

        try {
            List<CompletableFuture<Void>> branches = new ArrayList<>();
            branches.add(cleanupAction(() -> UIManager.removePropertyChangeListener(lookAndFeelListener)));
            branches.add(cleanupAction(() -> providerRegistry.setAuthStatusRefreshListener(() -> {
            })));
            branches.add(cleanupAction(modelMenuCoordinator::dispose));
            if (chatPanel != null) {
                branches.add(cleanupStage(chatPanel::cancelAllRequestsAsync));
            }
            branches.add(disposeSpeechServicesAsync());
            if (sharedServiceOwnershipAccepted) {
                branches.add(cleanupStage(() -> closeMcpServicesAfterRuntimeSettlement(
                        mcpRuntimeShutdownFuture,
                        mcpManager,
                        credentialMutationService
                )));
            }
            branches.add(closeSttModelManagementServicesAsync());
            branches.add(cleanupAction(conversationPersistenceCoordinator::close));
            if (chatPanel != null) {
                branches.add(cleanupStage(() -> pdfExportService.closeAsync()
                        .thenCompose(ignored -> disposeViewResourcesOnEdt())));
            } else {
                branches.add(cleanupStage(pdfExportService::closeAsync));
            }
            combineCleanupBranches(branches).whenComplete((ignored, error) -> {
                if (error == null) {
                    permanentCleanupFuture.complete(null);
                } else {
                    permanentCleanupFuture.completeExceptionally(error);
                }
            });
        } catch (Throwable t) {
            permanentCleanupFuture.completeExceptionally(t);
        }
        return permanentCleanupFuture;
    }

    static CompletableFuture<Void> closeMcpServicesAfterRuntimeSettlement(
            @NonNull CompletableFuture<Void> runtimeShutdown,
            @NonNull McpManager mcpManager,
            @NonNull CredentialMutationService credentialMutationService
    ) {
        return runtimeShutdown
                .handle((ignored, error) -> unwrapCompletionFailure(error))
                .thenAcceptAsync(runtimeFailure -> closeMcpManagerAndSecrets(
                        mcpManager,
                        credentialMutationService,
                        runtimeFailure
                ));
    }

    private static void closeMcpManagerAndSecrets(
            McpManager mcpManager,
            CredentialMutationService credentialMutationService,
            Throwable runtimeFailure
    ) {
        Throwable primary = runtimeFailure;
        try {
            mcpManager.close();
        } catch (RuntimeException | Error managerFailure) {
            if (primary == null) {
                primary = managerFailure;
            } else if (primary != managerFailure) {
                primary.addSuppressed(managerFailure);
            }
        }

        if (mcpManager.publicationSettlementProvenOnClose()) {
            try {
                credentialMutationService.closeSecrets();
            } catch (RuntimeException | Error credentialFailure) {
                if (primary == null) {
                    primary = credentialFailure;
                } else if (primary != credentialFailure) {
                    primary.addSuppressed(credentialFailure);
                }
            }
        }

        if (primary != null) {
            throw new CompletionException(primary);
        }
    }

    private static Throwable unwrapCompletionFailure(Throwable error) {
        return error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
    }

    private CompletableFuture<Void> disposeViewResourcesOnEdt() {
        var result = new CompletableFuture<Void>();
        SwingUtilities.invokeLater(() -> {
            try {
                chatPanel.disposeViewResources();
                result.complete(null);
            } catch (Throwable t) {
                result.completeExceptionally(t);
            }
        });
        return result;
    }

    private void invalidatePromptUi() {
        promptQuickActionsRequest++;
        if (promptCommandCenter != null) {
            promptCommandCenter.dispose();
            promptCommandCenter = null;
        }
    }

    private CompletableFuture<Void> disposeSpeechServicesAsync() {
        CompletableFuture<Void> speechToTextCleanup;
        try {
            speechToTextCleanup = speechToTextService.disposeAsync();
        } catch (Throwable t) {
            speechToTextCleanup = CompletableFuture.failedFuture(t);
        }

        CompletableFuture<Void> textToSpeechCleanup;
        try {
            textToSpeechCleanup = textToSpeechService.disposeAsync();
        } catch (Throwable t) {
            textToSpeechCleanup = CompletableFuture.failedFuture(t);
        }
        return combineCleanupBranches(List.of(speechToTextCleanup, textToSpeechCleanup));
    }

    private void runPreShutdownAction(String failureMessage, Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            warnWithoutStack(failureMessage, t);
        }
    }

    private CompletableFuture<Void> closeSttModelManagementServicesAsync() {
        CompletableFuture<Void> voskClose = asyncCleanupAction(
                "chat4j-main-vosk-model-service-close",
                voskModelManagementService::close
        );
        CompletableFuture<Void> whisperClose = asyncCleanupAction(
                "chat4j-main-whisper-model-service-close",
                whisperModelManagementService::close
        );
        return combineCleanupBranches(List.of(voskClose, whisperClose));
    }

    private CompletableFuture<Void> asyncCleanupAction(String threadName, Runnable action) {
        try {
            return CompletableFuture.runAsync(
                    action,
                    command -> Thread.ofVirtual().name(threadName).start(command)
            );
        } catch (Throwable t) {
            return CompletableFuture.failedFuture(t);
        }
    }

    private CompletableFuture<Void> cleanupAction(Runnable action) {
        try {
            action.run();
            return CompletableFuture.completedFuture(null);
        } catch (Throwable t) {
            return CompletableFuture.failedFuture(t);
        }
    }

    private CompletableFuture<Void> cleanupStage(Supplier<CompletableFuture<Void>> action) {
        try {
            CompletableFuture<Void> stage = action.get();
            return stage == null
                    ? CompletableFuture.failedFuture(new IllegalStateException("Cleanup returned no completion stage"))
                    : stage;
        } catch (Throwable t) {
            return CompletableFuture.failedFuture(t);
        }
    }

    private CompletableFuture<Void> combineCleanupBranches(List<CompletableFuture<Void>> branches) {
        return CompletableFuture.allOf(branches.toArray(CompletableFuture[]::new)).handle((ignored, aggregateError) -> {
            Throwable primary = null;
            for (CompletableFuture<Void> branch : branches) {
                try {
                    branch.join();
                } catch (Throwable t) {
                    Throwable failure = t instanceof CompletionException && t.getCause() != null
                            ? t.getCause()
                            : t;
                    if (primary == null) {
                        primary = failure;
                    } else if (primary != failure) {
                        primary.addSuppressed(failure);
                    }
                }
            }
            if (primary != null) {
                throw new CompletionException(primary);
            }
            return null;
        });
    }

    private void applyLoadedConversation(
            long requestId,
            UUID conversationId,
            List<MessageRecord> records,
            ConversationRepository.ConversationRecord conversation
    ) {
        if (chatPanel.isSpeechToTextActive()) {
            pendingLoadConversationId = null;
            chatPanel.setConversationLoading(false);
            chatPanel.getInputBar().showValidationMessage(
                    "Conversation reload was postponed because Speech to Text is active. Reopen it after transcription finishes."
            );
            return;
        }
        MainFrameConversationRuntimeSettingsCoordinator.LoadedRuntimeSettings runtimeSettings =
                conversationRuntimeSettingsCoordinator.loadedRuntimeSettings(conversation);
        chatPanel.beginConversationRuntimeLoad(
                conversationId,
                requestId,
                runtimeSettings.webSearchEnabled(),
                runtimeSettings.agentProjectRoot(),
                runtimeSettings.agentModeEnabled(),
                runtimeSettings.agentCorrectionRequired()
        );
        UUID previousConversationId = conversationState.currentConversationId();
        boolean applied;
        try {
            applied = conversationLoadApplyDispatchCoordinator.applyLoaded(
                    requestId,
                    pendingLoadConversationId,
                    conversationId,
                    records,
                    conversation,
                    loadedRecords -> {
                        chatPanel.restoreAgentSelection(conversation);
                        chatPanel.loadConversationHistoryEntries(conversationId, loadedRecords);
                    },
                    chatPanel::setSelectedModel,
                    loadedConversationId -> {
                        conversationState.setCurrentConversationId(loadedConversationId);
                        sidebarPanel.selectConversation(loadedConversationId);
                    }
            );
        } catch (RuntimeException | Error e) {
            chatPanel.cancelConversationRuntimeLoad(requestId);
            conversationState.setCurrentConversationId(previousConversationId);
            chatPanel.setActiveConversationId(previousConversationId);
            if (previousConversationId != null) {
                sidebarPanel.selectConversation(previousConversationId);
            } else {
                sidebarPanel.clearSelection();
            }
            throw e;
        }

        if (!applied) {
            chatPanel.cancelConversationRuntimeLoad(requestId);
        }
        if (!applied && conversationLoadCoordinator.mutationChangedSinceRead(requestId, conversationId)) {
            conversationLoadDispatchCoordinator.dispatch(
                    conversationId,
                    conversationLoadCoordinator::loadAsync,
                    this::applyLoadedConversation,
                    this::handleConversationLoadFailure
            );
            return;
        }

        if (applied) {
            ReasoningLevel savedReasoningLevel = ReasoningLevel.fromSettingValue(conversation.reasoningLevel(), null);
            if (!chatPanel.isAgentic()) {
                chatPanel.getInputBar().setReasoningLevel(savedReasoningLevel);
            }
            pendingLoadConversationId = null;
            chatPanel.setConversationLoading(false);
            chatPanel.commitConversationRuntimeLoad(conversationId, requestId);
            if (records.isEmpty()) {
                clearedConversationIds.add(conversationId);
            } else {
                clearedConversationIds.remove(conversationId);
            }
            applyCurrentRenderMode();
            if (!chatPanel.isAgentic() && !chatPanel.getInputBar().isReasoningPending()) {
                ReasoningLevel selectedReasoningLevel = chatPanel.getInputBar().getReasoningLevel();
                if (selectedReasoningLevel != savedReasoningLevel) {
                    persistCurrentConversationReasoningLevel(selectedReasoningLevel);
                }
            }
            finishSidebarRecoveryDelivery(conversationId);
        }
    }

    private void applyCurrentRenderMode() {
        chatPanel.setRenderMode(renderModeState.defaultRenderMode(), true);
        syncTogglePreviewMenuSelection();
    }

    private void resetConversationRuntimeState() {
        chatPanel.resetConversationRuntimeState();
        chatPanel.getInputBar().setReasoningLevel(ReasoningLevel.OFF);
    }

    private void handleConversationLoadFailure(long requestId, UUID conversationId, Exception e) {
        if (e instanceof ConversationLoadCoordinator.ConversationNotFoundException
                && conversationLoadResultPlanner.shouldHandleFailure(
                        requestId,
                        pendingLoadConversationId,
                        conversationId
                )
        ) {
            pendingLoadConversationId = null;
            chatPanel.setConversationLoading(false);
            sidebarPanel.refresh();
            UUID currentConversationId = conversationState.currentConversationId();
            if (Objects.equals(currentConversationId, conversationId)) {
                handleConversationsDeleted(List.of(conversationId));
            } else if (currentConversationId == null) {
                sidebarPanel.clearSelection();
            } else {
                sidebarPanel.selectConversation(currentConversationId);
            }
            chatPanel.getInputBar().showValidationMessage("That conversation no longer exists.");
            return;
        }
        boolean handled = conversationLoadFailureCoordinator.handle(
                requestId,
                pendingLoadConversationId,
                conversationId,
                e,
                conversationLoadResultPlanner::shouldHandleFailure,
                message -> showMessageDialog(this, message, JOptionPane.ERROR_MESSAGE)
        );
        if (handled) {
            pendingLoadConversationId = null;
            chatPanel.setConversationLoading(false);
        }
    }

    private CompletionStage<UUID> onUserMessageSubmitted(ChatPanel.UserMessageEvent event) {
        if (event == null || event.message() == null) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("User message event is required"));
        }

        var entry = new ConversationHistoryEntry(event.messageId(), event.ordinal(), event.message());
        CompletionStage<UUID> persistence;
        if (clearedConversationIds.contains(event.conversationId())) {
            persistence = conversationPersistenceCoordinator.submitFirstAfterClear(
                    new ConversationRepository.FirstAfterClearCommand(
                            event.conversationId(),
                            conversationTitleDeriver.derive(event.message()),
                            entry
                    )
            );
        } else if (event.createsConversation()) {
            persistence = conversationPersistenceCoordinator.submitNewConversation(
                    new ConversationRepository.CreateConversationCommand(
                            event.conversationId(),
                            conversationTitleDeriver.derive(event.message()),
                            StringUtils.defaultIfBlank(event.providerName(), "Unknown"),
                            StringUtils.defaultIfBlank(event.modelId(), "unknown"),
                            event.reasoningLevel(),
                            event.agentModeEnabled(),
                            event.agentProjectRoot(),
                            event.webSearchEnabled(),
                            entry,
                            event.agentId()
                    )
            );
        } else {
            persistence = conversationPersistenceCoordinator.submitUserMessage(event.conversationId(), entry);
        }
        CompletionStage<UUID> reconciledPersistence = persistence.handle((conversationId, error) -> {
            if (error == null) {
                return conversationId;
            }
            Throwable failure = error instanceof CompletionException && error.getCause() != null
                    ? error.getCause()
                    : error;
            if (failure instanceof ConversationPersistencePrerequisiteIndeterminateException) {
                SwingUtilities.invokeLater(() -> {
                    if (shutdownState.shutdownInProgress()) {
                        return;
                    }
                    chatPanel.setConversationPersistenceBlocked(event.conversationId(), true);
                    reconcileBlockedConversation(event.conversationId());
                });
                throw new CompletionException(failure);
            }
            if (!(failure instanceof ConversationPersistenceIndeterminateException)) {
                throw new CompletionException(failure);
            }
            SwingUtilities.invokeLater(() -> {
                if (shutdownState.shutdownInProgress()) {
                    return;
                }
                indeterminateUserConversationIds.add(event.conversationId());
                if (event.createsConversation()) {
                    indeterminateNewConversationIds.add(event.conversationId());
                }
                chatPanel.setConversationPersistenceBlocked(event.conversationId(), true);
                if (event.visibleConversation()
                        && chatPanel.isDurableUserMessageContinuationCurrent(event.conversationId())
                ) {
                    conversationState.setCurrentConversationId(event.conversationId());
                    chatPanel.setActiveConversationId(event.conversationId());
                }
                reconcileBlockedConversation(event.conversationId());
            });
            throw new CompletionException(failure);
        });
        return reconciledPersistence.thenApplyAsync(conversationId -> {
            if (!shutdownState.shutdownInProgress()) {
                chatPanel.reconcilePendingAssistantRecoveries(
                        conversationId,
                        conversationPersistenceCoordinator.pendingAssistantRecoveryMessageIds(conversationId)
                );
                clearedConversationIds.remove(conversationId);
                sidebarPanel.refresh();
                if (event.visibleConversation()
                        && chatPanel.isDurableUserMessageContinuationCurrent(conversationId)
                ) {
                    conversationState.setCurrentConversationId(conversationId);
                    chatPanel.setActiveConversationId(conversationId);
                    sidebarPanel.selectConversation(conversationId);
                }
            }
            return conversationId;
        }, SwingUtilities::invokeLater);
    }

    private CompletionStage<Void> onHistoryMutation(ChatPanel.HistoryMutationEvent event) {
        if (event == null || event.conversationId() == null || event.retainedEntry() == null) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("History mutation event is required"));
        }
        CompletionStage<Void> persistence = switch (event.type()) {
            case EDIT -> conversationPersistenceCoordinator.submitEdit(
                    event.conversationId(),
                    event.retainedEntry()
            );
            case EDIT_AND_TRUNCATE -> conversationPersistenceCoordinator.submitEditAndTruncate(
                    event.conversationId(),
                    event.retainedEntry()
            );
            case TRUNCATE -> conversationPersistenceCoordinator.submitTruncate(
                    event.conversationId(),
                    event.retainedEntry().messageId(),
                    event.retainedEntry().ordinal()
            );
        };
        return persistence.handle((ignored, error) -> {
            if (error == null) {
                return null;
            }
            Throwable failure = error instanceof CompletionException && error.getCause() != null
                    ? error.getCause()
                    : error;
            if (!(failure instanceof ConversationPersistenceIndeterminateException)) {
                throw new CompletionException(failure);
            }
            SwingUtilities.invokeLater(() -> {
                if (shutdownState.shutdownInProgress()) {
                    return;
                }
                indeterminateHistoryConversationIds.add(event.conversationId());
                chatPanel.setConversationPersistenceBlocked(event.conversationId(), true);
                reconcileBlockedConversation(event.conversationId());
            });
            throw new CompletionException(failure);
        });
    }

    private CompletionStage<Void> onAssistantMessageCompleted(ChatPanel.AssistantMessageEvent event) {
        if (event == null || event.conversationId() == null || event.message() == null) {
            return CompletableFuture.completedFuture(null);
        }
        var entry = new ConversationHistoryEntry(event.messageId(), event.ordinal(), event.message());
        return conversationPersistenceCoordinator.submitAssistant(event.conversationId(), entry)
                .handle((ignored, error) -> {
                    if (error == null) {
                        return null;
                    }
                    Throwable failure = error instanceof CompletionException && error.getCause() != null
                            ? error.getCause()
                            : error;
                    if (failure instanceof ConversationPersistenceIndeterminateException) {
                        SwingUtilities.invokeLater(() -> {
                            if (shutdownState.shutdownInProgress()) {
                                return;
                            }
                            chatPanel.setConversationPersistenceBlocked(event.conversationId(), true);
                            reconcileBlockedConversation(event.conversationId());
                        });
                    }
                    throw new CompletionException(failure);
                })
                .thenRunAsync(() -> {
                    if (!shutdownState.shutdownInProgress()) {
                        sidebarPanel.refresh();
                    }
                }, SwingUtilities::invokeLater);
    }

    private void saveWindowState() {
        windowPlacementCoordinator.save(this);
    }

    private void restoreWindowState() {
        windowPlacementCoordinator.restore(
                this,
                WindowPlacementCoordinator.DEFAULT_WINDOW_WIDTH,
                WindowPlacementCoordinator.DEFAULT_WINDOW_HEIGHT
        );
    }

    private void setupKeyboardShortcuts() {
        MainFrameShortcutBinder.bindDefault(
                getRootPane(),
                new MainFrameShortcutBinder.ShortcutActions(
                        this::newChat,
                        this::openSettings,
                        this::toggleSidebar,
                        () -> openChatSearch(null),
                        this::openCommandCenter,
                        chatPanel::showModelPopupCentered
                )
        );
    }

    private void openChatSearch(Component relativeTo) {
        if (shutdownState.shutdownInProgress()) {
            return;
        }
        if (chatPanel.isSpeechToTextActive()) {
            chatPanel.getInputBar().showValidationMessage("Finish or cancel transcription before searching chats.");
            return;
        }
        chatSearchPopupCoordinator.toggle(
                relativeTo,
                () -> ChatSearchPopupCoordinator.PopupHandle.forPopup(
                        new ChatSearchPopup(this, conversationRepo, this::loadConversation)
                )
        );
    }

    private List<ChatPanel.PromptQuickAction> promptQuickActions(List<PromptTemplate> prompts) {
        return prompts.stream()
                .limit(EMPTY_STATE_PROMPT_ACTION_LIMIT)
                .map(promptTemplate -> new ChatPanel.PromptQuickAction(
                        promptTemplate.title(),
                        () -> invokePromptTemplate(promptTemplate)
                ))
                .toList();
    }

    private void refreshPromptQuickActionsAsync() {
        long request = ++promptQuickActionsRequest;
        Thread.ofVirtual().name("prompt-quick-actions-load").start(() -> {
            PromptCatalogRepo.PromptCatalogLoadResult result;
            try {
                result = promptCatalogRepo.loadResult();
            } catch (RuntimeException | LinkageError e) {
                warnWithoutStack("Failed to refresh prompt quick actions", e);
                return;
            }
            SwingUtilities.invokeLater(() -> {
                if (result.failed()
                        || request != promptQuickActionsRequest
                        || shutdownState.shutdownInProgress()
                        || permanentCleanupStarted
                ) {
                    return;
                }
                chatPanel.setPromptQuickActions(promptQuickActions(result.prompts()));
            });
        });
    }

    private void openCommandCenter() {
        if (shutdownState.shutdownInProgress()) {
            return;
        }
        if (chatPanel.isSpeechToTextActive()) {
            chatPanel.getInputBar().showValidationMessage("Finish or cancel transcription before opening the command center.");
            return;
        }
        if (!chatPanel.getInputBar().isEnabled()) {
            return;
        }
        if (promptCommandCenter == null) {
            promptCommandCenter = new PromptCommandCenter(
                    this,
                    promptCatalogRepo,
                    this::commandCenterActions,
                    this::invokePromptTemplate
            );
        }
        promptCommandCenter.openNear(chatPanel.getInputBar());
    }

    private List<CommandCenterAction> commandCenterActions() {
        String shortcut = menuShortcutSymbol();
        return List.of(
                new CommandCenterAction("New chat", this::newChat, this::canUseCommandCenterAction, "%sN".formatted(shortcut)),
                new CommandCenterAction("Search chats", () -> openChatSearch(null), this::canUseCommandCenterAction, "%s⇧F".formatted(shortcut)),
                new CommandCenterAction(
                        "Copy recent response",
                        chatPanel::copyRecentResponseToClipboard,
                        () -> canUseCommandCenterAction() && chatPanel.canCopyRecentResponse()
                ),
                new CommandCenterAction(
                        "Regenerate",
                        chatPanel::regenerateRecentResponse,
                        () -> canUseCommandCenterAction() && chatPanel.canRegenerateRecentResponse()
                ),
                new CommandCenterAction(
                        "Clear chat",
                        chatPanel::requestClearChat,
                        () -> canUseCommandCenterAction() && chatPanel.canClearChat()
                ),
                new CommandCenterAction("Toggle sidebar", this::toggleSidebar, this::canUseCommandCenterAction, "%sB".formatted(shortcut)),
                new CommandCenterAction(
                        "Switch Chat / Agentic",
                        chatPanel::toggleMode,
                        () -> canUseCommandCenterAction() && chatPanel.canToggleMode()
                ),
                new CommandCenterAction(
                        "Switch selected model",
                        chatPanel::showModelPopupCentered,
                        () -> !chatPanel.isAgentic() && canUseCommandCenterAction()
                ),
                new CommandCenterAction("Open settings", this::openSettings, this::canUseCommandCenterAction, "%s,".formatted(shortcut))
        );
    }

    private String menuShortcutSymbol() {
        return Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() == InputEvent.META_DOWN_MASK ? "⌘" : "Ctrl+";
    }

    private boolean canUseCommandCenterAction() {
        return chatPanel.getInputBar().isEnabled() && !chatPanel.isSpeechToTextActive();
    }

    private void invokePromptTemplate(PromptTemplate promptTemplate) {
        if (shutdownState.shutdownInProgress()) {
            return;
        }
        if (chatPanel.isSpeechToTextActive()) {
            chatPanel.getInputBar().showValidationMessage("Finish or cancel transcription before inserting prompts.");
            return;
        }
        Map<String, String> values = new LinkedHashMap<>();
        String currentInput = chatPanel.getInputBar().getRawText();
        promptTemplate.variables().forEach(variable -> {
            if (StringUtils.isNotBlank(variable.defaultValue())) {
                values.put(variable.name(), variable.defaultValue());
            } else if ("text".equals(variable.name()) && StringUtils.isNotBlank(currentInput)) {
                values.put(variable.name(), currentInput);
            }
        });

        List<PromptVariable> missingVariables = promptTemplate.variables().stream()
                .filter(variable -> StringUtils.isBlank(values.get(variable.name())))
                .toList();
        if (!missingVariables.isEmpty()) {
            Optional<Map<String, String>> collectedValues = promptVariablesDialog.show(this, promptTemplate, missingVariables);
            if (collectedValues.isEmpty()) {
                chatPanel.getInputBar().requestInputFocus();
                return;
            }
            values.putAll(collectedValues.orElseThrow());
        }

        try {
            chatPanel.getInputBar().setText(promptTemplateRenderer.render(promptTemplate, values));
            chatPanel.getInputBar().requestInputFocus();
        } catch (Exception e) {
            showMessageDialog(this, e.getMessage(), JOptionPane.ERROR_MESSAGE);
        }
    }

    private void openSettings() {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(this::openSettings);
            return;
        }
        if (shutdownState.shutdownInProgress()) {
            return;
        }
        if (pdfExportService.isExporting()) {
            chatPanel.getInputBar().showValidationMessage("Wait for the PDF export to finish before opening Settings.");
            return;
        }
        if (chatPanel.isSpeechToTextActive()) {
            chatPanel.getInputBar().showValidationMessage("Finish or cancel transcription before opening Settings.");
            return;
        }
        settingsOpenFlowCoordinator.open(
                SwingUtilities.isEventDispatchThread(),
                () -> SwingUtilities.invokeLater(this::openSettings),
                () -> SettingsDialogCoordinator.DialogHandle.forSettingsDialog(new SettingsDialog(
                        this,
                        settingsRepo,
                        promptCatalogRepo,
                        catalogSnapshots,
                        chatWebViewRuntimeStatus,
                        this::requestWindowClose,
                        this::beginApplicationExit,
                        sttModelsDirectory,
                        voskModelManagementService,
                        whisperModelManagementService,
                        settingsCredentialChangeListener(),
                        copilotAuthResolver,
                        codexAuthResolver,
                        credentialResolver,
                        credentialMutationService,
                        subprocessEnvironment,
                        whisperNativeRuntime,
                        mcpManager,
                        SettingsDialog.ExitTiming.system()
                )),
                () -> {
                    if (shutdownState.shutdownInProgress()) {
                        return;
                    }
                    applyProviderSettings();
                    applyGeneralSettings();
                    chatPanel.reloadTextToSpeechSettings();
                    chatPanel.reloadSpeechToTextSettings();
                    refreshPromptQuickActionsAsync();
                }
        );
    }

    private SettingsCredentialChangeListener settingsCredentialChangeListener() {
        return new SettingsCredentialChangeListener() {
            @Override
            public void credentialChanged(String canonicalTokenId) {
                onSettingsCredentialChanged(canonicalTokenId);
            }

            @Override
            public void credentialChanging(String canonicalTokenId) {
                CredentialChangeEffects.CredentialChangeEffect effect = CredentialChangeEffects.forTokenId(canonicalTokenId);
                chatPanel.invalidateSelectedProviderCapabilityEvidence(effect.chatProviders());
            }

            @Override
            public void credentialChangeCompleted(String canonicalTokenId) {
                CredentialChangeEffects.CredentialChangeEffect effect = CredentialChangeEffects.forTokenId(canonicalTokenId);
                chatPanel.settleSelectedProviderCredentialChange(effect.chatProviders());
            }

            @Override
            public void allCredentialsChanging() {
                chatPanel.invalidateSelectedProviderCapabilityEvidence(
                        providerRegistry.allProviders().stream().map(ProviderRegistry.ProviderDef::name).toList()
                );
            }

            @Override
            public void allCredentialsChangeCompleted() {
                chatPanel.settleSelectedProviderCredentialChange(
                        providerRegistry.allProviders().stream().map(ProviderRegistry.ProviderDef::name).toList()
                );
            }

            @Override
            public void providerAuthChanging(String providerName) {
                chatPanel.invalidateSelectedProviderCapabilityEvidence(List.of(providerName));
            }

            @Override
            public void providerAuthChanged(String providerName) {
                onProviderAuthChanged(providerName);
            }

            @Override
            public void providerAuthChangeCompleted(String providerName) {
                chatPanel.settleSelectedProviderCredentialChange(List.of(providerName));
            }
        };
    }

    private void onSettingsCredentialChanged(String canonicalTokenId) {
        CredentialChangeEffects.CredentialChangeEffect effect = CredentialChangeEffects.forTokenId(canonicalTokenId);
        applyCredentialChangeAsync(
                () -> invalidateCredentialBackedCaches(effect),
                () -> refreshCredentialBackedUi(effect),
                canonicalTokenId
        );
    }

    private void onProviderAuthStatusRefreshed() {
        SwingUtilities.invokeLater(() -> {
            if (!isDisplayable() || shutdownState.shutdownInProgress()) {
                return;
            }
            chatPanel.refreshProviders();
        });
    }

    private void onProviderAuthChanged(String providerName) {
        applyCredentialChangeAsync(
                () -> {
                    clearCopilotMetadata(providerName);
                    CredentialInvalidationSupport.runAll(List.of(
                            () -> providerRegistry.invalidateAuthStatus(providerName),
                            () -> modelCacheService.invalidate(providerName)
                    ));
                },
                this::applyProviderSettings,
                providerName
        );
    }

    private void clearCopilotMetadata(String providerName) {
        if ("GitHub Copilot".equals(providerName) && !copilotModelMetadataStore.clear()) {
            log.warn("Failed to delete GitHub Copilot model metadata after authentication changed");
        }
    }

    private void applyCredentialChangeAsync(Runnable invalidate, Runnable refreshUi, String credentialName) {
        Runnable invalidateAndRefresh = () -> CredentialInvalidationSupport.invalidateAndRefresh(
                invalidate,
                refreshUi,
                error -> log.warn(
                        "Failed to invalidate credential-backed caches after {} changed",
                        credentialName,
                        error
                )
        );
        if (SwingUtilities.isEventDispatchThread()) {
            CompletableFuture.runAsync(invalidateAndRefresh);
            return;
        }
        invalidateAndRefresh.run();
    }

    private void invalidateCredentialBackedCaches(CredentialChangeEffects.CredentialChangeEffect effect) {
        List<Runnable> invalidations = new ArrayList<>();
        effect.chatProviders().forEach(provider -> invalidations.add(() -> modelCacheService.invalidate(provider)));
        effect.speechToTextProviderIds().forEach(
                provider -> invalidations.add(() -> sttCatalogStore.invalidate(provider))
        );
        effect.textToSpeechProviderIds().forEach(
                provider -> invalidations.add(() -> ttsCatalogStore.invalidate(provider))
        );
        CredentialInvalidationSupport.runAll(invalidations);
    }

    private void refreshCredentialBackedUi(CredentialChangeEffects.CredentialChangeEffect effect) {
        if (!effect.chatProviders().isEmpty()) {
            applyProviderSettings();
        }
        if (!effect.textToSpeechProviderIds().isEmpty()) {
            chatPanel.reloadTextToSpeechSettings();
        }
        if (!effect.speechToTextProviderIds().isEmpty()) {
            chatPanel.reloadSpeechToTextSettings();
        }
    }

    private void applyProviderSettings() {
        List<ProviderRegistry.ProviderDef> allProviders = providerRegistry.allProviders();

        try {
            providerSettingsApplyCoordinator.apply(
                    allProviders,
                    chatPanel::invalidateSelectedProviderRuntimeIfChanged,
                    chatPanel::refreshProviders,
                    this::markModelsMenuDirty
            );
            Thread.startVirtualThread(this::logProviderAndModelSummary);
        } catch (Exception e) {
            warnWithoutStack("Failed to apply provider settings", e);
            throw e;
        }
    }

    private void logProviderAndModelSummary() {
        try {
            List<ProviderRegistry.ProviderStatus> statuses = providerRegistry.providerStatuses().stream()
                    .sorted((left, right) -> left.name().compareToIgnoreCase(right.name()))
                    .toList();
            List<ProviderRegistry.ProviderDef> availableProviders = providerRegistry.availableProviders();
            Map<String, Boolean> localAvailabilityByProvider =
                    providerAvailabilityResolver.resolveMenuAvailability(providerRegistry.allProviders());
            List<ProviderRegistry.ProviderStatus> effectiveStatuses = statuses.stream()
                    .map(status -> new ProviderRegistry.ProviderStatus(
                            status.name(),
                            status.enabled(),
                            status.credentialReady(),
                            localAvailabilityByProvider.getOrDefault(status.name(), status.available())
                    ))
                    .toList();
            List<String> availableProviderNames = effectiveStatuses.stream()
                    .filter(ProviderRegistry.ProviderStatus::available)
                    .map(ProviderRegistry.ProviderStatus::name)
                    .toList();

            Map<String, List<String>> modelsByProvider = providerModelsResolver.resolve(availableProviders);
            Map<String, Integer> modelCountByProvider = effectiveStatuses.stream()
                    .collect(toMap(
                            ProviderRegistry.ProviderStatus::name,
                            status -> modelsByProvider.getOrDefault(status.name(), emptyList()).size(),
                            (existing, replacement) -> existing,
                            LinkedHashMap::new
                    ));

            long authenticatedCount = effectiveStatuses.stream()
                    .filter(ProviderRegistry.ProviderStatus::credentialReady)
                    .count();
            long availableCount = effectiveStatuses.stream()
                    .filter(ProviderRegistry.ProviderStatus::available)
                    .count();
            int totalModels = modelsByProvider.values().stream()
                    .mapToInt(List::size)
                    .sum();

            log.info(
                    "Provider/model snapshot: resolved={} authenticated={} available={} totalModels={}",
                    statuses.size(),
                    authenticatedCount,
                    availableCount,
                    totalModels
            );
            log.info("\n{}", buildProviderStatusTable(effectiveStatuses, modelCountByProvider));
            log.info("\n{}", buildModelCountTable(modelsByProvider));

            List<String> availableWithoutModels = availableProviderNames.stream()
                    .filter(providerName -> modelsByProvider.getOrDefault(providerName, emptyList()).isEmpty())
                    .toList();
            if (!availableWithoutModels.isEmpty()) {
                log.warn("Available providers without models: {}", joinNames(availableWithoutModels));
            }
        } catch (Exception e) {
            warnWithoutStack("Failed to build provider/model summary", e);
        }
    }

    private static String buildProviderStatusTable(
            List<ProviderRegistry.ProviderStatus> statuses,
            Map<String, Integer> modelCountByProvider
    ) {
        int providerWidth = max(
                "Provider".length(),
                statuses.stream()
                        .map(ProviderRegistry.ProviderStatus::name)
                        .mapToInt(String::length)
                        .max()
                        .orElse("Provider".length())
        );
        String rowPattern = "| %%-%ds | %%-7s | %%-13s | %%-9s | %%6s |".formatted(providerWidth);
        String separator = "+-%s-+---------+---------------+-----------+--------+".formatted(
                "-".repeat(providerWidth)
        );

        String rows = statuses.stream()
                .map(status -> rowPattern.formatted(
                        status.name(),
                        yesNo(status.enabled()),
                        yesNo(status.credentialReady()),
                        yesNo(status.available()),
                        modelCountByProvider.getOrDefault(status.name(), 0)
                ))
                .reduce("%s\n%s"::formatted)
                .orElse("");

        String header = rowPattern.formatted("Provider", "Enabled", "Authenticated", "Available", "Models");
        return StringUtils.isBlank(rows)
                ? "%s\n%s\n%s".formatted(separator, header, separator)
                : "%s\n%s\n%s\n%s\n%s".formatted(separator, header, separator, rows, separator);
    }

    private static String buildModelCountTable(Map<String, List<String>> modelsByProvider) {
        List<Map.Entry<String, List<String>>> entries = modelsByProvider.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(String.CASE_INSENSITIVE_ORDER))
                .toList();

        int providerWidth = max(
                "Provider".length(),
                entries.stream()
                        .map(Map.Entry::getKey)
                        .mapToInt(String::length)
                        .max()
                        .orElse("Provider".length())
        );
        int modelWidth = max(
                "Models".length(),
                entries.stream()
                        .map(entry -> String.valueOf(entry.getValue().size()))
                        .mapToInt(String::length)
                        .max()
                        .orElse("Models".length())
        );

        String rowPattern = "| %%-%ds | %%%ds |".formatted(providerWidth, modelWidth);
        String separator = "+-%s-+-%s-+".formatted(
                "-".repeat(providerWidth),
                "-".repeat(modelWidth)
        );
        String header = rowPattern.formatted("Provider", "Models");

        String rows = entries.stream()
                .map(entry -> rowPattern.formatted(entry.getKey(), entry.getValue().size()))
                .reduce("%s\n%s"::formatted)
                .orElse(rowPattern.formatted("none", 0));

        return "%s\n%s\n%s\n%s\n%s".formatted(separator, header, separator, rows, separator);
    }

    private static String yesNo(boolean value) {
        return value ? "yes" : "no";
    }

    private void warnWithoutStack(String message, Throwable throwable) {
        log.warn("{}: {}", message, ExceptionUtils.getMessage(throwable));
    }

    private static String joinNames(List<String> names) {
        return names.isEmpty() ? "none" : String.join(", ", names);
    }

    private void applyGeneralSettings() {
        RenderMode defaultRenderMode = generalSettingsApplyDispatchCoordinator.apply(
                SystemInfo.isMacOS,
                sendOnEnter -> chatPanel.getInputBar().setSendOnEnter(sendOnEnter),
                chatPanel::setAutoScrollEnabled,
                chatPanel::setRenderMode,
                this::applyMenuBarSetting
        );

        generalSettingsDefaultModeApplyCoordinator.apply(
                defaultRenderMode,
                renderModeState::setDefaultRenderMode
        );

        applyAgentModeSettings();
    }

    private void onReasoningLevelChanged(ReasoningLevel reasoningLevel) {
        if (!chatPanel.isAgentic() && !chatPanel.isConversationRuntimeLoadStaged()) {
            persistCurrentConversationReasoningLevel(reasoningLevel);
        }
    }

    private void applyAgentModeSettings() {
        conversationRuntimeSettingsCoordinator.applyAgentModeSettings(chatPanel::setAgentSystemPromptAppend);
    }

    private void persistCurrentConversationReasoningLevel(ReasoningLevel reasoningLevel) {
        UUID conversationId = conversationState.currentConversationId();
        conversationRuntimeSettingsCoordinator.persistReasoningLevel(conversationId, reasoningLevel)
                .whenComplete((ignored, error) -> handleRuntimeSettingsPersistenceFailure(conversationId, error));
    }

    private void applyMenuBarSetting(boolean enabled) {
        menuBarSettingDispatchCoordinator.apply(
                enabled,
                this::setJMenuBar,
                this::ensureModelsMenuBar,
                topMenusState::modelMenuBar,
                this::ensureThemesMenuReady,
                this::ensureModelsMenuReady,
                this::ensureFontMenuReady,
                this::syncTogglePreviewMenuSelection,
                () -> {
                    revalidate();
                    repaint();
                }
        );
    }

    private void ensureModelsMenuBar() {
        mainMenuBarEnsureApplyFlowCoordinator.ensureAndApply(
                topMenusState.modelMenuBar(),
                () -> mainMenuBarCreateDispatchCoordinator.create(
                        getTitle(),
                        this::newChat,
                        chatPanel::hideModelPopup,
                        this::syncTogglePreviewMenuSelection,
                        this::toggleSidebar,
                        chatPanel::showModelPopupCentered,
                        () -> openChatSearch(null),
                        selected -> renderModeToggleCoordinator.apply(
                                selected,
                                previewMenuState.syncingPreviewMenuSelection(),
                                chatPanel::setRenderMode
                        ),
                        this::ensureThemesMenuReady,
                        this::ensureFontMenuReady,
                        this::ensureModelsMenuReady,
                        this::showAboutDialog
                ),
                this::syncTogglePreviewMenuSelection,
                new MainMenuBarEnsureStateResolver.CurrentState(
                        topMenusState.fileMenu(),
                        topMenusState.viewMenu(),
                        boundMenusState.modelsMenu(),
                        boundMenusState.fontMenu(),
                        boundMenusState.themesMenu(),
                        previewMenuState.togglePreviewMenuItem(),
                        modelMenuState.modelsMenuDirty(),
                        themeMenuState.themesMenuBuilt(),
                        fontMenuState.fontMenuBuilt()
                ),
                topMenusState::setModelMenuBar,
                topMenusState::setFileMenu,
                topMenusState::setViewMenu,
                boundMenusState::setModelsMenu,
                boundMenusState::setFontMenu,
                boundMenusState::setThemesMenu,
                previewMenuState::setTogglePreviewMenuItem,
                modelMenuState::setModelsMenuDirty,
                themeMenuState::setThemesMenuBuilt,
                fontMenuState::setFontMenuBuilt
        );
        chatPanel.installAgentMenu(topMenusState.modelMenuBar(), boundMenusState.modelsMenu());
        installPdfExportMenuItem();
    }

    private void installPdfExportMenuItem() {
        JMenu fileMenu = topMenusState.fileMenu();
        if (fileMenu == null
                || exportPdfMenuItem != null && exportPdfMenuItem.getParent() == fileMenu.getPopupMenu()
        ) {
            return;
        }
        exportPdfMenuItem = fileMenuFactory.addExportPdfItem(
                fileMenu,
                this::exportCurrentConversationToPdf,
                chatPanel::canExportPdf
        );
    }

    private void ensureModelsMenuReady() {
        modelMenuCoordinator.ensureReady(modelMenuContext());
    }

    private void ensureThemesMenuReady() {
        themeMenuCoordinator.ensureReady(themeMenuContext());
    }

    private void ensureFontMenuReady() {
        long currentGeneration = AppearancePanel.fontCatalogGeneration();
        if (appliedFontCatalogGeneration != currentGeneration) {
            fontMenuState.setFontMenuBuilt(false);
        }
        fontMenuCoordinator.ensureReady(fontMenuContext());
        appliedFontCatalogGeneration = currentGeneration;
    }

    private void syncTogglePreviewMenuSelection() {
        renderModeToggleSelectionSyncCoordinator.sync(
                previewMenuState.togglePreviewMenuItem(),
                chatPanel.getRenderMode(),
                previewMenuState::setSyncingPreviewMenuSelection
        );
    }

    private void markModelsMenuDirty() {
        Runnable refresh = () -> modelMenuCoordinator.requestRefresh(modelMenuContext());
        if (SwingUtilities.isEventDispatchThread()) {
            refresh.run();
        } else {
            SwingUtilities.invokeLater(refresh);
        }
    }

    private void onLookAndFeelChanged() {
        if (shutdownState.shutdownInProgress() || !isDisplayable()) {
            return;
        }
        lookAndFeelMenuRefreshCoordinator.refresh(
                ProviderMenuIconRenderer::clearCache,
                this::markModelsMenuDirty,
                boundMenusState.modelsMenu(),
                this::ensureModelsMenuReady,
                boundMenusState.fontMenu(),
                this::ensureFontMenuReady
        );
    }

    private void requestModelSelection(String modelKey) {
        if (chatPanel.isAgentic()) {
            return;
        }
        String selectableModel = chatPanel.resolveUserSelectableModel(modelKey);
        if (selectableModel == null) {
            onSelectedModelChanged();
            return;
        }

        BooleanSupplier prepareSelection = chatPanel.hasConversationMessages()
                ? this::startNewChat
                : this::allowSidebarGuardedAction;
        boolean applied = applyUserModelSelection(
                chatPanel.getSelectedModel(),
                selectableModel,
                prepareSelection,
                chatPanel::setSelectedModel
        );
        if (!applied) {
            onSelectedModelChanged();
        }
    }

    static boolean applyUserModelSelection(
            String currentModel,
            @NonNull String requestedModel,
            @NonNull BooleanSupplier prepareSelection,
            @NonNull Consumer<String> applyModel
    ) {
        if (Objects.equals(currentModel, requestedModel)) {
            return true;
        }
        if (!prepareSelection.getAsBoolean()) {
            return false;
        }
        applyModel.accept(requestedModel);
        return true;
    }

    private void onSelectedModelChanged() {
        modelMenuCoordinator.onSelectedModelChanged(modelMenuContext());
    }

    private void onModelFavoritesChanged() {
        modelMenuCoordinator.onModelFavoritesChanged(modelMenuContext());
    }

    private void onModelCatalogChanged() {
        modelMenuCoordinator.onModelCatalogChanged(modelMenuContext());
    }

    private MainFrameModelMenuCoordinator.ModelMenuContext modelMenuContext() {
        return new MainFrameModelMenuCoordinator.ModelMenuContext(
                boundMenusState,
                menuItemsState,
                modelMenuState,
                chatPanel::getSelectedModel,
                this::requestModelSelection
        );
    }

    private void syncFontMenuSelection() {
        fontMenuCoordinator.syncSelection(fontMenuContext());
    }

    private MainFrameFontMenuCoordinator.FontMenuContext fontMenuContext() {
        return new MainFrameFontMenuCoordinator.FontMenuContext(
                boundMenusState,
                menuItemsState,
                fontMenuState,
                message -> showMessageDialog(this, message, JOptionPane.ERROR_MESSAGE)
        );
    }

    private MainFrameThemeMenuCoordinator.ThemeMenuContext themeMenuContext() {
        return new MainFrameThemeMenuCoordinator.ThemeMenuContext(
                boundMenusState,
                menuItemsState,
                themeMenuState,
                this::markModelsMenuDirty,
                this::syncFontMenuSelection,
                message -> showMessageDialog(this, message, JOptionPane.ERROR_MESSAGE)
        );
    }

    private void onRenderModeChanged(RenderMode mode) {
        renderModeChangeDispatchCoordinator.apply(
                mode,
                this::syncTogglePreviewMenuSelection
        );
        renderModeState.setDefaultRenderMode(mode);
    }

}
