package rs.ac.uns.ftn.sep.psp.domain;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Subscription of a merchant to a payment method, with the merchant's encrypted method config. */
@Entity
@Table(name = "merchant_payment_method")
public class MerchantPaymentMethod {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_method_id", nullable = false)
    private PaymentMethod paymentMethod;

    @Column(nullable = false)
    private boolean active;

    /** JSON config encrypted with {@code SecretCipher}; never returned in plain text. */
    @Column(name = "config_encrypted")
    private String configEncrypted;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    protected MerchantPaymentMethod() {
    }

    public MerchantPaymentMethod(UUID merchantId, PaymentMethod paymentMethod) {
        this.merchantId = merchantId;
        this.paymentMethod = paymentMethod;
    }

    public UUID getId() { return id; }
    public UUID getMerchantId() { return merchantId; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public String getConfigEncrypted() { return configEncrypted; }
    public void setConfigEncrypted(String configEncrypted) { this.configEncrypted = configEncrypted; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
}
