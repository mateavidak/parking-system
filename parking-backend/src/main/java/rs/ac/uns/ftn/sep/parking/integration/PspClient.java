package rs.ac.uns.ftn.sep.parking.integration;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

@Component
public class PspClient {
    private final RestClient client;
    private final JsonMapper json;
    private final String merchant, apiKey, secret;
    public PspClient(RestClient.Builder builder, JsonMapper json,
            @Value("${app.services.psp-backend-url}") String baseUrl,
            @Value("${PARKING_PSP_MERCHANT_ID:}") String merchant,
            @Value("${PARKING_PSP_API_KEY:}") String apiKey,
            @Value("${PARKING_PSP_SHARED_SECRET:}") String secret) {
        if (!baseUrl.startsWith("https://")) throw new IllegalArgumentException("PSP URL must use HTTPS");
        if (merchant.isBlank() || apiKey.isBlank() || secret.isBlank())
            throw new IllegalStateException("PSP credentials are not configured");
        this.client=builder.baseUrl(baseUrl).build(); this.json=json; this.merchant=merchant; this.apiKey=apiKey; this.secret=secret;
    }
    public record InitRequest(BigDecimal amount, String currency, String merchantOrderId, String merchantTimestamp) {}
    public record InitResponse(String pspTransactionId, String paymentUrl, String expiresAt) {}
    public record StatusResponse(String merchantOrderId, String pspTransactionId, String status, String paymentMethod,
        String globalTransactionId, String maskedPan, BigDecimal amount, String currency, String updatedAt) {
        public PaymentResult result() { return new PaymentResult(merchantOrderId,pspTransactionId,status,paymentMethod,globalTransactionId,amount,currency); }
    }
    public InitResponse initiate(BigDecimal amount, String currency, UUID order, Instant timestamp) {
        String body=json.writeValueAsString(new InitRequest(amount,currency,order.toString(),timestamp.toString()));
        Headers h=sign(body);
        return client.post().uri("/api/v1/payments").contentType(MediaType.APPLICATION_JSON)
            .header("X-Merchant-Id",merchant).header("X-Api-Key",apiKey).header("X-Timestamp",h.time)
            .header("X-Nonce",h.nonce).header("X-Signature",h.signature).body(body).retrieve().body(InitResponse.class);
    }
    public StatusResponse status(UUID order) {
        Headers h=sign("");
        return client.get().uri("/api/v1/payments/{id}/status", order)
            .header("X-Merchant-Id",merchant).header("X-Api-Key",apiKey).header("X-Timestamp",h.time)
            .header("X-Nonce",h.nonce).header("X-Signature",h.signature).retrieve().body(StatusResponse.class);
    }
    record Headers(String time, String nonce, String signature) {}
    private Headers sign(String body) {
        if (merchant.isBlank() || apiKey.isBlank() || secret.isBlank()) throw new IllegalStateException("PSP credentials are not configured");
        String timestamp=Long.toString(Instant.now().getEpochSecond()), nonce=UUID.randomUUID().toString();
        try {
            Mac mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            String signature=HexFormat.of().formatHex(mac.doFinal((timestamp+"."+nonce+"."+body).getBytes(StandardCharsets.UTF_8)));
            return new Headers(timestamp,nonce,signature);
        } catch (java.security.GeneralSecurityException ex) { throw new IllegalStateException("HMAC unavailable",ex); }
    }
}
