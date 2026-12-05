package rs.ac.uns.ftn.sep.bank.payment;

/** Reason code stored in bank_transaction.decline_reason (no sensitive data). */
public enum DeclineReason {
    INVALID_CARD_DATA,
    EXPIRED_CARD,
    UNSUPPORTED_BRAND,
    INVALID_CVV,
    INSUFFICIENT_FUNDS,
    CUSTOMER_CANCELLED,
    UNKNOWN_EXCHANGE_RATE,
    INTERNAL_ERROR
}
