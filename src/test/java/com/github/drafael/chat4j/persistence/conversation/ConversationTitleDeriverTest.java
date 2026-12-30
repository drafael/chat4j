package com.github.drafael.chat4j.persistence.conversation;

import com.github.drafael.chat4j.provider.api.Message;
import com.github.drafael.chat4j.provider.api.Role;
import com.github.drafael.chat4j.provider.api.content.TextPart;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ConversationTitleDeriverTest {

    private final ConversationTitleDeriver subject = new ConversationTitleDeriver();

    @Test
    @DisplayName("Derive returns fallback title when first message is null")
    void derive_whenFirstMessageIsNull_returnsFallbackTitle() {
        String title = subject.derive(null);

        assertThat(title).isEqualTo("New chat");
    }

    @Test
    @DisplayName("Derive skips activated-skills directive and uses first user text")
    void derive_whenSkillDirectiveAppearsFirst_usesFirstNonDirectiveTextPart() {
        var message = new Message(
                Role.USER,
                List.of(new TextPart("Activated skills: brainstorm"), new TextPart("  Build API migration plan  ")),
                Instant.now()
        );

        String title = subject.derive(message);

        assertThat(title).isEqualTo("Build API migration plan");
    }

    @Test
    @DisplayName("Derive returns fallback title when extracted candidate is blank")
    void derive_whenExtractedTitleIsBlank_returnsFallbackTitle() {
        var message = new Message(Role.USER, "   ", Instant.now());

        String title = subject.derive(message);

        assertThat(title).isEqualTo("New chat");
    }

    @Test
    @DisplayName("Derive truncates long titles to 50 characters plus ellipsis")
    void derive_whenTitleExceedsLimit_truncatesToMaxLengthWithEllipsis() {
        String longTitle = "012345678901234567890123456789012345678901234567890123456789";
        var message = new Message(Role.USER, longTitle, Instant.now());

        String title = subject.derive(message);

        assertThat(title).isEqualTo("01234567890123456789012345678901234567890123456789...");
    }

    @Test
    @DisplayName("Derive keeps titles with exactly 50 code points unchanged")
    void derive_whenTitleHasExactlyFiftyCodePoints_returnsTitleUnchanged() {
        String exactTitle = "a".repeat(49) + "😀";
        var message = new Message(Role.USER, exactTitle, Instant.now());

        String title = subject.derive(message);

        assertThat(title).isEqualTo(exactTitle);
    }

    @Test
    @DisplayName("Derive keeps the full supplementary character at the truncation boundary")
    void derive_whenFiftiethCodePointIsSupplementary_truncatesAfterIt() {
        String expectedPrefix = "a".repeat(49) + "😀";
        var message = new Message(Role.USER, expectedPrefix + "b", Instant.now());

        String title = subject.derive(message);

        assertThat(title).isEqualTo(expectedPrefix + "...");
    }
}
