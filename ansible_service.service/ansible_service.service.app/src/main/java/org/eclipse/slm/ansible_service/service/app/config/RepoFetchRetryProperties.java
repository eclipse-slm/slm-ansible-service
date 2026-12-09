package org.eclipse.slm.ansible_service.service.app.config;

import org.eclipse.slm.ansible_service.service.app.workspace.RepoFetcher;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Retry of the repository fetch of a job ({@code ansible-service.jobs.repo-fetch-retry.*}). Only transient transport
 * errors (DNS, connection refused/reset, timeouts, HTTP 5xx and 429) are retried, see
 * {@link RepoFetcher#isTransient(Throwable)}; an unknown ref, a missing repository or an authentication failure fails
 * the job right away.
 *
 * @param maxAttempts    attempts in total, including the first one ({@code 1} disables the retry)
 * @param initialBackoff wait before the second attempt; doubled for every further attempt
 * @param maxBackoff     upper bound of a single wait
 */
@ConfigurationProperties(prefix = "ansible-service.jobs.repo-fetch-retry")
public record RepoFetchRetryProperties(
        @DefaultValue("3") int maxAttempts,
        @DefaultValue("10s") Duration initialBackoff,
        @DefaultValue("30s") Duration maxBackoff
) {
    @ConstructorBinding
    public RepoFetchRetryProperties {
        // fail fast on invalid values (validated again by RepoFetcher.Retry with the property names)
        toRetry(maxAttempts, initialBackoff, maxBackoff);
    }

    public RepoFetcher.Retry toRetry() {
        return toRetry(this.maxAttempts, this.initialBackoff, this.maxBackoff);
    }

    private static RepoFetcher.Retry toRetry(int maxAttempts, Duration initialBackoff, Duration maxBackoff) {
        try {
            return new RepoFetcher.Retry(maxAttempts, initialBackoff, maxBackoff);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("ansible-service.jobs.repo-fetch-retry: " + e.getMessage(), e);
        }
    }
}
