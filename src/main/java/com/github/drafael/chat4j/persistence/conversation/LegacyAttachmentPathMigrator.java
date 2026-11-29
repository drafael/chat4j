package com.github.drafael.chat4j.persistence.conversation;

import com.github.drafael.chat4j.persistence.db.SqlDialect;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Repairs the two persisted attachment paths after the legacy layout directories have moved. */
final class LegacyAttachmentPathMigrator {

    private final Path legacyRoot;
    private final Path currentRoot;
    private final SqlDialect sqlDialect;
    private final ConversationMessageJsonCodec codec;
    private final Map<String, String> registryPaths = new HashMap<>();
    private final Map<Path, String> verifiedHashes = new HashMap<>();
    private final Set<String> movedRegistryIds = new HashSet<>();

    LegacyAttachmentPathMigrator(
            Path legacyRoot, Path currentRoot, SqlDialect sqlDialect, ConversationMessageJsonCodec codec
    ) throws IOException {
        Path oldRoot = legacyRoot.toAbsolutePath().normalize();
        // The old directory is normally gone by now, but its parent may be a symlink.
        Path oldParent = oldRoot.getParent();
        this.legacyRoot = oldParent != null && Files.exists(oldParent)
                ? oldParent.toRealPath().resolve(oldRoot.getFileName())
                : oldRoot;
        this.currentRoot = currentRoot.toRealPath();
        this.sqlDialect = sqlDialect;
        this.codec = codec;
    }

    void migrate(Connection connection) throws SQLException {
        if (legacyRoot.equals(currentRoot)) {
            return;
        }
        if (legacyRoot.startsWith(currentRoot) || currentRoot.startsWith(legacyRoot)) {
            throw new SQLException("Cannot reconcile overlapping legacy and current attachment roots");
        }
        migrateValues(connection, "SELECT id, storage_path, size_bytes, sha256 FROM attachments",
                "UPDATE attachments SET storage_path = ? WHERE id = ?", "storage_path", false);
        migrateValues(connection, """
                SELECT id, content_json FROM messages
                WHERE EXISTS (SELECT 1 FROM message_attachments WHERE message_id = messages.id)
                """, "UPDATE messages SET content_json = ? WHERE id = ?", "content_json", true);
    }

    private void migrateValues(Connection connection, String selectSql, String updateSql,
                               String column, boolean messageJson) throws SQLException {
        List<PathUpdate> updates = new ArrayList<>();
        try (var select = connection.prepareStatement(selectSql); var rows = select.executeQuery()) {
            while (rows.next()) {
                String before = rows.getString(column);
                UUID id = sqlDialect.readUuid(rows, "id");
                String after;
                if (messageJson) {
                    after = codec.relinkAttachmentPaths(before, this::relocateMessagePath);
                } else {
                    long size = rows.getLong("size_bytes");
                    if (rows.wasNull()) {
                        size = -1;
                    }
                    after = relocate(before, size, rows.getString("sha256"));
                    registryPaths.put(id.toString(), after);
                    if (after != null && !after.equals(before)) {
                        movedRegistryIds.add(id.toString());
                    }
                }
                if (after != null && !after.equals(before)) {
                    updates.add(new PathUpdate(id, after));
                }
            }
        }
        try (var update = connection.prepareStatement(updateSql)) {
            for (var candidate : updates) {
                update.setString(1, candidate.value());
                sqlDialect.bindUuid(update, 2, candidate.id());
                if (update.executeUpdate() != 1) {
                    throw new SQLException("Could not update the persisted attachment path");
                }
            }
        }
    }

    private String relocateMessagePath(String id, String path, long size, String sha256) throws SQLException {
        String relocated = relocate(path, size, sha256);
        if ((!path.equals(relocated) || movedRegistryIds.contains(id))
                && !relocated.equals(registryPaths.get(id))) {
            throw new SQLException("Migrated message attachment path does not match its registry entry");
        }
        return relocated;
    }

    private String relocate(String storedPath, long expectedSize, String expectedHash) throws SQLException {
        if (storedPath == null || storedPath.isBlank()) {
            return storedPath;
        }
        Path oldPath;
        try {
            oldPath = Path.of(storedPath);
        } catch (InvalidPathException e) {
            return storedPath;
        }
        if (!oldPath.isAbsolute() || !oldPath.equals(oldPath.normalize()) || oldPath.equals(legacyRoot)
                || !oldPath.startsWith(legacyRoot)) {
            return storedPath;
        }

        Path candidate = currentRoot.resolve(legacyRoot.relativize(oldPath));
        try {
            if (Files.notExists(candidate, LinkOption.NOFOLLOW_LINKS)) {
                return storedPath;
            }
            var attributes = Files.readAttributes(candidate, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            // Reject symlinks in the leaf or any intermediate component, including links into the same root.
            if (!attributes.isRegularFile() || !candidate.equals(candidate.toRealPath())) {
                throw new IOException("Attachment destination is not a regular, non-symlink file");
            }
            if ((expectedSize >= 0 && attributes.size() != expectedSize)
                    || (expectedHash != null && !expectedHash.isBlank()
                    && !expectedHash.equalsIgnoreCase(candidateHash(candidate)))) {
                throw new IOException("Migrated attachment does not match its recorded size or checksum");
            }
            return candidate.toString();
        } catch (IOException e) {
            throw new SQLException("Could not verify migrated attachment destination", e);
        }
    }

    private String candidateHash(Path candidate) throws IOException {
        String hash = verifiedHashes.get(candidate);
        if (hash == null) {
            hash = sha256(candidate);
            verifiedHashes.put(candidate, hash);
        }
        return hash;
    }

    private static String sha256(Path path) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (var input = new DigestInputStream(Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS), digest)) {
                input.transferTo(OutputStream.nullOutputStream());
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    private record PathUpdate(UUID id, String value) {
    }
}
