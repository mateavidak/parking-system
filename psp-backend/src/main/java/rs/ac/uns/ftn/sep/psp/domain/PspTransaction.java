package rs.ac.uns.ftn.sep.psp.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** A payment processed through the PSP. Never contains card data (PAN, CVV). */
@Entity
@Table(name = "psp_transaction")
public class PspTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @Column(name = "merchant_order_id", nullable = false)
    private UUID merchantOrderId;

    @Column(name = "merchant_timestamp", nullable = false)
    private Instant merchantTimestamp;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private PspTransactionStatus status;

    @Column(name = "payment_method_code", length = 30)
    private String paymentMethodCode;

    @Column(name = "payment_token_hash", nullable = false, length = 64)
    private String paymentTokenHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(length = 6)
    private String stan;

    @Column(name = "psp_timestamp")
    private Instant pspTimestamp;

    @Column(name = "provider_reference")
    private String providerReference;

    @Column(name = "global_transaction_id")
    private String globalTransactionId;

    @Column(name = "acquirer_timestamp")
    private Instant acquirerTimestamp;

    @Column(name = "masked_pan", length = 19)
    private String maskedPan;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    public UUID getId() { return id; }
    public UUID getMerchantId() { return merchantId; }
    public void setMerchantId(UUID merchantId) { this.merchantId = merchantId; }
    public UUID getMerchantOrderId() { return merchantOrderId; }
    public void setMerchantOrderId(UUID merchantOrderId) { this.merchantOrderId = merchantOrderId; }
    public Instant getMerchantTimestamp() { return merchantTimestamp; }
    public void setMerchantTimestamp(Instant merchantTimestamp) { this.merchantTimestamp = merchantTimestamp; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public PspTransactionStatus getStatus() { return status; }
    public void setStatus(PspTransactionStatus status) { this.status = status; }
    public String getPaymentMethodCode() { return paymentMethodCode; }
    public void setPaymentMethodCode(String paymentMethodCode) { this.paymentMethodCode = paymentMethodCode; }
    public String getPaymentTokenHash() { return paymentTokenHash; }
    public void setPaymentTokenHash(String paymentTokenHash) { this.paymentTokenHash = paymentTokenHash; }
    public Instant getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
    public String getStan() { return stan; }
    public void setStan(String stan) { this.stan = stan; }
    public Instant getPspTimestamp() { return pspTimestamp; }
    public void setPspTimestamp(Instant pspTimestamp) { this.pspTimestamp = pspTimestamp; }
    public String getProviderReference() { return providerReference; }
    public void setProviderReference(String providerReference) { this.providerReference = providerReference; }
    public String getGlobalTransactionId() { return globalTransactionId; }
    public void setGlobalTransactionId(String globalTransactionId) { this.globalTransactionId = globalTransactionId; }
    public Instant getAcquirerTimestamp() { return acquirerTimestamp; }
    public void setAcquirerTimestamp(Instant acquirerTimestamp) { this.acquirerTimestamp = acquirerTimestamp; }
    public String getMaskedPan() { return maskedPan; }
    public void setMaskedPan(String maskedPan) { this.maskedPan = maskedPan; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
}
