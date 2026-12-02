package rs.ac.uns.ftn.sep.psp.notification;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;

import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import rs.ac.uns.ftn.sep.psp.config.HttpClientConfig;
import rs.ac.uns.ftn.sep.psp.payment.PaymentProperties;
import rs.ac.uns.ftn.sep.psp.security.HmacSigner;

/**
 * Sends one webhook (Z4): headers X-Event-Id, X-Timestamp and
 * X-Signature = hex(HMAC-SHA256(sharedSecret, X-Timestamp + "." + rawBody)). HTTPS with the CA from
 * the "client" SSL bundle; certificates are always verified.
 */
@Component
public class WebhookClient {

    private final RestClient restClient;
    private final HmacSigner hmacSigner;
    private final Clock clock;

    public WebhookClient(RestClient.Builder restClientBuilder, SslBundles sslBundles, HmacSigner hmacSigner,
            PaymentProperties properties, Clock clock) {
        Duration timeout = Duration.ofSeconds(properties.webhookTimeoutSeconds());
        HttpClientSettings settings = HttpClientSettings
                .ofSslBundle(sslBundles.getBundle(HttpClientConfig.CLIENT_SSL_BUNDLE))
                .withTimeouts(timeout, timeout);
        this.restClient = restClientBuilder
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
                .build();
        this.hmacSigner = hmacSigner;
        this.clock = clock;
    }

    /** Outcome of one delivery attempt; {@code error} never contains sensitive data. */
    public record Delivery(boolean success, String error) {
    }

    public Delivery send(String targetUrl, String eventId, String payload, String sharedSecret) {
        try {
            String timestamp = Long.toString(clock.instant().getEpochSecond());
            int status = restClient.post()
                    .uri(URI.create(targetUrl))
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Event-Id", eventId)
                    .header("X-Timestamp", timestamp)
                    .header("X-Signature", hmacSigner.sign(sharedSecret, timestamp + "." + payload))
                    .body(payload)
                    .exchange((request, response) -> response.getStatusCode().value());
            return status >= 200 && status < 300 ? new Delivery(true, null) : new Delivery(false, "HTTP " + status);
        } catch (RuntimeException ex) {
            return new Delivery(false, ex.getClass().getSimpleName());
        }
    }
}
