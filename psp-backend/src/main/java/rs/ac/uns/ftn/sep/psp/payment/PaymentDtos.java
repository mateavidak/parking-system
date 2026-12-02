package rs.ac.uns.ftn.sep.psp.payment;

import java.math.BigDecimal;

/** Merchant API contract (Tabela 1, Z4). */
public final class PaymentDtos {

    private PaymentDtos() {
    }

    public record InitiatePaymentRequest(BigDecimal amount, String currency, String merchantOrderId,
            String merchantTimestamp) {
    }

    public record InitiatePaymentResponse(String pspTransactionId, String paymentUrl, String expiresAt) {
    }

    public record PaymentStatusResponse(String merchantOrderId, String pspTransactionId, String status,
            String paymentMethod, String globalTransactionId, String maskedPan, BigDecimal amount, String currency,
            String updatedAt) {
    }
}
