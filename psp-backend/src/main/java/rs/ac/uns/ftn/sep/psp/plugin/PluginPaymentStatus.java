package rs.ac.uns.ftn.sep.psp.plugin;

import java.time.Instant;

/** Payment status reported by a plugin; {@code maskedPan} is set only by card payments (Z5). */
public record PluginPaymentStatus(
        String providerReference,
        String status,
        String externalTransactionId,
        Instant occurredAt,
        String maskedPan) {

    public PluginPaymentStatus(String providerReference, String status, String externalTransactionId,
            Instant occurredAt) {
        this(providerReference, status, externalTransactionId, occurredAt, null);
    }
}
