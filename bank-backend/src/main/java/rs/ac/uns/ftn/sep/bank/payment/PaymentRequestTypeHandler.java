package rs.ac.uns.ftn.sep.bank.payment;

import rs.ac.uns.ftn.sep.bank.domain.PaymentRequest;
import rs.ac.uns.ftn.sep.bank.domain.PaymentRequestType;

/**
 * Type-specific part of a payment request. Every type (CARD, QR, ...) is one Spring bean; the
 * service picks the handler from a map type -> handler, so a new type is added with a new bean
 * only, without changing existing code.
 */
public interface PaymentRequestTypeHandler {

    PaymentRequestType type();

    /** URL the customer is redirected to (the bank page for this request). */
    String paymentUrl(PaymentRequest request);

    /** Called in the same DB transaction right after a new request is stored. */
    default void onCreated(PaymentRequest request) {
    }
}
