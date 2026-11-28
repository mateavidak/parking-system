package rs.ac.uns.ftn.sep.psp.plugin;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record InitiatePaymentCommand(
        UUID pspTransactionId,
        BigDecimal amount,
        String currency,
        String merchantMethodConfig,
        String callbackUrl,
        Instant expiresAt) {
}
