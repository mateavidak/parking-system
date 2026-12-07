package rs.ac.uns.ftn.sep.psp.plugin.card;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import rs.ac.uns.ftn.sep.psp.config.HttpClientConfig;
import rs.ac.uns.ftn.sep.psp.payment.PaymentProperties;
import rs.ac.uns.ftn.sep.psp.payment.PaymentProviderException;
import rs.ac.uns.ftn.sep.psp.security.HmacSigner;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * HTTPS client of the bank API (Z5). Every call carries X-Bank-Merchant-Id, X-Timestamp and
 * X-Signature = hex(HMAC-SHA256(bankHmacKey, X-Timestamp + "." + P)), P = raw body (POST) or the
 * path with the query string (GET). Timeout: {@code app.payment.bank-timeout-seconds}.
 */
@Component
class BankApiClient {

    static final String PAYMENT_REQUESTS = "/api/v1/payment-requests";
    static final String UNSUPPORTED_CURRENCY = "UNSUPPORTED_CURRENCY";

    private final RestClient restClient;
    private final HmacSigner hmacSigner;
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final String bankUrl;

    BankApiClient(RestClient.Builder restClientBuilder, SslBundles sslBundles, HmacSigner hmacSigner,
            JsonMapper jsonMapper, PaymentProperties properties, Clock clock,
            @Value("${app.services.bank-backend-url}") String bankUrl) {
        Duration timeout = Duration.ofSeconds(properties.bankTimeoutSeconds());
        HttpClientSettings settings = HttpClientSettings
                .ofSslBundle(sslBundles.getBundle(HttpClientConfig.CLIENT_SSL_BUNDLE))
                .withTimeouts(timeout, timeout);
        this.restClient = restClientBuilder
                .requestFactory(ClientHttpRequestFactoryBuilder.detect().build(settings))
                .build();
        this.hmacSigner = hmacSigner;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        this.bankUrl = bankUrl.endsWith("/") ? bankUrl.substring(0, bankUrl.length() - 1) : bankUrl;
    }

    record CreatedPaymentRequest(String paymentId, String paymentUrl, Instant expiresAt) {
    }

    record BankStatus(String status, String globalTransactionId, Instant acquirerTimestamp, String maskedPan) {
    }

    /** Tabela 2: MERCHANT_ID, AMOUNT, CURRENCY, STAN, PSP_TIMESTAMP. */
    CreatedPaymentRequest createPaymentRequest(BankPaymentCredentials config, String type, BigDecimal amount, String currency,
            String stan, String pspTimestamp) {
        ObjectNode body = jsonMapper.createObjectNode();
        body.put("bankMerchantId", config.bankMerchantId());
        body.put("type", type);
        body.put("amount", amount);
        body.put("currency", currency);
        body.put("stan", stan);
        body.put("pspTimestamp", pspTimestamp);
        String raw = jsonMapper.writeValueAsString(body);
        String timestamp = timestamp();
        try {
            String response = restClient.post()
                    .uri(URI.create(bankUrl + PAYMENT_REQUESTS))
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Bank-Merchant-Id", config.bankMerchantId())
                    .header("X-Timestamp", timestamp)
                    .header("X-Signature", hmacSigner.sign(config.bankHmacKey(), timestamp + "." + raw))
                    .body(raw)
                    .retrieve()
                    .body(String.class);
            JsonNode node = jsonMapper.readTree(response);
            String paymentId = BankPaymentCredentials.text(node, "paymentId");
            String paymentUrl = BankPaymentCredentials.text(node, "paymentUrl");
            String expiresAt = BankPaymentCredentials.text(node, "expiresAt");
            if (paymentId == null || paymentUrl == null) {
                throw new PaymentProviderException("Bank response without paymentId or paymentUrl", null);
            }
            return new CreatedPaymentRequest(paymentId, paymentUrl, expiresAt == null ? null : Instant.parse(expiresAt));
        } catch (PaymentProviderException ex) {
            throw ex;
        } catch (HttpClientErrorException ex) {
            PaymentProviderException.Kind kind = isUnsupportedCurrency(ex)
                    ? PaymentProviderException.Kind.UNSUPPORTED_CURRENCY
                    : PaymentProviderException.Kind.REJECTED;
            throw new PaymentProviderException(kind,
                    "Bank rejected the payment request: HTTP " + ex.getStatusCode().value(), ex);
        } catch (RuntimeException ex) {
            throw new PaymentProviderException("Bank payment request failed: " + ex.getClass().getSimpleName(), ex);
        }
    }

    /** 422 ProblemDetail with {@code code = UNSUPPORTED_CURRENCY} (bank has no exchange rate for it). */
    private boolean isUnsupportedCurrency(HttpClientErrorException ex) {
        if (ex.getStatusCode().value() != 422) {
            return false;
        }
        try {
            return UNSUPPORTED_CURRENCY.equals(BankPaymentCredentials.text(
                    jsonMapper.readTree(ex.getResponseBodyAsString()), "code"));
        } catch (RuntimeException parseError) {
            return false;
        }
    }

    /**
     * GET status. All query values contain only URL-safe characters (merchant id, 6 digits, ISO-8601
     * UTC), so the query is sent exactly as it is signed, without re-encoding.
     */
    BankStatus status(BankPaymentCredentials config, String stan, String pspTimestamp) {
        String pathWithQuery = PAYMENT_REQUESTS + "/status?bankMerchantId=" + config.bankMerchantId() + "&stan=" + stan
                + "&pspTimestamp=" + pspTimestamp;
        String timestamp = timestamp();
        try {
            String response = restClient.get()
                    .uri(URI.create(bankUrl + pathWithQuery))
                    .header("X-Bank-Merchant-Id", config.bankMerchantId())
                    .header("X-Timestamp", timestamp)
                    .header("X-Signature", hmacSigner.sign(config.bankHmacKey(), timestamp + "." + pathWithQuery))
                    .retrieve()
                    .body(String.class);
            JsonNode node = jsonMapper.readTree(response);
            String acquirer = BankPaymentCredentials.text(node, "acquirerTimestamp");
            return new BankStatus(BankPaymentCredentials.text(node, "status"), BankPaymentCredentials.text(node, "globalTransactionId"),
                    acquirer == null ? null : Instant.parse(acquirer), BankPaymentCredentials.text(node, "maskedPan"));
        } catch (HttpClientErrorException.NotFound ex) {
            throw new PaymentProviderException(PaymentProviderException.Kind.NOT_FOUND,
                    "Bank does not know the payment request", ex);
        } catch (RuntimeException ex) {
            throw new PaymentProviderException("Bank status query failed: " + ex.getClass().getSimpleName(), ex);
        }
    }

    private String timestamp() {
        return Long.toString(clock.instant().getEpochSecond());
    }
}
