package rs.ac.uns.ftn.sep.bank.payment;

import java.math.BigDecimal;

/** REST API contract with the PSP (Z5). */
public final class PaymentRequestDtos {

    private PaymentRequestDtos() {
    }

    /** Tabela 2: MERCHANT_ID, AMOUNT, CURRENCY, STAN, PSP_TIMESTAMP (+ payment type). */
    public record CreatePaymentRequest(String bankMerchantId, String type, BigDecimal amount, String currency,
            String stan, String pspTimestamp) {
    }

    public record PaymentRequestResponse(String paymentId, String paymentUrl, String expiresAt) {
    }

    public record PaymentStatusResponse(String status, String globalTransactionId, String acquirerTimestamp,
            String maskedPan) {
    }

    /** Callback to the PSP (Z5). */
    public record PspCallback(String paymentId, String stan, String pspTimestamp, String status,
            String globalTransactionId, String acquirerTimestamp, String maskedPan) {
    }
}
