package rs.ac.uns.ftn.sep.psp.plugin;

import java.math.BigDecimal;
import java.util.UUID;

public record RefundCommand(
        UUID pspTransactionId,
        String providerReference,
        BigDecimal amount,
        String currency) {
}
