package com.github.drafael.chat4j.persistence.db;

import com.github.drafael.chat4j.persistence.StoragePaths;
import com.github.drafael.chat4j.persistence.conversation.ConversationRepository;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConversationAgentSessionMigrationTest {

    @ParameterizedTest
    @EnumSource(StorageBackend.class)
    @DisplayName("Upgrading chat and legacy agent history preserves workspaces without assigning an external agent")
    void migrate_whenV7ContainsHistory_preservesChatAndLegacyAgent(StorageBackend backend, @TempDir Path tempDir)
            throws Exception {
        var paths = StoragePaths.ofConfigHome(tempDir);
        Files.createDirectories(paths.databaseDirectory());
        var dataSource = PersistenceDataSourceFactory.create(paths, backend);
        var dialect = SqlDialects.forBackend(backend);
        Flyway.configure()
                .dataSource(dataSource)
                .locations(dialect.migrationLocation())
                .target("7")
                .load()
                .migrate();
        UUID chatId = UUID.randomUUID();
        UUID legacyId = UUID.randomUUID();
        String missingRoot = tempDir.resolve("missing-workspace").toString();
        try (var connection = dataSource.getConnection();
             var conversations = connection.prepareStatement(
                     """
                     INSERT INTO conversations (id, title, agent_mode_enabled, agent_project_root)
                     VALUES (?, 'Chat', FALSE, NULL), (?, 'Legacy', TRUE, ?)
                     """
             );
             var messages = connection.prepareStatement(
                     """
                     INSERT INTO messages (id, conversation_id, role, content, created_at, ordinal)
                     VALUES (?, ?, 'USER', 'ordinary chat', 1000, 1), (?, ?, 'USER', 'legacy agent', 2000, 1)
                     """
             )) {
            dialect.bindUuid(conversations, 1, chatId);
            dialect.bindUuid(conversations, 2, legacyId);
            conversations.setString(3, missingRoot);
            conversations.executeUpdate();
            dialect.bindUuid(messages, 1, UUID.randomUUID());
            dialect.bindUuid(messages, 2, chatId);
            dialect.bindUuid(messages, 3, UUID.randomUUID());
            dialect.bindUuid(messages, 4, legacyId);
            messages.executeUpdate();
        }

        new DatabaseBootstrap(paths, dataSource, dialect).init();

        var subject = new ConversationRepository(dataSource, paths.attachmentsDirectory(), dialect);
        var chat = subject.loadConversation(chatId).orElseThrow();
        assertThat(chat.conversation().agentModeEnabled()).isFalse();
        assertThat(chat.conversation().agentId()).isNull();
        assertThat(chat.conversation().agentSessionId()).isNull();
        assertThat(chat.messages()).extracting(record -> record.message().content()).containsExactly("ordinary chat");
        var legacy = subject.loadConversation(legacyId).orElseThrow();
        assertThat(legacy.conversation().agentModeEnabled()).isTrue();
        assertThat(legacy.conversation().agentProjectRoot()).isEqualTo(missingRoot);
        assertThat(legacy.conversation().agentId()).isNull();
        assertThat(legacy.conversation().agentSessionId()).isNull();
        assertThat(legacy.messages()).extracting(record -> record.message().content()).containsExactly("legacy agent");
        assertThatThrownBy(() -> subject.bindAgentSession(chatId, "opencode", "session")).isInstanceOf(SQLException.class);
        assertThatThrownBy(() -> subject.bindAgentSession(legacyId, "opencode", "session")).isInstanceOf(SQLException.class);
    }
}
