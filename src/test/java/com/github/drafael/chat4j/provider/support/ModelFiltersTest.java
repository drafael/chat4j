package com.github.drafael.chat4j.provider.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ModelFiltersTest {

    @ParameterizedTest
    @CsvSource({
            "gpt-5, gpt-6.2-sol", "gpt-5-2025-08-07, gpt-6.2-sol",
            "gpt-5-mini, gpt-6.1-terra", "gpt-5-mini-2025-08-07, gpt-6.1-terra",
            "gpt-5-nano, gpt-6-luna", "gpt-5-nano-2025-08-07, gpt-6-luna",
            "gpt-5-pro, reasoning.mode: pro", "gpt-5-pro-2025-10-06, reasoning.mode: pro",
            "o3, gpt-6.2-sol", "o3-2025-04-16, gpt-6.2-sol",
            "o3-pro, reasoning.mode: pro", "o3-pro-2025-06-10, reasoning.mode: pro"
    })
    @DisplayName("Native OpenAI retirements identify the published replacements")
    void openAiRetirementNotice_retiredNativeId_identifiesReplacement(String model, String replacement) {
        assertThat(ModelFilters.openAiRetirementNotice("OpenAI", "https://api.openai.com/v1/", model))
                .hasValueSatisfying(notice -> assertThat(notice).contains(model, replacement, "December 11, 2026"));
    }

    @ParameterizedTest
    @CsvSource({
            "OpenAI, https://custom.example/v1, gpt-5",
            "OpenAI Codex, https://api.openai.com/v1, gpt-5",
            "OpenRouter, https://openrouter.ai/api/v1, openai/gpt-5",
            "GitHub Copilot, https://api.githubcopilot.com, gpt-5",
            "OpenAI, https://api.openai.com/v1, gpt-5.1",
            "OpenAI, https://api.openai.com/v1, gpt-5-chat-latest"
    })
    @DisplayName("OpenAI retirements do not cross routes or hide similarly named models")
    void openAiRetirementNotice_modelOrRouteNotCovered_returnsEmpty(String provider, String baseUrl, String model) {
        assertThat(ModelFilters.openAiRetirementNotice(provider, baseUrl, model)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "models/gemini-2.5-pro | gemini-3.8-flash | December 1, 2026",
            "gemini-2.5-flash | gemini-3.5-flash-lite | December 1, 2026",
            "gemini-4-argon | gemini-4-carbon | December 15, 2026"
    })
    @DisplayName("Native Gemini redirect notices name the new route and the effective date")
    void googleRedirectNotice_redirectedNativeId_namesDestinationAndDate(String model, String destination, String date) {
        String endpoint = "https://generativelanguage.googleapis.com/v1beta/openai";
        assertThat(ModelFilters.googleRedirectNotice("Google AI", endpoint, model))
                .hasValueSatisfying(notice -> assertThat(notice).contains(destination, date));
        assertThat(ModelFilters.googleRedirectNotice("Google AI", "https://custom.example/v1", model)).isEmpty();
        assertThat(ModelFilters.googleRedirectNotice("GitHub Copilot", "https://api.githubcopilot.com", model)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"gpt-4o", "gpt-4o-2024-11-20", "GPT-4O_2024_08_06", "chatgpt-4o-latest",
            "openai/gpt-4o", "openai/gpt-4o-2024-11-20:extended", "openai/chatgpt-4o-latest"})
    @DisplayName("Retired GPT-4o models are excluded from fresh and cached catalogs")
    void isSupportedChatModelId_retiredGpt4o_excludesModel(String model) {
        assertThat(ModelFilters.isSupportedChatModelId(model)).isFalse();
        assertThat(ModelOrdering.sanitizeAndSortByProvider("OpenAI", List.of(model, "gpt-5.5")))
                .containsExactly("gpt-5.5");
        assertThat(ModelOrdering.sanitizeAndSortByProvider("GitHub Copilot", List.of(model, "gpt-5.5")))
                .containsExactly("gpt-5.5");
        assertThat(ModelOrdering.sanitizeAndSortByProvider("OpenRouter", List.of(model, "openai/gpt-5.5")))
                .containsExactly("openai/gpt-5.5");
    }

    @ParameterizedTest
    @ValueSource(strings = {"gpt-4o-mini", "gpt-4o-mini-2024-07-18", "gpt-4o-mini-search-preview",
            "gpt-4o-search-preview", "gpt-4.1", "openai/gpt-4o-mini", "custom-gpt-4o"})
    @DisplayName("Retiring GPT-4o does not retire separate models or custom names")
    void isSupportedChatModelId_otherModel_remainsSupported(String model) {
        assertThat(ModelFilters.isSupportedChatModelId(model)).isTrue();
        assertThat(ModelOrdering.sanitizeAndSortByProvider("OpenAI", List.of(model))).containsExactly(model);
    }
}
