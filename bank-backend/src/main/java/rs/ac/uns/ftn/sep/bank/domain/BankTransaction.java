package rs.ac.uns.ftn.sep.bank.domain;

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

/**
 * Outcome of one payment attempt. amount/currency are the payment amount; debit_* is the amount
 * reserved on the payer account in the account currency. Card data: only card_id and masked PAN.
 */
@Entity
@Table(name = "bank_transaction")
public class BankTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "global_transaction_id", nullable = false)
    private UUID globalTransactionId;

    @Column(name = "payment_request_id", nullable = false)
    private UUID paymentRequestId;

    @Column(name = "payer_account_id")
    private UUID payerAccountId;

    @Column(name = "payee_account_id", nullable = false)
    private UUID payeeAccountId;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private BankTransactionStatus status;

    @Column(name = "acquirer_timestamp", nullable = false)
    private Instant acquirerTimestamp;

    @Column(name = "card_id")
    private UUID cardId;

    @Column(name = "masked_pan", length = 19)
    private String maskedPan;

    @Column(name = "debit_amount", precision = 19, scale = 2)
    private BigDecimal debitAmount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "debit_currency", length = 3)
    private String debitCurrency;

    @Column(name = "exchange_rate", precision = 19, scale = 6)
    private BigDecimal exchangeRate;

    @Column(name = "decline_reason", length = 50)
    private String declineReason;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public UUID getId() { return id; }
    public UUID getGlobalTransactionId() { return globalTransactionId; }
    public void setGlobalTransactionId(UUID globalTransactionId) { this.globalTransactionId = globalTransactionId; }
    public UUID getPaymentRequestId() { return paymentRequestId; }
    public void setPaymentRequestId(UUID paymentRequestId) { this.paymentRequestId = paymentRequestId; }
    public UUID getPayerAccountId() { return payerAccountId; }
    public void setPayerAccountId(UUID payerAccountId) { this.payerAccountId = payerAccountId; }
    public UUID getPayeeAccountId() { return payeeAccountId; }
    public void setPayeeAccountId(UUID payeeAccountId) { this.payeeAccountId = payeeAccountId; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public BankTransactionStatus getStatus() { return status; }
    public void setStatus(BankTransactionStatus status) { this.status = status; }
    public Instant getAcquirerTimestamp() { return acquirerTimestamp; }
    public void setAcquirerTimestamp(Instant acquirerTimestamp) { this.acquirerTimestamp = acquirerTimestamp; }
    public UUID getCardId() { return cardId; }
    public void setCardId(UUID cardId) { this.cardId = cardId; }
    public String getMaskedPan() { return maskedPan; }
    public void setMaskedPan(String maskedPan) { this.maskedPan = maskedPan; }
    public BigDecimal getDebitAmount() { return debitAmount; }
    public void setDebitAmount(BigDecimal debitAmount) { this.debitAmount = debitAmount; }
    public String getDebitCurrency() { return debitCurrency; }
    public void setDebitCurrency(String debitCurrency) { this.debitCurrency = debitCurrency; }
    public BigDecimal getExchangeRate() { return exchangeRate; }
    public void setExchangeRate(BigDecimal exchangeRate) { this.exchangeRate = exchangeRate; }
    public String getDeclineReason() { return declineReason; }
    public void setDeclineReason(String declineReason) { this.declineReason = declineReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
