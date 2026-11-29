package com.github.drafael.chat4j.persistence;

import com.github.drafael.chat4j.persistence.conversation.ConversationHistoryEntry;
import com.github.drafael.chat4j.persistence.conversation.ConversationRepository;
import com.github.drafael.chat4j.persistence.db.DatabaseBootstrap;
import com.github.drafael.chat4j.persistence.db.PersistenceDataSourceFactory;
import com.github.drafael.chat4j.persistence.db.SqlDialects;
import com.github.drafael.chat4j.persistence.db.StorageBackend;
import com.github.drafael.chat4j.provider.api.Message;
import com.github.drafael.chat4j.provider.api.ReasoningLevel;
import com.github.drafael.chat4j.provider.api.content.AttachmentRef;
import com.github.drafael.chat4j.provider.api.content.FilePart;
import com.github.drafael.chat4j.provider.api.content.GeneratedImagePart;
import com.github.drafael.chat4j.provider.api.content.ImagePart;
import com.github.drafael.chat4j.provider.api.content.TextPart;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LegacyAttachmentMigrationTest {

    @TempDir
    Path tempDir;

    @ParameterizedTest
    @EnumSource(StorageBackend.class)
    @DisplayName("Interrupted layout migration repairs both persisted paths before orphan cleanup")
    void reconcileAndCleanManagedAttachments_interruptedMigration_relinksBothPathsBeforeCleanup(StorageBackend backend) throws Exception {
        var legacy = StoragePaths.ofConfigHome(tempDir.resolve("config"));
        var current = currentLayout();
        Path oldFile = agedAttachment(legacy.attachmentsDirectory(), "kept");
        String oldPath = oldFile.toRealPath().toString();
        UUID conversationId = persistConversation(open(legacy, backend), oldFile);

        new StorageLayoutMigrator(current).migrate();
        assertThat(oldFile).doesNotExist();
        assertThat(legacy.databaseDirectory()).doesNotExist();
        Path newFile = current.attachmentsDirectory().resolve("20260926/kept");
        assertThat(newFile).hasContent("kept");
        Path orphan = agedAttachment(current.attachmentsDirectory(), "orphan");

        // Model a restart after moving the directories but before repairing the stored paths.
        new StorageLayoutMigrator(current).migrate();
        DataSource dataSource = dataSource(current, backend);
        var subject = repository(current, backend, dataSource);
        assertThat(registryPath(dataSource)).isEqualTo(oldPath);
        subject.reconcileAndCleanManagedAttachments(current.legacyAttachmentsDirectory(), current.attachmentsDirectory());

        assertThat(orphan).doesNotExist();
        assertThat(newFile).hasContent("kept");
        assertThat(registryPath(dataSource)).isEqualTo(newFile.toRealPath().toString());
        assertLoadedAttachmentPaths(subject, conversationId, newFile, oldPath);

        subject.reconcileAndCleanManagedAttachments(current.legacyAttachmentsDirectory(), current.attachmentsDirectory());
        assertThat(newFile).hasContent("kept");
        assertLoadedAttachmentPaths(subject, conversationId, newFile, oldPath);
    }

    @Test
    @DisplayName("Changed attachment bytes abort reconciliation and preserve files")
    void reconcileAndCleanManagedAttachments_checksumMismatch_skipsCleanup() throws Exception {
        var legacy = StoragePaths.ofConfigHome(tempDir.resolve("config"));
        var current = currentLayout();
        Path oldFile = agedAttachment(legacy.attachmentsDirectory(), "kept");
        String oldPath = oldFile.toRealPath().toString();
        persistConversation(open(legacy, StorageBackend.SQLITE), oldFile);

        new StorageLayoutMigrator(current).migrate();
        Path newFile = current.attachmentsDirectory().resolve("20260926/kept");
        Files.writeString(newFile, "else"); // Same size, different checksum.
        age(newFile);
        Path orphan = agedAttachment(current.attachmentsDirectory(), "orphan");
        DataSource dataSource = dataSource(current, StorageBackend.SQLITE);
        var subject = repository(current, StorageBackend.SQLITE, dataSource);

        assertThatThrownBy(() -> subject.reconcileAndCleanManagedAttachments(
                current.legacyAttachmentsDirectory(), current.attachmentsDirectory()
        )).isInstanceOf(SQLException.class).hasMessageContaining("verify migrated attachment");

        assertThat(newFile).hasContent("else");
        assertThat(orphan).hasContent("orphan");
        assertThat(registryPath(dataSource)).isEqualTo(oldPath);
    }

    @Test
    @DisplayName("Failed message relinking rolls back registry changes and skips cleanup")
    void reconcileAndCleanManagedAttachments_messageRelinkFailure_rollsBackAndSkipsCleanup() throws Exception {
        var legacy = StoragePaths.ofConfigHome(tempDir.resolve("config"));
        var current = currentLayout();
        Path oldFile = agedAttachment(legacy.attachmentsDirectory(), "kept");
        String oldPath = oldFile.toRealPath().toString();
        UUID conversationId = persistConversation(open(legacy, StorageBackend.SQLITE), oldFile);

        new StorageLayoutMigrator(current).migrate();
        Path newFile = current.attachmentsDirectory().resolve("20260926/kept");
        Path orphan = agedAttachment(current.attachmentsDirectory(), "orphan");
        DataSource dataSource = dataSource(current, StorageBackend.SQLITE);
        var subject = repository(current, StorageBackend.SQLITE, dataSource);
        try (var connection = dataSource.getConnection(); var statement = connection.prepareStatement(
                "UPDATE messages SET content_json = REPLACE(content_json, ?, ?)")) {
            statement.setString(1, checksum(newFile));
            statement.setString(2, "0".repeat(64));
            assertThat(statement.executeUpdate()).isEqualTo(1);
        }

        assertThatThrownBy(() -> subject.reconcileAndCleanManagedAttachments(
                current.legacyAttachmentsDirectory(), current.attachmentsDirectory()
        )).isInstanceOf(SQLException.class).hasMessageContaining("verify migrated attachment");

        assertThat(newFile).hasContent("kept");
        assertThat(orphan).hasContent("orphan");
        assertThat(registryPath(dataSource)).isEqualTo(oldPath);
        var part = (FilePart) subject.loadConversation(conversationId).orElseThrow()
                .messages().getFirst().message().parts().get(1);
        assertThat(part.attachmentRef().storagePath()).isEqualTo(oldPath);
    }

    @Test
    @DisplayName("Matching attachment roots retain normal orphan cleanup")
    void reconcileAndCleanManagedAttachments_sameRoots_keepsReferencedFiles() throws Exception {
        var paths = StoragePaths.ofConfigHome(tempDir.resolve("same"));
        var subject = open(paths, StorageBackend.SQLITE);
        Path orphan = agedAttachment(paths.attachmentsDirectory(), "orphan");
        Path linked = agedAttachment(paths.attachmentsDirectory(), "kept");
        UUID id = persistConversation(subject, linked);

        subject.reconcileAndCleanManagedAttachments(paths.legacyAttachmentsDirectory(), paths.attachmentsDirectory());

        assertThat(orphan).doesNotExist();
        assertThat(linked).hasContent("kept");
        assertLoadedAttachmentPaths(subject, id, linked, linked.toRealPath().toString());
    }

    private StoragePaths currentLayout() {
        return StoragePaths.ofBaseHomes(tempDir.resolve("config"), tempDir.resolve("data"),
                tempDir.resolve("cache"), tempDir.resolve("state"));
    }

    private static ConversationRepository open(StoragePaths paths, StorageBackend backend) throws Exception {
        Files.createDirectories(paths.attachmentsDirectory());
        return repository(paths, backend, dataSource(paths, backend));
    }

    private static DataSource dataSource(StoragePaths paths, StorageBackend backend) throws Exception {
        var dataSource = PersistenceDataSourceFactory.create(paths, backend);
        new DatabaseBootstrap(paths, dataSource, SqlDialects.forBackend(backend)).init();
        return dataSource;
    }

    private static ConversationRepository repository(StoragePaths paths, StorageBackend backend, DataSource dataSource) {
        return new ConversationRepository(dataSource, paths.attachmentsDirectory(), SqlDialects.forBackend(backend));
    }

    private static Path agedAttachment(Path root, String content) throws Exception {
        Path file = Files.writeString(Files.createDirectories(root.resolve("20260926")).resolve(content), content);
        age(file);
        return file;
    }

    private static void age(Path file) throws Exception {
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().minus(2, ChronoUnit.DAYS)));
    }

    private static UUID persistConversation(ConversationRepository repository, Path file) throws Exception {
        UUID conversationId = UUID.randomUUID();
        String path = file.toRealPath().toString();
        var attachment = new AttachmentRef(UUID.randomUUID(), path, "example.png", "image/png",
                Files.size(file), checksum(file));
        var message = Message.user(List.of(new TextPart("Unchanged literal: %s".formatted(path)),
                new FilePart(attachment), new ImagePart(attachment, 10, 20),
                new GeneratedImagePart(attachment, 30, 40, "generated")));
        repository.createConversation(new ConversationRepository.CreateConversationCommand(
                conversationId, "Legacy", "OpenAI", "model", ReasoningLevel.OFF, false, null, false,
                new ConversationHistoryEntry(UUID.randomUUID(), 1, message)));
        return conversationId;
    }

    private static String checksum(Path file) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    }

    private static String registryPath(DataSource dataSource) throws Exception {
        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement("SELECT storage_path FROM attachments");
             var rows = statement.executeQuery()) {
            assertThat(rows.next()).isTrue();
            return rows.getString(1);
        }
    }

    private static void assertLoadedAttachmentPaths(ConversationRepository subject, UUID conversationId, Path file,
                                                     String literalPath) throws Exception {
        var parts = subject.loadConversation(conversationId).orElseThrow().messages().getFirst().message().parts();
        String path = file.toRealPath().toString();
        assertThat(parts).hasSize(4);
        assertThat(parts.get(0)).isEqualTo(new TextPart("Unchanged literal: %s".formatted(literalPath)));
        assertThat(((FilePart) parts.get(1)).attachmentRef().storagePath()).isEqualTo(path);
        assertThat(((ImagePart) parts.get(2)).attachmentRef().storagePath()).isEqualTo(path);
        assertThat(((GeneratedImagePart) parts.get(3)).attachmentRef().storagePath()).isEqualTo(path);
    }
}
