package rs.ac.uns.ftn.sep.psp.notification;

import java.math.BigDecimal;

/** Body of the PSP -> merchant webhook (Z4). Never contains the full PAN. */
public record WebhookPayload(
        String eventId,
        String merchantOrderId,
        String pspTransactionId,
        String status,
        String paymentMethod,
        String globalTransactionId,
        String maskedPan,
        BigDecimal amount,
        String currency,
        String occurredAt) {

    public static final String EVENT_PAYMENT_STATUS_CHANGED = "PAYMENT_STATUS_CHANGED";
}
