package rs.ac.uns.ftn.sep.psp.payment;

/** The payment provider (e.g. the bank) is unreachable, timed out or rejected the request. */
public class PaymentProviderException extends RuntimeException {

    /** Why the provider call failed; decides what the customer is told. */
    public enum Kind {
        /** Network error, timeout, 5xx or an unusable response: the customer may try again. */
        UNAVAILABLE,
        /** The provider does not support the currency of the transaction. */
        UNSUPPORTED_CURRENCY,
        /** The provider rejected the request (4xx other than an unsupported currency). */
        REJECTED,
        /** Status query: the provider answered that it has no such payment (404). */
        NOT_FOUND
    }

    private final Kind kind;

    public PaymentProviderException(String message, Throwable cause) {
        this(Kind.UNAVAILABLE, message, cause);
    }

    public PaymentProviderException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
