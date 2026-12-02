package rs.ac.uns.ftn.sep.psp.payment;

/** The payment provider (e.g. the bank) is unreachable, timed out or rejected the request. */
public class PaymentProviderException extends RuntimeException {

    public PaymentProviderException(String message, Throwable cause) {
        super(message, cause);
    }
}
