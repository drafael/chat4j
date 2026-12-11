package com.github.drafael.chat4j.provider.support;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import lombok.NonNull;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;

import java.net.URI;

public final class AnthropicApiVersion {
    public static final String HEADER = "anthropic-version";
    public static final String LEGACY = "2023-06-01";
    private static final String CURRENT = "2026-10-21";

    private AnthropicApiVersion() {
    }

    public static AnthropicOkHttpClient.Builder sdkClientBuilder(String baseUrl, String apiKey) {
        AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder()
                .baseUrl(baseUrl)
                .replaceHeaders(HEADER, forEndpoint(URI.create(baseUrl)));
        if (StringUtils.isNotBlank(apiKey)) {
            // The 3.x client sends .apiKey() as Bearer; retain the existing API-key header.
            builder.replaceHeaders("x-api-key", apiKey);
        }
        return builder;
    }

    public static String forEndpoint(@NonNull URI endpoint) {
        // The SDK's new default only applies to native Claude API traffic.
        boolean nativeEndpoint = Strings.CI.equals(endpoint.getScheme(), "https")
                && Strings.CI.equals(endpoint.getHost(), "api.anthropic.com")
                && (endpoint.getPort() == -1 || endpoint.getPort() == 443);
        return nativeEndpoint ? CURRENT : LEGACY;
    }
}
