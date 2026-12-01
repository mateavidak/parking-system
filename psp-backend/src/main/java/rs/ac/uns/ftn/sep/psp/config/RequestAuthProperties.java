package rs.ac.uns.ftn.sep.psp.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Merchant API request authentication settings from {@code app.request-auth} (Z3). */
@ConfigurationProperties("app.request-auth")
public record RequestAuthProperties(
        long timestampWindowSeconds,
        Duration nonceCleanupInterval,
        int maxBodyBytes) {
}
