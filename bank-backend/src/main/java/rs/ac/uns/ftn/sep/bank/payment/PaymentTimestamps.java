package rs.ac.uns.ftn.sep.bank.payment;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** ISO-8601 UTC timestamps on the wire, with second precision (e.g. 2026-12-01T12:00:00Z). */
public final class PaymentTimestamps {

    private PaymentTimestamps() {
    }

    public static String format(Instant instant) {
        return instant == null ? null : instant.truncatedTo(ChronoUnit.SECONDS).toString();
    }
}
