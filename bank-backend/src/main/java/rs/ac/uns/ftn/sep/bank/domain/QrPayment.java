package rs.ac.uns.ftn.sep.bank.domain;

import java.math.BigDecimal;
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

/** IPS QR payment of a payment request (implemented by the QR payment flow). */
@Entity
@Table(name = "qr_payment")
public class QrPayment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "payment_request_id", nullable = false)
    private UUID paymentRequestId;

    @Column(nullable = false)
    private String payload;

    @Column(name = "amount_rsd", nullable = false, precision = 19, scale = 2)
    private BigDecimal amountRsd;

    @Column(name = "exchange_rate", nullable = false, precision = 19, scale = 6)
    private BigDecimal exchangeRate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private QrPaymentStatus status;

    @Column(name = "paid_by_account_id")
    private UUID paidByAccountId;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public UUID getId() { return id; }
    public UUID getPaymentRequestId() { return paymentRequestId; }
    public void setPaymentRequestId(UUID paymentRequestId) { this.paymentRequestId = paymentRequestId; }
    public String getPayload() { return payload; }
    public void setPayload(String payload) { this.payload = payload; }
    public BigDecimal getAmountRsd() { return amountRsd; }
    public void setAmountRsd(BigDecimal amountRsd) { this.amountRsd = amountRsd; }
    public BigDecimal getExchangeRate() { return exchangeRate; }
    public void setExchangeRate(BigDecimal exchangeRate) { this.exchangeRate = exchangeRate; }
    public QrPaymentStatus getStatus() { return status; }
    public void setStatus(QrPaymentStatus status) { this.status = status; }
    public UUID getPaidByAccountId() { return paidByAccountId; }
    public void setPaidByAccountId(UUID paidByAccountId) { this.paidByAccountId = paidByAccountId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
