package rs.ac.uns.ftn.sep.psp.merchant;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import rs.ac.uns.ftn.sep.psp.api.HttpsUrl;
import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;

/** Request and response bodies of {@code /api/v1/merchant}. */
public final class MerchantDtos {

    private MerchantDtos() {
    }

    public record SettingsResponse(String merchantCode, String name, String successUrl, String failedUrl,
            String errorUrl, String webhookUrl) {
    }

    public record SettingsRequest(
            @NotBlank(message = "Success URL je obavezan") @Size(max = 500, message = "URL može imati najviše 500 karaktera")
            @HttpsUrl String successUrl,
            @NotBlank(message = "Failed URL je obavezan") @Size(max = 500, message = "URL može imati najviše 500 karaktera")
            @HttpsUrl String failedUrl,
            @NotBlank(message = "Error URL je obavezan") @Size(max = 500, message = "URL može imati najviše 500 karaktera")
            @HttpsUrl String errorUrl,
            @NotBlank(message = "Webhook URL je obavezan") @Size(max = 500, message = "URL može imati najviše 500 karaktera")
            @HttpsUrl String webhookUrl) {
    }

    /**
     * A globally active payment method from the merchant's point of view. The config is never
     * returned decrypted: secret-like keys are masked.
     */
    public record MerchantPaymentMethodView(String code, String name, String pluginType, boolean active,
            boolean configured, Map<String, Object> maskedConfig, List<String> requiredConfigFields) {
    }

    public record UpdatePaymentMethodRequest(
            @NotNull(message = "Status aktivnosti je obavezan") Boolean active,
            Map<String, Object> config) {
    }

    /** Shown exactly once. */
    public record CredentialsResponse(String merchantCode, String apiKey, String sharedSecret) {
    }

    public record TransactionView(UUID merchantOrderId, UUID pspTransactionId, BigDecimal amount, String currency,
            PspTransactionStatus status, String paymentMethodCode, Instant createdAt, Instant updatedAt) {
    }
}
