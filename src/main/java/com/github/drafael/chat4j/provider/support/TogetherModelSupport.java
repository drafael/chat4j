package com.github.drafael.chat4j.provider.support;

import com.github.drafael.chat4j.provider.api.ReasoningLevel;
import com.github.drafael.chat4j.provider.api.ReasoningOptions;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

/**
 * Hosted-serverless chat catalog refreshed on 2026-12-18; capability snapshots reviewed on 2026-08-15.
 * Kimi K3 and DeepSeek V4 Pro 0813 reasoning controls updated on 2026-10-04.
 *
 * @see <a href="https://docs.together.ai/docs/serverless/models">Together serverless models</a>
 * @see <a href="https://docs.together.ai/docs/deprecations">Together serverless retirements</a>
 * @see <a href="https://docs.together.ai/docs/inference/vision/overview">Together vision</a>
 * @see <a href="https://docs.together.ai/docs/inference/chat/reasoning">Together reasoning</a>
 * @see <a href="https://docs.together.ai/docs/inference/function-calling/overview">Together function calling</a>
 * @see <a href="https://www.together.ai/blog/kimi-k3-guide">Together Kimi K3 guide</a>
 */
public final class TogetherModelSupport {

    private static final String PROVIDER_NAME = "Together";
    private static final String DEFAULT_BASE_URL = "https://api.together.ai/v1";
    private static final String US_BASE_URL = "https://us-api.together.ai/v1";

    private static final String DEEPSEEK_V4_PRO = "deepseek-ai/DeepSeek-V4-Pro";
    private static final String DEEPSEEK_V4_PRO_0813 = "deepseek-ai/DeepSeek-V4-Pro-0813";
    private static final String GLM_5_2 = "zai-org/GLM-5.2";
    private static final String KIMI_K3 = "moonshotai/Kimi-K3";
    private static final String NEMOTRON_3_ULTRA = "nvidia/nemotron-3-ultra-550b-a55b";
    private static final String BEAM = "reflection/Beam-1.0-501B-A23B";
    private static final LocalDate BEAM_RETIREMENT_DATE = LocalDate.of(2026, 12, 18);

    private static final Set<String> SERVERLESS_CHAT_MODELS = Set.of(
            "MiniMaxAI/MiniMax-M3",
            "Qwen/Qwen3.8-2.4T-A95B",
            "Qwen/Qwen3.7-Max",
            "Qwen/Qwen3.6-Plus",
            "Qwen/Qwen3.5-9B",
            KIMI_K3,
            "moonshotai/Kimi-K2.7-Code",
            "moonshotai/Kimi-K2.6",
            GLM_5_2,
            "openai/gpt-oss-20b",
            DEEPSEEK_V4_PRO,
            "deepseek-ai/DeepSeek-V4-Flash-0731",
            NEMOTRON_3_ULTRA,
            "meta-llama/Llama-3.3-70B-Instruct-Turbo",
            "Qwen/Qwen2.5-7B-Instruct-Turbo",
            "google/gemma-4-31B-it",
            "pearl-ai/gemma-4-31b-it",
            "deepcogito/cogito-v2-1-671b",
            "Qwen/Qwen3.7-Plus",
            "google/gemma-3n-E4B-it",
            "LiquidAI/LFM2.5-8B-A1B",
            "thinkingmachines/Inkling-Small",
            "Prism-ML/Ternary-Bonsai-27B",
            "meta-models/Muse-Glimmer-30B",
            "deepseek-ai/DeepSeek-V4.1-Flash",
            "deepseek-ai/DeepSeek-V4.1-Flash-1017",
            "meta-models/Muse-Spark-Open-816B-A42B",
            "MiniMaxAI/MiniMax-M3.1-Flash",
            "nvidia/NVIDIA-Nemotron-3.5-Super-VL",
            "Qwen/Qwen3.8-Flash",
            BEAM,
            "zai-org/GLM-5.3",
            "zai-org/GLM-5.3-Flash",
            "deepseek-ai/DeepSeek-V4.1-Flash-1017-fast",
            "elorian-labs/glimpse-1.0",
            "moonshotai/Kimi-K3.1-Pro",
            "Qwen/Qwen4-Max",
            "ricursive-ai/Ripple-65B-Preview",
            "tencent/Hy4",
            "thinkingmachines/Inkling-2-Small",
            "stepfun-ai/Step-5",
            "deepseek-ai/DeepSeek-V4.1-Flash-1017-spot",
            "deepseek-ai/DeepSeek-V4.1-Flash-1214",
            "deepseek-ai/DeepSeek-V4.1-Flash-1214-fast"
    );

    private static final Set<String> VISION_MODELS = Set.of(
            "Qwen/Qwen3.5-9B",
            "google/gemma-4-31B-it",
            "MiniMaxAI/MiniMax-M3",
            KIMI_K3,
            "moonshotai/Kimi-K2.7-Code",
            "moonshotai/Kimi-K2.6"
    );

    private static final Set<String> TOOL_MODELS = Set.of(
            "thinkingmachines/Inkling",
            "MiniMaxAI/MiniMax-M3",
            "Qwen/Qwen3.5-9B",
            KIMI_K3,
            "moonshotai/Kimi-K2.7-Code",
            "moonshotai/Kimi-K2.6",
            GLM_5_2,
            "openai/gpt-oss-120b",
            "openai/gpt-oss-20b",
            DEEPSEEK_V4_PRO,
            "deepseek-ai/DeepSeek-V4-Flash-0731",
            NEMOTRON_3_ULTRA,
            "meta-llama/Llama-3.3-70B-Instruct-Turbo",
            "Qwen/Qwen2.5-7B-Instruct-Turbo",
            "google/gemma-4-31B-it"
    );

    private static final Set<String> REASONING_MODELS = Set.of(
            "MiniMaxAI/MiniMax-M3",
            DEEPSEEK_V4_PRO,
            DEEPSEEK_V4_PRO_0813,
            GLM_5_2,
            KIMI_K3,
            "moonshotai/Kimi-K2.6",
            "Qwen/Qwen3.6-Plus",
            "Qwen/Qwen3.5-9B",
            "deepcogito/cogito-v2-1-671b",
            NEMOTRON_3_ULTRA,
            "openai/gpt-oss-120b",
            "openai/gpt-oss-20b"
    );

    private static final Set<String> GPT_OSS_MODELS = Set.of(
            "openai/gpt-oss-120b",
            "openai/gpt-oss-20b"
    );

    private static final Set<String> HIGH_MAX_MODELS = Set.of(DEEPSEEK_V4_PRO, DEEPSEEK_V4_PRO_0813, GLM_5_2);

    private TogetherModelSupport() {
    }

    public static boolean isTogether(String providerName) {
        return Strings.CI.equals(StringUtils.trim(providerName), PROVIDER_NAME);
    }

    public static boolean isHostedEndpoint(String baseUrl) {
        return Strings.CS.equalsAny(BaseUrlNormalizer.normalize(baseUrl, ""), DEFAULT_BASE_URL, US_BASE_URL);
    }

    public static boolean isServerlessChatModel(String modelId) {
        return isServerlessChatModel(modelId, LocalDate.now(ZoneOffset.UTC));
    }

    static boolean isServerlessChatModel(String modelId, LocalDate date) {
        String normalized = normalizeModelId(modelId);
        return SERVERLESS_CHAT_MODELS.contains(normalized)
                && (!Strings.CS.equals(normalized, BEAM) || date.isBefore(BEAM_RETIREMENT_DATE));
    }

    public static boolean supportsVision(String baseUrl, String modelId) {
        return isHostedEndpoint(baseUrl) && VISION_MODELS.contains(normalizeModelId(modelId));
    }

    public static boolean supportsTools(String baseUrl, String modelId) {
        return isHostedEndpoint(baseUrl) && TOOL_MODELS.contains(normalizeModelId(modelId));
    }

    public static boolean supportsReasoning(String baseUrl, String modelId) {
        return reasoningMode(baseUrl, modelId) != ReasoningMode.NONE;
    }

    public static List<ReasoningLevel> availableReasoningLevels(String baseUrl, String modelId) {
        return switch (reasoningMode(baseUrl, modelId)) {
            case NONE -> List.of(ReasoningLevel.OFF);
            case BINARY_HYBRID -> List.of(ReasoningLevel.OFF, ReasoningLevel.MEDIUM);
            case KIMI_K3 -> List.of(ReasoningLevel.OFF, ReasoningLevel.LOW, ReasoningLevel.HIGH, ReasoningLevel.MAX);
            case GPT_OSS -> List.of(ReasoningLevel.LOW, ReasoningLevel.MEDIUM, ReasoningLevel.HIGH);
            case HIGH_MAX -> List.of(ReasoningLevel.OFF, ReasoningLevel.HIGH, ReasoningLevel.MAX);
            case NEMOTRON -> List.of(ReasoningLevel.OFF, ReasoningLevel.MEDIUM, ReasoningLevel.HIGH);
        };
    }

    public static ReasoningOptions reasoningOptions(String baseUrl, String modelId) {
        return ReasoningOptions.of(availableReasoningLevels(baseUrl, modelId),
                reasoningMode(baseUrl, modelId) == ReasoningMode.KIMI_K3 ? ReasoningLevel.MAX : ReasoningLevel.MEDIUM);
    }

    private static ReasoningMode reasoningMode(String baseUrl, String modelId) {
        if (!isHostedEndpoint(baseUrl)) {
            return ReasoningMode.NONE;
        }
        String normalizedModelId = normalizeModelId(modelId);
        if (!REASONING_MODELS.contains(normalizedModelId)) {
            return ReasoningMode.NONE;
        }
        if (KIMI_K3.equals(normalizedModelId)) {
            return ReasoningMode.KIMI_K3;
        }
        if (GPT_OSS_MODELS.contains(normalizedModelId)) {
            return ReasoningMode.GPT_OSS;
        }
        if (HIGH_MAX_MODELS.contains(normalizedModelId)) {
            return ReasoningMode.HIGH_MAX;
        }
        if (NEMOTRON_3_ULTRA.equals(normalizedModelId)) {
            return ReasoningMode.NEMOTRON;
        }
        return ReasoningMode.BINARY_HYBRID;
    }

    public static ReasoningRequest reasoningRequest(String baseUrl, String modelId, ReasoningLevel reasoningLevel) {
        ReasoningLevel level = reasoningLevel == null ? ReasoningLevel.OFF : reasoningLevel;
        return switch (reasoningMode(baseUrl, modelId)) {
            case NONE -> ReasoningRequest.none();
            case BINARY_HYBRID -> ReasoningRequest.enabled(level.enabled());
            case KIMI_K3 -> kimiK3Request(level);
            case GPT_OSS -> gptOssRequest(level);
            case HIGH_MAX -> level.enabled()
                    ? ReasoningRequest.effort(level.ordinal() >= ReasoningLevel.EXTRA_HIGH.ordinal() ? "max" : "high")
                    : ReasoningRequest.enabled(false);
            case NEMOTRON -> level.enabled()
                    ? ReasoningRequest.nemotron(level == ReasoningLevel.LOW || level == ReasoningLevel.MEDIUM)
                    : ReasoningRequest.enabled(false);
        };
    }

    public static AgentContinuationMode agentContinuationMode(String baseUrl, String modelId) {
        if (!isHostedEndpoint(baseUrl)) {
            return AgentContinuationMode.NONE;
        }
        return switch (normalizeModelId(modelId)) {
            case DEEPSEEK_V4_PRO -> AgentContinuationMode.DEEPSEEK_EXACT_FIELD;
            case GLM_5_2 -> AgentContinuationMode.GLM_PRESERVED_REASONING;
            default -> AgentContinuationMode.NONE;
        };
    }

    private static ReasoningRequest kimiK3Request(ReasoningLevel level) {
        return switch (level) {
            case OFF -> ReasoningRequest.enabled(false);
            case MINIMAL, LOW -> ReasoningRequest.effort("low");
            case MEDIUM, HIGH -> ReasoningRequest.effort("high");
            case EXTRA_HIGH, MAX, ULTRA -> ReasoningRequest.effort("max");
        };
    }

    private static ReasoningRequest gptOssRequest(ReasoningLevel level) {
        return switch (level) {
            case OFF -> ReasoningRequest.none();
            case MINIMAL, LOW -> ReasoningRequest.effort("low");
            case MEDIUM -> ReasoningRequest.effort("medium");
            case HIGH, EXTRA_HIGH, MAX, ULTRA -> ReasoningRequest.effort("high");
        };
    }

    private static String normalizeModelId(String modelId) {
        return StringUtils.trimToEmpty(modelId);
    }

    private enum ReasoningMode {
        NONE,
        BINARY_HYBRID,
        KIMI_K3,
        GPT_OSS,
        HIGH_MAX,
        NEMOTRON
    }

    public enum AgentContinuationMode {
        NONE,
        DEEPSEEK_EXACT_FIELD,
        GLM_PRESERVED_REASONING
    }

    public record ReasoningRequest(
            boolean enabledPropertyPresent,
            boolean enabled,
            String effort,
            boolean mediumEffort
    ) {
        private static ReasoningRequest none() {
            return new ReasoningRequest(false, false, null, false);
        }

        private static ReasoningRequest enabled(boolean enabled) {
            return new ReasoningRequest(true, enabled, null, false);
        }

        private static ReasoningRequest effort(String effort) {
            return new ReasoningRequest(false, false, effort, false);
        }

        private static ReasoningRequest nemotron(boolean mediumEffort) {
            return new ReasoningRequest(true, true, null, mediumEffort);
        }
    }
}
