package rs.ac.uns.ftn.sep.psp.payment;

/** Audit log actions of the payment flow (prompt B). */
public final class PaymentAuditActions {

    public static final String PAYMENT_INITIATED = "PAYMENT_INITIATED";
    public static final String PAYMENT_INITIATION_REJECTED = "PAYMENT_INITIATION_REJECTED";
    public static final String PAYMENT_TOKEN_RENEWED = "PAYMENT_TOKEN_RENEWED";
    public static final String PAYMENT_METHOD_SELECTED = "PAYMENT_METHOD_SELECTED";
    public static final String PAYMENT_METHOD_SELECTION_FAILED = "PAYMENT_METHOD_SELECTION_FAILED";
    public static final String PAYMENT_STATUS_CHANGED = "PAYMENT_STATUS_CHANGED";
    public static final String PAYMENT_STATUS_QUERY = "PAYMENT_STATUS_QUERY";
    public static final String PLUGIN_CALLBACK = "PLUGIN_CALLBACK";
    public static final String WEBHOOK_DELIVERY = "WEBHOOK_DELIVERY";

    public static final String ENTITY_TRANSACTION = "PSP_TRANSACTION";
    public static final String ENTITY_OUTBOX_EVENT = "OUTBOX_EVENT";

    private PaymentAuditActions() {
    }
}
