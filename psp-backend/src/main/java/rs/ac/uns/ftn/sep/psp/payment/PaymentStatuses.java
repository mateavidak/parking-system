package rs.ac.uns.ftn.sep.psp.payment;

import java.util.EnumSet;
import java.util.Set;

import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;

/** Final transaction statuses: once reached, nothing changes the transaction any more. */
public final class PaymentStatuses {

    public static final Set<PspTransactionStatus> FINAL = EnumSet.of(PspTransactionStatus.SUCCESS,
            PspTransactionStatus.FAILED, PspTransactionStatus.ERROR, PspTransactionStatus.EXPIRED,
            PspTransactionStatus.REFUNDED);

    private PaymentStatuses() {
    }

    public static boolean isFinal(PspTransactionStatus status) {
        return FINAL.contains(status);
    }

    /** Parses a plugin status; unknown values give null (treated as "no final outcome yet"). */
    public static PspTransactionStatus parse(String value) {
        if (value == null) {
            return null;
        }
        for (PspTransactionStatus status : PspTransactionStatus.values()) {
            if (status.name().equals(value)) {
                return status;
            }
        }
        return null;
    }
}
