package org.eclipse.slm.ansible_service.service.app.config;

import org.eclipse.slm.ansible_service.service.app.workspace.RepoFetcher;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RepoFetchRetryPropertiesTest {

    private static final String PREFIX = "ansible-service.jobs.repo-fetch-retry";

    private static RepoFetchRetryProperties bind(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values)).bindOrCreate(PREFIX, RepoFetchRetryProperties.class);
    }

    @Test
    void defaultsToThreeAttemptsOverThirtySeconds() {
        var retry = bind(Map.of()).toRetry();

        assertThat(retry).isEqualTo(RepoFetcher.Retry.defaults());
        assertThat(retry.maxAttempts()).isEqualTo(3);
        assertThat(retry.initialBackoff()).isEqualTo(Duration.ofSeconds(10));
        assertThat(retry.maxBackoff()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void bindsConfiguredValues() {
        var retry = bind(Map.of(PREFIX + ".max-attempts", "5", PREFIX + ".initial-backoff", "2s",
                PREFIX + ".max-backoff", "1m")).toRetry();

        assertThat(retry).isEqualTo(new RepoFetcher.Retry(5, Duration.ofSeconds(2), Duration.ofMinutes(1)));
    }

    @Test
    void oneAttemptDisablesTheRetry() {
        assertThat(bind(Map.of(PREFIX + ".max-attempts", "1")).toRetry().maxAttempts()).isEqualTo(1);
    }

    @Test
    void invalidValuesFailFastNamingTheProperty() {
        assertThatThrownBy(() -> new RepoFetchRetryProperties(0, Duration.ofSeconds(10), Duration.ofSeconds(30)))
                .hasMessage(PREFIX + ": max-attempts must be >= 1");
        assertThatThrownBy(() -> new RepoFetchRetryProperties(3, Duration.ofSeconds(10), Duration.ofSeconds(5)))
                .hasMessage(PREFIX + ": max-backoff must be >= initial-backoff");
    }
}
