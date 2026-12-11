package com.github.drafael.chat4j.provider.support;

import com.anthropic.core.http.HttpRequest;
import com.anthropic.core.http.Interceptor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.net.URI;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnthropicApiVersionTest {

    @Test
    @DisplayName("The native SDK request uses exactly one current version header and the existing API-key auth")
    void sdkClientBuilder_whenCreatingNativeRequest_sendsCurrentVersionAndApiKey() {
        var request = new AtomicReference<HttpRequest>();
        var subject = AnthropicApiVersion.sdkClientBuilder("https://api.anthropic.com", "test-key")
                .maxRetries(0)
                .addInterceptor(Interceptor.syncOnly((client, outgoing, options) -> {
                    request.set(outgoing);
                    throw new AssertionError("Captured before network access");
                }))
                .build();
        try {
            assertThatThrownBy(() -> subject.models().list()).isInstanceOf(AssertionError.class)
                    .hasMessage("Captured before network access");
            assertThat(request.get().headers().values("anthropic-version")).containsExactly("2026-10-21");
            assertThat(request.get().headers().values("x-api-key")).containsExactly("test-key");
            assertThat(request.get().headers().values("Authorization")).isEmpty();
        } finally {
            subject.close();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "https://api.anthropic.com, 2026-10-21",
            "https://api.anthropic.com:443/v1/models, 2026-10-21",
            "http://api.anthropic.com, 2023-06-01",
            "https://api.anthropic.com:8443/v1/messages, 2023-06-01",
            "https://api.anthropic.com.proxy.test/v1/messages, 2023-06-01",
            "https://api.deepseek.com/anthropic/v1/messages, 2023-06-01",
            "https://api.githubcopilot.com/v1/messages, 2023-06-01"
    })
    @DisplayName("Only the native Claude API origin opts into the new Anthropic API version")
    void forEndpoint_whenOriginVaries_preservesCompatibilityVersion(String endpoint, String expected) {
        assertThat(AnthropicApiVersion.forEndpoint(URI.create(endpoint))).isEqualTo(expected);
    }
}
