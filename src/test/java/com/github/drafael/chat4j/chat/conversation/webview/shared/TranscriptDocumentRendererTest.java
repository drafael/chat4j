package com.github.drafael.chat4j.chat.conversation.webview.shared;

import com.github.drafael.chat4j.chat.content.MessageHtmlRenderer;
import com.github.drafael.chat4j.chat.conversation.ConversationAttachment;
import com.github.drafael.chat4j.chat.conversation.ConversationEntry;
import com.github.drafael.chat4j.chat.render.RenderMode;
import com.github.drafael.chat4j.provider.api.Role;
import com.github.drafael.chat4j.provider.api.content.AttachmentRef;
import com.github.drafael.chat4j.provider.api.content.CitationKind;
import com.github.drafael.chat4j.provider.api.content.CitationRef;
import com.github.drafael.chat4j.provider.api.content.GeneratedImagePart;
import com.github.drafael.chat4j.provider.api.content.MessageMeta;
import com.github.drafael.chat4j.provider.api.content.TextPart;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TranscriptDocumentRendererTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("Typing entries render an accessible non-interactive status after activity")
    void renderEntriesHtml_whenTypingFollowsActivity_rendersStatusAsLastRow() {
        List<ConversationEntry> entries = List.of(
                ConversationEntry.activity("Thinking", "Reviewing the request", false),
                ConversationEntry.typing(42L)
        );
        TranscriptRenderSnapshot snapshot = TranscriptRenderSupport.snapshot(entries, RenderMode.PREVIEW, false, false);

        String html = new TranscriptEntryRenderer().renderEntriesHtml(snapshot);
        var document = Jsoup.parseBodyFragment(html);
        var rows = document.select(".row");
        var typingRow = document.selectFirst("div.row.typing");
        var typingPill = typingRow.selectFirst(".typing-pill");

        assertThat(rows).hasSize(2);
        assertThat(rows.getFirst().hasClass("activity")).isTrue();
        assertThat(rows.getLast()).isSameAs(typingRow);
        assertThat(typingRow.attr("data-stream-session-id")).isEqualTo("42");
        assertThat(typingPill.attr("role")).isEqualTo("status");
        assertThat(typingPill.attr("aria-live")).isEqualTo("polite");
        assertThat(typingPill.attr("aria-label")).isEqualTo("Assistant is responding");
        assertThat(typingPill.select(".typing-dot[aria-hidden=true]")).hasSize(3);
        assertThat(typingRow.hasAttr("data-message-index")).isFalse();
        assertThat(typingRow.select(".message-actions, button, .message-shell")).isEmpty();
    }

    @Test
    @DisplayName("Fenced SVG reaches the browser preview as escaped code, not live markup")
    void renderEntriesHtml_whenSvgIsFenced_keepsOriginalSourceAsText() {
        String source = """
                <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 480 320">
                  <title>Vélo &amp; chat</title>
                  <circle cx="100" cy="100" r="80"/>
                </svg>""";
        var subject = new TranscriptEntryRenderer();
        var entries = List.of(ConversationEntry.message(Role.ASSISTANT, "```svg\n%s\n```".formatted(source), 1));

        var preview = Jsoup.parseBodyFragment(subject.renderEntriesHtml(
                TranscriptRenderSupport.snapshot(entries, RenderMode.PREVIEW, false, false)
        ));
        var markdown = Jsoup.parseBodyFragment(subject.renderEntriesHtml(
                TranscriptRenderSupport.snapshot(entries, RenderMode.MARKDOWN, false, false)
        ));

        assertThat(preview.select("table.md-code-block[data-code-language=svg] pre"))
                .singleElement()
                .satisfies(pre -> assertThat(pre.wholeText()).isEqualTo(source));
        assertThat(preview.select("svg, img")).isEmpty();
        assertThat(markdown.select("[data-code-language=svg]")).isEmpty();
        assertThat(markdown.select("pre"))
                .singleElement()
                .satisfies(pre -> assertThat(pre.wholeText()).contains("```svg", source));
    }

    @Test
    @DisplayName("User transcript actions place edit between copy and regenerate")
    void renderDocument_whenMessagesHaveActions_rendersEditForUsersOnly() {
        List<ConversationEntry> entries = List.of(
                ConversationEntry.message(Role.USER, "Question", 0),
                ConversationEntry.message(Role.ASSISTANT, "Answer", 1)
        );
        TranscriptRenderSnapshot snapshot = TranscriptRenderSupport.snapshot(entries, RenderMode.PREVIEW, false, false);

        String html = new TranscriptDocumentRenderer().renderDocument(new TranscriptDocumentRequest(
                false,
                snapshot,
                TranscriptAssetMode.INLINE_ALL,
                "",
                ""
        ));
        var document = Jsoup.parse(html);
        var userActions = document.select(".row.user .message-actions button");
        var assistantActions = document.select(".row.assistant .message-actions button");

        assertThat(userActions.eachAttr("data-action")).containsExactly("copy", "edit", "regenerate");
        assertThat(userActions.get(1).attr("title")).isEqualTo("Edit message");
        assertThat(userActions.get(1).select(".icon.edit[aria-hidden=true]")).hasSize(1);
        assertThat(assistantActions.eachAttr("data-action")).containsExactly("copy", "regenerate");
        assertThat(html)
                .contains("--chat4j-edit-icon-mask: url('data:image/svg+xml;base64,")
                .contains(".icon.edit {");
    }

    @Test
    @DisplayName("Agentic transcript messages allow copying but never offer edits or regeneration")
    void renderDocument_agentMessages_omitsHistoryMutations() {
        var entries = List.of(
                ConversationEntry.message(Role.USER, "Task", 0, List.of(), List.of(), MessageMeta.empty(), "Task"),
                ConversationEntry.message(Role.ASSISTANT, "First", 1, List.of(), List.of(), MessageMeta.empty(), "FirstSecond"),
                ConversationEntry.agentActivity("call", "Read", "detail", true),
                ConversationEntry.message(Role.ASSISTANT, "Second", 1, List.of(), List.of(), MessageMeta.empty(), "FirstSecond")
        );
        var snapshot = TranscriptRenderSupport.snapshot(entries, RenderMode.PREVIEW, false, false);
        var subject = new TranscriptEntryRenderer();
        var document = Jsoup.parse(subject.renderEntriesHtml(snapshot));

        assertThat(document.select(".message-actions button").eachAttr("data-action")).containsExactly("copy", "copy", "copy");
        assertThat(document.select(".message.assistant").eachText()).containsExactly("First", "Second");
    }

    @Test
    @DisplayName("User skill markers render as input-style name chips without remove controls")
    void renderDocument_whenUserMessageHasActiveSkills_rendersNamesInsideChips() {
        MessageMeta meta = new MessageMeta(List.of("unslop", "debug-error"), false, "");
        ConversationEntry entry = ConversationEntry.message(
                Role.USER,
                "[SKILL] unslop, debug-error\nImprove this response",
                7,
                List.of(),
                List.of(new TextPart("[SKILL] unslop, debug-error\nImprove this response")),
                meta
        );
        TranscriptRenderSnapshot snapshot = TranscriptRenderSupport.snapshot(List.of(entry), RenderMode.PREVIEW, false, false);

        String html = new TranscriptDocumentRenderer().renderDocument(new TranscriptDocumentRequest(
                false,
                snapshot,
                TranscriptAssetMode.INLINE_ALL,
                "",
                ""
        ));
        var document = Jsoup.parse(html);
        var chipStrip = document.selectFirst(".message.user > .skill-chip-strip");

        assertThat(chipStrip).isNotNull();
        assertThat(chipStrip.select(".skill-chip").eachText()).containsExactly("unslop", "debug-error");
        assertThat(chipStrip.select("button, .badge.skill")).isEmpty();
        assertThat(document.select(".message.user").text()).doesNotContain("SKILL");
        assertThat(html)
                .contains("--chat4j-skill-chip-bg:", "--chat4j-skill-chip-border:", "--chat4j-skill-chip-fg:")
                .contains(".skill-chip {");
    }

    @Test
    @DisplayName("Markdown source mode replaces the raw skill marker with skill chips")
    void renderDocument_whenMarkdownSourceHasActiveSkills_removesRawMarker() {
        MessageMeta meta = new MessageMeta(List.of("unslop"), false, "");
        ConversationEntry entry = ConversationEntry.message(
                Role.USER,
                "[SKILL] unslop\n**Improve** this response",
                7,
                List.of(),
                List.of(new TextPart("[SKILL] unslop\n**Improve** this response")),
                meta
        );
        TranscriptRenderSnapshot snapshot = TranscriptRenderSupport.snapshot(List.of(entry), RenderMode.MARKDOWN, false, false);

        String html = new TranscriptDocumentRenderer().renderDocument(new TranscriptDocumentRequest(
                false,
                snapshot,
                TranscriptAssetMode.INLINE_ALL,
                "",
                ""
        ));
        var document = Jsoup.parse(html);
        var message = document.selectFirst(".message.user");

        assertThat(message).isNotNull();
        assertThat(message.select(".skill-chip").eachText()).containsExactly("unslop");
        assertThat(message.selectFirst("pre").wholeText()).isEqualTo("**Improve** this response");
        assertThat(message.text()).doesNotContain("[SKILL]", "SKILL unslop");
    }

    @ParameterizedTest
    @EnumSource(RenderMode.class)
    @DisplayName("Agent activity IDs, titles and details cannot create markup or trigger rich message enhancements")
    void renderEntriesHtml_whenAgentOutputContainsMarkup_rendersOnlyLiteralText(RenderMode mode) {
        String id = "1\" onclick=\"run()\" data-x=\"<&";
        String title = "Failed · <img src='file:///test'>";
        String detail = """
                </div><script>run()</script><button data-action="approve">Approve</button>
                [open](https://example.test) & <svg onload='run()'></svg>
                ```javascript
                window.alert(1);
                ```
                ```mermaid
                graph TD; A-->B
                ```""";
        var subject = new TranscriptEntryRenderer();
        var entry = ConversationEntry.agentActivity(id, title, detail, false);
        var snapshot = TranscriptRenderSnapshot.builder()
                .entries(List.of(entry))
                .renderMode(mode)
                .build();

        var document = Jsoup.parseBodyFragment(subject.renderEntriesHtml(snapshot));
        var row = document.selectFirst(".row.activity");

        assertThat(row.attr("data-agent-activity-id")).isEqualTo(id);
        assertThat(row.selectFirst(".activity-title").text()).isEqualTo(title);
        assertThat(row.select("details[open][data-default-open] button[data-action=copy-activity]")).hasSize(1);
        assertThat(row.selectFirst(".activity-content.agent-detail").wholeText()).isEqualTo(detail);
        assertThat(document.select("script, img, svg, a, table, [onclick], [data-action=approve], .message")).isEmpty();
        assertThat(entry.toString()).doesNotContain(id, detail);
    }

    @Test
    @DisplayName("Empty agent rows are title-only; details of other invocations start folded")
    void renderEntriesHtml_whenAgentDetailIsBlank_omitsDisclosureAndCopyControls() {
        var subject = new TranscriptEntryRenderer();
        var snapshot = TranscriptRenderSnapshot.builder()
                .entries(List.of(
                        ConversationEntry.agentActivity("a", "Read <file>", " \n", false),
                        ConversationEntry.agentActivity("b", "Read <file>", "contents", true)
                ))
                .build();

        var rows = Jsoup.parseBodyFragment(subject.renderEntriesHtml(snapshot)).select(".row.activity");

        assertThat(rows.eachAttr("data-agent-activity-id")).containsExactly("a", "b");
        assertThat(rows.getFirst().text()).isEqualTo("Read <file>");
        assertThat(rows.getFirst().select("details, button, .activity-chevron, .activity-content")).isEmpty();
        assertThat(rows.getLast().select("details:not([open]) .activity-content")).hasSize(1);
    }

    @Test
    @DisplayName("Activity entries render an accessible inline header and separate expanded content")
    void renderEntriesHtml_whenActivitiesRendered_usesReferenceHeaderStructureAndNativeOpenState() {
        List<ConversationEntry> entries = List.of(
                ConversationEntry.activity("Thinking <unsafe>", "**First step**", true),
                ConversationEntry.activity("Web Search", "**Sources consulted**", false),
                ConversationEntry.activity("Empty", "", false)
        );
        TranscriptRenderSnapshot snapshot = TranscriptRenderSupport.snapshot(entries, RenderMode.PREVIEW, false, false);

        String html = new TranscriptEntryRenderer().renderEntriesHtml(snapshot);
        var document = Jsoup.parseBodyFragment(html);
        var activities = document.select("details.activity-box");

        assertThat(activities).hasSize(3);
        assertThat(activities.getFirst().hasAttr("open")).isFalse();
        assertThat(activities.get(1).hasAttr("open")).isTrue();
        assertThat(activities.get(2).hasAttr("open")).isTrue();
        assertThat(activities.getFirst().selectFirst(".activity-title").text()).isEqualTo("Thinking <unsafe>");
        assertThat(activities.getFirst().selectFirst(".activity-chevron").attr("aria-hidden")).isEqualTo("true");
        assertThat(activities.getFirst().select("summary > .activity-title + .activity-chevron + .activity-copy-button"))
                .hasSize(1);
        assertThat(activities.getFirst().select("button[type=button][data-action=copy-activity][title=Copy activity][aria-label=Copy activity]"))
                .hasSize(1);
        assertThat(activities.getFirst().select(".activity-content").text()).isEqualTo("First step");
        assertThat(activities.get(2).select(".activity-content")).isEmpty();
        assertThat(html).contains("Thinking &lt;unsafe&gt;").doesNotContain("Thinking <unsafe>");
    }

    @Test
    @DisplayName("Attachment strip renders image previews and file chips")
    void renderAttachmentStripHtml_whenAttachmentsPresent_rendersPreviewAndChip() throws Exception {
        Path imagePath = tempDir.resolve("photo.png");
        writePng(imagePath);
        Path filePath = tempDir.resolve("demo.txt");
        Files.writeString(filePath, "attachment");

        String html = TranscriptDocumentRenderer.renderAttachmentStripHtml(List.of(
                new ConversationAttachment(
                        imagePath.toString(),
                        "photo \"quoted\".png",
                        "image/png",
                        256,
                        true
                ),
                new ConversationAttachment(
                        filePath.toString(),
                        "demo <file>.txt",
                        "text/plain",
                        128,
                        false
                )
        ));
        var document = Jsoup.parseBodyFragment(html);

        assertThat(document.select(".attachment-strip")).hasSize(1);
        assertThat(document.select(".attachment-image")).hasSize(1);
        assertThat(document.select(".attachment-image").attr("src")).startsWith("data:image/png;base64,");
        assertThat(document.select(".attachment-image-button").attr("data-attachment-path")).isEqualTo(imagePath.toString());
        assertThat(document.select(".attachment-chip:not(.unavailable)")).hasSize(1);
        assertThat(document.select(".attachment-chip").text()).contains("demo <file>.txt", "128 B");
        assertThat(html).contains("photo &quot;quoted&quot;.png", "demo &lt;file&gt;.txt");
        assertThat(html).doesNotContain("file://");
    }

    @Test
    @DisplayName("Missing image attachments render a fallback chip")
    void renderAttachmentStripHtml_whenImageMissing_rendersFallbackChip() {
        String html = TranscriptDocumentRenderer.renderAttachmentStripHtml(List.of(
                new ConversationAttachment(
                        tempDir.resolve("missing.png").toString(),
                        "missing.png",
                        "image/png",
                        256,
                        true
                )
        ));
        var document = Jsoup.parseBodyFragment(html);

        assertThat(document.select(".attachment-image")).isEmpty();
        assertThat(document.select(".attachment-chip.unavailable")).hasSize(1);
        assertThat(document.select(".attachment-chip").text()).contains("missing.png", "256 B");
    }

    @Test
    @DisplayName("Generated images use embedded data URLs before WebView load")
    void replaceGeneratedImageSources_whenGeneratedImageUsesFileUri_embedsThumbnailDataUri() throws Exception {
        Path imagePath = tempDir.resolve("generated.png");
        writePng(imagePath, 1000, 700);
        var attachmentRef = new AttachmentRef(UUID.randomUUID(), imagePath.toString(), "generated.png", "image/png", Files.size(imagePath), "sha");
        String html = new MessageHtmlRenderer().render(
                Role.ASSISTANT,
                RenderMode.PREVIEW,
                List.of(new GeneratedImagePart(attachmentRef, 40, 30, "Generated image")),
                false
        );
        var document = Jsoup.parse(html);

        assertThat(document.selectFirst("img.generated-image").attr("src")).startsWith("file:");

        TranscriptEntryRenderer.replaceGeneratedImageSources(document);

        String src = document.selectFirst("img.generated-image").attr("src");
        assertThat(src).startsWith("data:image/png;base64,");
        BufferedImage embeddedImage = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(src.substring("data:image/png;base64,".length()))));
        assertThat(embeddedImage.getWidth()).isGreaterThan(420);
    }

    @Test
    @DisplayName("Math fallback nodes are replaced with server-rendered KaTeX before WebView load")
    void renderMathFallbacks_whenDocumentContainsMath_replacesFallbackNodesWithKatexHtml() {
        var document = Jsoup.parse("""
                <html><body>
                  <p>Use <code class=\"md-latex-inline\">$\\ce{CO2}$</code>.</p>
                  <table class=\"md-code-block md-latex-block\"><tr><td><pre>m = \\frac{Q}{F}</pre></td></tr></table>
                </body></html>
                """);

        TranscriptDocumentRenderer.renderMathFallbacks(document);

        assertThat(document.select("code.md-latex-inline")).isEmpty();
        assertThat(document.select("table.md-latex-block")).isEmpty();
        assertThat(document.select(".chat4j-math-inline .katex")).hasSize(1);
        assertThat(document.select(".chat4j-math-display .katex-display")).hasSize(1);
    }

    @Test
    @DisplayName("Numeric inline math is server-rendered before WebView load")
    void renderMathFallbacks_whenNumericInlineMathIsRendered_replacesFallbackNodes() {
        String rendered = new MessageHtmlRenderer().render(
                Role.ASSISTANT,
                RenderMode.PREVIEW,
                "Use $10\\text{g}$ of salt, about $1-2\\text{g}$, for $10-15$ minutes.",
                false
        );
        var document = Jsoup.parse(rendered);

        TranscriptDocumentRenderer.renderMathFallbacks(document);

        assertThat(document.select("code.md-latex-inline")).isEmpty();
        assertThat(document.select(".chat4j-math-inline .katex")).hasSize(3);
    }

    @Test
    @DisplayName("Math fallback rendering handles nested-dollar text formulas")
    void renderMathFallbacks_whenInlineMathContainsNestedTextDollars_replacesFallbackNode() {
        var document = Jsoup.parse("""
                <html><body>
                  <p>Use <code class=\"md-latex-inline\">$\\text{Drawings often use $\\pi$ notation}$</code>.</p>
                </body></html>
                """);

        TranscriptDocumentRenderer.renderMathFallbacks(document);

        assertThat(document.select("code.md-latex-inline")).isEmpty();
        assertThat(document.select(".chat4j-math-inline .katex")).hasSize(1);
        assertThat(document.text()).contains("Drawings often use", "π", "notation");
    }

    @Test
    @DisplayName("Unrenderable math fallbacks become readable text instead of raw LaTeX chips")
    void renderMathFallbacks_whenKatexCannotRender_replacesFallbackNodesWithReadableText() {
        var document = Jsoup.parse("""
                <html><body>
                  <p>Unknown inline <code class=\"md-latex-inline\">$\\bad{value$</code>.</p>
                  <table class=\"md-code-block md-latex-block\"><tr><td><pre>\\bad{display</pre></td></tr></table>
                </body></html>
                """);

        TranscriptDocumentRenderer.renderMathFallbacks(document);

        assertThat(document.select("code.md-latex-inline")).isEmpty();
        assertThat(document.select("table.md-latex-block")).isEmpty();
        assertThat(document.select("[data-chat4j-math-rendered=text-fallback]")).hasSize(2);
        assertThat(document.text()).contains("value", "display").doesNotContain("$\\bad{value$");
    }

    @Test
    @DisplayName("Math fallback rendering handles display arrays with lenient KaTeX strict mode")
    void renderMathFallbacks_whenDisplayArrayHasLooseColumnSpec_replacesFallbackNode() {
        var document = Jsoup.parse("""
                <html><body>
                  <table class=\"md-code-block md-latex-block\"><tr><td><pre>\\begin{array}{c} \\text{H} &amp; \\text{H} \\\\ \\text{H} &amp; \\text{C} &amp; \\text{H} \\end{array}</pre></td></tr></table>
                </body></html>
                """);

        TranscriptDocumentRenderer.renderMathFallbacks(document);

        assertThat(document.select("table.md-latex-block")).isEmpty();
        assertThat(document.select(".chat4j-math-display .katex-display")).hasSize(1);
    }

    @Test
    @DisplayName("Math fallback rendering handles table formulas with vertical bond pipes")
    void renderMathFallbacks_whenTableFormulaContainsVerticalBondPipes_replacesFallbackNode() {
        String html = new MessageHtmlRenderer().render(Role.ASSISTANT, RenderMode.PREVIEW, """
                | Convention | What it shows | Example Molecule | Visual Representation | Best Used For... |
                | :--- | :--- | :--- | :--- | :--- |
                | **Lewis Structure** | Shows *every* atom and *every* bond. | $\\text{CH}_4$ | $$\\begin{array}{c} \\text{H} & \\text{H} \\\\ | & | \\\\ \\text{H} - \\text{C} - \\text{H} \\\\ | & | \\\\ \\text{H} & \\text{H} \\end{array}$$ | Teaching fundamentals; showing lone pairs. |
                """, false);
        var document = Jsoup.parse(html);

        TranscriptDocumentRenderer.renderMathFallbacks(document);

        var dataRowCells = document.select("table.md-table tr").get(1).select("td");
        var visualCell = dataRowCells.get(3);
        assertThat(dataRowCells).hasSize(5);
        assertThat(visualCell.select("code.md-latex-inline")).isEmpty();
        assertThat(visualCell.select(".chat4j-math-inline .katex-display")).hasSize(1);
        assertThat(dataRowCells.get(4).text()).contains("Teaching fundamentals");
    }

    @Test
    @DisplayName("Adjacent duplicate source citations are collapsed")
    void removeAdjacentDuplicateSourceCitations_whenSameCitationRepeats_removesDuplicateAnchor() {
        var document = Jsoup.parse("""
                <html><body><p>
                  Text <a class="source-citation" href="https://example.com/a" data-source-url="https://example.com/a">9</a>
                  <a class="source-citation" href="https://example.com/a" data-source-url="https://example.com/a">9</a>
                  next <a class="source-citation" href="https://example.com/b" data-source-url="https://example.com/b">10</a>
                </p></body></html>
                """);

        TranscriptDocumentRenderer.removeAdjacentDuplicateSourceCitations(document);

        assertThat(document.select("a.source-citation")).hasSize(2);
        assertThat(document.select("a.source-citation").eachText()).containsExactly("9", "10");
    }

    @Test
    @DisplayName("Metadata-backed document citations render source preview attributes")
    void renderEntriesHtml_whenDocumentCitationMetadataPresent_replacesPlainMarkerWithPreviewCitation() {
        var citation = CitationRef.builder()
                .number(1)
                .kind(CitationKind.DOCUMENT_PAGE)
                .title("earth.pdf")
                .citedText("Earth is the third planet from the Sun.")
                .documentIndex(0L)
                .documentTitle("earth.pdf")
                .fileId("file_123")
                .startPage(4L)
                .endPage(5L)
                .build();
        var entry = ConversationEntry.message(
                Role.ASSISTANT,
                "Earth facts [1]",
                0,
                List.of(),
                List.of(),
                new MessageMeta(List.of(), List.of(), false, "", "", "", List.of(), List.of(citation))
        );

        String html = new TranscriptEntryRenderer().renderEntriesHtml(TranscriptRenderSupport.snapshot(List.of(entry), RenderMode.PREVIEW, false, false));
        var document = Jsoup.parseBodyFragment(html);
        var anchor = document.selectFirst("a.source-citation.citation-ref");

        assertThat(anchor).isNotNull();
        assertThat(anchor.text()).isEqualTo("1");
        assertThat(anchor.hasAttr("href")).isFalse();
        assertThat(anchor.attr("data-source-title")).isEqualTo("earth.pdf");
        assertThat(anchor.attr("data-source-domain")).isEqualTo("pages 4-5");
        assertThat(anchor.attr("data-source-snippet")).contains("Earth is the third planet");
    }

    @Test
    @DisplayName("Metadata-backed web citations keep URL navigation and preview attributes")
    void renderEntriesHtml_whenWebCitationMetadataPresent_annotatesMarkdownCitationWithPreviewData() {
        var citation = CitationRef.builder()
                .number(1)
                .kind(CitationKind.WEB)
                .title("Example Source")
                .citedText("Quoted web text")
                .url("https://example.com/source")
                .encryptedIndex("enc")
                .build();
        var entry = ConversationEntry.message(
                Role.ASSISTANT,
                "Fact [1](https://example.com/source)",
                0,
                List.of(),
                List.of(),
                new MessageMeta(List.of(), List.of(), false, "", "", "", List.of(), List.of(citation))
        );

        String html = new TranscriptEntryRenderer().renderEntriesHtml(TranscriptRenderSupport.snapshot(List.of(entry), RenderMode.PREVIEW, false, false));
        var document = Jsoup.parseBodyFragment(html);
        var anchor = document.selectFirst("a.source-citation.citation-ref");

        assertThat(anchor).isNotNull();
        assertThat(anchor.attr("href")).isEqualTo("https://example.com/source");
        assertThat(anchor.attr("data-source-title")).isEqualTo("Example Source");
        assertThat(anchor.attr("data-source-domain")).isEqualTo("example.com");
        assertThat(anchor.attr("data-source-snippet")).isEqualTo("Quoted web text");
    }

    @Test
    @DisplayName("Metadata-backed source lists render readable labels instead of raw URLs")
    void renderEntriesHtml_whenSourceListUsesMarkdownLabel_keepsRawUrlOutOfVisibleText() {
        var citation = CitationRef.builder()
                .number(1)
                .kind(CitationKind.WEB)
                .title("Example Source")
                .url("https://vertexaisearch.cloud.google.com/grounding-api-redirect/very-long-token")
                .build();
        var entry = ConversationEntry.message(
                Role.ASSISTANT,
                """
                        Fact [1]

                        Sources:
                        [1] [Example Source](<https://vertexaisearch.cloud.google.com/grounding-api-redirect/very-long-token>)
                        """,
                0,
                List.of(),
                List.of(),
                new MessageMeta(List.of(), List.of(), false, "", "", "", List.of(), List.of(citation))
        );

        String html = new TranscriptEntryRenderer().renderEntriesHtml(TranscriptRenderSupport.snapshot(List.of(entry), RenderMode.PREVIEW, false, false));
        var document = Jsoup.parseBodyFragment(html);

        assertThat(document.select("a.source-citation.citation-ref").eachText()).containsExactly("1", "1");
        assertThat(document.select("a.source-link").eachText()).contains("Example Source");
        assertThat(document.body().text()).doesNotContain("https://vertexaisearch.cloud.google.com/grounding-api-redirect/very-long-token");
    }

    @Test
    @DisplayName("Unsafe metadata-backed web citation URLs do not become navigable links")
    void renderEntriesHtml_whenWebCitationUrlIsNotHttp_removesHref() {
        var citation = CitationRef.builder()
                .number(1)
                .kind(CitationKind.WEB)
                .title("Unsafe Source")
                .citedText("Quoted text")
                .url("javascript:alert(1)")
                .build();
        var entry = ConversationEntry.message(
                Role.ASSISTANT,
                "Fact [1]",
                0,
                List.of(),
                List.of(),
                new MessageMeta(List.of(), List.of(), false, "", "", "", List.of(), List.of(citation))
        );

        String html = new TranscriptEntryRenderer().renderEntriesHtml(TranscriptRenderSupport.snapshot(List.of(entry), RenderMode.PREVIEW, false, false));
        var document = Jsoup.parseBodyFragment(html);
        var anchor = document.selectFirst("a.source-citation.citation-ref");

        assertThat(anchor).isNotNull();
        assertThat(anchor.hasAttr("href")).isFalse();
        assertThat(anchor.attr("data-source-url")).isEqualTo("citation:1");
    }

    @Test
    @DisplayName("Metadata-backed citation URLs containing user-info remain non-navigable")
    void renderEntriesHtml_whenWebCitationUrlContainsUserInfo_removesHref() {
        var citation = CitationRef.builder()
                .number(1)
                .kind(CitationKind.WEB)
                .title("Misleading Source")
                .url("https://trusted.example@untrusted.example/source")
                .build();
        var entry = ConversationEntry.message(
                Role.ASSISTANT,
                "Fact [1]",
                0,
                List.of(),
                List.of(),
                new MessageMeta(List.of(), List.of(), false, "", "", "", List.of(), List.of(citation))
        );

        String html = new TranscriptEntryRenderer().renderEntriesHtml(
                TranscriptRenderSupport.snapshot(List.of(entry), RenderMode.PREVIEW, false, false)
        );
        var anchor = Jsoup.parseBodyFragment(html).selectFirst("a.source-citation.citation-ref");

        assertThat(anchor).isNotNull();
        assertThat(anchor.hasAttr("href")).isFalse();
        assertThat(anchor.attr("data-source-url")).isEqualTo("citation:1");
    }

    @Test
    @DisplayName("Supported code blocks are highlighted before WebView load")
    void renderCodeHighlights_whenDocumentContainsSupportedCodeBlock_replacesPreHtmlWithHighlightSpans() {
        var document = Jsoup.parse("""
                <html><body>
                  <table class=\"md-code-block\" data-code-language=\"java\"><tr><td>java</td></tr><tr><td><pre>class Demo { String value = &quot;ok&quot;; }</pre></td></tr></table>
                </body></html>
                """);

        TranscriptDocumentRenderer.renderCodeHighlights(document);

        assertThat(document.select("pre.hljs.language-java")).hasSize(1);
        assertThat(document.select("pre .hljs-keyword")).isNotEmpty();
        assertThat(document.select("pre .hljs-string")).isNotEmpty();
    }

    @Test
    @DisplayName("Unlabelled code blocks stay plain")
    void renderCodeHighlights_whenDocumentContainsUnlabelledCodeBlock_keepsFallbackMarkup() {
        var document = Jsoup.parse("""
                <html><body>
                  <table class=\"md-code-block\"><tr><td><pre>class Demo {}</pre></td></tr></table>
                </body></html>
                """);

        TranscriptDocumentRenderer.renderCodeHighlights(document);

        assertThat(document.select("pre.hljs")).isEmpty();
        assertThat(document.select("pre").text()).contains("class Demo");
    }

    @Test
    @DisplayName("Unsupported languages stay plain")
    void renderCodeHighlights_whenDocumentContainsUnsupportedLanguage_keepsFallbackMarkup() {
        var document = Jsoup.parse("""
                <html><body>
                  <table class=\"md-code-block\" data-code-language=\"mermaid\"><tr><td>mermaid</td></tr><tr><td><pre>graph TD;</pre></td></tr></table>
                </body></html>
                """);

        TranscriptDocumentRenderer.renderCodeHighlights(document);

        assertThat(document.select("pre.hljs")).isEmpty();
        assertThat(document.select("pre").text()).contains("graph TD");
    }

    @Test
    @DisplayName("Diagram blocks are not syntax-highlighted before browser rendering")
    void renderCodeHighlights_whenDocumentContainsDiagramBlock_keepsDiagramBlockForBrowserRenderer() {
        var document = Jsoup.parse("""
                <html><body>
                  <table class=\"md-code-block md-diagram-block md-mermaid-block\" data-code-language=\"mermaid\"><tr><td>mermaid</td></tr><tr><td><pre>flowchart TD\nA --> B</pre></td></tr></table>
                </body></html>
                """);

        TranscriptDocumentRenderer.renderCodeHighlights(document);

        assertThat(document.select("pre.hljs")).isEmpty();
        assertThat(document.select("table.md-diagram-block")).hasSize(1);
    }

    @Test
    @DisplayName("LaTeX fallback blocks are not syntax-highlighted")
    void renderCodeHighlights_whenDocumentContainsLatexFallback_keepsMathBlockForMathRenderer() {
        var document = Jsoup.parse("""
                <html><body>
                  <table class=\"md-code-block md-latex-block\" data-code-language=\"latex\"><tr><td>latex</td></tr><tr><td><pre>m = \\frac{Q}{F}</pre></td></tr></table>
                </body></html>
                """);

        TranscriptDocumentRenderer.renderCodeHighlights(document);

        assertThat(document.select("pre.hljs")).isEmpty();
        assertThat(document.select("table.md-latex-block")).hasSize(1);
    }

    @Test
    @DisplayName("Markdown source blocks are highlighted when explicitly labelled")
    void renderCodeHighlights_whenDocumentContainsMarkdownSource_highlightsMarkdownTokens() {
        var document = Jsoup.parse("""
                <html><body>
                  <table class=\"md-code-block\" data-code-language=\"markdown\"><tr><td>markdown</td></tr><tr><td><pre># Title\n\n```java\nclass Demo {}\n```</pre></td></tr></table>
                </body></html>
                """);

        TranscriptDocumentRenderer.renderCodeHighlights(document);

        assertThat(document.select("pre.hljs.language-markdown")).hasSize(1);
        assertThat(document.select("pre .hljs-section")).isNotEmpty();
    }

    private static void writePng(Path path) throws Exception {
        writePng(path, 24, 12);
    }

    private static void writePng(Path path, int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(Color.BLUE);
            graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        } finally {
            graphics.dispose();
        }
        ImageIO.write(image, "png", path.toFile());
    }
}
