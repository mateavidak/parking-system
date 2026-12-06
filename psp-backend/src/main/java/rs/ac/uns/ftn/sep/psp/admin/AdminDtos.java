package rs.ac.uns.ftn.sep.psp.admin;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import rs.ac.uns.ftn.sep.psp.api.HttpsUrl;
import rs.ac.uns.ftn.sep.psp.domain.AuditOutcome;
import rs.ac.uns.ftn.sep.psp.domain.MerchantStatus;
import rs.ac.uns.ftn.sep.psp.plugin.HealthStatus;

/** Request and response bodies of {@code /api/v1/admin}. */
public final class AdminDtos {

    private AdminDtos() {
    }

    public record MerchantSummary(UUID id, String merchantCode, String name, MerchantStatus status,
            String adminUsername, long activeMethodsCount, Instant createdAt) {
    }

    public record CreateMerchantRequest(
            @NotBlank(message = "Naziv klijenta je obavezan")
            @Size(max = 150, message = "Naziv može imati najviše 150 karaktera")
            String name,
            @NotBlank(message = "Korisničko ime administratora je obavezno")
            @Pattern(regexp = "^[A-Za-z0-9._-]{3,100}$",
                    message = "Korisničko ime ima 3–100 znakova: slova, cifre, tačka, crtica i donja crta")
            String adminUsername,
            @NotBlank(message = "E-mail administratora je obavezan")
            @Email(message = "E-mail nije ispravan")
            @Size(max = 255, message = "E-mail može imati najviše 255 karaktera")
            String adminEmail) {
    }

    /** Shown exactly once; only hashes and ciphertexts are stored. */
    public record CreateMerchantResponse(UUID merchantId, String merchantCode, String apiKey, String sharedSecret,
            String adminUsername, String temporaryPassword) {
    }

    public record MerchantStatusRequest(@NotNull(message = "Status je obavezan") MerchantStatus status) {
    }

    public record ResetPasswordResponse(UUID merchantId, String adminUsername, String temporaryPassword) {
    }

    public record PaymentMethodView(String code, String name, String pluginType, String baseUrl, boolean active,
            HealthStatus health) {
    }

    public record CreatePaymentMethodRequest(
            @NotBlank(message = "Kod je obavezan")
            @Pattern(regexp = "^[A-Z][A-Z0-9_]{1,29}$",
                    message = "Kod ima 2–30 znakova: velika slova, cifre i donja crta, a počinje slovom")
            String code,
            @NotBlank(message = "Naziv je obavezan")
            @Size(max = 100, message = "Naziv može imati najviše 100 karaktera")
            String name,
            @NotBlank(message = "Adresa servisa je obavezna")
            @Size(max = 500, message = "Adresa može imati najviše 500 karaktera")
            @HttpsUrl
            String baseUrl) {
    }

    public record UpdatePaymentMethodRequest(
            @NotBlank(message = "Naziv je obavezan")
            @Size(max = 100, message = "Naziv može imati najviše 100 karaktera")
            String name,
            @Size(max = 500, message = "Adresa može imati najviše 500 karaktera")
            @HttpsUrl
            String baseUrl) {
    }

    /** Merchant that would be left without an active payment method (409 on global deactivation). */
    public record AffectedMerchant(String merchantCode, String name) {
    }

    public record PaymentMethodStatusRequest(@NotNull(message = "Status aktivnosti je obavezan") Boolean active) {
    }

    public record AuditLogView(UUID id, Instant createdAt, String actor, String action, String entityType,
            String entityId, AuditOutcome outcome, String correlationId, String details) {
    }
}
