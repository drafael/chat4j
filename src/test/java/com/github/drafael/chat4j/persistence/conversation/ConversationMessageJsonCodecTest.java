package com.github.drafael.chat4j.persistence.conversation;

import com.github.drafael.chat4j.chat.agent.external.AgentActivity;
import com.github.drafael.chat4j.chat.agent.external.AgentTimeline;
import com.github.drafael.chat4j.provider.api.Message;
import com.github.drafael.chat4j.provider.api.Role;
import com.github.drafael.chat4j.provider.api.content.AgentToolActivityMeta;
import com.github.drafael.chat4j.provider.api.content.AttachmentRef;
import com.github.drafael.chat4j.provider.api.content.CitationKind;
import com.github.drafael.chat4j.provider.api.content.CitationRef;
import com.github.drafael.chat4j.provider.api.content.GeneratedImagePart;
import com.github.drafael.chat4j.provider.api.content.MessageMeta;
import com.github.drafael.chat4j.provider.api.content.TextPart;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static java.util.Collections.emptyList;
import static org.assertj.core.api.Assertions.assertThat;

class ConversationMessageJsonCodecTest {

    private final ConversationMessageJsonCodec subject = new ConversationMessageJsonCodec();

    @Test
    @DisplayName("Generated image parts round-trip through content JSON")
    void deserializeMessage_whenGeneratedImagePartSerialized_returnsGeneratedImagePart() {
        UUID attachmentId = UUID.randomUUID();
        String storagePath = Path.of("generated.png").toAbsolutePath().normalize().toString();
        var attachment = new AttachmentRef(
                attachmentId,
                storagePath,
                "generated.png",
                "image/png",
                123L,
                "abc"
        );
        var message = new Message(
                Role.ASSISTANT,
                List.of(new TextPart("Here it is:"), new GeneratedImagePart(attachment, 640, 480, "A cat")),
                Instant.now()
        );

        String json = subject.serializeParts(message.parts());
        Message restored = subject.deserializeMessage(Role.ASSISTANT.name(), message.content(), json, "{}", Instant.now());

        assertThat(restored.parts()).hasSize(2);
        assertThat(restored.parts().get(0)).isEqualTo(new TextPart("Here it is:"));
        assertThat(restored.parts().get(1)).isEqualTo(new GeneratedImagePart(attachment, 640, 480, "A cat"));
    }

    @Test
    @DisplayName("Citation metadata round-trips through meta JSON")
    void deserializeMessage_whenCitationMetaSerialized_restoresCitations() {
        var citation = CitationRef.builder()
                .number(1)
                .kind(CitationKind.DOCUMENT_PAGE)
                .title("earth.pdf")
                .citedText("quoted text")
                .documentIndex(0L)
                .documentTitle("earth.pdf")
                .fileId("file_123")
                .startPage(4L)
                .endPage(5L)
                .responseStartIndex(12L)
                .responseEndIndex(28L)
                .build();
        var meta = new MessageMeta(List.of("skill"), List.of("notice"), false, "", "thinking", "web", List.of(), List.of(citation));

        String metaJson = subject.serializeMeta(meta);
        Message restored = subject.deserializeMessage(Role.ASSISTANT.name(), "Answer [1]", "", metaJson, Instant.now());

        assertThat(restored.meta().citations()).containsExactly(citation);
    }

    @Test
    @DisplayName("Consulted-source activity round-trips through meta JSON")
    void deserializeMessage_whenWebSearchActivitySerialized_restoresActivity() {
        String activity = """
                **Searched**
                - latest models

                **Sources consulted**
                - [DeepSeek Docs](<https://api-docs.deepseek.com/>)
                """.trim();
        var meta = new MessageMeta(List.of(), List.of(), false, "", "", activity, List.of(), List.of());

        String metaJson = subject.serializeMeta(meta);
        Message restored = subject.deserializeMessage(Role.ASSISTANT.name(), "Answer", "", metaJson, Instant.now());

        assertThat(restored.meta().assistantWebSearch()).isEqualTo(activity);
    }

    @Test
    @DisplayName("Ordered activity round-trips offsets, nesting and duration without saving live commands or output")
    void deserializeMessage_whenTimelineSerialized_restoresOnlyRedactedActivity() {
        var timeline = new AgentTimeline();
        timeline.update(new AgentActivity("p", "", "codemode", "Code Mode", "COMPLETED", "JavaScript\nprivateSource()", 84), 4);
        timeline.update(new AgentActivity("c", "p", "shell", "Tests", "FAILED", "secret command\nprivate output", 61), 4);
        var meta = new MessageMeta(emptyList(), emptyList(), false, "", "", "", timeline.snapshot());

        String json = subject.serializeMeta(meta);
        Message restored = subject.deserializeMessage("ASSISTANT", "PlanDone", "", json, Instant.now());

        assertThat(json).doesNotContain("private", "secret", "JavaScript", "detail", "argumentsSummary", "message");
        assertThat(restored.meta().agentToolActivities()).containsExactlyElementsOf(timeline.snapshot());
        var rows = AgentTimeline.restore(restored.content(), restored.meta().agentToolActivities());
        assertThat(rows).extracting(AgentTimeline.Row::text).containsExactly("Plan", "", "Done");
        assertThat(rows.get(1).detail()).contains("Failed", "Tests", "61ms", "Detailed output was not saved");
    }

    @Test
    @DisplayName("Old activity JSON preserves original summaries without assigning positions in assistant prose")
    void deserializeMessage_whenActivityHasNoOffset_preservesLegacyFields() {
        String json = """
                {"agentToolActivities":[{"invocationId":"call","toolName":"read","status":"SUCCEEDED",
                  "argumentsSummary":"path=note.txt","message":"done"}]}
                """;

        Message restored = subject.deserializeMessage("ASSISTANT", "Answer", "", json, Instant.now());

        assertThat(restored.meta().agentToolActivities()).containsExactly(
                new AgentToolActivityMeta("call", "read", "SUCCEEDED", "path=note.txt", "done")
        );
        var activity = restored.meta().agentToolActivities().getFirst();
        assertThat(activity.textOffset()).isEqualTo(-1);
        assertThat(activity.durationMs()).isEqualTo(-1);
        assertThat(subject.serializeMeta(restored.meta())).contains("path=note.txt", "done").doesNotContain("textOffset");
    }

    @Test
    @DisplayName("Missing and malformed citations load as empty metadata")
    void deserializeMessage_whenCitationMetaMissingOrMalformed_ignoresInvalidEntries() {
        String metaJson = """
                {
                  "activeSkills": [],
                  "fallbackNotices": [],
                  "cancelled": false,
                  "error": "",
                  "assistantThinking": "",
                  "assistantWebSearch": "",
                  "agentToolActivities": [],
                  "citations": [
                    { "number": 0, "kind": "WEB", "url": "https://example.com" },
                    { "number": 1, "kind": "NOPE", "url": "https://example.com" },
                    "bad"
                  ]
                }
                """;

        Message restored = subject.deserializeMessage(Role.ASSISTANT.name(), "Answer", "", metaJson, Instant.now());

        assertThat(restored.meta().citations()).isEmpty();
    }
}
