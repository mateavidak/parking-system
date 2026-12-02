package rs.ac.uns.ftn.sep.psp.plugin;

import java.time.Instant;

/**
 * Result of starting a payment at the provider. {@code stan} and {@code pspTimestamp} are set by
 * plugins whose provider identifies the request by them (the bank, Z5); other plugins leave them null.
 */
public record InitiatePaymentResult(
        String providerReference,
        String redirectUrl,
        Instant expiresAt,
        String stan,
        Instant pspTimestamp) {

    public InitiatePaymentResult(String providerReference, String redirectUrl, Instant expiresAt) {
        this(providerReference, redirectUrl, expiresAt, null, null);
    }
}
