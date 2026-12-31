package com.github.drafael.chat4j.provider.capability.chat.impl;

import com.github.drafael.chat4j.provider.api.content.CitationKind;
import com.github.drafael.chat4j.provider.api.content.CitationRef;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CitationAccumulatorTest {

    @Test
    @DisplayName("Repeated source placements keep one source number and distinct response spans")
    void addNew_whenSourceAppearsAtDistinctResponseSpans_emitsEachPlacementWithStableNumber() {
        var subject = new CitationAccumulator();
        var first = webCitation(4L, 10L);
        var second = webCitation(20L, 26L);

        CitationRef numberedFirst = subject.addNew(first).orElseThrow();
        CitationRef numberedSecond = subject.addNew(second).orElseThrow();

        assertThat(numberedFirst.number()).isEqualTo(1);
        assertThat(numberedSecond.number()).isEqualTo(1);
        assertThat(numberedFirst.responseStartIndex()).isEqualTo(4L);
        assertThat(numberedSecond.responseStartIndex()).isEqualTo(20L);
    }

    @Test
    @DisplayName("Duplicate streamed annotations are emitted only once")
    void addNew_whenSourceAndResponseSpanRepeat_ignoresDuplicateEvent() {
        var subject = new CitationAccumulator();
        var citation = webCitation(4L, 10L);

        assertThat(subject.addNew(citation)).isPresent();
        assertThat(subject.addNew(citation)).isEmpty();
    }

    @Test
    @DisplayName("Equivalent web URLs keep the first citation and its original URL")
    void add_whenWebUrlsAreEquivalent_keepsFirstCitation() {
        var subject = new CitationAccumulator();
        var first = webCitation(null, null).toBuilder()
                .url("HTTPS://EXAMPLE.COM:443/#section")
                .title("First title")
                .build();
        var equivalent = first.toBuilder().url("https://example.com").title("Later title").build();
        var distinct = first.toBuilder().url("https://example.com/other").build();

        assertThat(subject.add(first)).isEqualTo(first.withNumber(1));
        assertThat(subject.add(equivalent)).isEqualTo(first.withNumber(1));
        assertThat(subject.add(distinct)).isEqualTo(distinct.withNumber(2));
    }

    @Test
    @DisplayName("Web citation identity preserves path case, non-root slashes, query data and punctuation")
    void add_whenWebUrlsHaveMeaningfulDifferences_assignsDistinctNumbers() {
        var subject = new CitationAccumulator();
        var citation = webCitation(null, null);
        String[] urls = {
                "https://example.com/Page",
                "https://example.com/page",
                "https://example.com/page/",
                "https://example.com/page.",
                "https://example.com/page?q=value",
                "https://example.com/page?q=other",
                "https://example.com/page?q=value."
        };

        for (int index = 0; index < urls.length; index++) {
            var source = citation.toBuilder().url(urls[index]).build();
            assertThat(subject.add(source)).isEqualTo(source.withNumber(index + 1));
        }
    }

    @Test
    @DisplayName("Equivalent streamed URLs suppress duplicate spans and preserve new placements")
    void addNew_whenEquivalentWebUrlsRepeat_emitsOnlyDistinctPlacements() {
        var subject = new CitationAccumulator();
        var first = webCitation(4L, 10L).toBuilder().url("http://EXAMPLE.COM:80/#first").build();
        var duplicate = first.toBuilder().url("http://example.com#second").build();
        var later = duplicate.toBuilder()
                .title("Later title")
                .responseStartIndex(20L)
                .responseEndIndex(26L)
                .build();

        assertThat(subject.addNew(first)).contains(first.withNumber(1));
        assertThat(subject.addNew(duplicate)).isEmpty();
        assertThat(subject.addNew(later)).contains(later.withNumber(1));
        assertThat(subject.add(later)).isEqualTo(first.withNumber(1));
    }

    @Test
    @DisplayName("Web citations without a normalizable URL retain their legacy identity")
    void add_whenWebUrlCannotBeNormalized_usesLegacyIdentity() {
        var subject = new CitationAccumulator();
        var malformed = webCitation(null, null).toBuilder().url("relative/path/#").build();
        var equivalent = malformed.toBuilder().url("relative/path").build();
        var urlLess = malformed.toBuilder().url("").build();
        var blankUrl = urlLess.toBuilder().url(" ").build();
        var differentTitle = urlLess.toBuilder().title("Different title").build();

        assertThat(subject.add(malformed)).isEqualTo(malformed.withNumber(1));
        assertThat(subject.add(equivalent)).isEqualTo(malformed.withNumber(1));
        assertThat(subject.add(urlLess)).isEqualTo(urlLess.withNumber(2));
        assertThat(subject.add(blankUrl)).isEqualTo(urlLess.withNumber(2));
        assertThat(subject.add(differentTitle)).isEqualTo(differentTitle.withNumber(3));
    }

    @Test
    @DisplayName("Non-web citations retain their legacy URL identity")
    void add_whenCitationIsNotWeb_usesLegacyUrlIdentity() {
        var subject = new CitationAccumulator();
        var first = webCitation(null, null).toBuilder()
                .kind(CitationKind.DOCUMENT_PAGE)
                .url("https://example.com/page/")
                .build();
        var equivalent = first.toBuilder().url("https://example.com/page").build();
        var distinct = first.toBuilder().url("https://EXAMPLE.COM/page").build();

        assertThat(subject.add(first)).isEqualTo(first.withNumber(1));
        assertThat(subject.add(equivalent)).isEqualTo(first.withNumber(1));
        assertThat(subject.add(distinct)).isEqualTo(distinct.withNumber(2));
    }

    private CitationRef webCitation(Long start, Long end) {
        return CitationRef.builder()
                .kind(CitationKind.WEB)
                .title("Example")
                .url("https://example.com")
                .responseStartIndex(start)
                .responseEndIndex(end)
                .build();
    }
}
