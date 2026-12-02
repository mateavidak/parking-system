package rs.ac.uns.ftn.sep.bank.domain;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Payment card. The PAN is stored only encrypted (envelope encryption) with an HMAC index for
 * lookup and the last 4 digits for display. The security code is never stored.
 */
@Entity
@Table(name = "card")
public class Card {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "pan_encrypted", nullable = false)
    private String panEncrypted;

    @Column(name = "pan_hmac", nullable = false, length = 64)
    private String panHmac;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "pan_last4", nullable = false, length = 4)
    private String panLast4;

    @Column(name = "card_holder_name", nullable = false, length = 150)
    private String cardHolderName;

    @Column(name = "expiry_month", nullable = false)
    private short expiryMonth;

    @Column(name = "expiry_year", nullable = false)
    private short expiryYear;

    @Column(nullable = false, length = 30)
    private String brand;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public UUID getId() { return id; }
    public UUID getAccountId() { return accountId; }
    public void setAccountId(UUID accountId) { this.accountId = accountId; }
    public String getPanEncrypted() { return panEncrypted; }
    public void setPanEncrypted(String panEncrypted) { this.panEncrypted = panEncrypted; }
    public String getPanHmac() { return panHmac; }
    public void setPanHmac(String panHmac) { this.panHmac = panHmac; }
    public String getPanLast4() { return panLast4; }
    public void setPanLast4(String panLast4) { this.panLast4 = panLast4; }
    public String getCardHolderName() { return cardHolderName; }
    public void setCardHolderName(String cardHolderName) { this.cardHolderName = cardHolderName; }
    public short getExpiryMonth() { return expiryMonth; }
    public void setExpiryMonth(short expiryMonth) { this.expiryMonth = expiryMonth; }
    /** Two-digit year (e.g. 29 for 2029), as on the card. */
    public short getExpiryYear() { return expiryYear; }
    public void setExpiryYear(short expiryYear) { this.expiryYear = expiryYear; }
    public String getBrand() { return brand; }
    public void setBrand(String brand) { this.brand = brand; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
