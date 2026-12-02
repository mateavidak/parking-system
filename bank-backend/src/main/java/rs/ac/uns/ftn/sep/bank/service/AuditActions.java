package rs.ac.uns.ftn.sep.bank.service;

/** Audit log action names and entity types. */
public final class AuditActions {

    public static final String PSP_API_AUTH = "PSP_API_AUTH";
    public static final String PAYMENT_REQUEST_CREATED = "PAYMENT_REQUEST_CREATED";
    public static final String PAYMENT_REQUEST_REJECTED = "PAYMENT_REQUEST_REJECTED";
    public static final String PAYMENT_STATUS_QUERY = "PAYMENT_STATUS_QUERY";
    public static final String CARD_PAYMENT = "CARD_PAYMENT";
    public static final String PAYMENT_FORM_REJECTED = "PAYMENT_FORM_REJECTED";
    public static final String PAYMENT_REQUEST_EXPIRED = "PAYMENT_REQUEST_EXPIRED";
    public static final String PSP_CALLBACK = "PSP_CALLBACK";
    public static final String DEV_DATA_SEED = "DEV_DATA_SEED";

    public static final String ENTITY_PAYMENT_REQUEST = "PAYMENT_REQUEST";
    public static final String ENTITY_BANK_TRANSACTION = "BANK_TRANSACTION";
    public static final String ENTITY_BANK_MERCHANT = "BANK_MERCHANT";
    public static final String ENTITY_ACCOUNT = "ACCOUNT";

    private AuditActions() {
    }
}
