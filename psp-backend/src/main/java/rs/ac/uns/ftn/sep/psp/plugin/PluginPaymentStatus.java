package rs.ac.uns.ftn.sep.psp.plugin;

import java.time.Instant;

public record PluginPaymentStatus(
        String providerReference,
        String status,
        String externalTransactionId,
        Instant occurredAt) {
}
