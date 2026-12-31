package com.github.drafael.chat4j.sidebar;

import com.formdev.flatlaf.ui.FlatLineBorder;
import com.github.drafael.chat4j.chat.ui.AgentIcons;
import com.github.drafael.chat4j.persistence.conversation.ConversationPersistenceCoordinator;
import com.github.drafael.chat4j.persistence.conversation.ConversationPersistenceIndeterminateException;
import com.github.drafael.chat4j.persistence.conversation.ConversationPersistencePrerequisiteIndeterminateException;
import com.github.drafael.chat4j.persistence.conversation.ConversationRepository;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import javax.swing.DefaultListModel;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.Timer;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static java.util.Collections.emptyMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SidebarPanelTest {

    @Test
    @DisplayName("Sidebar starts wider and trims rows at the viewport edge")
    void constructor_whenCreated_usesWiderDefaultWidthAndViewportWidthTracking() throws Exception {
        var repo = new DelayedConversationRepo(0, emptyMap());
        var panelRef = new AtomicReference<SidebarPanel>();

        SwingUtilities.invokeAndWait(() -> panelRef.set(newSidebarPanel(repo)));

        SidebarPanel subject = panelRef.get();
        assertThat(subject.getPreferredSize()).isEqualTo(new Dimension(300, 0));
        assertThat(readConversationList(subject).getScrollableTracksViewportWidth()).isTrue();
    }

    @Test
    @DisplayName("Sidebar refresh does not block EDT while repository call is in flight")
    void refresh_whenRepositoryIsSlow_doesNotBlockEdt() throws Exception {
        SwingUtilities.invokeAndWait(JPanel::new);
        Thread.startVirtualThread(() -> {}).join();

        var repo = new DelayedConversationRepo(350, grouped("Today", "Slow conversation"));
        var panelRef = new AtomicReference<SidebarPanel>();

        long started = System.nanoTime();
        SwingUtilities.invokeAndWait(() -> panelRef.set(newSidebarPanel(repo)));
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

        assertThat(elapsedMillis).isLessThan(325);

        SidebarPanel subject = panelRef.get();
        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(subject).contains("Slow conversation"));
    }

    @Test
    @DisplayName("Latest refresh result wins when older refresh completes later")
    void refresh_whenRequestsCompleteOutOfOrder_keepsLatestListContents() throws Exception {
        var repo = new SequencedConversationRepo();
        var panelRef = new AtomicReference<SidebarPanel>();

        SwingUtilities.invokeAndWait(() -> panelRef.set(newSidebarPanel(repo)));
        SidebarPanel subject = panelRef.get();

        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(subject).contains("Initial conversation"));

        SwingUtilities.invokeAndWait(subject::refresh);
        repo.awaitSecondCallStarted();
        SwingUtilities.invokeAndWait(subject::refresh);

        awaitCondition(5, TimeUnit.SECONDS, () -> {
            List<String> titles = conversationTitles(subject);
            return titles.contains("Latest conversation") && !titles.contains("Older conversation");
        });
    }

    @Test
    @DisplayName("Repository date group headers render in repository order")
    void refresh_whenDateGroupsExist_rendersDateGroupHeaders() throws Exception {
        UUID todayId = UUID.randomUUID();
        UUID yesterdayId = UUID.randomUUID();
        Map<String, List<ConversationRepository.ConversationRecord>> grouped = new LinkedHashMap<>();
        grouped.put("Today", List.of(conversation(todayId, "Today chat")));
        grouped.put("Yesterday", List.of(conversation(yesterdayId, "Yesterday chat")));
        var repo = new DelayedConversationRepo(0, grouped);
        var panelRef = new AtomicReference<SidebarPanel>();

        SwingUtilities.invokeAndWait(() -> panelRef.set(newSidebarPanel(repo)));
        SidebarPanel subject = panelRef.get();

        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(subject).contains("Today chat"));

        DefaultListModel<?> model = readListModel(subject);
        assertThat(groupHeaderName(model.get(0))).isEqualTo("Today");
        assertThat(((ConversationItem) model.get(1)).title()).isEqualTo("Today chat");
        assertThat(groupHeaderName(model.get(2))).isEqualTo("Yesterday");
        assertThat(((ConversationItem) model.get(3)).title()).isEqualTo("Yesterday chat");
    }

    @Test
    @DisplayName("Agent conversations show the workspace name and the agent icon without changing the saved title")
    void renderer_agentConversation_showsWorkspaceAndAgentIcon() throws Exception {
        var id = UUID.randomUUID();
        var now = LocalDateTime.now();
        var record = new ConversationRepository.ConversationRecord(
                id,
                "Explain this repo",
                "OpenCode",
                "Agent default",
                false,
                "off",
                true,
                "/projects/naftogaz/",
                false,
                now,
                now,
                "opencode",
                "session"
        );
        var repo = new DelayedConversationRepo(0, grouped("Today", record));
        var panelRef = new AtomicReference<SidebarPanel>();
        SwingUtilities.invokeAndWait(() -> panelRef.set(newSidebarPanel(repo)));
        var subject = panelRef.get();
        try {
            awaitCondition(5, TimeUnit.SECONDS, () -> conversationTitles(subject).contains("Explain this repo"));
            SwingUtilities.invokeAndWait(() -> {
                var model = readListModel(subject);
                int index = findConversationIndex(model, id);
                var list = readConversationList(subject);
                list.setSelectedIndex(index);
                @SuppressWarnings({"rawtypes", "unchecked"})
                var label = (JLabel) ((JList) list).getCellRenderer().getListCellRendererComponent(
                        (JList) list,
                        model.get(index),
                        index,
                        true,
                        false
                );
                assertThat(label.getText()).isEqualTo("naftogaz · Explain this repo");
                assertThat(label.getIcon()).isNotNull().isSameAs(AgentIcons.forAgent("opencode"));
                assertThat(label.getAccessibleContext().getAccessibleName()).contains("OpenCode");
                assertThat(subject.selectedConversationTitle()).contains("Explain this repo");
            });
        } finally {
            SwingUtilities.invokeAndWait(subject::removeNotify);
            SwingUtilities.invokeAndWait(() -> {});
        }
    }

    @Test
    @DisplayName("Selected conversation row is inset from sidebar edges")
    void renderer_whenConversationSelected_usesInsetSelectionPadding() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var repo = new DelayedConversationRepo(0, grouped("Today", conversation(conversationId, "Selected chat")));
        var panelRef = new AtomicReference<SidebarPanel>();

        SwingUtilities.invokeAndWait(() -> panelRef.set(newSidebarPanel(repo)));
        SidebarPanel subject = panelRef.get();

        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(subject).contains("Selected chat"));

        SwingUtilities.invokeAndWait(() -> {
            DefaultListModel<?> model = readListModel(subject);
            JList<?> list = readConversationList(subject);
            int conversationIndex = IntStream.range(0, model.size())
                    .filter(index -> model.get(index) instanceof ConversationItem)
                    .findFirst()
                    .orElseThrow();
            list.setSelectedIndex(conversationIndex);
            @SuppressWarnings({"rawtypes", "unchecked"})
            JLabel label = (JLabel) ((JList) list).getCellRenderer().getListCellRendererComponent(
                    (JList) list,
                    model.get(conversationIndex),
                    conversationIndex,
                    true,
                    false
            );
            assertThat(label.getBorder()).isInstanceOf(EmptyBorder.class);
            assertThat(label.getBorder().getBorderInsets(label)).isEqualTo(new Insets(6, 14, 6, 10));
            assertThat(list.getClientProperty("FlatLaf.style")).isNull();
        });
    }

    @Test
    @DisplayName("Selection handler is notified when installed after an existing selection")
    void setOnConversationSelected_whenRowAlreadySelected_notifiesHandler() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var repo = new DelayedConversationRepo(0, grouped("Today", conversation(conversationId, "Selected chat")));
        var panelRef = new AtomicReference<SidebarPanel>();
        var selectedId = new AtomicReference<UUID>();

        SwingUtilities.invokeAndWait(() -> panelRef.set(newSidebarPanel(repo)));
        SidebarPanel subject = panelRef.get();
        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(subject).contains("Selected chat"));

        SwingUtilities.invokeAndWait(() -> {
            DefaultListModel<?> model = readListModel(subject);
            JList<?> list = readConversationList(subject);
            int conversationIndex = IntStream.range(0, model.size())
                    .filter(index -> model.get(index) instanceof ConversationItem)
                    .findFirst()
                    .orElseThrow();
            list.setSelectedIndex(conversationIndex);
            subject.setOnConversationSelected(selectedId::set);
        });

        assertThat(selectedId.get()).isEqualTo(conversationId);
    }

    @Test
    @DisplayName("Filter field narrows conversation list locally")
    void filterField_whenTextEntered_filtersConversationRows() throws Exception {
        var repo = new DelayedConversationRepo(0, grouped(
                "Today",
                conversation(UUID.randomUUID(), "Alpha plan"),
                conversation(UUID.randomUUID(), "Beta notes")
        ));
        var panelRef = new AtomicReference<SidebarPanel>();

        SwingUtilities.invokeAndWait(() -> panelRef.set(newSidebarPanel(repo)));
        SidebarPanel subject = panelRef.get();

        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(subject).contains("Alpha plan"));
        JTextField filterField = findTextField(subject);
        assertThat(filterField).isNotNull();
        assertThat(filterField.getClientProperty("JTextField.leadingIcon")).isNotNull();
        assertThat(filterField.getClientProperty("JComponent.roundRect")).isNull();
        assertThat(filterField.getClientProperty("JTextField.showClearButton")).isEqualTo(true);
        assertThat(filterField.getBackground()).isEqualTo(UIManager.getColor("TextField.background"));
        assertThat(filterField.getForeground()).isEqualTo(UIManager.getColor("TextField.foreground"));
        assertThat(filterField.getBorder()).isInstanceOf(FlatLineBorder.class);
        Insets borderInsets = filterField.getBorder().getBorderInsets(filterField);
        assertThat(borderInsets).isEqualTo(new Insets(4, 6, 4, 6));
        assertThat(((FlatLineBorder) filterField.getBorder()).getArc()).isEqualTo(10);

        SwingUtilities.invokeAndWait(() -> filterField.setText("beta"));

        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(subject).equals(List.of("Beta notes")));
    }

    @Test
    @DisplayName("Repository favorites group is not rendered twice")
    void refresh_whenRepositoryAlreadyGroupsFavorites_rendersSingleFavoritesSection() throws Exception {
        UUID favoriteId = UUID.randomUUID();
        UUID regularId = UUID.randomUUID();
        Map<String, List<ConversationRepository.ConversationRecord>> grouped = new LinkedHashMap<>();
        grouped.put("Favorites", List.of(conversation(favoriteId, "Favorite chat", true)));
        grouped.put("Today", List.of(conversation(regularId, "Regular chat")));
        var repo = new DelayedConversationRepo(0, grouped);
        var panelRef = new AtomicReference<SidebarPanel>();

        SwingUtilities.invokeAndWait(() -> panelRef.set(newSidebarPanel(repo)));
        SidebarPanel subject = panelRef.get();

        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(subject).contains("Favorite chat"));

        DefaultListModel<?> model = readListModel(subject);
        List<String> headers = Collections.list(model.elements()).stream()
                .filter(entry -> entry.getClass().getSimpleName().equals("GroupHeader"))
                .map(entry -> {
                    try {
                        return groupHeaderName(entry);
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                })
                .toList();

        assertThat(headers).containsExactly("Favorites", "Today");
    }

    @Test
    @DisplayName("Favorite flags do not create synthetic sidebar groups")
    void refresh_whenFavoriteFlagExists_rendersRepositoryGroupsOnly() throws Exception {
        UUID favoriteId = UUID.randomUUID();
        UUID regularId = UUID.randomUUID();
        var repo = new DelayedConversationRepo(0, grouped(
                "Today",
                conversation(favoriteId, "Favorite chat", true),
                conversation(regularId, "Regular chat")
        ));
        var panelRef = new AtomicReference<SidebarPanel>();

        SwingUtilities.invokeAndWait(() -> panelRef.set(newSidebarPanel(repo)));
        SidebarPanel subject = panelRef.get();

        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(subject).contains("Favorite chat"));

        DefaultListModel<?> model = readListModel(subject);
        assertThat(groupHeaderName(model.get(0))).isEqualTo("Today");
        assertThat(((ConversationItem) model.get(1)).title()).isEqualTo("Favorite chat");
        assertThat(((ConversationItem) model.get(2)).title()).isEqualTo("Regular chat");
        assertThat(Collections.frequency(conversationTitles(subject), "Favorite chat")).isEqualTo(1);
    }

    @Test
    @DisplayName("Sidebar keeps filter and settings without workspace action buttons")
    void headerActionButtons_whenClicked_dispatchCallbacks() throws Exception {
        var repo = new DelayedConversationRepo(0, emptyMap());
        var panelRef = new AtomicReference<SidebarPanel>();
        var settingsInvoked = new AtomicInteger();

        SwingUtilities.invokeAndWait(() -> {
            SidebarPanel panel = newSidebarPanel(repo);
            panel.setOnSettings(settingsInvoked::incrementAndGet);
            panelRef.set(panel);
        });

        JButton settingsButton = findButtonByTooltip(panelRef.get(), "Settings");
        assertThat(findButton(panelRef.get(), "Settings")).isNull();
        assertThat(findButton(panelRef.get(), "New chat")).isNull();
        assertThat(findButton(panelRef.get(), "Search")).isNull();
        assertThat(findTextField(panelRef.get())).isNotNull();
        assertThat(settingsButton).isNotNull();
        assertThat(settingsButton.getText()).isEmpty();
        assertThat(settingsButton.getIcon()).isNotNull();
        assertThat(settingsButton.getPreferredSize()).isEqualTo(new Dimension(24, 24));
        assertThat(settingsButton.isContentAreaFilled()).isFalse();

        SwingUtilities.invokeAndWait(settingsButton::doClick);

        assertThat(settingsInvoked).hasValue(1);
    }


    @Test
    @DisplayName("Deleting a conversation notifies deletion callback without starting a new chat")
    void deleteConversation_whenDeletionCallbackConfigured_doesNotInvokeNewChatCallback() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var repo = new DeletableConversationRepo(grouped("Today", conversation(conversationId, "Delete me")));
        var panelRef = new AtomicReference<SidebarPanel>();
        var persistenceCoordinator = new ConversationPersistenceCoordinator(repo);
        var newChatCalls = new AtomicInteger();
        var requestedIds = new AtomicReference<List<UUID>>();
        var settledIds = new AtomicReference<List<UUID>>();
        var deletedIds = new AtomicReference<List<UUID>>();

        SwingUtilities.invokeAndWait(() -> {
            SidebarPanel panel = new SidebarPanel(repo, persistenceCoordinator);
            panel.setOnNewChat(newChatCalls::incrementAndGet);
            panel.setOnConversationsDeleteRequested(requestedIds::set);
            panel.setOnConversationsDeleteSettled(settledIds::set);
            panel.setOnConversationsDeleted(deletedIds::set);
            panelRef.set(panel);
        });

        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(panelRef.get()).contains("Delete me"));

        SwingUtilities.invokeAndWait(() -> invokeDeleteConversation(
                panelRef.get(),
                new ConversationItem(conversationId, "Delete me", "OpenAI", "gpt-4.1", false, LocalDateTime.now())
        ));

        awaitCondition(2, TimeUnit.SECONDS, () -> repo.deletedConversationIds.contains(conversationId));
        awaitCondition(2, TimeUnit.SECONDS, () -> deletedIds.get() != null);
        assertThat(repo.deletedConversationIds).containsExactly(conversationId);
        assertThat(requestedIds.get()).containsExactly(conversationId);
        assertThat(settledIds.get()).containsExactly(conversationId);
        assertThat(deletedIds.get()).containsExactly(conversationId);
        assertThat(newChatCalls).hasValue(0);
        persistenceCoordinator.close();
    }

    @Test
    @DisplayName("Mutation completion does not update sidebar after its lifecycle ends")
    void deleteConversation_whenLifecycleEnds_suppressesCompletionEffects() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var repo = new DelayedConversationRepo(0, grouped("Today", conversation(conversationId, "Delete me")));
        var mutation = new CompletableFuture<Void>();
        ConversationPersistenceCoordinator persistenceCoordinator = mock(ConversationPersistenceCoordinator.class);
        when(persistenceCoordinator.submitDelete(List.of(conversationId))).thenReturn(mutation);
        var panelRef = new AtomicReference<SidebarPanel>();
        var deletedIds = new AtomicReference<List<UUID>>();

        SwingUtilities.invokeAndWait(() -> {
            SidebarPanel panel = new SidebarPanel(repo, persistenceCoordinator);
            panel.setOnConversationsDeleted(deletedIds::set);
            panelRef.set(panel);
        });
        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(panelRef.get()).contains("Delete me"));

        SwingUtilities.invokeAndWait(() -> {
            invokeDeleteConversation(
                    panelRef.get(),
                    new ConversationItem(
                            conversationId,
                            "Delete me",
                            "OpenAI",
                            "gpt-4.1",
                            false,
                            LocalDateTime.now()
                    )
            );
            panelRef.get().setLifecycleCurrent(() -> false);
        });
        mutation.complete(null);
        SwingUtilities.invokeAndWait(() -> {});

        assertThat(deletedIds.get()).isNull();
    }

    @Test
    @DisplayName("Mutation completion is replayed when a temporarily removed sidebar is reattached")
    void deleteConversation_whenTemporarilyRemoved_replaysCompletionAfterAddNotify() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var repo = new DelayedConversationRepo(0, grouped("Today", conversation(conversationId, "Delete me")));
        var mutation = new CompletableFuture<Void>();
        ConversationPersistenceCoordinator persistenceCoordinator = mock(ConversationPersistenceCoordinator.class);
        when(persistenceCoordinator.submitDelete(List.of(conversationId))).thenReturn(mutation);
        var panelRef = new AtomicReference<SidebarPanel>();
        var settledIds = new AtomicReference<List<UUID>>();
        var deletedIds = new AtomicReference<List<UUID>>();

        SwingUtilities.invokeAndWait(() -> {
            SidebarPanel panel = new SidebarPanel(repo, persistenceCoordinator);
            panel.setOnConversationsDeleteSettled(settledIds::set);
            panel.setOnConversationsDeleted(deletedIds::set);
            panelRef.set(panel);
        });
        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(panelRef.get()).contains("Delete me"));

        SwingUtilities.invokeAndWait(() -> {
            invokeDeleteConversation(
                    panelRef.get(),
                    new ConversationItem(
                            conversationId,
                            "Delete me",
                            "OpenAI",
                            "gpt-4.1",
                            false,
                            LocalDateTime.now()
                    )
            );
            panelRef.get().removeNotify();
        });
        mutation.complete(null);
        SwingUtilities.invokeAndWait(() -> {});
        assertThat(settledIds.get()).isNull();
        assertThat(deletedIds.get()).isNull();

        SwingUtilities.invokeAndWait(panelRef.get()::addNotify);

        assertThat(settledIds.get()).containsExactly(conversationId);
        assertThat(deletedIds.get()).containsExactly(conversationId);
        SwingUtilities.invokeAndWait(panelRef.get()::removeNotify);
        SwingUtilities.invokeAndWait(() -> {});
    }

    @Test
    @DisplayName("Reattaching the sidebar replaces refresh work invalidated during temporary removal")
    void addNotify_whenRefreshWasInvalidated_reloadsConversationSnapshot() throws Exception {
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        var repo = new MutableConversationRepo(grouped("Today", conversation(firstId, "First")));
        var panelRef = new AtomicReference<SidebarPanel>();
        SwingUtilities.invokeAndWait(() -> panelRef.set(new SidebarPanel(
                repo,
                mock(ConversationPersistenceCoordinator.class)
        )));
        try {
            awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(panelRef.get()).contains("First"));
            SwingUtilities.invokeAndWait(panelRef.get()::removeNotify);
            repo.grouped = grouped("Today", conversation(secondId, "Second"));

            SwingUtilities.invokeAndWait(panelRef.get()::addNotify);
            awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(panelRef.get()).contains("Second"));

            assertThat(conversationTitles(panelRef.get())).contains("Second").doesNotContain("First");
        } finally {
            SwingUtilities.invokeAndWait(panelRef.get()::removeNotify);
            SwingUtilities.invokeAndWait(() -> {});
        }
    }

    @Test
    @DisplayName("Indeterminate favorite mutation requests reconciliation for its own conversation")
    void handleToggleFavorite_whenMutationIsIndeterminate_requestsTargetedReconciliation() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var repo = new DelayedConversationRepo(0, grouped("Today", conversation(conversationId, "Favorite me")));
        ConversationPersistenceCoordinator persistenceCoordinator = mock(ConversationPersistenceCoordinator.class);
        when(persistenceCoordinator.submitFavorite(conversationId, true)).thenReturn(
                CompletableFuture.failedFuture(new ConversationPersistenceIndeterminateException(
                        new SQLException("read unavailable")
                ))
        );
        var reconciledId = new AtomicReference<UUID>();
        var panelRef = new AtomicReference<SidebarPanel>();
        SwingUtilities.invokeAndWait(() -> {
            SidebarPanel panel = new SidebarPanel(repo, persistenceCoordinator);
            panel.setOnConversationPersistenceIndeterminate(reconciledId::set);
            panelRef.set(panel);
        });
        try {
            awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(panelRef.get()).contains("Favorite me"));

            SwingUtilities.invokeAndWait(() -> invokeToggleFavorite(
                    panelRef.get(),
                    new ConversationItem(
                            conversationId,
                            "Favorite me",
                            "OpenAI",
                            "gpt-4.1",
                            false,
                            LocalDateTime.now()
                    )
            ));
            awaitCondition(2, TimeUnit.SECONDS, () -> conversationId.equals(reconciledId.get()));

            assertThat(reconciledId).hasValue(conversationId);
        } finally {
            SwingUtilities.invokeAndWait(panelRef.get()::removeNotify);
            SwingUtilities.invokeAndWait(() -> {});
        }
    }

    @Test
    @DisplayName("A favorite deferred behind indeterminate persistence keeps its projection and requests reconciliation")
    void handleToggleFavorite_whenPrerequisiteIsIndeterminate_keepsProjectionUntilReconciliation() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var repo = new DelayedConversationRepo(0, grouped("Today", conversation(conversationId, "Favorite me")));
        ConversationPersistenceCoordinator persistenceCoordinator = mock(ConversationPersistenceCoordinator.class);
        when(persistenceCoordinator.submitFavorite(conversationId, true)).thenReturn(
                CompletableFuture.failedFuture(new ConversationPersistencePrerequisiteIndeterminateException(
                        new SQLException("prior outcome unavailable")
                ))
        );
        when(persistenceCoordinator.hasIndeterminateMutation(conversationId)).thenReturn(true);
        var reconciledId = new AtomicReference<UUID>();
        var panelRef = new AtomicReference<SidebarPanel>();
        SwingUtilities.invokeAndWait(() -> {
            SidebarPanel panel = new SidebarPanel(repo, persistenceCoordinator);
            panel.setOnConversationPersistenceIndeterminate(reconciledId::set);
            panelRef.set(panel);
        });
        var conversation = new ConversationItem(
                conversationId,
                "Favorite me",
                "OpenAI",
                "gpt-4.1",
                false,
                LocalDateTime.now()
        );
        try {
            awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(panelRef.get()).contains("Favorite me"));

            SwingUtilities.invokeAndWait(() -> invokeToggleFavorite(panelRef.get(), conversation));
            awaitCondition(2, TimeUnit.SECONDS, () -> conversationId.equals(reconciledId.get()));

            assertThat(pendingFavoriteValues(panelRef.get())).containsKey(conversationId);
        } finally {
            SwingUtilities.invokeAndWait(panelRef.get()::removeNotify);
            SwingUtilities.invokeAndWait(() -> {});
        }
    }

    @Test
    @DisplayName("An older refresh cannot discard a favorite awaiting reconciliation")
    void refresh_whenFavoriteReconciliationIsPending_preservesProjectionUntilSettlement() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var repo = new BlockingFavoriteRefreshRepo(conversationId);
        ConversationPersistenceCoordinator persistenceCoordinator = mock(ConversationPersistenceCoordinator.class);
        when(persistenceCoordinator.submitFavorite(conversationId, true)).thenReturn(
                CompletableFuture.failedFuture(new ConversationPersistencePrerequisiteIndeterminateException(
                        new SQLException("prior outcome unavailable")
                ))
        );
        when(persistenceCoordinator.hasIndeterminateMutation(conversationId)).thenReturn(true);
        var panelRef = new AtomicReference<SidebarPanel>();
        SwingUtilities.invokeAndWait(() -> panelRef.set(new SidebarPanel(repo, persistenceCoordinator)));
        var conversation = new ConversationItem(
                conversationId,
                "Toggle me",
                "OpenAI",
                "gpt-4.1",
                false,
                LocalDateTime.now()
        );
        try {
            awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(panelRef.get()).contains("Toggle me"));
            SwingUtilities.invokeAndWait(panelRef.get()::refresh);
            repo.awaitRefreshStarted();

            SwingUtilities.invokeAndWait(() -> invokeToggleFavorite(panelRef.get(), conversation));
            SwingUtilities.invokeAndWait(() -> {});
            repo.releaseRefresh();
            awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(panelRef.get()).contains("Refreshed"));

            assertThat(pendingFavoriteValues(panelRef.get())).containsKey(conversationId);
            SwingUtilities.invokeAndWait(() -> panelRef.get().settlePendingFavoriteReconciliation(conversationId));
            awaitCondition(2, TimeUnit.SECONDS, () -> !pendingFavoriteValues(panelRef.get()).containsKey(conversationId));
        } finally {
            repo.releaseRefresh();
            SwingUtilities.invokeAndWait(panelRef.get()::removeNotify);
            SwingUtilities.invokeAndWait(() -> {});
        }
    }

    @Test
    @DisplayName("Rapid favorite toggles preserve the latest desired state before refresh")
    void handleToggleFavorite_whenClickedTwiceBeforeSettlement_submitsOppositeDesiredValues() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var repo = new DelayedConversationRepo(0, grouped("Today", conversation(conversationId, "Toggle me")));
        ConversationPersistenceCoordinator persistenceCoordinator = mock(ConversationPersistenceCoordinator.class);
        var favorite = new CompletableFuture<Void>();
        var unfavorite = new CompletableFuture<Void>();
        when(persistenceCoordinator.submitFavorite(conversationId, true)).thenReturn(favorite);
        when(persistenceCoordinator.submitFavorite(conversationId, false)).thenReturn(unfavorite);
        var panelRef = new AtomicReference<SidebarPanel>();
        SwingUtilities.invokeAndWait(() -> panelRef.set(new SidebarPanel(repo, persistenceCoordinator)));
        var conversation = new ConversationItem(
                conversationId,
                "Toggle me",
                "OpenAI",
                "gpt-4.1",
                false,
                LocalDateTime.now()
        );
        try {
            awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(panelRef.get()).contains("Toggle me"));

            SwingUtilities.invokeAndWait(() -> {
                invokeToggleFavorite(panelRef.get(), conversation);
                invokeToggleFavorite(panelRef.get(), conversation);
            });

            verify(persistenceCoordinator).submitFavorite(conversationId, true);
            verify(persistenceCoordinator).submitFavorite(conversationId, false);
            favorite.complete(null);
            unfavorite.complete(null);
            SwingUtilities.invokeAndWait(() -> {});
        } finally {
            favorite.complete(null);
            unfavorite.complete(null);
            SwingUtilities.invokeAndWait(panelRef.get()::removeNotify);
            SwingUtilities.invokeAndWait(() -> {});
        }
    }

    @Test
    @DisplayName("A successful favorite remains projected until its refreshed snapshot arrives")
    void handleToggleFavorite_whenSuccessRefreshIsPending_usesPersistedProjectionForNextToggle() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var repo = new BlockingFavoriteRefreshRepo(conversationId);
        ConversationPersistenceCoordinator persistenceCoordinator = mock(ConversationPersistenceCoordinator.class);
        var favorite = new CompletableFuture<Void>();
        var unfavorite = new CompletableFuture<Void>();
        when(persistenceCoordinator.submitFavorite(conversationId, true)).thenReturn(favorite);
        when(persistenceCoordinator.submitFavorite(conversationId, false)).thenReturn(unfavorite);
        var panelRef = new AtomicReference<SidebarPanel>();
        SwingUtilities.invokeAndWait(() -> panelRef.set(new SidebarPanel(repo, persistenceCoordinator)));
        var conversation = new ConversationItem(
                conversationId,
                "Toggle me",
                "OpenAI",
                "gpt-4.1",
                false,
                LocalDateTime.now()
        );
        try {
            awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(panelRef.get()).contains("Toggle me"));
            SwingUtilities.invokeAndWait(() -> invokeToggleFavorite(panelRef.get(), conversation));
            favorite.complete(null);
            repo.awaitRefreshStarted();
            SwingUtilities.invokeAndWait(() -> {});

            SwingUtilities.invokeAndWait(() -> invokeToggleFavorite(panelRef.get(), conversation));

            verify(persistenceCoordinator).submitFavorite(conversationId, false);
        } finally {
            repo.releaseRefresh();
            favorite.complete(null);
            unfavorite.complete(null);
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(panelRef.get()::removeNotify);
            SwingUtilities.invokeAndWait(() -> {});
        }
    }

    @Test
    @DisplayName("Deleting a conversation removes its pending favorite projection")
    void deleteConversation_whenFavoriteRefreshIsPending_clearsFavoriteProjection() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var repo = new BlockingFavoriteRefreshRepo(conversationId);
        ConversationPersistenceCoordinator persistenceCoordinator = mock(ConversationPersistenceCoordinator.class);
        var favorite = new CompletableFuture<Void>();
        var deletion = new CompletableFuture<Void>();
        when(persistenceCoordinator.submitFavorite(conversationId, true)).thenReturn(favorite);
        when(persistenceCoordinator.submitDelete(List.of(conversationId))).thenReturn(deletion);
        var panelRef = new AtomicReference<SidebarPanel>();
        SwingUtilities.invokeAndWait(() -> panelRef.set(new SidebarPanel(repo, persistenceCoordinator)));
        var conversation = new ConversationItem(
                conversationId,
                "Toggle me",
                "OpenAI",
                "gpt-4.1",
                false,
                LocalDateTime.now()
        );
        try {
            awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(panelRef.get()).contains("Toggle me"));
            SwingUtilities.invokeAndWait(() -> invokeToggleFavorite(panelRef.get(), conversation));
            favorite.complete(null);
            repo.awaitRefreshStarted();
            SwingUtilities.invokeAndWait(() -> invokeDeleteConversation(panelRef.get(), conversation));
            deletion.complete(null);
            SwingUtilities.invokeAndWait(() -> {});

            assertThat(pendingFavoriteValues(panelRef.get())).doesNotContainKey(conversationId);
        } finally {
            repo.releaseRefresh();
            favorite.complete(null);
            deletion.complete(null);
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(panelRef.get()::removeNotify);
            SwingUtilities.invokeAndWait(() -> {});
        }
    }

    @Test
    @DisplayName("An older favorite completion cannot remove a newer equal-valued intent")
    void handleToggleFavorite_whenDesiredValueRepeats_preservesLatestIntentIdentity() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var repo = new DelayedConversationRepo(0, grouped("Today", conversation(conversationId, "Toggle me")));
        ConversationPersistenceCoordinator persistenceCoordinator = mock(ConversationPersistenceCoordinator.class);
        var firstFavorite = new CompletableFuture<Void>();
        var unfavorite = new CompletableFuture<Void>();
        var latestFavorite = new CompletableFuture<Void>();
        var latestUnfavorite = new CompletableFuture<Void>();
        when(persistenceCoordinator.submitFavorite(conversationId, true))
                .thenReturn(firstFavorite, latestFavorite);
        when(persistenceCoordinator.submitFavorite(conversationId, false))
                .thenReturn(unfavorite, latestUnfavorite);
        var panelRef = new AtomicReference<SidebarPanel>();
        SwingUtilities.invokeAndWait(() -> panelRef.set(new SidebarPanel(repo, persistenceCoordinator)));
        var conversation = new ConversationItem(
                conversationId,
                "Toggle me",
                "OpenAI",
                "gpt-4.1",
                false,
                LocalDateTime.now()
        );
        try {
            awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(panelRef.get()).contains("Toggle me"));
            SwingUtilities.invokeAndWait(() -> {
                invokeToggleFavorite(panelRef.get(), conversation);
                invokeToggleFavorite(panelRef.get(), conversation);
                invokeToggleFavorite(panelRef.get(), conversation);
            });
            Object latestIntent = pendingFavoriteValues(panelRef.get()).get(conversationId);

            firstFavorite.complete(null);
            SwingUtilities.invokeAndWait(() -> {});
            assertThat(pendingFavoriteValues(panelRef.get()).get(conversationId)).isSameAs(latestIntent);
            SwingUtilities.invokeAndWait(() -> invokeToggleFavorite(panelRef.get(), conversation));

            verify(persistenceCoordinator, times(2)).submitFavorite(conversationId, true);
            verify(persistenceCoordinator, times(2)).submitFavorite(conversationId, false);
        } finally {
            firstFavorite.complete(null);
            unfavorite.complete(null);
            latestFavorite.complete(null);
            latestUnfavorite.complete(null);
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(panelRef.get()::removeNotify);
            SwingUtilities.invokeAndWait(() -> {});
        }
    }

    @Test
    @DisplayName("A stale favorite completion cannot recreate a projection cleared by deletion")
    void handleToggleFavorite_whenProjectionWasRemoved_doesNotReinsertStaleIntent() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var repo = new DelayedConversationRepo(0, grouped("Today", conversation(conversationId, "Toggle me")));
        ConversationPersistenceCoordinator persistenceCoordinator = mock(ConversationPersistenceCoordinator.class);
        var firstFavorite = new CompletableFuture<Void>();
        var unfavorite = new CompletableFuture<Void>();
        var latestFavorite = new CompletableFuture<Void>();
        var postRemovalFavorite = new CompletableFuture<Void>();
        when(persistenceCoordinator.submitFavorite(conversationId, true))
                .thenReturn(firstFavorite, latestFavorite, postRemovalFavorite);
        when(persistenceCoordinator.submitFavorite(conversationId, false)).thenReturn(unfavorite);
        var panelRef = new AtomicReference<SidebarPanel>();
        SwingUtilities.invokeAndWait(() -> panelRef.set(new SidebarPanel(repo, persistenceCoordinator)));
        var conversation = new ConversationItem(
                conversationId,
                "Toggle me",
                "OpenAI",
                "gpt-4.1",
                false,
                LocalDateTime.now()
        );
        try {
            awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(panelRef.get()).contains("Toggle me"));
            SwingUtilities.invokeAndWait(() -> {
                invokeToggleFavorite(panelRef.get(), conversation);
                invokeToggleFavorite(panelRef.get(), conversation);
                invokeToggleFavorite(panelRef.get(), conversation);
                panelRef.get().removeConversationProjections(List.of(conversationId));
            });

            firstFavorite.complete(null);
            SwingUtilities.invokeAndWait(() -> {});
            assertThat(pendingFavoriteValues(panelRef.get())).doesNotContainKey(conversationId);
            SwingUtilities.invokeAndWait(() -> invokeToggleFavorite(panelRef.get(), conversation));

            verify(persistenceCoordinator, times(3)).submitFavorite(conversationId, true);
            verify(persistenceCoordinator).submitFavorite(conversationId, false);
        } finally {
            firstFavorite.complete(null);
            unfavorite.complete(null);
            latestFavorite.complete(null);
            postRemovalFavorite.complete(null);
            SwingUtilities.invokeAndWait(() -> {});
            SwingUtilities.invokeAndWait(panelRef.get()::removeNotify);
            SwingUtilities.invokeAndWait(() -> {});
        }
    }

    @Test
    @DisplayName("Streaming updates while removed preserve state without restarting the animation timer")
    void setConversationStreaming_whenRemoved_rearmsTimerOnlyAfterAddNotify() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var panelRef = new AtomicReference<SidebarPanel>();
        SwingUtilities.invokeAndWait(() -> panelRef.set(newSidebarPanel(
                new DelayedConversationRepo(0, grouped("Today", conversation(conversationId, "Streaming")))
        )));
        SidebarPanel subject = panelRef.get();
        Timer timer = readLoadingIconTimer(subject);
        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(subject).contains("Streaming"));

        SwingUtilities.invokeAndWait(() -> {
            subject.removeNotify();
            subject.setConversationStreaming(conversationId, true);
        });
        var timerRunning = new AtomicReference<Boolean>();
        SwingUtilities.invokeAndWait(() -> timerRunning.set(timer.isRunning()));
        assertThat(timerRunning).hasValue(false);

        SwingUtilities.invokeAndWait(subject::addNotify);
        SwingUtilities.invokeAndWait(() -> timerRunning.set(timer.isRunning()));
        assertThat(timerRunning).hasValue(true);
        SwingUtilities.invokeAndWait(subject::removeNotify);
        SwingUtilities.invokeAndWait(() -> {});
    }

    @Test
    @DisplayName("Refresh keeps the restored selected row visible after sidebar reordering")
    void refresh_whenSelectedConversationMoves_keepsSelectedRowVisible() throws Exception {
        UUID selectedId = UUID.randomUUID();
        List<ConversationRepository.ConversationRecord> initialRecords = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            initialRecords.add(conversation(UUID.randomUUID(), "Chat " + i));
        }
        initialRecords.add(conversation(selectedId, "Streaming LM Studio chat"));

        List<ConversationRepository.ConversationRecord> reorderedRecords = new ArrayList<>();
        reorderedRecords.add(conversation(selectedId, "Streaming LM Studio chat"));
        reorderedRecords.addAll(initialRecords.stream()
                .filter(record -> !record.id().equals(selectedId))
                .toList());

        var repo = new MutableConversationRepo(grouped("Today", initialRecords.toArray(ConversationRepository.ConversationRecord[]::new)));
        var panelRef = new AtomicReference<SidebarPanel>();

        SwingUtilities.invokeAndWait(() -> panelRef.set(newSidebarPanel(repo)));
        SidebarPanel subject = panelRef.get();
        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(subject).contains("Streaming LM Studio chat"));

        SwingUtilities.invokeAndWait(() -> {
            subject.setSize(300, 140);
            subject.doLayout();
            JList<?> list = readConversationList(subject);
            list.setFixedCellHeight(24);
            list.setSize(300, list.getPreferredSize().height);
            JScrollPane scrollPane = (JScrollPane) SwingUtilities.getAncestorOfClass(
                    JScrollPane.class,
                    list
            );
            scrollPane.setSize(300, 140);
            scrollPane.getViewport().setExtentSize(new Dimension(300, 140));
            scrollPane.getViewport().setViewPosition(new Point(0, Math.max(0, list.getHeight() - 140)));
            scrollPane.doLayout();
            subject.selectConversation(selectedId);
        });
        assertThat(selectedConversationIsVisible(subject)).isTrue();

        repo.grouped = grouped("Today", reorderedRecords.toArray(ConversationRepository.ConversationRecord[]::new));
        SwingUtilities.invokeAndWait(subject::refresh);

        awaitCondition(2, TimeUnit.SECONDS, () -> selectedConversationIsVisible(subject));
    }

    @Test
    @DisplayName("Selecting a conversation expands its collapsed group and restores selection")
    void selectConversation_whenGroupIsCollapsed_expandsAndSelectsConversation() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var repo = new DelayedConversationRepo(
                0,
                grouped("Today", conversation(conversationId, "Collapsed conversation"))
        );
        var panelRef = new AtomicReference<SidebarPanel>();
        SwingUtilities.invokeAndWait(() -> panelRef.set(newSidebarPanel(repo)));
        SidebarPanel subject = panelRef.get();
        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(subject).contains("Collapsed conversation"));

        SwingUtilities.invokeAndWait(() -> {
            readCollapsedGroups(subject).add("Today");
            subject.refresh();
        });
        awaitCondition(2, TimeUnit.SECONDS, () -> !conversationTitles(subject).contains("Collapsed conversation"));
        SwingUtilities.invokeAndWait(() -> subject.selectConversation(conversationId));

        assertThat(selectedConversationId(subject)).isEqualTo(conversationId);
        assertThat(conversationTitles(subject)).contains("Collapsed conversation");
    }

    @Test
    @DisplayName("Blocked conversation selection restores the displayed conversation selection")
    void selectionChanged_whenGuardBlocksSelection_restoresPreviousSelection() throws Exception {
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        var repo = new DelayedConversationRepo(0, grouped(
                "Today",
                conversation(firstId, "Current conversation"),
                conversation(secondId, "Blocked conversation")
        ));
        var panelRef = new AtomicReference<SidebarPanel>();
        var selectedCalls = new AtomicInteger();

        SwingUtilities.invokeAndWait(() -> {
            SidebarPanel panel = newSidebarPanel(repo);
            panel.setOnConversationSelected(id -> selectedCalls.incrementAndGet());
            panelRef.set(panel);
        });
        SidebarPanel subject = panelRef.get();
        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(subject).contains("Blocked conversation"));

        SwingUtilities.invokeAndWait(() -> {
            subject.selectConversation(firstId);
            subject.setGuardedConversationActionAllowed(id -> !secondId.equals(id));
            readConversationList(subject).setSelectedIndex(conversationIndex(subject, secondId));
        });

        assertThat(selectedConversationId(subject)).isEqualTo(firstId);
        assertThat(selectedCalls).hasValue(0);
    }

    @Test
    @DisplayName("Streaming state swaps the provider icon for a loading icon and restores it afterwards")
    void setConversationStreaming_whenStateChanges_swapsConversationIcon() throws Exception {
        UUID conversationId = UUID.randomUUID();
        var repo = new DelayedConversationRepo(0, grouped("Today", conversation(conversationId, "Streaming conversation")));
        var panelRef = new AtomicReference<SidebarPanel>();

        SwingUtilities.invokeAndWait(() -> panelRef.set(newSidebarPanel(repo)));
        SidebarPanel subject = panelRef.get();

        awaitCondition(2, TimeUnit.SECONDS, () -> conversationTitles(subject).contains("Streaming conversation"));

        Icon providerIcon = readConversationIcon(subject, conversationId);
        assertThat(providerIcon).isNotNull();

        SwingUtilities.invokeAndWait(() -> subject.setConversationStreaming(conversationId, true));
        Icon loadingIcon = readConversationIcon(subject, conversationId);

        assertThat(loadingIcon).isNotNull();
        assertThat(loadingIcon.getClass().getName()).contains("LoadingIcon");
        assertThat(loadingIcon).isNotSameAs(providerIcon);

        SwingUtilities.invokeAndWait(() -> subject.setConversationStreaming(conversationId, false));
        Icon restoredIcon = readConversationIcon(subject, conversationId);

        assertThat(restoredIcon).isSameAs(providerIcon);
    }

    private UUID selectedConversationId(SidebarPanel panel) throws Exception {
        var idRef = new AtomicReference<UUID>();
        SwingUtilities.invokeAndWait(() -> {
            Object selected = readConversationList(panel).getSelectedValue();
            if (selected instanceof ConversationItem conversation) {
                idRef.set(conversation.id());
            }
        });
        return idRef.get();
    }

    private int conversationIndex(SidebarPanel panel, UUID conversationId) {
        DefaultListModel<?> model = readListModel(panel);
        return IntStream.range(0, model.size())
                .filter(index -> model.get(index) instanceof ConversationItem conversation && conversation.id().equals(conversationId))
                .findFirst()
                .orElseThrow();
    }

    private List<String> conversationTitles(SidebarPanel panel) throws Exception {
        var titlesRef = new AtomicReference<List<String>>();
        SwingUtilities.invokeAndWait(() -> {
            DefaultListModel<?> model = readListModel(panel);
            List<String> titles = Collections.list(model.elements()).stream()
                    .filter(ConversationItem.class::isInstance)
                    .map(ConversationItem.class::cast)
                    .map(ConversationItem::title)
                    .toList();
            titlesRef.set(titles);
        });
        return titlesRef.get();
    }

    private JTextField findTextField(Container container) {
        for (Component component : container.getComponents()) {
            if (component instanceof JTextField textField) {
                return textField;
            }
            if (component instanceof Container childContainer) {
                JTextField textField = findTextField(childContainer);
                if (textField != null) {
                    return textField;
                }
            }
        }
        return null;
    }

    private JButton findButton(Container container, String text) {
        for (Component component : container.getComponents()) {
            if (component instanceof JButton button && text.equals(button.getText())) {
                return button;
            }
            if (component instanceof Container childContainer) {
                JButton button = findButton(childContainer, text);
                if (button != null) {
                    return button;
                }
            }
        }
        return null;
    }

    private JButton findButtonByTooltip(Container container, String tooltip) {
        for (Component component : container.getComponents()) {
            if (component instanceof JButton button && tooltip.equals(button.getToolTipText())) {
                return button;
            }
            if (component instanceof Container childContainer) {
                JButton button = findButtonByTooltip(childContainer, tooltip);
                if (button != null) {
                    return button;
                }
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private Set<String> readCollapsedGroups(SidebarPanel panel) {
        try {
            Field field = SidebarPanel.class.getDeclaredField("collapsedGroups");
            field.setAccessible(true);
            return (Set<String>) field.get(panel);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static SidebarPanel newSidebarPanel(ConversationRepository repository) {
        return new SidebarPanel(repository, mock(ConversationPersistenceCoordinator.class));
    }

    private Icon readConversationIcon(SidebarPanel panel, UUID conversationId) throws Exception {
        var iconRef = new AtomicReference<Icon>();
        SwingUtilities.invokeAndWait(() -> {
            DefaultListModel<?> model = readListModel(panel);
            JList<?> list = readConversationList(panel);
            int conversationIndex = findConversationIndex(model, conversationId);
            Object value = model.get(conversationIndex);
            @SuppressWarnings({"rawtypes", "unchecked"})
            JLabel label = (JLabel) ((JList) list).getCellRenderer().getListCellRendererComponent(
                    (JList) list,
                    value,
                    conversationIndex,
                    false,
                    false
            );
            iconRef.set(label.getIcon());
        });
        return iconRef.get();
    }

    private boolean selectedConversationIsVisible(SidebarPanel panel) throws Exception {
        var visibleRef = new AtomicReference<Boolean>();
        SwingUtilities.invokeAndWait(() -> {
            JList<?> list = readConversationList(panel);
            int selectedIndex = list.getSelectedIndex();
            Rectangle selectedBounds = selectedIndex < 0 ? null : list.getCellBounds(selectedIndex, selectedIndex);
            JScrollPane scrollPane = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, list);
            Rectangle visibleRect = scrollPane.getViewport().getViewRect();
            visibleRef.set(selectedBounds != null && visibleRect.intersects(selectedBounds));
        });
        return visibleRef.get();
    }

    private int findConversationIndex(DefaultListModel<?> model, UUID conversationId) {
        return IntStream.range(0, model.size())
                .filter(index -> model.get(index) instanceof ConversationItem conversation
                        && conversation.id().equals(conversationId))
                .findFirst()
                .orElseThrow();
    }

    private void invokeDeleteConversation(SidebarPanel panel, ConversationItem conversation) {
        invokeConversationAction(panel, "deleteConversation", conversation);
    }

    private void invokeToggleFavorite(SidebarPanel panel, ConversationItem conversation) {
        invokeConversationAction(panel, "handleToggleFavorite", conversation);
    }

    private void invokeConversationAction(SidebarPanel panel, String methodName, ConversationItem conversation) {
        try {
            Method method = SidebarPanel.class.getDeclaredMethod(methodName, ConversationItem.class);
            method.setAccessible(true);
            method.invoke(panel, conversation);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private Timer readLoadingIconTimer(SidebarPanel panel) {
        try {
            Field field = SidebarPanel.class.getDeclaredField("loadingIconTimer");
            field.setAccessible(true);
            return (Timer) field.get(panel);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private DefaultListModel<?> readListModel(SidebarPanel panel) {
        try {
            Field field = SidebarPanel.class.getDeclaredField("listModel");
            field.setAccessible(true);
            return (DefaultListModel<?>) field.get(panel);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private JList<?> readConversationList(SidebarPanel panel) {
        try {
            Field field = SidebarPanel.class.getDeclaredField("conversationList");
            field.setAccessible(true);
            return (JList<?>) field.get(panel);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Map<String, List<ConversationRepository.ConversationRecord>> grouped(String groupName, String title) {
        return grouped(groupName, conversation(UUID.randomUUID(), title));
    }

    private static Map<String, List<ConversationRepository.ConversationRecord>> grouped(
            String groupName,
            ConversationRepository.ConversationRecord... records
    ) {
        return Map.of(groupName, List.of(records));
    }

    private static ConversationRepository.ConversationRecord conversation(UUID id, String title) {
        return conversation(id, title, false);
    }

    private static ConversationRepository.ConversationRecord conversation(UUID id, String title, boolean favorite) {
        return new ConversationRepository.ConversationRecord(
                id,
                title,
                "OpenAI",
                "gpt-4.1",
                favorite,
                "off",
                false,
                null,
                false,
                LocalDateTime.now(),
                LocalDateTime.now()
        );
    }

    @SuppressWarnings("unchecked")
    private static Map<UUID, ?> pendingFavoriteValues(SidebarPanel panel) throws Exception {
        var value = new AtomicReference<Map<UUID, ?>>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                Field field = SidebarPanel.class.getDeclaredField("pendingFavoriteValues");
                field.setAccessible(true);
                value.set(Map.copyOf((Map<UUID, ?>) field.get(panel)));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        return value.get();
    }

    private static String groupHeaderName(Object entry) throws Exception {
        Field field = entry.getClass().getDeclaredField("name");
        field.setAccessible(true);
        return (String) field.get(entry);
    }

    private static void awaitCondition(long timeout, TimeUnit unit, CheckedBooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + unit.toNanos(timeout);
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(15);
        }

        assertThat(condition.getAsBoolean()).isTrue();
    }

    @FunctionalInterface
    private interface CheckedBooleanSupplier {
        boolean getAsBoolean() throws Exception;
    }

    private static class DelayedConversationRepo extends ConversationRepository {

        private final long delayMillis;
        private final Map<String, List<ConversationRepository.ConversationRecord>> grouped;

        private DelayedConversationRepo(long delayMillis, Map<String, List<ConversationRepository.ConversationRecord>> grouped) {
            super(null);
            this.delayMillis = delayMillis;
            this.grouped = grouped;
        }

        @Override
        public Map<String, List<ConversationRepository.ConversationRecord>> findAllGroupedByDate() {
            sleep(delayMillis);
            return grouped;
        }
    }

    private static class BlockingFavoriteRefreshRepo extends ConversationRepository {
        private final UUID conversationId;
        private final AtomicInteger calls = new AtomicInteger();
        private final CountDownLatch refreshStarted = new CountDownLatch(1);
        private final CountDownLatch releaseRefresh = new CountDownLatch(1);

        private BlockingFavoriteRefreshRepo(UUID conversationId) {
            super(null);
            this.conversationId = conversationId;
        }

        @Override
        public Map<String, List<ConversationRepository.ConversationRecord>> findAllGroupedByDate() {
            int call = calls.incrementAndGet();
            if (call > 1) {
                refreshStarted.countDown();
                awaitLatch(releaseRefresh, 2, TimeUnit.SECONDS);
            }
            String title = call > 1 ? "Refreshed" : "Toggle me";
            return grouped("Today", conversation(conversationId, title));
        }

        private void awaitRefreshStarted() {
            awaitLatch(refreshStarted, 2, TimeUnit.SECONDS);
        }

        private void releaseRefresh() {
            releaseRefresh.countDown();
        }
    }

    private static class MutableConversationRepo extends ConversationRepository {

        private Map<String, List<ConversationRepository.ConversationRecord>> grouped;

        private MutableConversationRepo(Map<String, List<ConversationRepository.ConversationRecord>> grouped) {
            super(null);
            this.grouped = grouped;
        }

        @Override
        public Map<String, List<ConversationRepository.ConversationRecord>> findAllGroupedByDate() {
            return grouped;
        }
    }

    private static class DeletableConversationRepo extends DelayedConversationRepo {

        private final List<UUID> deletedConversationIds = new ArrayList<>();

        private DeletableConversationRepo(Map<String, List<ConversationRepository.ConversationRecord>> grouped) {
            super(0, grouped);
        }

        @Override
        public void deleteConversations(List<UUID> ids) {
            deletedConversationIds.addAll(ids);
        }
    }

    private static class SequencedConversationRepo extends ConversationRepository {

        private final AtomicInteger calls = new AtomicInteger();
        private final CountDownLatch secondCallStarted = new CountDownLatch(1);
        private final CountDownLatch releaseSecondCall = new CountDownLatch(1);

        private SequencedConversationRepo() {
            super(null);
        }

        private void awaitSecondCallStarted() {
            awaitLatch(secondCallStarted, 2, TimeUnit.SECONDS);
        }

        @Override
        public Map<String, List<ConversationRepository.ConversationRecord>> findAllGroupedByDate() {
            int call = calls.incrementAndGet();
            return switch (call) {
                case 1 -> grouped("Today", "Initial conversation");
                case 2 -> {
                    secondCallStarted.countDown();
                    awaitLatch(releaseSecondCall, 2, TimeUnit.SECONDS);
                    yield grouped("Today", "Older conversation");
                }
                case 3 -> {
                    awaitLatch(secondCallStarted, 2, TimeUnit.SECONDS);
                    releaseSecondCall.countDown();
                    yield grouped("Today", "Latest conversation");
                }
                default -> grouped("Today", "Latest conversation");
            };
        }
    }

    private static void awaitLatch(CountDownLatch latch, long timeout, TimeUnit unit) {
        try {
            if (latch.await(timeout, unit)) {
                return;
            }
            throw new IllegalStateException("Timed out waiting for latch");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }

    private static void sleep(long delayMillis) {
        try {
            Thread.sleep(delayMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(e);
        }
    }
}
