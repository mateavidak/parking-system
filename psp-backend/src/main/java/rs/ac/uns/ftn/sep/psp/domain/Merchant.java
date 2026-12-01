package rs.ac.uns.ftn.sep.psp.domain;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** A PSP client (web shop) that subscribes to a set of payment methods. */
@Entity
@Table(name = "merchant")
public class Merchant {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "merchant_code", nullable = false, length = 50)
    private String merchantCode;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "success_url", length = 500)
    private String successUrl;

    @Column(name = "failed_url", length = 500)
    private String failedUrl;

    @Column(name = "error_url", length = 500)
    private String errorUrl;

    @Column(name = "webhook_url", length = 500)
    private String webhookUrl;

    /** hex(HMAC-SHA256(pepper, apiKey)); the API key itself is never stored. */
    @Column(name = "api_key_hash", nullable = false)
    private String apiKeyHash;

    /** Shared secret (HMAC in both directions), encrypted with {@code SecretCipher}. */
    @Column(name = "webhook_secret_encrypted", nullable = false)
    private String webhookSecretEncrypted;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private MerchantStatus status;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    public boolean isActive() {
        return status == MerchantStatus.ACTIVE;
    }

    /** True when all redirect and notification URLs are configured. */
    public boolean hasAllUrls() {
        return notBlank(successUrl) && notBlank(failedUrl) && notBlank(errorUrl) && notBlank(webhookUrl);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    public UUID getId() { return id; }
    public String getMerchantCode() { return merchantCode; }
    public void setMerchantCode(String merchantCode) { this.merchantCode = merchantCode; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getSuccessUrl() { return successUrl; }
    public void setSuccessUrl(String successUrl) { this.successUrl = successUrl; }
    public String getFailedUrl() { return failedUrl; }
    public void setFailedUrl(String failedUrl) { this.failedUrl = failedUrl; }
    public String getErrorUrl() { return errorUrl; }
    public void setErrorUrl(String errorUrl) { this.errorUrl = errorUrl; }
    public String getWebhookUrl() { return webhookUrl; }
    public void setWebhookUrl(String webhookUrl) { this.webhookUrl = webhookUrl; }
    public String getApiKeyHash() { return apiKeyHash; }
    public void setApiKeyHash(String apiKeyHash) { this.apiKeyHash = apiKeyHash; }
    public String getWebhookSecretEncrypted() { return webhookSecretEncrypted; }
    public void setWebhookSecretEncrypted(String webhookSecretEncrypted) { this.webhookSecretEncrypted = webhookSecretEncrypted; }
    public MerchantStatus getStatus() { return status; }
    public void setStatus(MerchantStatus status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
}
