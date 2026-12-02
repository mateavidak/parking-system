package rs.ac.uns.ftn.sep.psp.plugin;

import java.time.Instant;
import java.util.UUID;

/**
 * Data a plugin needs to ask its provider for the status of a payment. {@code merchantMethodConfig}
 * is the decrypted JSON config of the merchant for this payment method.
 */
public record PaymentStatusQuery(
        UUID pspTransactionId,
        String providerReference,
        String stan,
        Instant pspTimestamp,
        String merchantMethodConfig) {

    @Override
    public String toString() {
        return "PaymentStatusQuery[pspTransactionId=" + pspTransactionId + ", stan=" + stan + "]";
    }
}
