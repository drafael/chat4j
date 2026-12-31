package com.github.drafael.chat4j.provider.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class ModelOrderingTest {

    @Test
    @DisplayName("Dated model IDs are prioritized and blank entries are removed")
    void sanitizeAndSortByRecency_whenModelIdsIncludeDates_returnsNewestDateFirst() {
        List<String> sorted = ModelOrdering.sanitizeAndSortByRecency(List.of(
                "  ",
                "claude-3-5-haiku-20241022",
                "claude-3-7-sonnet-20250219",
                "claude-3-5-haiku-20241022"
        ));

        assertThat(sorted).containsExactly(
                "claude-3-7-sonnet-20250219",
                "claude-3-5-haiku-20241022"
        );
    }

    @Test
    @DisplayName("Control characters are rejected from provider model IDs")
    void sanitizeAndSortByRecency_whenModelIdsContainControlCharacters_removesUnsafeEntries() {
        List<String> sorted = ModelOrdering.sanitizeAndSortByRecency(List.of(
                "safe-model",
                "injected-model\nphantom-model",
                "tabbed\tmodel"
        ));

        assertThat(sorted).containsExactly("safe-model");
    }

    @Test
    @DisplayName("Non-dated models are listed before dated models")
    void sanitizeAndSortByRecency_whenMixedDateSuffixes_returnsNonDatedBeforeDated() {
        List<String> sorted = ModelOrdering.sanitizeAndSortByRecency(List.of(
                "claude-sonnet-4-5-20250929",
                "claude-sonnet-4-6",
                "claude-opus-4-5-20251101",
                "claude-opus-4-6"
        ));

        assertThat(sorted).containsExactly(
                "claude-sonnet-4-6",
                "claude-opus-4-6",
                "claude-sonnet-4-5-20250929",
                "claude-opus-4-5-20251101"
        );
    }

    @Test
    @DisplayName("Natural version ordering is used when date suffixes are absent")
    void sanitizeAndSortByRecency_whenNoDates_returnsVersionDescendingOrder() {
        List<String> sorted = ModelOrdering.sanitizeAndSortByRecency(List.of(
                "llama-3.1-8b-instant",
                "llama-3.3-70b-versatile",
                "llama-2.2-13b"
        ));

        assertThat(sorted).containsExactly(
                "llama-3.3-70b-versatile",
                "llama-3.1-8b-instant",
                "llama-2.2-13b"
        );
    }

    @Test
    @DisplayName("Prefixed models are ordered by provider and then by descending version")
    void sanitizeAndSortByRecency_whenModelsHaveProviderPrefix_returnsPrefixThenVersionOrder() {
        List<String> sorted = ModelOrdering.sanitizeAndSortByRecency(List.of(
                "openai/gpt-4.1",
                "anthropic/claude-3.5",
                "openai/gpt-4.2",
                "google/gemini-2.5",
                "anthropic/claude-3.7"
        ));

        assertThat(sorted).containsExactly(
                "anthropic/claude-3.7",
                "anthropic/claude-3.5",
                "google/gemini-2.5",
                "openai/gpt-4.2",
                "openai/gpt-4.1"
        );
    }

    @Test
    @DisplayName("Mixed catalogs put ordinary IDs first in every permutation of the former comparison cycle")
    void sanitizeAndSortByRecency_whenCatalogIsMixed_returnsSameOrderForEveryPermutation() {
        String ordinary = "middle-3";
        String alpha = "alpha/model-2";
        String zeta = "zeta/model-10";

        for (List<String> catalog : List.of(
                List.of(ordinary, alpha, zeta),
                List.of(ordinary, zeta, alpha),
                List.of(alpha, ordinary, zeta),
                List.of(alpha, zeta, ordinary),
                List.of(zeta, ordinary, alpha),
                List.of(zeta, alpha, ordinary)
        )) {
            assertThat(ModelOrdering.sanitizeAndSortByRecency(catalog))
                    .as("catalog %s", catalog)
                    .containsExactly(ordinary, alpha, zeta);
        }
    }

    @Test
    @DisplayName("Mixed catalogs keep version and date recency within ordinary IDs and each provider group")
    void sanitizeAndSortByRecency_whenMixedCatalogIncludesDates_returnsGroupThenRecencyOrder() {
        List<String> sorted = ModelOrdering.sanitizeAndSortByRecency(List.of(
                "Zulu/model-99",
                "model-2-20260101",
                "alpha/model-10_2025_01_01",
                "model-2",
                "ALPHA/model-2-20260101",
                "model-10_2024_12_31",
                "alpha/model-2",
                "model-10-20250101",
                "Alpha/model-10-20250102",
                "model-10",
                "ALPHA/model-10"
        ));

        assertThat(sorted).containsExactly(
                "model-10",
                "model-2",
                "model-10-20250101",
                "model-10_2024_12_31",
                "model-2-20260101",
                "ALPHA/model-10",
                "alpha/model-2",
                "Alpha/model-10-20250102",
                "alpha/model-10_2025_01_01",
                "ALPHA/model-2-20260101",
                "Zulu/model-99"
        );
    }

    @Test
    @DisplayName("A slash with a missing prefix or suffix does not make an ID provider-prefixed")
    void sanitizeAndSortByRecency_whenSlashHasEmptySide_treatsIdAsOrdinary() {
        List<String> sorted = ModelOrdering.sanitizeAndSortByRecency(List.of(
                "  zeta-10/  ",
                "  Omega / model-2  ",
                "  /zeta-2-20250101  ",
                "zeta-10/"
        ));

        assertThat(sorted).containsExactly("zeta-10/", "/zeta-2-20250101", "Omega / model-2");
    }

    @Test
    @DisplayName("Dated models are ordered by descending date within each base model")
    void sanitizeAndSortByRecency_whenOnlyDatedModels_returnsBaseThenDateDescendingOrder() {
        List<String> sorted = ModelOrdering.sanitizeAndSortByRecency(List.of(
                "claude-sonnet-4-5-20250801",
                "claude-sonnet-4-5-20250929",
                "claude-opus-4-5-20251101"
        ));

        assertThat(sorted).containsExactly(
                "claude-sonnet-4-5-20250929",
                "claude-sonnet-4-5-20250801",
                "claude-opus-4-5-20251101"
        );
    }

    @Test
    @DisplayName("Google AI model IDs are normalized by removing the models/ prefix")
    void sanitizeAndSortByProvider_whenProviderIsGoogleAi_returnsModelsWithoutPrefix() {
        List<String> sorted = ModelOrdering.sanitizeAndSortByProvider("Google AI", List.of(
                "models/gemini-2.0-flash",
                "gemini-2.0-flash",
                "models/gemini-2.5-pro"
        ));

        assertThat(sorted).containsExactly(
                "gemini-2.5-pro",
                "gemini-2.0-flash"
        );
    }

    @Test
    @DisplayName("Ollama model IDs are sorted in natural ascending order")
    void sanitizeAndSortByProvider_whenProviderIsOllama_returnsNaturallyAscendingOrder() {
        List<String> sorted = ModelOrdering.sanitizeAndSortByProvider("Ollama", List.of(
                "llama3.2:latest",
                "llama3.10:latest",
                "llama2:13b",
                "llama3.2:latest"
        ));

        assertThat(sorted).containsExactly(
                "llama2:13b",
                "llama3.2:latest",
                "llama3.10:latest"
        );
    }

    @Test
    @DisplayName("Groq model ordering excludes speech models from cached chat catalogs")
    void sanitizeAndSortByProvider_whenProviderIsGroq_filtersSpeechModels() {
        List<String> sorted = ModelOrdering.sanitizeAndSortByProvider("Groq", List.of(
                "llama-3.3-70b-versatile",
                "canopylabs/orpheus-v1-english",
                "canopylabs/orpheus-arabic-saudi",
                "whisper-large-v3-turbo"
        ));

        assertThat(sorted).containsExactly("llama-3.3-70b-versatile");
    }

    @Test
    @DisplayName("Together model ordering publishes only exact reviewed serverless IDs")
    void sanitizeAndSortByProvider_whenProviderIsTogether_filtersUnknownAndWrongCaseIds() {
        List<String> sorted = ModelOrdering.sanitizeAndSortByProvider(" together ", List.of(
                " Qwen/Qwen3.5-9B ",
                "Qwen/Qwen3.5-9B",
                "qwen/qwen3.5-9b",
                "unknown/dedicated-model",
                "MiniMaxAI/MiniMax-M3",
                "Qwen/Qwen3.5-9B\nother"
        ));

        assertThat(sorted).containsExactly("MiniMaxAI/MiniMax-M3", "Qwen/Qwen3.5-9B");
    }

    @Test
    @DisplayName("Copilot alias filtering is independent of the system locale")
    void sanitizeAndSortByProvider_whenDefaultLocaleIsTurkish_filtersLegacyAliases() {
        Locale previousLocale = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));

            List<String> sorted = ModelOrdering.sanitizeAndSortByProvider("GitHub Copilot", List.of(
                    "GPT-4O-MINI-2024-07-18",
                    "gpt-4o-mini"
            ));

            assertThat(sorted).containsExactly("gpt-4o-mini");
        } finally {
            Locale.setDefault(previousLocale);
        }
    }

    @Test
    @DisplayName("Copilot catalogs exclude retired GPT-4o and GPT-3.5 while retaining canonical GPT-4o mini")
    void sanitizeAndSortByProvider_whenProviderIsCopilot_filtersLegacyAliases() {
        List<String> sorted = ModelOrdering.sanitizeAndSortByProvider("GitHub Copilot", List.of(
                "gpt-4o-mini-2024-07-18",
                "gpt-4o-2024-11-20",
                "gpt-3.5-turbo-0613",
                "gpt-3.5-turbo",
                "gpt-4o-mini",
                "gpt-4o",
                "gpt-5.4"
        ));

        assertThat(sorted).containsExactly("gpt-5.4", "gpt-4o-mini");
    }
}
