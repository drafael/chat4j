package com.github.drafael.chat4j.persistence.conversation;

import com.github.drafael.chat4j.persistence.db.H2SqlDialect;
import com.github.drafael.chat4j.persistence.db.SqlDialect;
import com.github.drafael.chat4j.persistence.db.SqliteSqlDialect;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.sqlite.SQLiteDataSource;

import static org.assertj.core.api.Assertions.assertThat;

class ConversationSearchTest {

    @DisplayName("Search distinguishes agent and provider conversations with the same title")
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void search_whenTitlesMatch_returnsAgentIdentityOnlyForAgentConversations(boolean h2) throws SQLException {
        try (var database = new SearchDatabase(h2)) {
            var subject = database.repository();
            database.conversation("Explain this repo", 1);
            database.conversation("Explain this repo", 2, "pi", "/projects/naftogaz");

            assertThat(subject.search("repo")).satisfiesExactly(
                    agent -> {
                        assertThat(agent.agentId()).isEqualTo("pi");
                        assertThat(agent.agentProjectRoot()).isEqualTo("/projects/naftogaz");
                    },
                    chat -> {
                        assertThat(chat.agentId()).isNull();
                        assertThat(chat.agentProjectRoot()).isNull();
                    }
            );
        }
    }

    @DisplayName("A late case-insensitive match keeps its original text and nearby context")
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void search_whenMatchIsLate_returnsSingleLineContext(boolean h2) throws SQLException {
        try (var database = new SearchDatabase(h2)) {
            var subject = database.repository();
            UUID id = database.conversation("Chat", 1);
            database.message(id, "x".repeat(300) + " nearby\r\nMiXeD\tcase " + "y".repeat(300));

            assertThat(subject.search("mixed")).singleElement().satisfies(result -> {
                assertThat(result.id()).isEqualTo(id);
                assertThat(result.snippet()).startsWith("…").endsWith("…").contains("nearby MiXeD case");
                assertThat(result.snippet().codePointCount(0, result.snippet().length())).isEqualTo(81);
            });
        }
    }

    @DisplayName("Supplementary characters before and inside a match do not shift or split the preview")
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void search_whenMessageContainsSupplementaryCharacters_keepsWholeCodePoints(boolean h2) throws SQLException {
        try (var database = new SearchDatabase(h2)) {
            var subject = database.repository();
            UUID id = database.conversation("Chat", 1);
            String match = "A" + "🦊".repeat(68) + "Z";
            database.message(id, "😀".repeat(250) + match + "🎉".repeat(250));

            assertThat(subject.search("a" + "🦊".repeat(68) + "z")).singleElement().satisfies(result -> {
                String snippet = result.snippet();
                assertThat(snippet).startsWith("…😀").contains(match).endsWith("🎉…");
                assertThat(snippet.codePointCount(0, snippet.length())).isEqualTo(82);
                assertThat(snippet.codePoints().anyMatch(cp -> cp >= 0xD800 && cp <= 0xDFFF)).isFalse();
            });
        }
    }

    @DisplayName("A complete message of 80 code points stays intact even when its UTF-16 length is longer")
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void search_whenMessageFitsExactly_returnsWholeMessageWithoutEllipses(boolean h2) throws SQLException {
        try (var database = new SearchDatabase(h2)) {
            var subject = database.repository();
            UUID id = database.conversation("Chat", 1);
            String body = "🦊".repeat(74) + "Needle";
            database.message(id, body);

            assertThat(subject.search("needle")).singleElement()
                    .extracting(ConversationRepository.SearchResult::snippet)
                    .isEqualTo(body);
        }
    }

    @DisplayName("An oversized match shows a bounded fragment without breaking a supplementary character")
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void search_whenMatchExceedsPreview_returnsBoundedMatchFragment(boolean h2) throws SQLException {
        try (var database = new SearchDatabase(h2)) {
            var subject = database.repository();
            UUID id = database.conversation("Chat", 1);
            String match = "A" + "🦊".repeat(150) + "Z";
            database.message(id, "😀".repeat(251) + match + "🎉".repeat(250));

            assertThat(subject.search(match)).singleElement()
                    .extracting(ConversationRepository.SearchResult::snippet)
                    .isEqualTo("…A" + "🦊".repeat(79) + "…");
        }
    }

    @DisplayName("An underscore in a search term matches only a literal underscore in titles and messages")
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void search_whenQueryContainsUnderscore_excludesSingleCharacterSubstitutions(boolean h2) throws SQLException {
        try (var database = new SearchDatabase(h2)) {
            var subject = database.repository();
            UUID title = database.conversation("Look up user_id", 1);
            UUID body = database.conversation("Chat", 2);
            database.message(body, "x".repeat(240) + " field USER_ID here");
            database.message(database.conversation("userXid", 3), "user id");

            assertThat(subject.search("user_id")).satisfiesExactly(
                    result -> {
                        assertThat(result.id()).isEqualTo(body);
                        assertThat(result.snippet()).contains("field USER_ID here");
                    },
                    result -> {
                        assertThat(result.id()).isEqualTo(title);
                        assertThat(result.snippet()).isNull();
                    });
        }
    }

    @DisplayName("A match ending with a supplementary character fills the preview without splitting the character")
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void search_whenMatchEndsAtPreviewBoundary_keepsTheWholeCharacter(boolean h2) throws SQLException {
        try (var database = new SearchDatabase(h2)) {
            var subject = database.repository();
            UUID id = database.conversation("Chat", 1);
            String match = "A".repeat(79) + "🦊";
            database.message(id, "😀".repeat(249) + match + "🎉".repeat(250));

            assertThat(subject.search(match)).singleElement()
                    .extracting(ConversationRepository.SearchResult::snippet)
                    .isEqualTo("…" + match + "…");
        }
    }

    @DisplayName("When the title also matches, a message hit still provides a preview at the end of the message")
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void search_whenTitleAndMessageEndMatch_returnsMessagePreview(boolean h2) throws SQLException {
        try (var database = new SearchDatabase(h2)) {
            var subject = database.repository();
            UUID id = database.conversation("Needle in title", 1);
            database.message(id, "😀".repeat(250) + "Needle");

            assertThat(subject.search("needle")).singleElement()
                    .extracting(ConversationRepository.SearchResult::snippet)
                    .isEqualTo("…" + "😀".repeat(74) + "Needle");
        }
    }

    @DisplayName("H2 case folding can expand characters before and within the matching range")
    @Test
    void search_whenH2LowercaseExpandsText_mapsMatchToOriginalCharacters() throws SQLException {
        try (var database = new SearchDatabase(true)) {
            var subject = database.repository();
            UUID id = database.conversation("Chat", 1);
            String match = "İ" + "🦊".repeat(78) + "Z";
            database.message(id, "İ".repeat(250) + " " + match + "🎉".repeat(250));

            assertThat(subject.search("\u0307" + "🦊".repeat(78) + "z")).singleElement()
                    .extracting(ConversationRepository.SearchResult::snippet)
                    .isEqualTo("…" + match + "…");
        }
    }

    @DisplayName("A trailing backslash is part of the search term, not an escape")
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void search_whenQueryEndsWithBackslash_matchesLiteralPath(boolean h2) throws SQLException {
        try (var database = new SearchDatabase(h2)) {
            var subject = database.repository();
            UUID id = database.conversation("Path", 1);
            database.message(id, "x".repeat(250) + "Folder\\file");
            database.message(database.conversation("Folder%", 2), "Folder%");

            assertThat(subject.search("folder\\")).singleElement()
                    .extracting(ConversationRepository.SearchResult::snippet)
                    .asString().endsWith("Folder\\file");
        }
    }

    @DisplayName("A percent sign alone finds only titles and messages containing a percent sign")
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void search_whenQueryIsPercent_excludesUnrelatedConversations(boolean h2) throws SQLException {
        try (var database = new SearchDatabase(h2)) {
            var subject = database.repository();
            UUID title = database.conversation("50% complete", 1);
            UUID body = database.conversation("Download", 2);
            database.message(body, "🦊".repeat(250) + "100%");
            database.message(database.conversation("Progress", 3), "100 items");

            assertThat(subject.search("%")).extracting(ConversationRepository.SearchResult::id)
                    .containsExactly(body, title);
        }
    }

    @DisplayName("Short text stays intact and title-only matches have no snippet")
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void search_whenTitleOrShortMessageMatches_preservesShortTextAndNullSnippet(boolean h2) throws SQLException {
        try (var database = new SearchDatabase(h2)) {
            var subject = database.repository();
            UUID titleOnly = database.conversation("Needle in title", 1);
            UUID messageMatch = database.conversation("Chat", 2);
            String body = "  Short Needle 🦊  ";
            database.message(titleOnly, "Unrelated");
            database.message(messageMatch, body);

            assertThat(subject.search("needle")).satisfiesExactly(
                    result -> {
                        assertThat(result.id()).isEqualTo(messageMatch);
                        assertThat(result.snippet()).isEqualTo(body);
                    },
                    result -> {
                        assertThat(result.id()).isEqualTo(titleOnly);
                        assertThat(result.snippet()).isNull();
                    });
        }
    }

    @DisplayName("Results are newest first, deduplicated, and capped at 20 unique chats")
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void search_whenManyMessagesMatch_returnsNewestTwentyUniqueConversations(boolean h2) throws SQLException {
        try (var database = new SearchDatabase(h2)) {
            var subject = database.repository();
            List<UUID> expected = new ArrayList<>();
            for (int day = 1; day <= 23; day++) {
                UUID id = database.conversation("Chat " + day, day);
                database.message(id, "Needle one");
                database.message(id, "Needle two");
                expected.addFirst(id);
            }

            assertThat(subject.search("needle")).extracting(ConversationRepository.SearchResult::id)
                    .containsExactlyElementsOf(expected.subList(0, 20));
        }
    }

    private static final class SearchDatabase implements AutoCloseable {
        private final DataSource dataSource;
        private final SqlDialect dialect;
        private final Connection keeper;

        SearchDatabase(boolean h2) throws SQLException {
            String name = UUID.randomUUID().toString();
            if (h2) {
                var source = new JdbcDataSource();
                source.setURL("jdbc:h2:mem:" + name);
                dataSource = source;
                dialect = new H2SqlDialect();
            } else {
                var source = new SQLiteDataSource();
                source.setUrl("jdbc:sqlite:file:" + name + "?mode=memory&cache=shared");
                dataSource = source;
                dialect = new SqliteSqlDialect();
            }
            String idType = h2 ? "UUID" : "TEXT";
            String timeType = h2 ? "TIMESTAMP" : "TEXT";
            keeper = dataSource.getConnection();
            try (var statement = keeper.createStatement()) {
                statement.execute("""
                        CREATE TABLE conversations (
                            id %s PRIMARY KEY, title TEXT, provider TEXT, model TEXT, updated_at %s,
                            agent_id TEXT, agent_project_root TEXT
                        )
                        """.formatted(idType, timeType));
                statement.execute("""
                        CREATE TABLE messages (id %s PRIMARY KEY, conversation_id %s, content TEXT)
                        """.formatted(idType, idType));
            } catch (SQLException e) {
                keeper.close();
                throw e;
            }
        }

        ConversationRepository repository() {
            return new ConversationRepository(dataSource, null, dialect);
        }

        UUID conversation(String title, int day) throws SQLException {
            return conversation(title, day, null, null);
        }

        UUID conversation(String title, int day, String agentId, String workspace) throws SQLException {
            UUID id = UUID.randomUUID();
            String sql = "INSERT INTO conversations VALUES (?, ?, 'Provider', 'Model', ?, ?, ?)";
            try (var statement = keeper.prepareStatement(sql)) {
                dialect.bindUuid(statement, 1, id);
                statement.setString(2, title);
                statement.setString(3, "2026-01-%02d 12:00:00".formatted(day));
                statement.setString(4, agentId);
                statement.setString(5, workspace);
                statement.executeUpdate();
            }
            return id;
        }

        void message(UUID conversationId, String content) throws SQLException {
            try (var statement = keeper.prepareStatement("INSERT INTO messages VALUES (?, ?, ?)")) {
                dialect.bindUuid(statement, 1, UUID.randomUUID());
                dialect.bindUuid(statement, 2, conversationId);
                statement.setString(3, content);
                statement.executeUpdate();
            }
        }

        @Override
        public void close() throws SQLException {
            keeper.close();
        }
    }
}
