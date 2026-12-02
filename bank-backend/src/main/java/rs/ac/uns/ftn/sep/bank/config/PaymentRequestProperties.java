package rs.ac.uns.ftn.sep.bank.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Payment request (form) rules ({@code app.payment-request}). */
@ConfigurationProperties("app.payment-request")
public record PaymentRequestProperties(
        int ttlMinutes,
        long expiryPollMs,
        int callbackRetries,
        int callbackTimeoutSeconds,
        int paymentIdBytes) {
}
