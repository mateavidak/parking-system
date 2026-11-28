package rs.ac.uns.ftn.sep.psp.plugin;

import java.time.Instant;

public record InitiatePaymentResult(
        String providerReference,
        String redirectUrl,
        Instant expiresAt) {
}
