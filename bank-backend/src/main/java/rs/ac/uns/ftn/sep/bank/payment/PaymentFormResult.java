package rs.ac.uns.ftn.sep.bank.payment;

/** What the bank page does after the card form is submitted. */
public enum PaymentFormResult {
    /** No such payment request. */
    UNKNOWN,
    /** The form was already used, completed or has expired. */
    NO_LONGER_VALID,
    /** The attempt was processed (any outcome); the customer goes back to the PSP. */
    PROCESSED
}
