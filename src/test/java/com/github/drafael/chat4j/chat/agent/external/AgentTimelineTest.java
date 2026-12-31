package com.github.drafael.chat4j.chat.agent.external;

import com.github.drafael.chat4j.provider.api.content.AgentToolActivityMeta;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AgentTimelineTest {

    private final AgentTimeline subject = new AgentTimeline();

    @Test
    @DisplayName("Updating an invocation after more prose keeps its row identity, initial UTF-16 offset and live preview")
    void rows_afterMoreCommentary_updatesInPlace() {
        String before = "Checking 🔎\n";
        String preview = "\033]0;terminal title\007\033[32m<script>\033[0m";
        subject.update(new AgentActivity("a", null, "shell", "Tests", "RUNNING", preview, -1), before.length());
        var original = subject.rows(before);
        String text = before + "Finished.";

        subject.update(new AgentActivity("a", "", "shell", "Tests", "COMPLETED", "", 8000), text.length());
        var rows = subject.rows(text);

        assertThat(rows).extracting(AgentTimeline.Row::text).containsExactly(before, "", "Finished.");
        assertThat(rows).extracting(AgentTimeline.Row::isText).containsExactly(true, false, true);
        assertThat(rows.get(1).id()).isEqualTo(original.get(1).id());
        assertThat(rows.get(1).title()).contains("Completed", "Tests", "8s");
        assertThat(rows.get(1).detail()).isEqualTo("<script>");
        assertThat(rows.get(1).toString()).doesNotContain("<script>");
        assertThat(subject.snapshot()).containsExactly(
                new AgentToolActivityMeta("a", "Tests", "COMPLETED", "", "", before.length(), "", "shell", 8000)
        );
    }

    @Test
    @DisplayName("Matching calls without invocation IDs remain distinct occurrences, including after reload")
    void update_whenIdsAreMissing_keepsSeparateCalls() {
        var call = new AgentActivity(null, null, "shell", "Tests", "RUNNING", "", -1);

        subject.update(call, 0);
        subject.update(call, 0);

        var snapshot = subject.snapshot();
        assertThat(snapshot).hasSize(2).extracting(AgentToolActivityMeta::invocationId).doesNotHaveDuplicates();
        assertThat(subject.rows("")).extracting(AgentTimeline.Row::id).doesNotHaveDuplicates()
                .containsExactlyElementsOf(AgentTimeline.restore("", snapshot).stream().map(AgentTimeline.Row::id).toList());
    }

    @Test
    @DisplayName("Only adjacent successful exploration is grouped; failures and commentary separate groups")
    void rows_consecutiveExploration_groupsInPresentationOnly() {
        subject.update(new AgentActivity("a", "", "read", "Read A", "COMPLETED", "excerpt", 21), 0);
        subject.update(new AgentActivity("b", "", "search", "Search B", "COMPLETED", "", -1), 0);
        subject.update(new AgentActivity("c", "", "list", "List C", "FAILED", "error", -1), 0);
        subject.update(new AgentActivity("d", "", "list", "List D", "COMPLETED", "", -1), 0);
        subject.update(new AgentActivity("e", "", "search", "Search E", "COMPLETED", "", -1), 4);
        subject.update(new AgentActivity("f", "", "search", "Search F", "COMPLETED", "", -1), 4);

        var rows = subject.rows("Next");

        assertThat(subject.snapshot()).hasSize(6);
        assertThat(rows).hasSize(5);
        assertThat(rows.getFirst().title()).contains("Explored workspace", "1 read", "1 search");
        assertThat(rows.getFirst().detail()).containsSubsequence("Read A", "21ms", "excerpt", "Search B");
        assertThat(rows.get(1).title()).contains("Failed", "List C");
        assertThat(rows.get(2).title()).contains("List D");
        assertThat(rows.get(3).text()).isEqualTo("Next");
        assertThat(rows.getLast().title()).contains("2 searches");
        assertThat(AgentTimeline.restore("Next", subject.snapshot())).extracting(AgentTimeline.Row::title)
                .containsExactlyElementsOf(rows.stream().map(AgentTimeline.Row::title).toList());
    }

    @Test
    @DisplayName("Code Mode retains failed nested operations on success, even across repeated and out-of-order updates")
    void rows_codeModeWithChildFailure_showsFailureLiveAndAfterReload() {
        subject.update(new AgentActivity("1", "p", "read", "Read A", "RUNNING", "", -1), 0);
        subject.update(new AgentActivity("p", "", "codemode", "Code Mode", "RUNNING", "", -1), 0);
        subject.update(new AgentActivity("1", "p", "read", "Read A", "FAILED", "private error", 42), 0);
        subject.update(new AgentActivity("2", "p", "search", "Search B", "COMPLETED", "", -1), 0);
        String detail = "JavaScript\nalert('private')\n\nOutput\nprivate result";
        subject.update(new AgentActivity("p", "", "codemode", "Code Mode", "COMPLETED", detail, 75), 0);

        var live = subject.rows("");
        var restored = AgentTimeline.restore("", subject.snapshot());

        assertThat(live).hasSize(1);
        assertThat(live.getFirst().title()).startsWith("✗ Failed").contains("Completed", "Code Mode", "2 operations");
        assertThat(live.getFirst().detail()).containsSubsequence("Operations\n  ", "Read A", "private error", "Search B", detail);
        assertThat(restored).hasSize(1);
        assertThat(restored.getFirst().title()).isEqualTo(live.getFirst().title());
        assertThat(restored.getFirst().detail()).containsSubsequence("Failed", "Read A", "42ms", "Search B", "Detailed output was not saved")
                .doesNotContain("private", "JavaScript", "Output");
    }

    @Test
    @DisplayName("A reused child ID cannot replace a call in a parallel subagent's subtree")
    void rows_identicalChildIds_correlatesByParent() {
        subject.update(new AgentActivity("a", "", "agent", "First", "RUNNING", "", -1), 0);
        subject.update(new AgentActivity("b", "", "agent", "Second", "RUNNING", "", -1), 0);
        subject.update(new AgentActivity("same", "a", "read", "Read A", "COMPLETED", "alpha", -1), 0);
        subject.update(new AgentActivity("same", "b", "read", "Read B", "AWAITING_APPROVAL", "beta", -1), 0);

        var rows = subject.rows("");

        assertThat(rows).hasSize(2);
        assertThat(rows.getFirst().detail()).contains("Read A", "alpha").doesNotContain("beta");
        assertThat(rows.getLast().detail()).contains("Read B", "beta").doesNotContain("alpha");
        assertThat(rows.getLast().title()).startsWith("? Awaiting approval");
    }

    @Test
    @DisplayName("Invalid offsets and circular parent links cannot drop activities or split a Unicode character")
    void restore_malformedMetadata_keepsContentAndCallsVisible() {
        var first = new AgentToolActivityMeta("a", "Read A", "FAILED", "", "", 1, "b", "read", -1);
        var second = new AgentToolActivityMeta("b", "Read B", "COMPLETED", "", "", 1, "a", "read", -1);
        var last = new AgentToolActivityMeta("c", "Read C", "COMPLETED", "", "", 90, "missing", "read", -1);

        var rows = AgentTimeline.restore("🔎Done", List.of(first, second, last));

        assertThat(rows).extracting(AgentTimeline.Row::text).containsExactly("🔎", "", "Done", "");
        assertThat(rows.get(1).detail()).contains("Read A");
        assertThat(rows.get(1).title()).contains("Read B");
        assertThat(rows.getLast().title()).contains("Read C");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CANCELLED", "INTERRUPTED"})
    @DisplayName("Settling a turn affects only unfinished calls and ignores late events")
    void finish_pendingCalls_settlesOnce(String status) {
        for (String state : List.of("PENDING", "RUNNING", "AWAITING_APPROVAL", "FAILED", "SKIPPED", "COMPLETED")) {
            subject.update(new AgentActivity(state, "", "tool", "Example", state, "", -1), 0);
        }

        subject.finish(status);
        subject.update(new AgentActivity("RUNNING", "", "tool", "Example", "COMPLETED", "", -1), 0);

        assertThat(subject.snapshot()).extracting(AgentToolActivityMeta::status)
                .containsExactly(status, status, status, "FAILED", "SKIPPED", "COMPLETED");
    }

    @Test
    @DisplayName("Legacy summaries precede unsplit prose and are not repeated alongside ordered activities")
    void restore_legacyAndOrderedMetadata_displaysOnlyOneRepresentation() {
        var legacy = new AgentToolActivityMeta("old", "legacy", "SUCCEEDED", "", "");
        var ordered = new AgentToolActivityMeta("new", "ordered", "COMPLETED", "", "", 2, "", "tool", -1);

        var historical = AgentTimeline.restore("Text", List.of(legacy));
        var mixed = AgentTimeline.restore("Text", List.of(legacy, ordered));

        assertThat(historical).extracting(AgentTimeline.Row::text).containsExactly("", "Text");
        assertThat(historical.getFirst().title()).contains("legacy");
        assertThat(mixed).extracting(AgentTimeline.Row::text).containsExactly("Te", "", "xt");
        assertThat(mixed.get(1).title()).contains("ordered");
    }
}
