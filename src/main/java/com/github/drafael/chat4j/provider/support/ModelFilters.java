package com.github.drafael.chat4j.provider.support;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

public final class ModelFilters {

    private static final Set<String> EXCLUDED_KEYWORDS = Set.of(
        "embed",
        "whisper",
        "dall-e",
        "tts",
        "davinci",
        "babbage",
        "moderation"
    );

    private static final Pattern RETIRED_GPT4O = Pattern.compile(
            "(?:openai/)?(?:gpt-4o(?:[-_]20\\d{2}[-_]\\d{2}[-_]\\d{2})?|chatgpt-4o-latest)(?::[^/]+)?",
            Pattern.CASE_INSENSITIVE
    );

    private ModelFilters() {
    }

    public static boolean isSupportedChatModelId(String modelId) {
        String normalized = modelId.toLowerCase(Locale.ROOT);
        return !isRetiredChatModelId(modelId) && EXCLUDED_KEYWORDS.stream().noneMatch(normalized::contains);
    }

    public static boolean isRetiredChatModelId(String modelId) {
        return RETIRED_GPT4O.matcher(StringUtils.trimToEmpty(modelId)).matches();
    }

    public static Optional<String> openAiRetirementNotice(String providerName, String baseUrl, String modelId) {
        if (!Strings.CS.equals(providerName, "OpenAI")
                || !Strings.CS.equals(BaseUrlNormalizer.normalize(baseUrl, ""), "https://api.openai.com/v1")) {
            return Optional.empty();
        }
        // https://developers.openai.com/api/docs/deprecations lists these exact IDs for December 11, 2026.
        String replacement = switch (StringUtils.trimToEmpty(modelId)) {
            case "gpt-5", "gpt-5-2025-08-07", "o3", "o3-2025-04-16" -> "gpt-6.2-sol";
            case "gpt-5-mini", "gpt-5-mini-2025-08-07" -> "gpt-6.1-terra";
            case "gpt-5-nano", "gpt-5-nano-2025-08-07" -> "gpt-6-luna";
            case "gpt-5-pro", "gpt-5-pro-2025-10-06", "o3-pro", "o3-pro-2025-06-10" ->
                    "gpt-6.2-sol (Pro migration uses reasoning.mode: pro in the Responses API)";
            default -> null;
        };
        return Optional.ofNullable(replacement).map(model ->
                "OpenAI retired %s on December 11, 2026. Choose a model before sending. Suggested replacement: %s."
                        .formatted(modelId, model));
    }

    public static Optional<String> googleRedirectNotice(String providerName, String baseUrl, String modelId) {
        if (!Strings.CS.equals(providerName, "Google AI") || !Strings.CS.equals(
                BaseUrlNormalizer.normalize(baseUrl, ""), "https://generativelanguage.googleapis.com/v1beta/openai"
        )) {
            return Optional.empty();
        }
        // https://aistudio.google.com/docs/deprecations lists the redirects, not hard shutdowns.
        return switch (Strings.CS.removeStart(StringUtils.trimToEmpty(modelId), "models/")) {
            case "gemini-2.5-pro" -> Optional.of("Google AI routes Gemini 2.5 Pro to gemini-3.8-flash from December 1, 2026.");
            case "gemini-2.5-flash" -> Optional.of("Google AI routes Gemini 2.5 Flash to gemini-3.5-flash-lite from December 1, 2026.");
            case "gemini-4-argon" -> Optional.of("Google AI routes Gemini 4 Argon to gemini-4-carbon at Carbon rates from December 15, 2026.");
            default -> Optional.empty();
        };
    }

    public static boolean isSupportedChatModelId(String providerName, String modelId) {
        boolean groqProvider = providerName != null && "Groq".equalsIgnoreCase(providerName.trim());
        return isSupportedChatModelId(modelId)
                && (!groqProvider || !modelId.toLowerCase(Locale.ROOT).startsWith("canopylabs/orpheus-"));
    }
}
