package rs.ac.uns.ftn.sep.psp.payment;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Payment rules from {@code app.payment}. */
@ConfigurationProperties("app.payment")
public record PaymentProperties(
        int tokenTtlMinutes,
        int bankTimeoutSeconds,
        long outboxPollMs,
        List<Duration> outboxRetryDelays,
        int outboxBatchSize,
        int outboxLeaseSeconds,
        int webhookTimeoutSeconds,
        long reconcilePollMs,
        int reconcileAfterMinutes) {

    public PaymentProperties {
        outboxRetryDelays = outboxRetryDelays == null ? List.of() : List.copyOf(outboxRetryDelays);
        if (outboxRetryDelays.isEmpty()) {
            throw new IllegalStateException("app.payment.outbox-retry-delays must not be empty");
        }
    }

    /**
     * Maximum number of webhook delivery attempts: the first send plus one retry after each
     * configured delay (6 delays -> 7 attempts).
     */
    public int maxWebhookAttempts() {
        return outboxRetryDelays.size() + 1;
    }
}
