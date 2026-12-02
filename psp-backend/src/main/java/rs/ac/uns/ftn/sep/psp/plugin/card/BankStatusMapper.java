package rs.ac.uns.ftn.sep.psp.plugin.card;

import java.util.Map;

import rs.ac.uns.ftn.sep.psp.domain.PspTransactionStatus;

/** Bank -> PSP status mapping (Z5). CREATED (form not used yet) means the payment is still PENDING. */
final class BankStatusMapper {

    private static final Map<String, PspTransactionStatus> MAPPING = Map.of(
            "CREATED", PspTransactionStatus.PENDING,
            "RESERVED", PspTransactionStatus.SUCCESS,
            "DECLINED", PspTransactionStatus.FAILED,
            "ERROR", PspTransactionStatus.ERROR,
            "EXPIRED", PspTransactionStatus.EXPIRED);

    private BankStatusMapper() {
    }

    /** PSP status or null for an unknown bank status. */
    static PspTransactionStatus toPsp(String bankStatus) {
        return bankStatus == null ? null : MAPPING.get(bankStatus);
    }
}
