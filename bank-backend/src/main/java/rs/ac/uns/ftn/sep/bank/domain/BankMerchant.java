package rs.ac.uns.ftn.sep.bank.domain;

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

/** Merchant registered at the bank (MERCHANT_ID from Tabela 2) with its HMAC key for the PSP. */
@Entity
@Table(name = "bank_merchant")
public class BankMerchant {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "merchant_id", nullable = false, length = 50)
    private String merchantId;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    /** HMAC key shared with the PSP, encrypted with {@code SecretCipher}. */
    @Column(name = "hmac_key_encrypted", nullable = false)
    private String hmacKeyEncrypted;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private BankMerchantStatus status;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public boolean isActive() {
        return status == BankMerchantStatus.ACTIVE;
    }

    public UUID getId() { return id; }
    public String getMerchantId() { return merchantId; }
    public void setMerchantId(String merchantId) { this.merchantId = merchantId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public UUID getAccountId() { return accountId; }
    public void setAccountId(UUID accountId) { this.accountId = accountId; }
    public String getHmacKeyEncrypted() { return hmacKeyEncrypted; }
    public void setHmacKeyEncrypted(String hmacKeyEncrypted) { this.hmacKeyEncrypted = hmacKeyEncrypted; }
    public BankMerchantStatus getStatus() { return status; }
    public void setStatus(BankMerchantStatus status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
