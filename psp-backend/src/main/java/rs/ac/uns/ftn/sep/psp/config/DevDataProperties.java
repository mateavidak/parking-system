package rs.ac.uns.ftn.sep.psp.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Development seed data (profile dev only), from {@code app.dev-data} (Z6). */
@ConfigurationProperties("app.dev-data")
public record DevDataProperties(
        String merchantCode,
        String merchantName,
        String apiKey,
        String sharedSecret,
        String successUrl,
        String failedUrl,
        String errorUrl,
        String webhookUrl,
        String paymentMethodCode,
        String paymentMethodConfig,
        String adminUsername,
        String adminEmail,
        String adminPassword) {
}
